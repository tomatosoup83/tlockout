package dev.tlockout.event;

import dev.tlockout.Side;
import dev.tlockout.TLockout;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

/**
 * Manages opt-in Challenge offers (clickable {@code [Accept]} / {@code [Decline]} chat prompts
 * with a 15-second timeout) and active Challenge timers, PvP detection, attribute cleanup, and
 * High-Tier Care Package payouts.
 */
public final class EventChallengeManager implements Listener {

    public enum ChallengeKind {
        STEALTH_HUNT,
        GLASS_CANNON,
        MOST_WANTED
    }

    private static final int OFFER_TIMEOUT_SECONDS = 15;
    private static final int STEALTH_HUNT_SECONDS = 90;
    private static final int GLASS_CANNON_SECONDS = 60;
    private static final int MOST_WANTED_SECONDS = 60;
    private static final double GLASS_CANNON_MAX_HP = 8.0;
    private static final long PVP_CREDIT_WINDOW_MS = 10_000L;

    private static final Sound HUNTED_WARNING_SOUND = Sound.sound(
            Key.key("minecraft", "block.bell.resonate"), Sound.Source.MASTER, 1.0f, 0.8f);
    private static final Sound OFFER_SOUND = Sound.sound(
            Key.key("minecraft", "block.note_block.chime"), Sound.Source.MASTER, 0.9f, 1.3f);
    private static final Title.Times HUNTED_TITLE_TIMES = Title.Times.times(
            Duration.ofMillis(150), Duration.ofMillis(2600), Duration.ofMillis(400));

    private record PendingOffer(
            ChallengeKind kind,
            String displayName,
            String details,
            GoalEventContext context,
            BukkitTask expiryTask) {
    }

    private record LastHit(UUID attackerId, long timestampMs) {
    }

    private static final class ActiveChallenge {
        final ChallengeKind kind;
        final UUID challengerId;
        final Side challengerSide;
        final boolean forced;
        int remainingSeconds;
        // Stealth Hunt target
        UUID targetId;
        String targetName;
        // Glass Cannon saved health
        double savedHealth;
        // Most Wanted midpoint ping guard
        boolean midpointPinged;

        ActiveChallenge(ChallengeKind kind, UUID challengerId, Side challengerSide, boolean forced, int seconds) {
            this.kind = kind;
            this.challengerId = challengerId;
            this.challengerSide = challengerSide;
            this.forced = forced;
            this.remainingSeconds = seconds;
        }
    }

    private final TLockout plugin;
    private final NamespacedKey glassCannonKey;
    private final Map<UUID, PendingOffer> pendingOffers = new ConcurrentHashMap<>();
    private final Map<UUID, ActiveChallenge> activeChallenges = new ConcurrentHashMap<>();
    private final Map<UUID, LastHit> lastPlayerHit = new ConcurrentHashMap<>();
    private BukkitTask tickerTask;

    public EventChallengeManager(TLockout plugin) {
        this.plugin = plugin;
        this.glassCannonKey = new NamespacedKey(plugin, "glass_cannon_cap");
    }

    public void startTicker() {
        stopTicker();
        tickerTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickChallenges, 20L, 20L);
    }

    public void stopTicker() {
        if (tickerTask != null) {
            tickerTask.cancel();
            tickerTask = null;
        }
    }

    public boolean hasPendingOrActive(UUID playerId) {
        return pendingOffers.containsKey(playerId) || activeChallenges.containsKey(playerId);
    }

    /** Sends an opt-in challenge offer with clickable Accept/Decline buttons (15s timeout). */
    public void offer(GoalEventContext ctx, ChallengeKind kind, String displayName, String details) {
        Player player = ctx.roller();
        if (player == null || !player.isOnline()) {
            return;
        }
        UUID id = player.getUniqueId();
        if (hasPendingOrActive(id)) {
            return;
        }
        BukkitTask expiry = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            PendingOffer removed = pendingOffers.remove(id);
            if (removed != null) {
                Player online = Bukkit.getPlayer(id);
                if (online != null && online.isOnline()) {
                    online.sendMessage(plugin.msg("<gray>Challenge offer (<white>"
                            + removed.displayName() + "</white>) expired.</gray>"));
                }
            }
        }, OFFER_TIMEOUT_SECONDS * 20L);

        pendingOffers.put(id, new PendingOffer(kind, displayName, details, ctx, expiry));

        Component acceptBtn = Component.text("[ \u2714 Accept ]", NamedTextColor.GREEN)
                .decoration(TextDecoration.BOLD, true)
                .clickEvent(ClickEvent.runCommand("/lockout event accept"))
                .hoverEvent(HoverEvent.showText(Component.text(
                        "Click to accept " + displayName + "!", NamedTextColor.GREEN)));
        Component declineBtn = Component.text("[ \u2716 Decline ]", NamedTextColor.RED)
                .decoration(TextDecoration.BOLD, true)
                .clickEvent(ClickEvent.runCommand("/lockout event decline"))
                .hoverEvent(HoverEvent.showText(Component.text(
                        "Click to decline this challenge.", NamedTextColor.RED)));

        player.sendMessage(plugin.prefix()
                .append(Component.text("CHALLENGE OFFER: ", NamedTextColor.AQUA).decoration(TextDecoration.BOLD, true))
                .append(Component.text(displayName, NamedTextColor.WHITE).decoration(TextDecoration.BOLD, true)));
        player.sendMessage(Component.text("  " + details, NamedTextColor.GRAY));
        player.sendMessage(Component.text("  ")
                .append(acceptBtn)
                .append(Component.text("   "))
                .append(declineBtn)
                .append(Component.text("   (" + OFFER_TIMEOUT_SECONDS + "s)", NamedTextColor.DARK_GRAY)));
        player.playSound(OFFER_SOUND, Sound.Emitter.self());
    }

    /** Handles {@code /lockout event accept} (and clicking the Accept chat button). */
    public void accept(Player player) {
        UUID id = player.getUniqueId();
        PendingOffer offer = pendingOffers.remove(id);
        if (offer == null) {
            player.sendMessage(plugin.msg("<red>You have no pending challenge offer."));
            return;
        }
        offer.expiryTask().cancel();
        if (!offer.context().forced() && !plugin.challenge().running()) {
            player.sendMessage(plugin.msg("<red>That challenge offer is no longer active."));
            return;
        }
        if (activeChallenges.containsKey(id)) {
            player.sendMessage(plugin.msg("<red>You already have an active challenge."));
            return;
        }
        GoalEventContext freshCtx = new GoalEventContext(
                plugin, player, offer.context().rollerSide(), offer.context().scoreDiff(), offer.context().forced());
        switch (offer.kind()) {
            case STEALTH_HUNT -> startStealthHunt(freshCtx);
            case GLASS_CANNON -> startGlassCannon(freshCtx);
            case MOST_WANTED -> startMostWanted(freshCtx);
        }
    }

    /** Handles {@code /lockout event decline} (and clicking the Decline chat button). */
    public void decline(Player player) {
        PendingOffer offer = pendingOffers.remove(player.getUniqueId());
        if (offer == null) {
            player.sendMessage(plugin.msg("<red>You have no pending challenge offer."));
            return;
        }
        offer.expiryTask().cancel();
        player.sendMessage(plugin.msg("<gray>Declined challenge <white>" + offer.displayName() + "</white>.</gray>"));
    }

    /** Cancels every pending offer and active challenge, restoring any modified attributes. */
    public void cancelAll() {
        for (PendingOffer offer : pendingOffers.values()) {
            offer.expiryTask().cancel();
        }
        pendingOffers.clear();

        for (ActiveChallenge active : new ArrayList<>(activeChallenges.values())) {
            cleanupActive(active, true);
        }
        activeChallenges.clear();
        lastPlayerHit.clear();
    }

    // ---------------------------------------------------------- challenge starts

    private void startStealthHunt(GoalEventContext ctx) {
        Player hunter = ctx.roller();
        List<Player> opponents = ctx.onlineOpponents();
        if (opponents.isEmpty()) {
            hunter.sendMessage(plugin.msg("<red>Stealth Hunt cancelled — no online opponent found."));
            return;
        }
        java.util.Collections.shuffle(opponents);

        Player chosenTarget = null;
        Location destination = null;
        for (Player candidate : opponents) {
            Optional<Location> spot = SafeTeleportHelper.findSafeRandomLocation(
                    candidate.getLocation(), 35, 50, ThreadLocalRandom.current());
            if (spot.isEmpty()) {
                spot = SafeTeleportHelper.findSafeRandomLocation(
                        candidate.getLocation(), 25, 60, ThreadLocalRandom.current());
            }
            if (spot.isPresent()) {
                chosenTarget = candidate;
                destination = spot.get();
                break;
            }
        }
        if (chosenTarget == null || destination == null) {
            hunter.sendMessage(plugin.msg(
                    "<red>Stealth Hunt cancelled — could not find safe terrain near any opponent."));
            return;
        }

        SafeTeleportHelper.safeTeleport(hunter, destination);

        ActiveChallenge active = new ActiveChallenge(
                ChallengeKind.STEALTH_HUNT, hunter.getUniqueId(), ctx.rollerSide(), ctx.forced(), STEALTH_HUNT_SECONDS);
        active.targetId = chosenTarget.getUniqueId();
        active.targetName = chosenTarget.getName();
        activeChallenges.put(hunter.getUniqueId(), active);

        int dist = (int) Math.round(destination.distance(chosenTarget.getLocation()));
        TextColor hunterColor = colorOf(ctx.rollerSide());
        plugin.getServer().sendMessage(plugin.prefix()
                .append(Component.text("\u2694 ", NamedTextColor.AQUA))
                .append(Component.text(hunter.getName(), hunterColor).decoration(TextDecoration.BOLD, true))
                .append(Component.text(" accepted ", NamedTextColor.GRAY))
                .append(Component.text("Stealth Hunt", NamedTextColor.AQUA).decoration(TextDecoration.BOLD, true))
                .append(Component.text("! Warped nearby an opponent — " + STEALTH_HUNT_SECONDS
                        + "s to score a kill!", NamedTextColor.GRAY)));

        hunter.sendMessage(plugin.msg("<aqua><bold>Target:</bold> <white>" + chosenTarget.getName()
                + "</white> <gray>(" + dist + "m away). Eliminate them within <white>"
                + STEALTH_HUNT_SECONDS + "s</white> for a High-Tier Care Package!</gray>"));

        chosenTarget.showTitle(Title.title(
                Component.text("\u26A0 HUNTED!", NamedTextColor.RED).decoration(TextDecoration.BOLD, true),
                Component.text("An opponent warped within 50 blocks of you!", NamedTextColor.YELLOW),
                HUNTED_TITLE_TIMES));
        chosenTarget.sendMessage(plugin.msg(
                "<red><bold>\u26A0 WARNING:</bold></red> <yellow>Someone just warped within 50 blocks to hunt you! Survive for "
                        + STEALTH_HUNT_SECONDS + "s!</yellow>"));
        chosenTarget.playSound(HUNTED_WARNING_SOUND, Sound.Emitter.self());
    }

    private void startGlassCannon(GoalEventContext ctx) {
        Player player = ctx.roller();
        double savedHealth = player.getHealth();
        applyGlassCannonCap(player);

        ActiveChallenge active = new ActiveChallenge(
                ChallengeKind.GLASS_CANNON, player.getUniqueId(), ctx.rollerSide(), ctx.forced(), GLASS_CANNON_SECONDS);
        active.savedHealth = savedHealth;
        activeChallenges.put(player.getUniqueId(), active);

        TextColor nameColor = colorOf(ctx.rollerSide());
        plugin.getServer().sendMessage(plugin.prefix()
                .append(Component.text("\u2764 ", NamedTextColor.AQUA))
                .append(Component.text(player.getName(), nameColor).decoration(TextDecoration.BOLD, true))
                .append(Component.text(" accepted ", NamedTextColor.GRAY))
                .append(Component.text("Glass Cannon", NamedTextColor.AQUA).decoration(TextDecoration.BOLD, true))
                .append(Component.text("! Survive " + GLASS_CANNON_SECONDS
                        + "s at 4 hearts for a High-Tier Care Package!", NamedTextColor.GRAY)));
    }

    private void startMostWanted(GoalEventContext ctx) {
        Player player = ctx.roller();
        if (ctx.onlineOpponents().isEmpty()) {
            player.sendMessage(plugin.msg("<red>Most Wanted cancelled — no online opponent found."));
            return;
        }
        player.addPotionEffect(new PotionEffect(
                PotionEffectType.GLOWING, MOST_WANTED_SECONDS * 20, 0, false, true, true));

        ActiveChallenge active = new ActiveChallenge(
                ChallengeKind.MOST_WANTED, player.getUniqueId(), ctx.rollerSide(), ctx.forced(), MOST_WANTED_SECONDS);
        activeChallenges.put(player.getUniqueId(), active);

        TextColor nameColor = colorOf(ctx.rollerSide());
        plugin.getServer().sendMessage(plugin.prefix()
                .append(Component.text("\u2605 MOST WANTED: ", NamedTextColor.RED).decoration(TextDecoration.BOLD, true))
                .append(Component.text(player.getName(), nameColor).decoration(TextDecoration.BOLD, true))
                .append(Component.text(" put a " + MOST_WANTED_SECONDS
                        + "s bounty on themselves! Kill them to steal the High-Tier Care Package!",
                        NamedTextColor.GRAY)));
        broadcastBountyCoords(player, ctx.rollerSide());
    }

    // ---------------------------------------------------------- 1-second ticker

    private void tickChallenges() {
        if (activeChallenges.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<UUID, ActiveChallenge>> it = activeChallenges.entrySet().iterator();
        while (it.hasNext()) {
            ActiveChallenge active = it.next().getValue();
            if (!active.forced && !plugin.challenge().running()) {
                it.remove();
                cleanupActive(active, true);
                continue;
            }
            Player player = Bukkit.getPlayer(active.challengerId);
            if (player == null || !player.isOnline()) {
                it.remove();
                continue;
            }

            active.remainingSeconds--;
            if (active.remainingSeconds <= 0) {
                it.remove();
                onChallengeTimerExpired(active, player);
                continue;
            }

            // Midpoint coordinate ping for Most Wanted at 30s left.
            if (active.kind == ChallengeKind.MOST_WANTED
                    && !active.midpointPinged
                    && active.remainingSeconds == MOST_WANTED_SECONDS / 2) {
                active.midpointPinged = true;
                broadcastBountyCoords(player, active.challengerSide);
            }

            // Live ActionBar countdown for the challenger.
            Component bar = switch (active.kind) {
                case STEALTH_HUNT -> Component.text("\u2694 Stealth Hunt: Kill " + active.targetName
                        + " \u2014 " + active.remainingSeconds + "s", NamedTextColor.AQUA);
                case GLASS_CANNON -> Component.text("\u2764 Glass Cannon: Survive "
                        + active.remainingSeconds + "s (4 hearts)", NamedTextColor.RED);
                case MOST_WANTED -> Component.text("\u2605 Most Wanted: Survive "
                        + active.remainingSeconds + "s", NamedTextColor.GOLD);
            };
            player.sendActionBar(bar);
        }
    }

    private void onChallengeTimerExpired(ActiveChallenge active, Player player) {
        TextColor nameColor = colorOf(active.challengerSide);
        switch (active.kind) {
            case STEALTH_HUNT -> {
                player.sendActionBar(Component.empty());
                plugin.getServer().sendMessage(plugin.prefix()
                        .append(Component.text("Stealth Hunt failed: ", NamedTextColor.RED))
                        .append(Component.text(player.getName(), nameColor))
                        .append(Component.text(" ran out of time!", NamedTextColor.GRAY)));
            }
            case GLASS_CANNON -> {
                restoreGlassCannonCap(player, active.savedHealth);
                player.sendActionBar(Component.empty());
                plugin.getServer().sendMessage(plugin.prefix()
                        .append(Component.text("\u2714 ", NamedTextColor.GREEN))
                        .append(Component.text(player.getName(), nameColor).decoration(TextDecoration.BOLD, true))
                        .append(Component.text(" survived ", NamedTextColor.GRAY))
                        .append(Component.text("Glass Cannon", NamedTextColor.AQUA).decoration(TextDecoration.BOLD, true))
                        .append(Component.text(" and earned a High-Tier Care Package!", NamedTextColor.GRAY)));
                ChallengeReward.grantHighTierCarePackage(plugin, player);
            }
            case MOST_WANTED -> {
                player.sendActionBar(Component.empty());
                plugin.getServer().sendMessage(plugin.prefix()
                        .append(Component.text("\u2714 ", NamedTextColor.GREEN))
                        .append(Component.text(player.getName(), nameColor).decoration(TextDecoration.BOLD, true))
                        .append(Component.text(" survived ", NamedTextColor.GRAY))
                        .append(Component.text("Most Wanted", NamedTextColor.GOLD).decoration(TextDecoration.BOLD, true))
                        .append(Component.text(" and claimed the High-Tier Care Package!", NamedTextColor.GRAY)));
                ChallengeReward.grantHighTierCarePackage(plugin, player);
            }
        }
    }

    // -------------------------------------------------------------- listeners

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerDamaged(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) {
            return;
        }
        Player attacker = null;
        if (event.getDamager() instanceof Player direct) {
            attacker = direct;
        } else if (event.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player shooter) {
            attacker = shooter;
        }
        if (attacker != null && !attacker.getUniqueId().equals(victim.getUniqueId())) {
            lastPlayerHit.put(victim.getUniqueId(), new LastHit(attacker.getUniqueId(), System.currentTimeMillis()));
        }
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        UUID victimId = victim.getUniqueId();
        Player killer = resolvePvpKiller(victim);

        // 1. Check if the dying player owns an active challenge.
        ActiveChallenge own = activeChallenges.remove(victimId);
        if (own != null) {
            TextColor victimColor = colorOf(own.challengerSide);
            switch (own.kind) {
                case GLASS_CANNON -> {
                    removeGlassCannonModifier(victim);
                    victim.sendActionBar(Component.empty());
                    plugin.getServer().sendMessage(plugin.prefix()
                            .append(Component.text("Glass Cannon failed: ", NamedTextColor.RED))
                            .append(Component.text(victim.getName(), victimColor))
                            .append(Component.text(" died!", NamedTextColor.GRAY)));
                }
                case STEALTH_HUNT -> {
                    victim.sendActionBar(Component.empty());
                    plugin.getServer().sendMessage(plugin.prefix()
                            .append(Component.text("Stealth Hunt failed: ", NamedTextColor.RED))
                            .append(Component.text(victim.getName(), victimColor))
                            .append(Component.text(" was eliminated!", NamedTextColor.GRAY)));
                }
                case MOST_WANTED -> {
                    victim.sendActionBar(Component.empty());
                    if (killer != null && isOpponentOf(killer, victim, own.challengerSide)) {
                        Side killerSide = plugin.challenge().sideOf(killer);
                        plugin.getServer().sendMessage(plugin.prefix()
                                .append(Component.text("\u2605 BOUNTY CLAIMED! ", NamedTextColor.GOLD)
                                        .decoration(TextDecoration.BOLD, true))
                                .append(Component.text(killer.getName(), colorOf(killerSide))
                                        .decoration(TextDecoration.BOLD, true))
                                .append(Component.text(" eliminated Most Wanted ", NamedTextColor.GRAY))
                                .append(Component.text(victim.getName(), victimColor))
                                .append(Component.text(" and stole the High-Tier Care Package!", NamedTextColor.GRAY)));
                        ChallengeReward.grantHighTierCarePackage(plugin, killer);
                    } else {
                        plugin.getServer().sendMessage(plugin.prefix()
                                .append(Component.text("Most Wanted failed: ", NamedTextColor.RED))
                                .append(Component.text(victim.getName(), victimColor))
                                .append(Component.text(" died before the timer ended.", NamedTextColor.GRAY)));
                    }
                }
            }
        }

        // 2. Check if the dying player was the target of someone else's Stealth Hunt.
        if (killer != null) {
            ActiveChallenge hunt = activeChallenges.get(killer.getUniqueId());
            if (hunt != null && hunt.kind == ChallengeKind.STEALTH_HUNT && victimId.equals(hunt.targetId)) {
                activeChallenges.remove(killer.getUniqueId());
                killer.sendActionBar(Component.empty());
                Side victimSide = plugin.challenge().sideOf(victim);
                plugin.getServer().sendMessage(plugin.prefix()
                        .append(Component.text("\u2694 ", NamedTextColor.GREEN))
                        .append(Component.text(killer.getName(), colorOf(hunt.challengerSide))
                                .decoration(TextDecoration.BOLD, true))
                        .append(Component.text(" completed ", NamedTextColor.GRAY))
                        .append(Component.text("Stealth Hunt", NamedTextColor.AQUA).decoration(TextDecoration.BOLD, true))
                        .append(Component.text(" by eliminating ", NamedTextColor.GRAY))
                        .append(Component.text(victim.getName(), colorOf(victimSide)))
                        .append(Component.text("!", NamedTextColor.GRAY)));
                ChallengeReward.grantHighTierCarePackage(plugin, killer);
            }
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player quitting = event.getPlayer();
        UUID quittingId = quitting.getUniqueId();
        lastPlayerHit.remove(quittingId);

        PendingOffer offer = pendingOffers.remove(quittingId);
        if (offer != null) {
            offer.expiryTask().cancel();
        }

        ActiveChallenge own = activeChallenges.remove(quittingId);
        if (own != null) {
            cleanupActive(own, false);
        }

        // Cancel any Stealth Hunt targeting the player who disconnected.
        Iterator<Map.Entry<UUID, ActiveChallenge>> it = activeChallenges.entrySet().iterator();
        while (it.hasNext()) {
            ActiveChallenge hunt = it.next().getValue();
            if (hunt.kind == ChallengeKind.STEALTH_HUNT && quittingId.equals(hunt.targetId)) {
                it.remove();
                Player hunter = Bukkit.getPlayer(hunt.challengerId);
                if (hunter != null && hunter.isOnline()) {
                    hunter.sendActionBar(Component.empty());
                    hunter.sendMessage(plugin.msg("<yellow>Stealth Hunt cancelled — <white>"
                            + quitting.getName() + "</white> disconnected.</yellow>"));
                }
            }
        }
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        // Crash/disconnect safeguard: never leave a stale Glass Cannon health cap on a player.
        Player player = event.getPlayer();
        ActiveChallenge active = activeChallenges.get(player.getUniqueId());
        if (active == null || active.kind != ChallengeKind.GLASS_CANNON) {
            removeGlassCannonModifier(player);
        }
    }

    // -------------------------------------------------------------- helpers

    private void cleanupActive(ActiveChallenge active, boolean restoreHealth) {
        Player player = Bukkit.getPlayer(active.challengerId);
        if (player == null) {
            return;
        }
        if (active.kind == ChallengeKind.GLASS_CANNON) {
            if (restoreHealth) {
                restoreGlassCannonCap(player, active.savedHealth);
            } else {
                removeGlassCannonModifier(player);
            }
        }
        if (player.isOnline()) {
            player.sendActionBar(Component.empty());
        }
    }

    private void applyGlassCannonCap(Player player) {
        AttributeInstance attr = player.getAttribute(Attribute.MAX_HEALTH);
        if (attr == null) {
            return;
        }
        attr.removeModifier(glassCannonKey);
        double delta = Math.min(0.0, GLASS_CANNON_MAX_HP - attr.getValue());
        if (delta < 0.0) {
            attr.addModifier(new AttributeModifier(
                    glassCannonKey, delta, AttributeModifier.Operation.ADD_NUMBER));
        }
        if (player.getHealth() > GLASS_CANNON_MAX_HP) {
            player.setHealth(GLASS_CANNON_MAX_HP);
        }
    }

    private void restoreGlassCannonCap(Player player, double savedHealth) {
        removeGlassCannonModifier(player);
        AttributeInstance attr = player.getAttribute(Attribute.MAX_HEALTH);
        double max = attr != null ? attr.getValue() : 20.0;
        if (!player.isDead() && player.getHealth() > 0.0) {
            player.setHealth(Math.min(max, Math.max(player.getHealth(), savedHealth)));
        }
    }

    private void removeGlassCannonModifier(Player player) {
        AttributeInstance attr = player.getAttribute(Attribute.MAX_HEALTH);
        if (attr != null) {
            attr.removeModifier(glassCannonKey);
        }
    }

    private Player resolvePvpKiller(Player victim) {
        Player direct = victim.getKiller();
        if (direct != null && !direct.getUniqueId().equals(victim.getUniqueId())) {
            return direct;
        }
        LastHit hit = lastPlayerHit.get(victim.getUniqueId());
        if (hit != null && System.currentTimeMillis() - hit.timestampMs() <= PVP_CREDIT_WINDOW_MS) {
            Player attacker = Bukkit.getPlayer(hit.attackerId());
            if (attacker != null && attacker.isOnline() && !attacker.getUniqueId().equals(victim.getUniqueId())) {
                return attacker;
            }
        }
        return null;
    }

    private boolean isOpponentOf(Player candidate, Player victim, Side victimSide) {
        if (candidate.getUniqueId().equals(victim.getUniqueId())) {
            return false;
        }
        if (plugin.challenge().running()) {
            Side candidateSide = plugin.challenge().sideOf(candidate);
            if (candidateSide == null) {
                return false;
            }
            return victimSide == null || !candidateSide.id().equals(victimSide.id());
        }
        return true;
    }

    private void broadcastBountyCoords(Player target, Side side) {
        Location loc = target.getLocation();
        String dim = dimensionLabel(loc.getWorld());
        plugin.getServer().sendMessage(plugin.prefix()
                .append(Component.text("MOST WANTED PING: ", NamedTextColor.RED).decoration(TextDecoration.BOLD, true))
                .append(Component.text(target.getName(), colorOf(side)).decoration(TextDecoration.BOLD, true))
                .append(Component.text(" in " + dim + " at ", NamedTextColor.GRAY))
                .append(Component.text("X: " + loc.getBlockX() + ", Y: " + loc.getBlockY()
                        + ", Z: " + loc.getBlockZ(), NamedTextColor.YELLOW)));
    }

    private static TextColor colorOf(Side side) {
        return side != null ? side.color() : NamedTextColor.WHITE;
    }

    private static String dimensionLabel(World world) {
        if (world == null) {
            return "Unknown";
        }
        return switch (world.getEnvironment()) {
            case NORMAL -> "Overworld";
            case NETHER -> "The Nether";
            case THE_END -> "The End";
            default -> world.getName();
        };
    }
}

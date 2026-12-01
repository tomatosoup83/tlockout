package dev.tlockout.event;

import dev.tlockout.Side;
import dev.tlockout.TLockout;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

/**
 * Coordinates the Goal Completion Event System: rolls trigger probability on non-winning goal
 * claims, runs the decelerating Title/Subtitle roulette wheel with global announcements, and
 * executes the rolled {@link GoalEvent}.
 */
public final class GoalEventService {

    /** Decelerating tick intervals between consecutive roulette flips (~3.1 seconds total). */
    private static final long[] STEP_DELAYS = {
            0L, 2L, 2L, 2L, 2L, 3L, 3L, 3L, 4L, 4L, 5L, 6L, 7L, 9L, 10L
    };

    private static final Title.Times SPIN_TITLE_TIMES = Title.Times.times(
            Duration.ZERO, Duration.ofMillis(700), Duration.ZERO);
    private static final Title.Times LAND_TITLE_TIMES = Title.Times.times(
            Duration.ZERO, Duration.ofMillis(2600), Duration.ofMillis(400));

    private final TLockout plugin;
    private final GoalEventRegistry registry;
    private final EventBalanceCalculator calculator;
    private final EventChallengeManager challenges;
    private final Random random = new Random();
    private final Map<UUID, BukkitTask> activeSpins = new ConcurrentHashMap<>();
    private final Set<BukkitTask> eventTasks = ConcurrentHashMap.newKeySet();
    private boolean enabled;

    public GoalEventService(TLockout plugin, ConfigurationSection section) {
        this.plugin = plugin;
        this.registry = GoalEventRegistry.defaults();
        this.calculator = new EventBalanceCalculator(section);
        this.challenges = new EventChallengeManager(plugin);
        this.enabled = section == null || section.getBoolean("enabled", true);
    }

    public void reload(ConfigurationSection section) {
        cancelAll();
        calculator.reload(section);
        this.enabled = section == null || section.getBoolean("enabled", true);
    }

    public boolean enabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public GoalEventRegistry registry() {
        return registry;
    }

    public EventBalanceCalculator calculator() {
        return calculator;
    }

    public EventChallengeManager challenges() {
        return challenges;
    }

    /**
     * Called after a non-winning goal claim during a running round. Rolls the dynamic trigger
     * chance based on score differential and starts an Event Wheel spin on success. When
     * {@code claimant} is null (e.g. an opponent-triggered goal), a random online member of
     * {@code side} is chosen.
     */
    public void onGoalClaimed(Player claimant, Side side) {
        if (!enabled || side == null || !plugin.challenge().running()) {
            return;
        }
        Player roller = claimant;
        if (roller == null || !roller.isOnline()) {
            List<Player> onlineMembers = new ArrayList<>();
            for (UUID memberId : side.members()) {
                Player online = Bukkit.getPlayer(memberId);
                if (online != null && online.isOnline()) {
                    onlineMembers.add(online);
                }
            }
            if (onlineMembers.isEmpty()) {
                return;
            }
            roller = onlineMembers.get(random.nextInt(onlineMembers.size()));
        }
        if (activeSpins.containsKey(roller.getUniqueId())) {
            return;
        }
        int diff = calculator.scoreDiff(plugin.challenge(), side);
        double chance = calculator.triggerChance(diff);
        if (random.nextDouble() >= chance) {
            return;
        }
        GoalEventContext ctx = new GoalEventContext(plugin, roller, side, diff, false);
        List<GoalEvent> eligible = registry.eligible(ctx);
        GoalEvent winner = calculator.pickEvent(eligible, diff, random);
        if (winner == null) {
            return;
        }
        int pct = (int) Math.round(chance * 100.0);
        String reason = pct + "% roll" + formatDiffSuffix(diff);
        startWheel(ctx, eligible, winner, reason);
    }

    /**
     * Force-starts an Event Wheel spin for {@code target} (used by the admin {@code /lo wheel}
     * command). Works both during an active round and while idle.
     *
     * @param forcedEvent optional specific event to land on, or null to roll with real weights
     * @return null on success, or an error message if the wheel could not be started
     */
    public String forceWheel(Player target, GoalEvent forcedEvent, String adminName) {
        if (target == null || !target.isOnline()) {
            return "Target player is not online.";
        }
        if (activeSpins.containsKey(target.getUniqueId())) {
            return target.getName() + " is already spinning the Event Wheel.";
        }
        Side side = plugin.challenge() != null ? plugin.challenge().sideOf(target) : null;
        int diff = calculator.scoreDiff(plugin.challenge(), side);
        GoalEventContext ctx = new GoalEventContext(plugin, target, side, diff, true);
        if (forcedEvent != null && !forcedEvent.canTrigger(ctx)) {
            String detail = forcedEvent.unavailableReason(ctx);
            return detail != null ? detail : forcedEvent.displayName() + " cannot trigger right now.";
        }
        List<GoalEvent> eligible = registry.eligible(ctx);
        if (eligible.isEmpty()) {
            return "No events are eligible to trigger right now.";
        }
        GoalEvent winner = forcedEvent != null ? forcedEvent : calculator.pickEvent(eligible, diff, random);
        if (winner == null) {
            return "Could not pick an event to roll.";
        }
        String reason = "forced by " + adminName;
        startWheel(ctx, eligible, winner, reason);
        return null;
    }

    /**
     * Schedules a delayed follow-up task owned by an active event (such as Position Swap's 3s
     * warning countdown) so {@link #cancelAll()} can cancel it cleanly on stop, finish, or reload.
     */
    public void scheduleEventTask(long delayTicks, Runnable action) {
        final BukkitTask[] holder = new BukkitTask[1];
        BukkitTask task = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (holder[0] != null) {
                eventTasks.remove(holder[0]);
            }
            action.run();
        }, Math.max(1L, delayTicks));
        holder[0] = task;
        eventTasks.add(task);
    }

    /** Cancels all in-flight roulette spins and pending event countdowns cleanly. */
    public void cancelAll() {
        for (Map.Entry<UUID, BukkitTask> entry : activeSpins.entrySet()) {
            entry.getValue().cancel();
            Player online = Bukkit.getPlayer(entry.getKey());
            if (online != null && online.isOnline()) {
                online.clearTitle();
            }
        }
        activeSpins.clear();
        for (BukkitTask task : eventTasks) {
            task.cancel();
        }
        eventTasks.clear();
        challenges.cancelAll();
    }

    /** Returns true if {@code player} currently has an Event Wheel spinning. */
    public boolean isSpinning(UUID playerId) {
        return activeSpins.containsKey(playerId);
    }

    private void startWheel(GoalEventContext ctx, List<GoalEvent> displayPool, GoalEvent winner, String reason) {
        Player roller = ctx.roller();
        UUID rollerId = roller.getUniqueId();
        TextColor nameColor = ctx.rollerSide() != null ? ctx.rollerSide().color() : NamedTextColor.WHITE;

        // Global announcement that a player is rolling an event wheel.
        Component startMsg = plugin.prefix()
                .append(Component.text("\u2605 ", NamedTextColor.GOLD))
                .append(Component.text(roller.getName(), nameColor).decoration(TextDecoration.BOLD, true))
                .append(Component.text(" is spinning the ", NamedTextColor.GRAY))
                .append(Component.text("Event Wheel", NamedTextColor.GOLD).decoration(TextDecoration.BOLD, true))
                .append(Component.text("! ", NamedTextColor.GRAY))
                .append(Component.text("(" + reason + ")", NamedTextColor.DARK_GRAY));
        plugin.getServer().sendMessage(startMsg);

        List<GoalEvent> reel = buildReel(displayPool, winner, STEP_DELAYS.length - 1);
        scheduleStep(ctx, reel, winner, 0);
    }

    private void scheduleStep(GoalEventContext ctx, List<GoalEvent> reel, GoalEvent winner, int stepIndex) {
        long delay = STEP_DELAYS[stepIndex];
        UUID rollerId = ctx.roller().getUniqueId();
        BukkitTask task = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!activeSpins.containsKey(rollerId)) {
                return;
            }
            Player roller = Bukkit.getPlayer(rollerId);
            if (roller == null || !roller.isOnline()) {
                activeSpins.remove(rollerId);
                return;
            }
            if (!ctx.forced() && !plugin.challenge().running()) {
                activeSpins.remove(rollerId);
                roller.clearTitle();
                return;
            }

            boolean isLanding = stepIndex >= STEP_DELAYS.length - 1;
            if (isLanding) {
                activeSpins.remove(rollerId);
                landOn(new GoalEventContext(ctx.plugin(), roller, ctx.rollerSide(), ctx.scoreDiff(), ctx.forced()),
                        winner);
                return;
            }

            GoalEvent shown = reel.get(stepIndex);
            showSpinFrame(roller, shown);
            float progress = (float) stepIndex / Math.max(1, STEP_DELAYS.length - 2);
            if (plugin.sounds() != null) {
                plugin.sounds().playWheelTick(roller, progress);
            }
            scheduleStep(ctx, reel, winner, stepIndex + 1);
        }, delay);
        activeSpins.put(rollerId, task);
    }

    private void showSpinFrame(Player roller, GoalEvent shown) {
        Component title = Component.text("\u00BB ", NamedTextColor.DARK_GRAY)
                .append(Component.text(shown.displayName(), shown.category().color())
                        .decoration(TextDecoration.BOLD, true))
                .append(Component.text(" \u00AB", NamedTextColor.DARK_GRAY));
        Component subtitle = Component.text("Spinning Event Wheel...", NamedTextColor.GRAY);
        roller.showTitle(Title.title(title, subtitle, SPIN_TITLE_TIMES));
    }

    private void landOn(GoalEventContext ctx, GoalEvent winner) {
        Player roller = ctx.roller();
        TextColor nameColor = ctx.rollerSide() != null ? ctx.rollerSide().color() : NamedTextColor.WHITE;
        NamedTextColor catColor = winner.category().color();

        // Global chat announcement of the rolled event.
        Component landMsg = plugin.prefix()
                .append(Component.text("\u2605 ", NamedTextColor.GOLD))
                .append(Component.text(roller.getName(), nameColor).decoration(TextDecoration.BOLD, true))
                .append(Component.text(" rolled ", NamedTextColor.GRAY))
                .append(Component.text(winner.displayName(), catColor).decoration(TextDecoration.BOLD, true))
                .append(Component.text(" [" + winner.category().displayName() + "]", catColor))
                .append(Component.text(" \u2014 " + winner.description(), NamedTextColor.GRAY));
        plugin.getServer().sendMessage(landMsg);

        // Reveal title to everyone online so all players immediately see what landed.
        Component revealTitle = Component.text(winner.displayName(), catColor)
                .decoration(TextDecoration.BOLD, true);
        Component revealSub = Component.text(roller.getName() + ": ", nameColor)
                .append(Component.text(winner.description(), NamedTextColor.WHITE));
        Title reveal = Title.title(revealTitle, revealSub, LAND_TITLE_TIMES);
        for (Player online : Bukkit.getOnlinePlayers()) {
            online.showTitle(reveal);
        }

        if (plugin.sounds() != null) {
            plugin.sounds().playWheelLand();
        }

        winner.execute(ctx);
    }

    /**
     * Builds the sequence of events flashed before landing. Adjacent frames alternate when more
     * than one event exists, and the final pre-landing frame avoids repeating {@code winner} so
     * the landing flip feels crisp.
     */
    private List<GoalEvent> buildReel(List<GoalEvent> pool, GoalEvent winner, int frames) {
        List<GoalEvent> source = new ArrayList<>(pool);
        if (!source.contains(winner)) {
            source.add(winner);
        }
        Collections.shuffle(source, random);
        List<GoalEvent> reel = new ArrayList<>(frames);
        if (source.size() == 1) {
            for (int i = 0; i < frames; i++) {
                reel.add(source.get(0));
            }
            return reel;
        }
        int index = random.nextInt(source.size());
        for (int i = 0; i < frames; i++) {
            GoalEvent next = source.get(index % source.size());
            if (i == frames - 1 && next.id().equals(winner.id())) {
                index++;
                next = source.get(index % source.size());
            }
            reel.add(next);
            index++;
        }
        return reel;
    }

    private static String formatDiffSuffix(int diff) {
        if (diff > 0) {
            return ", +" + diff + " ahead";
        }
        if (diff < 0) {
            return ", " + diff + " behind";
        }
        return "";
    }
}

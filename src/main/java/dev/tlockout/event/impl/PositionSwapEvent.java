package dev.tlockout.event.impl;

import dev.tlockout.ChallengeManager;
import dev.tlockout.Side;
import dev.tlockout.event.GoalEvent;
import dev.tlockout.event.GoalEventCategory;
import dev.tlockout.event.GoalEventContext;
import dev.tlockout.event.SafeTeleportHelper;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * Global chaos event: counts down 3 seconds, then swaps positions between opposing players in
 * Teams mode or cyclically rotates all participants in FFA / idle mode.
 */
public final class PositionSwapEvent implements GoalEvent {

    @Override
    public String id() {
        return "position_swap";
    }

    @Override
    public String displayName() {
        return "Position Swap";
    }

    @Override
    public String description() {
        return "Swaps players' positions after a 3s countdown!";
    }

    @Override
    public GoalEventCategory category() {
        return GoalEventCategory.GLOBAL;
    }

    @Override
    public boolean canTrigger(GoalEventContext ctx) {
        return ctx.targetParticipants().size() >= 2;
    }

    @Override
    public String unavailableReason(GoalEventContext ctx) {
        return "Position Swap requires at least 2 online participants.";
    }

    @Override
    public void execute(GoalEventContext ctx) {
        if (!canTrigger(ctx)) {
            return;
        }
        ctx.plugin().getServer().sendMessage(ctx.plugin().msg(
                "<gold><bold>Position Swap!</bold></gold> <gray>Swapping positions in <white>3</white>...</gray>"));
        ctx.plugin().goalEvents().scheduleEventTask(20L, () -> {
            if (!stillValid(ctx)) {
                return;
            }
            ctx.plugin().getServer().sendMessage(ctx.plugin().msg(
                    "<gold>Position Swap in <white>2</white>...</gold>"));
        });
        ctx.plugin().goalEvents().scheduleEventTask(40L, () -> {
            if (!stillValid(ctx)) {
                return;
            }
            ctx.plugin().getServer().sendMessage(ctx.plugin().msg(
                    "<gold>Position Swap in <white>1</white>...</gold>"));
        });
        ctx.plugin().goalEvents().scheduleEventTask(60L, () -> {
            if (!stillValid(ctx)) {
                return;
            }
            performSwap(ctx);
        });
    }

    private boolean stillValid(GoalEventContext ctx) {
        return ctx.forced() || ctx.plugin().challenge().running();
    }

    private void performSwap(GoalEventContext ctx) {
        ChallengeManager challenge = ctx.plugin().challenge();
        if (challenge != null && challenge.running() && !challenge.isFfa()) {
            List<Side> sides = challenge.sides().ordered();
            if (sides.size() == 2) {
                List<Player> teamA = onlineMembers(sides.get(0));
                List<Player> teamB = onlineMembers(sides.get(1));
                if (!teamA.isEmpty() && !teamB.isEmpty()) {
                    Collections.shuffle(teamA);
                    Collections.shuffle(teamB);
                    int pairs = Math.min(teamA.size(), teamB.size());
                    for (int i = 0; i < pairs; i++) {
                        Player a = teamA.get(i);
                        Player b = teamB.get(i);
                        Location locA = a.getLocation().clone();
                        Location locB = b.getLocation().clone();
                        grantBriefProtection(a);
                        grantBriefProtection(b);
                        SafeTeleportHelper.safeTeleport(a, locB);
                        SafeTeleportHelper.safeTeleport(b, locA);
                        ctx.plugin().getServer().sendMessage(ctx.plugin().prefix()
                                .append(Component.text("Swapped ", NamedTextColor.GOLD))
                                .append(Component.text(a.getName(), sides.get(0).color()).decoration(TextDecoration.BOLD, true))
                                .append(Component.text(" \u21C4 ", NamedTextColor.GRAY))
                                .append(Component.text(b.getName(), sides.get(1).color()).decoration(TextDecoration.BOLD, true))
                                .append(Component.text("!", NamedTextColor.GOLD)));
                    }
                    return;
                }
            }
        }

        // FFA mode, idle testing, or --allow-empty with one empty team: cyclic rotation.
        List<Player> players = ctx.targetParticipants();
        if (players.size() < 2) {
            return;
        }
        Collections.shuffle(players);
        List<Location> snapshot = new ArrayList<>(players.size());
        for (Player p : players) {
            snapshot.add(p.getLocation().clone());
        }
        for (int i = 0; i < players.size(); i++) {
            Player target = players.get(i);
            Location destination = snapshot.get((i + 1) % players.size());
            grantBriefProtection(target);
            SafeTeleportHelper.safeTeleport(target, destination);
        }
        if (players.size() == 2) {
            Player a = players.get(0);
            Player b = players.get(1);
            ctx.plugin().getServer().sendMessage(ctx.plugin().msg(
                    "<gold>Swapped <white><bold>" + a.getName() + "</bold></white> \u21C4 <white><bold>"
                            + b.getName() + "</bold></white>!</gold>"));
        } else {
            ctx.plugin().getServer().sendMessage(ctx.plugin().msg(
                    "<gold>Rotated positions across <white><bold>" + players.size()
                            + "</bold></white> players!</gold>"));
        }
    }

    private static void grantBriefProtection(Player player) {
        player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 40, 4, false, false, false));
    }

    private static List<Player> onlineMembers(Side side) {
        List<Player> result = new ArrayList<>();
        for (UUID memberId : side.members()) {
            Player online = Bukkit.getPlayer(memberId);
            if (online != null && online.isOnline()) {
                result.add(online);
            }
        }
        return result;
    }
}

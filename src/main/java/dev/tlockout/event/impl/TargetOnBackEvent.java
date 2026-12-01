package dev.tlockout.event.impl;

import dev.tlockout.Side;
import dev.tlockout.event.GoalEvent;
import dev.tlockout.event.GoalEventCategory;
import dev.tlockout.event.GoalEventContext;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * Leader hazard: inflicts Glowing + Slowness I for 30s on the rolling player and broadcasts their
 * dimension & coordinates (plus distance/direction to opponents in the same dimension).
 */
public final class TargetOnBackEvent implements GoalEvent {

    private static final int DURATION_TICKS = 30 * 20;

    @Override
    public String id() {
        return "target_on_back";
    }

    @Override
    public String displayName() {
        return "Target on Your Back";
    }

    @Override
    public String description() {
        return "Leader glows with Slowness I (30s) & reveals coordinates";
    }

    @Override
    public GoalEventCategory category() {
        return GoalEventCategory.HAZARD;
    }

    @Override
    public void execute(GoalEventContext ctx) {
        Player roller = ctx.roller();
        if (roller == null || !roller.isOnline()) {
            return;
        }
        roller.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, DURATION_TICKS, 0, false, true, true));
        roller.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, DURATION_TICKS, 0, false, true, true));

        Location loc = roller.getLocation();
        String dim = dimensionLabel(loc.getWorld());
        TextColor nameColor = ctx.rollerSide() != null ? ctx.rollerSide().color() : NamedTextColor.RED;
        Component ping = ctx.plugin().prefix()
                .append(Component.text("BOUNTY PING: ", NamedTextColor.RED).decoration(TextDecoration.BOLD, true))
                .append(Component.text(roller.getName(), nameColor).decoration(TextDecoration.BOLD, true))
                .append(Component.text(" spotted in ", NamedTextColor.GRAY))
                .append(Component.text(dim, NamedTextColor.WHITE))
                .append(Component.text(" at ", NamedTextColor.GRAY))
                .append(Component.text("X: " + loc.getBlockX() + ", Y: " + loc.getBlockY()
                        + ", Z: " + loc.getBlockZ(), NamedTextColor.YELLOW));
        ctx.plugin().getServer().sendMessage(ping);

        Side rollerSide = ctx.rollerSide();
        for (Player other : ctx.targetParticipants()) {
            if (other.getUniqueId().equals(roller.getUniqueId()) || !other.isOnline()) {
                continue;
            }
            Side otherSide = ctx.plugin().challenge().sideOf(other);
            if (rollerSide != null && otherSide != null && rollerSide.id().equals(otherSide.id())) {
                continue;
            }
            if (other.getWorld().equals(loc.getWorld())) {
                int dist = (int) Math.round(other.getLocation().distance(loc));
                String dir = cardinalDirection(other.getLocation(), loc);
                other.sendMessage(ctx.plugin().msg("<red>\u27A4 " + roller.getName()
                        + "</red> <gray>is <white>" + dist + "m " + dir + "</white> from you!</gray>"));
            }
        }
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

    private static String cardinalDirection(Location from, Location to) {
        double dx = to.getX() - from.getX();
        double dz = to.getZ() - from.getZ();
        if (dx * dx + dz * dz < 1.0) {
            return "right here";
        }
        // In Minecraft: +Z = South, -Z = North, +X = East, -X = West.
        double angle = Math.toDegrees(Math.atan2(dx, -dz));
        if (angle < 0) {
            angle += 360.0;
        }
        String[] dirs = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        int idx = (int) Math.round(angle / 45.0) % 8;
        return dirs[idx];
    }
}

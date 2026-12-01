package dev.tlockout.event.impl;

import dev.tlockout.event.GoalEvent;
import dev.tlockout.event.GoalEventCategory;
import dev.tlockout.event.GoalEventContext;
import dev.tlockout.event.SafeTeleportHelper;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Location;
import org.bukkit.entity.Player;

/** Global chaos event: teleports every participant to a safe random spot ~150-250 blocks away. */
public final class RandomScatterEvent implements GoalEvent {

    private static final int MIN_DISTANCE = 150;
    private static final int MAX_DISTANCE = 250;

    @Override
    public String id() {
        return "random_scatter";
    }

    @Override
    public String displayName() {
        return "Random Scatter";
    }

    @Override
    public String description() {
        return "Teleports everyone to a safe random spot nearby!";
    }

    @Override
    public GoalEventCategory category() {
        return GoalEventCategory.GLOBAL;
    }

    @Override
    public void execute(GoalEventContext ctx) {
        for (Player target : ctx.targetParticipants()) {
            if (!target.isOnline()) {
                continue;
            }
            Location origin = target.getLocation();
            Optional<Location> dest = SafeTeleportHelper.findSafeRandomLocation(
                    origin, MIN_DISTANCE, MAX_DISTANCE, ThreadLocalRandom.current());
            if (dest.isPresent()) {
                Location to = dest.get();
                int dist = (int) Math.round(origin.distance(to));
                SafeTeleportHelper.safeTeleport(target, to);
                target.sendMessage(ctx.plugin().msg("<gold>Scattered <white>" + dist
                        + " blocks</white> away!</gold>"));
            } else {
                target.sendMessage(ctx.plugin().msg(
                        "<gray>Random Scatter could not find safe ground nearby; you stayed put.</gray>"));
            }
        }
    }
}

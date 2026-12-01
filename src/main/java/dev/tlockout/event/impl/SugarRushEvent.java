package dev.tlockout.event.impl;

import dev.tlockout.event.GoalEvent;
import dev.tlockout.event.GoalEventCategory;
import dev.tlockout.event.GoalEventContext;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** Global chaos event: grants Speed III and Jump Boost III to every participant for 25 seconds. */
public final class SugarRushEvent implements GoalEvent {

    private static final int DURATION_TICKS = 25 * 20;

    @Override
    public String id() {
        return "sugar_rush";
    }

    @Override
    public String displayName() {
        return "Sugar Rush";
    }

    @Override
    public String description() {
        return "Grants Speed III & Jump Boost III to everyone for 25s";
    }

    @Override
    public GoalEventCategory category() {
        return GoalEventCategory.GLOBAL;
    }

    @Override
    public void execute(GoalEventContext ctx) {
        PotionEffect speed = new PotionEffect(PotionEffectType.SPEED, DURATION_TICKS, 2, false, true, true);
        PotionEffect jump = new PotionEffect(PotionEffectType.JUMP_BOOST, DURATION_TICKS, 2, false, true, true);
        for (Player target : ctx.targetParticipants()) {
            if (target.isOnline()) {
                target.addPotionEffect(speed);
                target.addPotionEffect(jump);
            }
        }
    }
}

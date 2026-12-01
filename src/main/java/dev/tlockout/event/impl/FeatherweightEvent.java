package dev.tlockout.event.impl;

import dev.tlockout.event.GoalEvent;
import dev.tlockout.event.GoalEventCategory;
import dev.tlockout.event.GoalEventContext;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** Perk event: grants Jump Boost II, Slow Falling, and Water Breathing for 45s to the roller. */
public final class FeatherweightEvent implements GoalEvent {

    private static final int DURATION_TICKS = 45 * 20;

    @Override
    public String id() {
        return "featherweight";
    }

    @Override
    public String displayName() {
        return "Featherweight";
    }

    @Override
    public String description() {
        return "Grants Jump Boost II, Slow Falling & Water Breathing for 45s";
    }

    @Override
    public GoalEventCategory category() {
        return GoalEventCategory.PERK;
    }

    @Override
    public void execute(GoalEventContext ctx) {
        Player roller = ctx.roller();
        if (roller == null || !roller.isOnline()) {
            return;
        }
        roller.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, DURATION_TICKS, 1, false, true, true));
        roller.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, DURATION_TICKS, 0, false, true, true));
        roller.addPotionEffect(new PotionEffect(PotionEffectType.WATER_BREATHING, DURATION_TICKS, 0, false, true, true));
    }
}

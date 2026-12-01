package dev.tlockout.event.impl;

import dev.tlockout.event.GoalEvent;
import dev.tlockout.event.GoalEventCategory;
import dev.tlockout.event.GoalEventContext;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** Leader hazard: inflicts Mining Fatigue I and Hunger II for 20 seconds on the rolling player. */
public final class HeavyPocketsEvent implements GoalEvent {

    private static final int DURATION_TICKS = 20 * 20;

    @Override
    public String id() {
        return "heavy_pockets";
    }

    @Override
    public String displayName() {
        return "Heavy Pockets";
    }

    @Override
    public String description() {
        return "Inflicts Mining Fatigue I & Hunger II for 20s";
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
        roller.addPotionEffect(new PotionEffect(PotionEffectType.MINING_FATIGUE, DURATION_TICKS, 0, false, true, true));
        roller.addPotionEffect(new PotionEffect(PotionEffectType.HUNGER, DURATION_TICKS, 1, false, true, true));
    }
}

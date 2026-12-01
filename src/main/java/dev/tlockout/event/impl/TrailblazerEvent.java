package dev.tlockout.event.impl;

import dev.tlockout.event.GoalEvent;
import dev.tlockout.event.GoalEventCategory;
import dev.tlockout.event.GoalEventContext;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** Perk event: grants Speed II, Haste II, and Night Vision for 45 seconds to the rolling player. */
public final class TrailblazerEvent implements GoalEvent {

    private static final int DURATION_TICKS = 45 * 20;

    @Override
    public String id() {
        return "trailblazer";
    }

    @Override
    public String displayName() {
        return "Trailblazer";
    }

    @Override
    public String description() {
        return "Grants Speed II, Haste II & Night Vision for 45s";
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
        roller.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, DURATION_TICKS, 1, false, true, true));
        roller.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, DURATION_TICKS, 1, false, true, true));
        roller.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, DURATION_TICKS, 0, false, true, true));
    }
}

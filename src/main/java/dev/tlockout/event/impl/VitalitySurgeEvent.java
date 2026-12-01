package dev.tlockout.event.impl;

import dev.tlockout.event.GoalEvent;
import dev.tlockout.event.GoalEventCategory;
import dev.tlockout.event.GoalEventContext;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** Perk event: grants Absorption II and Regeneration II for 20 seconds to the rolling player. */
public final class VitalitySurgeEvent implements GoalEvent {

    private static final int DURATION_TICKS = 20 * 20;

    @Override
    public String id() {
        return "vitality_surge";
    }

    @Override
    public String displayName() {
        return "Vitality Surge";
    }

    @Override
    public String description() {
        return "Grants Absorption II & Regeneration II for 20s";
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
        roller.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, DURATION_TICKS, 1, false, true, true));
        roller.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, DURATION_TICKS, 1, false, true, true));
    }
}

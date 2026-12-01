package dev.tlockout.event.impl;

import dev.tlockout.event.GoalEvent;
import dev.tlockout.event.GoalEventCategory;
import dev.tlockout.event.GoalEventContext;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** Global event: inflicts Weakness I on all participating players for 20 seconds. */
public final class GlobalWeaknessEvent implements GoalEvent {

    private static final int DURATION_TICKS = 20 * 20;

    @Override
    public String id() {
        return "global_weakness";
    }

    @Override
    public String displayName() {
        return "Global Weakness";
    }

    @Override
    public String description() {
        return "Inflicts Weakness I on everyone for 20s";
    }

    @Override
    public GoalEventCategory category() {
        return GoalEventCategory.GLOBAL;
    }

    @Override
    public void execute(GoalEventContext ctx) {
        PotionEffect weakness = new PotionEffect(PotionEffectType.WEAKNESS, DURATION_TICKS, 0, false, true, true);
        for (Player target : ctx.targetParticipants()) {
            if (target.isOnline()) {
                target.addPotionEffect(weakness);
            }
        }
    }
}

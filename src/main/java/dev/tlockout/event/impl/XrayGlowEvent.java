package dev.tlockout.event.impl;

import dev.tlockout.event.GoalEvent;
import dev.tlockout.event.GoalEventCategory;
import dev.tlockout.event.GoalEventContext;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** Global event: applies Glowing to all participating players for 60 seconds. */
public final class XrayGlowEvent implements GoalEvent {

    private static final int DURATION_TICKS = 60 * 20;

    @Override
    public String id() {
        return "xray_glow";
    }

    @Override
    public String displayName() {
        return "X-Ray Glow";
    }

    @Override
    public String description() {
        return "Makes all participants glow for 60s";
    }

    @Override
    public GoalEventCategory category() {
        return GoalEventCategory.GLOBAL;
    }

    @Override
    public void execute(GoalEventContext ctx) {
        PotionEffect glow = new PotionEffect(PotionEffectType.GLOWING, DURATION_TICKS, 0, false, true, true);
        for (Player target : ctx.targetParticipants()) {
            if (target.isOnline()) {
                target.addPotionEffect(glow);
            }
        }
    }
}

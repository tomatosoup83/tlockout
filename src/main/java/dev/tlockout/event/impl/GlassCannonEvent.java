package dev.tlockout.event.impl;

import dev.tlockout.event.EventChallengeManager.ChallengeKind;
import dev.tlockout.event.GoalEvent;
import dev.tlockout.event.GoalEventCategory;
import dev.tlockout.event.GoalEventContext;

/**
 * Opt-in Challenge: accept within 15s to cap yourself at 4 hearts (8 HP) for 60s. Survive without
 * dying to earn a High-Tier Care Package.
 */
public final class GlassCannonEvent implements GoalEvent {

    @Override
    public String id() {
        return "glass_cannon";
    }

    @Override
    public String displayName() {
        return "Glass Cannon";
    }

    @Override
    public String description() {
        return "Opt-in: Survive 60s capped at 4 hearts for a High-Tier Care Package!";
    }

    @Override
    public GoalEventCategory category() {
        return GoalEventCategory.CHALLENGE;
    }

    @Override
    public boolean canTrigger(GoalEventContext ctx) {
        return ctx.roller() != null
                && ctx.roller().isOnline()
                && !ctx.plugin().goalEvents().challenges().hasPendingOrActive(ctx.roller().getUniqueId());
    }

    @Override
    public String unavailableReason(GoalEventContext ctx) {
        return ctx.roller() != null
                ? ctx.roller().getName() + " already has a pending or active challenge."
                : "Target player is not online.";
    }

    @Override
    public void execute(GoalEventContext ctx) {
        ctx.plugin().goalEvents().challenges().offer(
                ctx,
                ChallengeKind.GLASS_CANNON,
                displayName(),
                "Cap your health at 4 hearts for 60s — survive without dying to win a High-Tier Care Package!");
    }
}

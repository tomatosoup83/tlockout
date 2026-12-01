package dev.tlockout.event.impl;

import dev.tlockout.event.EventChallengeManager.ChallengeKind;
import dev.tlockout.event.GoalEvent;
import dev.tlockout.event.GoalEventCategory;
import dev.tlockout.event.GoalEventContext;

/**
 * Opt-in Challenge: accept within 15s to warp 35-50 blocks from a random opponent (who receives a
 * warning) and eliminate them within 90s for a High-Tier Care Package.
 */
public final class StealthHuntEvent implements GoalEvent {

    @Override
    public String id() {
        return "stealth_hunt";
    }

    @Override
    public String displayName() {
        return "Stealth Hunt";
    }

    @Override
    public String description() {
        return "Opt-in: Warp near an opponent & kill them in 90s for a High-Tier Care Package!";
    }

    @Override
    public GoalEventCategory category() {
        return GoalEventCategory.CHALLENGE;
    }

    @Override
    public boolean canTrigger(GoalEventContext ctx) {
        if (ctx.roller() == null || !ctx.roller().isOnline()) {
            return false;
        }
        if (ctx.plugin().goalEvents().challenges().hasPendingOrActive(ctx.roller().getUniqueId())) {
            return false;
        }
        return !ctx.onlineOpponents().isEmpty();
    }

    @Override
    public String unavailableReason(GoalEventContext ctx) {
        if (ctx.roller() != null
                && ctx.plugin().goalEvents().challenges().hasPendingOrActive(ctx.roller().getUniqueId())) {
            return ctx.roller().getName() + " already has a pending or active challenge.";
        }
        return "Stealth Hunt requires at least one online opponent.";
    }

    @Override
    public void execute(GoalEventContext ctx) {
        ctx.plugin().goalEvents().challenges().offer(
                ctx,
                ChallengeKind.STEALTH_HUNT,
                displayName(),
                "Warp 35-50 blocks from a random opponent (they'll be warned) and kill them within 90s for a High-Tier Care Package!");
    }
}

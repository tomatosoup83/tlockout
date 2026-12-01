package dev.tlockout.event.impl;

import dev.tlockout.event.EventChallengeManager.ChallengeKind;
import dev.tlockout.event.GoalEvent;
import dev.tlockout.event.GoalEventCategory;
import dev.tlockout.event.GoalEventContext;

/**
 * Opt-in Challenge: accept within 15s to put a 60s Glowing bounty on yourself (with coordinate
 * pings). Survive for a High-Tier Care Package, or an opponent who kills you steals it.
 */
public final class MostWantedEvent implements GoalEvent {

    @Override
    public String id() {
        return "most_wanted";
    }

    @Override
    public String displayName() {
        return "Most Wanted";
    }

    @Override
    public String description() {
        return "Opt-in: Survive a 60s Glowing bounty for a High-Tier Care Package (killer steals it)!";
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
        return "Most Wanted requires at least one online opponent.";
    }

    @Override
    public void execute(GoalEventContext ctx) {
        ctx.plugin().goalEvents().challenges().offer(
                ctx,
                ChallengeKind.MOST_WANTED,
                displayName(),
                "Glow and broadcast your coordinates for 60s — survive to win a High-Tier Care Package, or an opponent who kills you steals it!");
    }
}

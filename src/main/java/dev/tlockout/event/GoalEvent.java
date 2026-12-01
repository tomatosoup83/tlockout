package dev.tlockout.event;

/**
 * A single event outcome that can be rolled from the Goal Completion Event Wheel.
 */
public interface GoalEvent {

    /** Stable lowercase identifier used in commands and configuration (e.g. {@code vitality_surge}). */
    String id();

    /** Human-readable name displayed on the roulette title and chat broadcasts. */
    String displayName();

    /** Concise description of what the event does, shown when the wheel lands. */
    String description();

    /** Category used by {@link EventBalanceCalculator} for ahead/behind rubber-banding. */
    GoalEventCategory category();

    /** Relative weight within its {@link #category()}; defaults to 100. */
    default int baseWeight() {
        return 100;
    }

    /** Whether this event is valid in the current match context (e.g. requires an online opponent). */
    default boolean canTrigger(GoalEventContext ctx) {
        return true;
    }

    /** Optional human-readable reason shown when an admin forces an unavailable event. */
    default String unavailableReason(GoalEventContext ctx) {
        return null;
    }

    /** Applies the event effect once the wheel lands on it. */
    void execute(GoalEventContext ctx);
}

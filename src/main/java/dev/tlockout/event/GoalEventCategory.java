package dev.tlockout.event;

import net.kyori.adventure.text.format.NamedTextColor;

/** Broad polarity of a goal-completion event, used for ahead/behind rubber-band weighting. */
public enum GoalEventCategory {

    /** Helpful boost for the claiming player (or their team); weighted higher when behind. */
    PERK("Perk", NamedTextColor.GREEN),
    /** Chaotic effect affecting everyone in the match. */
    GLOBAL("Global", NamedTextColor.GOLD),
    /** Opt-in risk/reward bounty or objective. */
    CHALLENGE("Challenge", NamedTextColor.AQUA),
    /** Setback weighted toward sides with a comfortable lead. */
    HAZARD("Hazard", NamedTextColor.RED);

    private final String displayName;
    private final NamedTextColor color;

    GoalEventCategory(String displayName, NamedTextColor color) {
        this.displayName = displayName;
        this.color = color;
    }

    public String displayName() {
        return displayName;
    }

    public NamedTextColor color() {
        return color;
    }
}

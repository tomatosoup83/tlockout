package dev.tlockout.event;

import dev.tlockout.ChallengeManager;
import dev.tlockout.Side;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Computes event trigger chances and ahead/behind category rubber-band weights.
 * <p>
 * Trigger chance scales with {@code |scoreDiff|}: close games (gap 0 or 1) use {@code baseChance}
 * (default 30%), and each additional point of lead or deficit adds {@code gapStep} (+10%) up to
 * {@code maxChance} (80%). Meanwhile, category weights shift toward {@link GoalEventCategory#PERK}
 * when trailing and toward {@link GoalEventCategory#GLOBAL}/{@link GoalEventCategory#HAZARD} when
 * ahead so leaders do not snowball.
 */
public final class EventBalanceCalculator {

    public static final double DEFAULT_BASE_CHANCE = 0.30;
    public static final double DEFAULT_GAP_STEP = 0.10;
    public static final double DEFAULT_MAX_CHANCE = 0.80;

    private double baseChance = DEFAULT_BASE_CHANCE;
    private double gapStep = DEFAULT_GAP_STEP;
    private double maxChance = DEFAULT_MAX_CHANCE;

    public EventBalanceCalculator(ConfigurationSection section) {
        reload(section);
    }

    public void reload(ConfigurationSection section) {
        if (section == null) {
            baseChance = DEFAULT_BASE_CHANCE;
            gapStep = DEFAULT_GAP_STEP;
            maxChance = DEFAULT_MAX_CHANCE;
            return;
        }
        baseChance = clamp01(section.getDouble("base-chance", DEFAULT_BASE_CHANCE));
        gapStep = clamp01(section.getDouble("gap-step", DEFAULT_GAP_STEP));
        maxChance = Math.max(baseChance, clamp01(section.getDouble("max-chance", DEFAULT_MAX_CHANCE)));
    }

    public double baseChance() {
        return baseChance;
    }

    public double gapStep() {
        return gapStep;
    }

    public double maxChance() {
        return maxChance;
    }

    /**
     * Returns {@code claimingSideScore - bestOpponentScore} (positive = ahead, negative = behind,
     * zero = tied or no opponent / round not running). Works in both Teams and FFA modes.
     */
    public int scoreDiff(ChallengeManager challenge, Side side) {
        if (challenge == null || side == null || !challenge.running() || challenge.board() == null) {
            return 0;
        }
        int myScore = challenge.claimsFor(side.id());
        int bestOther = Integer.MIN_VALUE;
        for (Side other : challenge.sides().ordered()) {
            if (other.id().equals(side.id())) {
                continue;
            }
            bestOther = Math.max(bestOther, challenge.claimsFor(other.id()));
        }
        if (bestOther == Integer.MIN_VALUE) {
            return 0;
        }
        return myScore - bestOther;
    }

    /**
     * Trigger probability in {@code [0.0, 1.0]} for a given score differential:
     * {@code |diff| <= 1 -> baseChance}, {@code |diff| == 2 -> baseChance + gapStep}, etc., capped
     * at {@code maxChance}.
     */
    public double triggerChance(int scoreDiff) {
        int abs = Math.abs(scoreDiff);
        if (abs <= 1) {
            return Math.min(maxChance, baseChance);
        }
        return Math.min(maxChance, baseChance + (abs - 1) * gapStep);
    }

    /**
     * Ahead/behind category weight curve. Categories with no eligible events are ignored and the
     * remaining categories normalize automatically.
     */
    public int categoryWeight(GoalEventCategory category, int scoreDiff) {
        if (scoreDiff <= -3) {
            return switch (category) {
                case PERK -> 70;
                case GLOBAL -> 10;
                case CHALLENGE -> 20;
                case HAZARD -> 0;
            };
        }
        if (scoreDiff < 0) {
            return switch (category) {
                case PERK -> 55;
                case GLOBAL -> 20;
                case CHALLENGE -> 25;
                case HAZARD -> 0;
            };
        }
        if (scoreDiff == 0) {
            return switch (category) {
                case PERK -> 40;
                case GLOBAL -> 35;
                case CHALLENGE -> 25;
                case HAZARD -> 0;
            };
        }
        if (scoreDiff <= 2) {
            return switch (category) {
                case PERK -> 20;
                case GLOBAL -> 40;
                case CHALLENGE -> 25;
                case HAZARD -> 15;
            };
        }
        return switch (category) {
            case PERK -> 5;
            case GLOBAL -> 35;
            case CHALLENGE -> 25;
            case HAZARD -> 35;
        };
    }

    /** Picks an eligible event using the ahead/behind category weights, then per-event base weights. */
    public GoalEvent pickEvent(List<GoalEvent> eligible, int scoreDiff, Random random) {
        if (eligible == null || eligible.isEmpty()) {
            return null;
        }
        if (eligible.size() == 1) {
            return eligible.get(0);
        }
        Map<GoalEventCategory, List<GoalEvent>> byCategory = new EnumMap<>(GoalEventCategory.class);
        for (GoalEvent event : eligible) {
            byCategory.computeIfAbsent(event.category(), ignored -> new ArrayList<>()).add(event);
        }

        int totalCategoryWeight = 0;
        for (GoalEventCategory category : byCategory.keySet()) {
            totalCategoryWeight += Math.max(0, categoryWeight(category, scoreDiff));
        }

        List<GoalEvent> pool;
        if (totalCategoryWeight <= 0) {
            pool = eligible;
        } else {
            int roll = random.nextInt(totalCategoryWeight);
            GoalEventCategory chosen = null;
            int cursor = 0;
            for (GoalEventCategory category : byCategory.keySet()) {
                cursor += Math.max(0, categoryWeight(category, scoreDiff));
                if (roll < cursor) {
                    chosen = category;
                    break;
                }
            }
            pool = chosen != null ? byCategory.get(chosen) : eligible;
        }

        int totalEventWeight = 0;
        for (GoalEvent event : pool) {
            totalEventWeight += Math.max(1, event.baseWeight());
        }
        int eventRoll = random.nextInt(totalEventWeight);
        int cursor = 0;
        for (GoalEvent event : pool) {
            cursor += Math.max(1, event.baseWeight());
            if (eventRoll < cursor) {
                return event;
            }
        }
        return pool.get(pool.size() - 1);
    }

    private static double clamp01(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }
}

package com.clonewars.streamend.ai.curiosity;

/**
 * How interesting a target is. Close beats far, new beats familiar, rare beats common, and anything looked at recently is worth nothing,
 * so a clone does not point at every flower it passes or keep returning to the same cow.
 */
public final class InterestScore {
    /** A target must score at least this to interrupt what the clone is doing. */
    public static final int THRESHOLD = 30;

    private InterestScore() {}

    public static int score(InterestCategory category, double distance, double radius, boolean novel, boolean rare, boolean recentlyInspected) {
        if (recentlyInspected || distance > radius) {
            return 0;
        }
        double value = category.base() + (novel ? 25 : 0) + (rare ? 20 : 0) - distance * 1.2;
        return (int) Math.max(0, Math.round(value));
    }

    public static boolean interesting(int score) {
        return score >= THRESHOLD;
    }
}

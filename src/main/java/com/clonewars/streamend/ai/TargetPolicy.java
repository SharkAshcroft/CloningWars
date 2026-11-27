package com.clonewars.streamend.ai;

import com.clonewars.streamend.clone.Aggression;
import com.clonewars.streamend.clone.CloneMode;

/**
 * Who a clone fights and when it changes its mind. No Minecraft types: the game code collects candidates and asks this class how
 * much each is worth, whether the clone may attack at all, and whether to switch.
 */
public final class TargetPolicy {
    /** Why a candidate is a target; the base value is how much it matters. */
    public enum Kind {
        ATTACKER_OF_OWNER(100),
        ATTACKER_OF_SELF(95),
        THREAT(90),
        OWNER_TARGET(85),
        HOSTILE_NEAR_OWNER(50),
        HOSTILE_IN_RANGE(35);

        private final int base;

        Kind(int base) {
            this.base = base;
        }

        public int base() {
            return base;
        }
    }

    /** Ticks a clone sticks with a target before it may switch to a better one. */
    public static final int SWITCH_COOLDOWN_TICKS = 20;
    /** How much better a new candidate must score before a valid target is dropped for it. */
    public static final double SWITCH_MARGIN = 25.0;

    private TargetPolicy() {}

    public static double score(Kind kind, double distance) {
        return Math.max(1.0, kind.base() - distance * 0.5);
    }

    /** Never replaces a valid target for a marginally better one, and never more often than the cooldown. */
    public static boolean shouldSwitch(boolean currentValid, double currentScore, double candidateScore, int ticksSinceSwitch) {
        if (!currentValid) {
            return true;
        }
        return ticksSinceSwitch >= SWITCH_COOLDOWN_TICKS && candidateScore >= currentScore + SWITCH_MARGIN;
    }

    /** Whether a clone may go looking for a fight: aggressive ones always, defensive ones only when their post or order is about fighting. */
    public static boolean mayInitiate(CloneMode mode, Aggression aggression) {
        return switch (aggression) {
            case AGGRESSIVE -> true;
            case DEFENSIVE -> mode == CloneMode.GUARD || mode == CloneMode.HUNT || mode == CloneMode.DEFEND;
            case PASSIVE -> false;
        };
    }

    /** Whether it may join the owner's fights (their target, or what attacked them). */
    public static boolean mayAssist(boolean assistSetting, Aggression aggression) {
        return assistSetting && aggression != Aggression.PASSIVE;
    }

    /** Only a clone that is with its owner (FOLLOW, DEFEND, HUNT, PICKUP) joins the owner's fights; one on its own only defends itself. */
    public static boolean assistsOwnerIn(CloneMode mode) {
        return mode.followsOwner();
    }

    public static boolean mayDefendSelf(Aggression aggression) {
        return aggression != Aggression.PASSIVE;
    }

    /**
     * How far from its post (the owner, the guard post, where it was told to stay) a clone will chase a target before giving up.
     * Always positive.
     */
    public static double leash(CloneMode mode, double followLeash, double guardRadius, double stayRadius, double wanderRadius) {
        return switch (mode) {
            case FOLLOW, DEFEND, PICKUP -> Math.max(8.0, followLeash);
            case HUNT -> Math.max(8.0, followLeash) + 8.0;
            case GUARD -> Math.max(6.0, guardRadius * 1.5);
            case STAY -> Math.max(6.0, stayRadius * 3.0);
            case WANDER -> Math.max(8.0, wanderRadius * 1.5);
            case PATROL -> 16.0;
            case SIT, IDLE -> 8.0;
            case RETURN -> 6.0;
        };
    }

    public static boolean withinLeash(double distanceFromPost, double leash) {
        return distanceFromPost <= leash;
    }
}

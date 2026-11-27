package com.clonewars.streamend.ai;

import com.clonewars.streamend.clone.CloneMode;

/**
 * The priority system: which kind of behaviour wins right now. Plain logic with no Minecraft types, so the whole table is tested.
 *
 * <p>From highest to lowest: RETREAT (badly hurt and in trouble: survival beats everything, even a hold order), COMBAT (a valid target
 * within the leash: an emergency defensive reaction beats ordinary following), RETURNING (walking home to the tank), CURIOSITY
 * (stopping to look at something interesting, only when nothing more important is going on), and MODE (whatever the current mode
 * normally does).
 */
public final class CloneBehavior {
    public enum Activity { RETREAT, COMBAT, RETURNING, CURIOSITY, MODE }

    /**
     * @param hasTarget         the clone has an attack target
     * @param targetInLeash     that target is close enough to the clone's post (owner, guard post, ...) to be worth fighting
     * @param critical          health is below the retreat line
     * @param threatened        something is attacking the clone, or it has a target
     * @param curiosityWanted   the curiosity behaviour has (or wants to start) something to look at
     * @param curiosityEnabled  curiosity is switched on (server config and per clone)
     */
    public record Inputs(CloneMode mode, boolean hold, boolean hasTarget, boolean targetInLeash, boolean critical,
                         boolean threatened, boolean curiosityWanted, boolean curiosityEnabled) {}

    private CloneBehavior() {}

    public static Activity choose(Inputs in) {
        if (in.critical() && in.threatened()) {
            return Activity.RETREAT;
        }
        if (in.hasTarget() && in.targetInLeash() && combatAllowed(in.mode())) {
            return Activity.COMBAT;
        }
        if (in.mode() == CloneMode.RETURN) {
            return Activity.RETURNING;
        }
        if (in.curiosityWanted() && curiosityAllowed(in.mode(), in.hasTarget(), in.threatened(), in.critical(), in.curiosityEnabled())) {
            return Activity.CURIOSITY;
        }
        return Activity.MODE;
    }

    /** Whether a clone in this situation may stop to look at something: only when nothing more important is going on. */
    public static boolean curiosityAllowed(CloneMode mode, boolean hasTarget, boolean threatened, boolean critical, boolean enabled) {
        return enabled && mode.allowsCuriosity() && !hasTarget && !threatened && !critical;
    }

    /** A clone walking home to its tank does not stop to fight; everything else defends. */
    public static boolean combatAllowed(CloneMode mode) {
        return mode != CloneMode.RETURN;
    }

    /** A hold order stops walking but never survival: a retreating clone still runs. */
    public static boolean movementAllowed(Activity activity, boolean hold) {
        return activity == Activity.RETREAT || !hold;
    }

    public static boolean isCritical(float health, float maxHealth, int retreatPercent) {
        return retreatPercent > 0 && maxHealth > 0.0F && health > 0.0F && health * 100.0F < maxHealth * retreatPercent;
    }
}

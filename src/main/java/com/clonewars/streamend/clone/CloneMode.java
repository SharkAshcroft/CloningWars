package com.clonewars.streamend.clone;

import java.util.Locale;

/**
 * What a deployed clone is doing on its own. The mode is saved with the clone's body, so it survives storing, deploying, saving and
 * reloading. Orders that need data (a guard post, waypoints) keep it in the clone's {@code CloneOrders}.
 *
 * <p>The ordinals are only used for syncing to clients and must keep IDLE = 0 and FOLLOW = 1; saved data uses the names.
 */
public enum CloneMode {
    /** Stands around and looks about. */
    IDLE,
    /** Stays near the owner. */
    FOLLOW,
    /** Stays at the spot it was given (within a few blocks). */
    STAY,
    /** Sits down where it is. */
    SIT,
    /** Strolls around on its own within a radius of where it was set. */
    WANDER,
    /** Holds a post: stands there and fights anything that comes near. */
    GUARD,
    /** Stays close to the owner and protects them first. */
    DEFEND,
    /** Walks between saved waypoints. */
    PATROL,
    /** Follows loosely and goes after hostile mobs within range. */
    HUNT,
    /** Follows loosely and collects dropped items nearby. */
    PICKUP,
    /** Walks back to its home tank and goes into it. */
    RETURN;

    /** Whether the clone is acting on orders (its lifecycle state is then AUTONOMOUS instead of DEPLOYED). */
    public boolean isActive() {
        return this != IDLE;
    }

    /** Modes in which a clone may stop to look at interesting things (sneak, point, look back at the owner). */
    public boolean allowsCuriosity() {
        return this == IDLE || this == FOLLOW || this == STAY || this == WANDER;
    }

    /** Modes that keep the clone with its owner. */
    public boolean followsOwner() {
        return this == FOLLOW || this == DEFEND || this == HUNT || this == PICKUP;
    }

    public String translationKey() {
        return "mode.clonewars." + name().toLowerCase(Locale.ROOT);
    }

    public static CloneMode byName(String name) {
        try {
            return valueOf(name.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException | NullPointerException e) {
            return IDLE;
        }
    }

    public static CloneMode byOrdinal(int ordinal) {
        CloneMode[] all = values();
        return ordinal >= 0 && ordinal < all.length ? all[ordinal] : IDLE;
    }
}

package com.clonewars.streamend.clone;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Lifecycle of a clone, as an explicit state machine instead of loose flags. The full set from the design is
 * defined here so later stages plug into rules that already exist; Stage 2 used DEPLOYED and DEAD; Stage 3 adds INCUBATING, READY, STORED, RECOVERING and RECALLING.
 * Any state may go to DEAD, DEAD is final, and every other change must appear in the table below.
 */
public enum CloneState {
    /** A collected genetic sample, before manufacturing starts. */
    TEMPLATE,
    MANUFACTURING,
    INCUBATING,
    /** Matured and waiting in its tank; not yet deployed. */
    READY,
    /** Held in a tank with no body in the world. */
    STORED,
    /** Body in the world, no orders running. */
    DEPLOYED,
    /** Body in the world, following its own orders. */
    AUTONOMOUS,
    REMOTE_CONTROLLED,
    RECALLING,
    /** In a tank, regaining health. */
    RECOVERING,
    DEAD;

    private static final Map<CloneState, Set<CloneState>> NEXT = new EnumMap<>(CloneState.class);

    static {
        NEXT.put(TEMPLATE, EnumSet.of(MANUFACTURING));
        NEXT.put(MANUFACTURING, EnumSet.of(INCUBATING, TEMPLATE));   // an interrupted job returns the template
        NEXT.put(INCUBATING, EnumSet.of(READY));
        NEXT.put(READY, EnumSet.of(DEPLOYED, STORED));
        NEXT.put(STORED, EnumSet.of(DEPLOYED, RECOVERING));
        NEXT.put(RECOVERING, EnumSet.of(STORED, DEPLOYED));
        NEXT.put(DEPLOYED, EnumSet.of(AUTONOMOUS, REMOTE_CONTROLLED, RECALLING));
        NEXT.put(AUTONOMOUS, EnumSet.of(DEPLOYED, REMOTE_CONTROLLED, RECALLING));
        NEXT.put(REMOTE_CONTROLLED, EnumSet.of(DEPLOYED, AUTONOMOUS, RECALLING));
        NEXT.put(RECALLING, EnumSet.of(STORED, DEPLOYED, AUTONOMOUS));
        NEXT.put(DEAD, EnumSet.noneOf(CloneState.class));
    }

    public boolean canTransitionTo(CloneState next) {
        if (next == this) {
            return true;
        }
        if (this == DEAD) {
            return false;
        }
        return next == DEAD || NEXT.get(this).contains(next);
    }

    public boolean isAlive() {
        return this != DEAD;
    }

    /** Whether an entity for this clone is expected to exist in the world. */
    public boolean hasBody() {
        return this == DEPLOYED || this == AUTONOMOUS || this == REMOTE_CONTROLLED || this == RECALLING;
    }

    /** Whether the clone is held inside a tank (its frozen body lives in the registry, with no entity in the world). */
    public boolean isHoused() {
        return this == INCUBATING || this == READY || this == STORED || this == RECOVERING;
    }

    /** Whether the clone occupies one of the owner's clone slots (a bare template does not). */
    public boolean countsTowardLimit() {
        return this != TEMPLATE && this != DEAD;
    }

    public static CloneState byName(String name) {
        try {
            return valueOf(name.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException | NullPointerException e) {
            return DEPLOYED;
        }
    }

    public String translationKey() {
        return "state.clonewars." + name().toLowerCase(Locale.ROOT);
    }
}

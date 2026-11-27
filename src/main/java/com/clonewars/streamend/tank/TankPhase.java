package com.clonewars.streamend.tank;

import java.util.Locale;

import com.clonewars.streamend.clone.CloneState;

/**
 * What a tank is doing, as the player sees it. It is derived from the occupant's lifecycle state and is never stored
 * on its own, so the tank and the registry cannot disagree about it.
 */
public enum TankPhase {
    /** Nothing inside. */
    EMPTY,
    /** An embryo is maturing (incubation mode). */
    INCUBATING,
    /** A fully grown clone that has never been deployed. */
    READY,
    /** An existing clone housed in the tank (storage mode). */
    STORED,
    /** A stored clone regaining health from the tank's nutrient (storage mode, active recovery). */
    RECOVERING;

    public static TankPhase of(CloneState state) {
        return switch (state) {
            case INCUBATING -> INCUBATING;
            case READY -> READY;
            case STORED -> STORED;
            case RECOVERING -> RECOVERING;
            default -> EMPTY;
        };
    }

    public static TankPhase byOrdinal(int ordinal) {
        TankPhase[] all = values();
        return ordinal >= 0 && ordinal < all.length ? all[ordinal] : EMPTY;
    }

    public boolean occupied() {
        return this != EMPTY;
    }

    /** Incubation mode (growing a new body) as opposed to storage and recovery mode. */
    public boolean isIncubation() {
        return this == INCUBATING;
    }

    public String translationKey() {
        return "tank.clonewars.phase." + name().toLowerCase(Locale.ROOT);
    }
}

package com.clonewars.streamend.clone.storage;

import java.util.Locale;

/** Outcome of a tank operation. Every failure has a plain-language message, so the player is always told why. */
public enum StorageResult {
    OK,
    /** The tank already holds a clone or embryo. */
    TANK_OCCUPIED,
    /** The tank holds nothing. */
    TANK_EMPTY,
    NOT_OWNER,
    /** The clone is in a state this operation does not apply to (for example, still incubating). */
    WRONG_STATE,
    /** The clone's frozen body is missing or unreadable; nothing was changed. */
    NO_BODY,
    /** No loaded clone of yours was found within the recall distance. */
    NONE_IN_RANGE,
    OTHER_DIMENSION,
    NO_ROOM,
    TOO_INJURED,
    AT_LIMIT,
    REMOTE_ACTIVE,
    INVALID_EMBRYO,
    /** The clone has no home tank set, or it is not loaded / no longer there. */
    NO_HOME,
    /** The clone is further from its home tank than the recall distance. */
    TOO_FAR,
    /** An unexpected internal problem; nothing was changed. */
    FAILED;

    public boolean ok() {
        return this == OK;
    }

    public String translationKey() {
        return "message.clonewars.storage." + name().toLowerCase(Locale.ROOT);
    }
}

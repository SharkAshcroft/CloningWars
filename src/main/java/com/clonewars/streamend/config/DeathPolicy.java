package com.clonewars.streamend.config;

/** What happens when a deployed clone dies. */
public enum DeathPolicy {
    /** The clone is permanently lost (default). Its registry record is marked dead. */
    LOST,
    /** The clone is restored in its configured return tank in an injured state. */
    RECOVER_AT_TANK
}

package com.clonewars.streamend.config;

/** What happens to the occupant when a tank is destroyed. A stored clone is never silently erased under either policy. */
public enum TankDestroyedPolicy {
    /** The clone climbs out next to the broken tank; if there is no safe spot it is kept unhoused instead. */
    RELEASE,
    /** The clone is always kept unhoused (safe in the registry) until the owner puts it into another tank. */
    PRESERVE
}

package com.clonewars.streamend.clone;

import java.util.Locale;

/** How eager a clone is to fight. DEFENSIVE (the default) fights what threatens it or its owner; AGGRESSIVE also goes after hostiles it sees. */
public enum Aggression {
    /** Never fights; runs from trouble. */
    PASSIVE,
    DEFENSIVE,
    AGGRESSIVE;

    public String translationKey() {
        return "aggression.clonewars." + name().toLowerCase(Locale.ROOT);
    }

    public static Aggression byName(String name) {
        try {
            return valueOf(name.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException | NullPointerException e) {
            return DEFENSIVE;
        }
    }
}

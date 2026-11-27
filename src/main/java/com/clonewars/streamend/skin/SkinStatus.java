package com.clonewars.streamend.skin;

/** Outcome of a skin lookup. Everything except OK means the clone falls back to a default skin. */
public enum SkinStatus {
    OK,
    /** The provider has no such player. */
    NOT_FOUND,
    /** The player exists but has no custom skin (or the server supplies none). */
    NO_TEXTURE,
    RATE_LIMITED,
    /** Network error, timeout, bad response, or provider outage. */
    UNAVAILABLE,
    INVALID_INPUT,
    DISABLED;

    public String translationKey() {
        return "skin.clonewars.status." + name().toLowerCase(java.util.Locale.ROOT);
    }
}

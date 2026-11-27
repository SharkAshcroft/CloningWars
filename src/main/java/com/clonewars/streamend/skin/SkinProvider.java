package com.clonewars.streamend.skin;

/** A source of skins. Implementations are blocking and are always invoked on the skin worker threads. */
public interface SkinProvider {
    /** Stable id used in commands and config (lowercase). */
    String id();

    /** Resolves a username (or URL for the custom provider). Must never throw; report failures through the result. */
    SkinResult resolve(String input, SkinSettings settings, ResolveContext context);

    /** True for providers that call an external service and should be paused after repeated failures. */
    default boolean usesBackoff() {
        return false;
    }

    /** Providers whose answer depends on live server state must not be cached. */
    default boolean cacheable() {
        return true;
    }
}

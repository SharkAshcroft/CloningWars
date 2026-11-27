package com.clonewars.streamend.ai.curiosity;

/** The ways a curious moment can play out, so it stays charming after many hours. */
public enum CuriosityVariant {
    /** Sneak, look, point, look at the player, look back, carry on. The default for flowers, blocks and animals. */
    A_ORDINARY,
    /** Sneak, point, look at the player, point again, then track it. For rare or never-seen things. */
    B_EXCITED,
    /** Sneak, turn slowly, look at the player, point, keep watching. For dangerous things, from a distance. */
    C_CAUTIOUS,
    /** Sneak, point, look at the player, look back, follow it with the head. For things that move. */
    D_MOVING,
    /** Sneak, point, look at the player, look back, wait to see if the player looks too. */
    E_SHARED;

    /** Picks the variant that suits the target: danger first, then novelty, then movement, then the chance of a shared moment. */
    public static CuriosityVariant choose(boolean dangerous, boolean rareOrNovel, boolean moving, boolean playerNearby, CuriosityRng rng) {
        if (dangerous) {
            return C_CAUTIOUS;
        }
        if (rareOrNovel && rng.chance(0.8F)) {
            return B_EXCITED;
        }
        if (moving && rng.chance(0.8F)) {
            return D_MOVING;
        }
        if (playerNearby && rng.chance(0.25F)) {
            return E_SHARED;
        }
        return A_ORDINARY;
    }
}

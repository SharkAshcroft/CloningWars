package com.clonewars.streamend.ai.curiosity;

/** Pauses between curious moments, so a following clone does not stop every few blocks. */
public final class CuriosityTiming {
    private CuriosityTiming() {}

    /** From {@code minSeconds} up to 1.75 times that, in ticks. */
    public static int cooldownTicks(CuriosityRng rng, int minSeconds) {
        int min = Math.max(0, minSeconds) * 20;
        return min + rng.range(0, min * 3 / 4);
    }
}

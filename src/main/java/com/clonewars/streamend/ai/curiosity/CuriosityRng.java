package com.clonewars.streamend.ai.curiosity;

/** A source of randomness for the curiosity behaviour; tests give it a seeded one so every case is repeatable. */
@FunctionalInterface
public interface CuriosityRng {
    /** @return a value in [0, 1) */
    float nextFloat();

    /** A whole number from {@code min} to {@code max}, both included. */
    default int range(int min, int max) {
        if (max <= min) {
            return min;
        }
        return Math.min(max, min + (int) (nextFloat() * (max - min + 1)));
    }

    default boolean chance(float probability) {
        return nextFloat() < probability;
    }
}

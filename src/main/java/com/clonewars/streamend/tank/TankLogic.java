package com.clonewars.streamend.tank;

/**
 * The tank's arithmetic, kept free of Minecraft classes so it can be unit-tested without a game (tools/selftest).
 * One "nutrient unit" pays for one tick of work (incubation when the server requires nutrient, or recovery).
 */
public final class TankLogic {
    private TankLogic() {}

    /** Progress as 0..1000, clamped. */
    public static int permille(int ticks, int maxTicks) {
        if (maxTicks <= 0) {
            return 1000;
        }
        long value = (long) Math.max(0, ticks) * 1000L / maxTicks;
        return (int) Math.min(1000L, value);
    }

    /** Whole seconds left, rounded up, capped so it always fits a 16-bit menu value. */
    public static int secondsLeft(int ticks, int maxTicks) {
        int remaining = Math.max(0, maxTicks - Math.max(0, ticks));
        return Math.min(Short.MAX_VALUE, (remaining + 19) / 20);
    }

    /** Whether one more item worth {@code unitsPerItem} fits without exceeding the capacity. */
    public static boolean canTakeItem(int nutrient, int capacity, int unitsPerItem) {
        return unitsPerItem > 0 && (long) nutrient + unitsPerItem <= capacity;
    }

    public record IncubationStep(int ticks, int nutrient, boolean stalled, boolean done) {}

    /** One tick of incubation. Without the required nutrient the embryo does not grow (stalled) but loses nothing. */
    public static IncubationStep incubate(int ticks, int maxTicks, int nutrient, boolean requiresNutrient) {
        if (ticks >= maxTicks) {
            return new IncubationStep(maxTicks, nutrient, false, true);
        }
        if (requiresNutrient) {
            if (nutrient <= 0) {
                return new IncubationStep(ticks, 0, true, false);
            }
            nutrient--;
        }
        int next = ticks + 1;
        return new IncubationStep(next, nutrient, false, next >= maxTicks);
    }

    public record RecoveryStep(float health, int nutrient, boolean stalled, boolean done) {}

    /** One tick of recovery. Health never exceeds the maximum and never goes down; no nutrient means no healing. */
    public static RecoveryStep recover(float health, float maxHealth, int nutrient, double hpPerSecond) {
        if (health >= maxHealth) {
            return new RecoveryStep(maxHealth, nutrient, false, true);
        }
        if (nutrient <= 0 || hpPerSecond <= 0.0) {
            return new RecoveryStep(health, Math.max(0, nutrient), true, false);
        }
        float next = Math.min(maxHealth, health + (float) (hpPerSecond / 20.0));
        return new RecoveryStep(next, nutrient - 1, false, next >= maxHealth);
    }

    /** Health as a fraction 0..1 of the maximum (0 if the maximum is not positive). */
    public static float healthFraction(float health, float maxHealth) {
        return maxHealth <= 0.0F ? 0.0F : Math.max(0.0F, Math.min(1.0F, health / maxHealth));
    }

    /** Whether a clone is healthy enough to leave the tank under a "minimum health percent" rule. */
    public static boolean healthyEnough(float health, float maxHealth, int minPercent) {
        return healthFraction(health, maxHealth) * 100.0F + 1.0E-3F >= minPercent;
    }

    // ---- decisions and catch-up (pure, so they are unit-tested) ----

    public enum StoredAction { NONE, START_RECOVERY, WAIT_FOR_NUTRIENT }

    /**
     * What a tank holding a stored clone should do this tick. Healing switched off by the server (0 HP/s) means there is
     * nothing to start and nothing to wait for; without this rule a tank with healing at 0 would flip between "stored" and
     * "recovering" every tick.
     */
    public static StoredAction storedAction(boolean autoRecover, float health, float maxHealth, int nutrient, double hpPerSecond) {
        if (!autoRecover || health >= maxHealth || hpPerSecond <= 0.0) {
            return StoredAction.NONE;
        }
        return nutrient > 0 ? StoredAction.START_RECOVERY : StoredAction.WAIT_FOR_NUTRIENT;
    }

    /**
     * Whether a deployed clone is hurt badly enough to be sent to its home tank on its own. Strictly below the threshold,
     * never for a dead clone, and 0 switches the rule off.
     */
    public static boolean shouldEmergencyRecall(float health, float maxHealth, int percent) {
        return percent > 0 && maxHealth > 0.0F && health > 0.0F && health * 100.0F < maxHealth * percent;
    }

    /**
     * Feed units a food item is worth: a food worth 6 nutrition (cooked chicken, a golden carrot) gives exactly one "standard" item's
     * worth ({@code unitsPerItem}); lesser foods give proportionally less, richer ones more. Always at least 1.
     */
    public static int foodUnits(int nutrition, int unitsPerItem) {
        long units = (long) unitsPerItem * Math.max(0, nutrition) / 6L;
        return (int) Math.max(1L, Math.min(units, Integer.MAX_VALUE));
    }

    /** Skipped ticks shorter than this are ordinary lag, not time spent unloaded. */
    public static final int CATCH_UP_THRESHOLD = 20;

    /** How many skipped ticks to catch up on: none for consecutive ticks, otherwise the gap, capped. */
    public static long catchUpTicks(long lastTick, long now, long maxTicks) {
        if (lastTick < 0 || maxTicks <= 0) {
            return 0;
        }
        long skipped = now - lastTick - 1;
        return skipped > CATCH_UP_THRESHOLD ? Math.min(skipped, maxTicks) : 0;
    }

    /** {@code elapsed} ticks of incubation at once; the same result as calling {@link #incubate} that many times. */
    public static IncubationStep catchUpIncubation(int ticks, int maxTicks, int nutrient, boolean requiresNutrient, long elapsed) {
        if (ticks >= maxTicks) {
            return new IncubationStep(maxTicks, nutrient, false, true);
        }
        if (elapsed <= 0) {
            return new IncubationStep(ticks, nutrient, false, false);
        }
        long steps = Math.min(elapsed, (long) maxTicks - ticks);
        if (requiresNutrient) {
            steps = Math.min(steps, Math.max(0, nutrient));
        }
        int next = (int) (ticks + steps);
        int left = requiresNutrient ? nutrient - (int) steps : nutrient;
        boolean done = next >= maxTicks;
        return new IncubationStep(next, left, !done && requiresNutrient && left <= 0 && steps < elapsed, done);
    }

    /** {@code elapsed} ticks of recovery at once; matches {@link #recover} called repeatedly (to within float rounding). */
    public static RecoveryStep catchUpRecovery(float health, float maxHealth, int nutrient, double hpPerSecond, long elapsed) {
        if (health >= maxHealth) {
            return new RecoveryStep(maxHealth, nutrient, false, true);
        }
        if (elapsed <= 0) {
            return new RecoveryStep(health, Math.max(0, nutrient), false, false);
        }
        if (nutrient <= 0 || hpPerSecond <= 0.0) {
            return new RecoveryStep(health, Math.max(0, nutrient), true, false);
        }
        double perTick = hpPerSecond / 20.0;
        double needed = Math.ceil((maxHealth - health) / perTick);
        long steps = (long) Math.min(Math.min((double) elapsed, needed), (double) nutrient);
        double next = health + steps * perTick;
        float value = next >= maxHealth - 1.0E-6 ? maxHealth : (float) next;
        boolean done = value >= maxHealth;
        int left = nutrient - (int) steps;
        return new RecoveryStep(value, left, !done && left <= 0 && steps < elapsed, done);
    }
}

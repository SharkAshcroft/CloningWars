package com.clonewars.streamend.ai;

/**
 * Notices a clone that is trying to walk but is not getting anywhere (blocked path, trapped, jammed on something) so the goal can
 * give up on that destination instead of pushing against a wall forever.
 */
public final class StuckTracker {
    private final double minProgressSq;
    private final int limitTicks;
    private boolean anchored;
    private double ax;
    private double ay;
    private double az;
    private int ticks;

    /**
     * @param minProgress blocks it has to move from its anchor to count as making progress
     * @param limitTicks  ticks without that much progress before it is called stuck
     */
    public StuckTracker(double minProgress, int limitTicks) {
        this.minProgressSq = minProgress * minProgress;
        this.limitTicks = limitTicks;
    }

    /** Call once per tick. Returns true when the clone has been stuck for the limit (then the count starts over). */
    public boolean update(double x, double y, double z, boolean tryingToMove) {
        if (!tryingToMove) {
            reset();
            return false;
        }
        if (!anchored) {
            anchor(x, y, z);
            return false;
        }
        double dx = x - ax;
        double dy = y - ay;
        double dz = z - az;
        if (dx * dx + dy * dy + dz * dz >= minProgressSq) {
            anchor(x, y, z);
            return false;
        }
        ticks++;
        if (ticks >= limitTicks) {
            anchor(x, y, z);
            return true;
        }
        return false;
    }

    public void reset() {
        anchored = false;
        ticks = 0;
    }

    private void anchor(double x, double y, double z) {
        anchored = true;
        ax = x;
        ay = y;
        az = z;
        ticks = 0;
    }
}

package com.clonewars.streamend.ai.curiosity;

/** Is the player looking toward something? Used by the shared discovery, which lingers if you look too and points again if you do not. */
public final class GazeMath {
    private GazeMath() {}

    /**
     * @param maxAngleDegrees how far off the exact line to the target the look direction may be and still count
     */
    public static boolean lookingToward(double eyeX, double eyeY, double eyeZ, double lookX, double lookY, double lookZ,
                                        double targetX, double targetY, double targetZ, double maxAngleDegrees) {
        double dx = targetX - eyeX;
        double dy = targetY - eyeY;
        double dz = targetZ - eyeZ;
        double toTarget = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double look = Math.sqrt(lookX * lookX + lookY * lookY + lookZ * lookZ);
        if (toTarget < 1.0E-6) {
            return true;
        }
        if (look < 1.0E-6) {
            return false;
        }
        double cos = (dx * lookX + dy * lookY + dz * lookZ) / (toTarget * look);
        return cos >= Math.cos(Math.toRadians(maxAngleDegrees));
    }
}

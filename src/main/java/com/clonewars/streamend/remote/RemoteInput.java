package com.clonewars.streamend.remote;

import net.minecraft.util.Mth;

/**
 * What the player controlling a clone is doing this tick: the keys, plus where they are looking. Pure data; the client fills it in and the server
 * clamps it with {@link #sanitized()} before it ever reaches the clone (a modified client must not be able to send nonsense).
 */
public record RemoteInput(float forward, float strafe, boolean jump, boolean sneak, boolean sprint, boolean attack, boolean use, float yaw, float pitch,
        int hotbar) {
    /** {@code hotbar} is the selected hotbar slot 0 to 8, or -1 for "no change". */
    public static final RemoteInput NONE = new RemoteInput(0.0F, 0.0F, false, false, false, false, false, 0.0F, 0.0F, -1);

    /** Nothing pressed, but still looking the same way. */
    public static RemoteInput neutral(float yaw, float pitch) {
        return new RemoteInput(0.0F, 0.0F, false, false, false, false, false, yaw, pitch, -1);
    }

    /** Keys limited to -1..1, the view finite and the pitch within -90..90. */
    public RemoteInput sanitized() {
        return new RemoteInput(clampAxis(forward), clampAxis(strafe), jump, sneak, sprint, attack, use,
                Float.isFinite(yaw) ? Mth.wrapDegrees(yaw) : 0.0F, Float.isFinite(pitch) ? Mth.clamp(pitch, -90.0F, 90.0F) : 0.0F, Mth.clamp(hotbar, -1, 8));
    }

    private static float clampAxis(float value) {
        return Float.isFinite(value) ? Mth.clamp(value, -1.0F, 1.0F) : 0.0F;
    }
}

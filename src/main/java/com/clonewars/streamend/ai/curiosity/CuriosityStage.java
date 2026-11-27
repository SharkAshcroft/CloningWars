package com.clonewars.streamend.ai.curiosity;

/** The stages of a curious moment, in the order a typical one goes through them. */
public enum CuriosityStage {
    /** Stops and turns toward the target. */
    NOTICE(Gaze.TARGET, false),
    /** Drops into the normal sneak pose. */
    ENTER_SNEAK(Gaze.TARGET, true),
    /** Watches the target. */
    OBSERVE(Gaze.TARGET, true),
    /** Swings an arm toward it (a cosmetic punch animation, never an attack). */
    POINT(Gaze.TARGET, true),
    /** Turns its head to the player, as if checking they noticed. */
    LOOK_AT_PLAYER(Gaze.PLAYER, true),
    /** Looks back at the target. */
    LOOK_AT_TARGET_AGAIN(Gaze.TARGET, true),
    /** Points once more. */
    SECOND_POINT(Gaze.TARGET, true),
    /** Follows the target's movement with its head. */
    TRACK(Gaze.TARGET, true),
    /** Waits a moment to see whether the player looks the same way. */
    WAIT(Gaze.TARGET, true),
    /** Stands back up and goes back to what it was doing. */
    FINISH(Gaze.NONE, false),
    DONE(Gaze.NONE, false);

    public enum Gaze { TARGET, PLAYER, NONE }

    private final Gaze gaze;
    private final boolean sneaking;

    CuriosityStage(Gaze gaze, boolean sneaking) {
        this.gaze = gaze;
        this.sneaking = sneaking;
    }

    public Gaze gaze() {
        return gaze;
    }

    public boolean sneaking() {
        return sneaking;
    }
}

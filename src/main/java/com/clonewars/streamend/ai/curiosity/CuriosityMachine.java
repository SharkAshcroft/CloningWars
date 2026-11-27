package com.clonewars.streamend.ai.curiosity;

import java.util.ArrayList;
import java.util.List;

/**
 * One curious moment as a small, interruptible state machine. It only counts time and says what the clone should be doing right now
 * (sneaking? looking at the target or the player? pointing this tick?); the game code does the sneaking, looking and arm swinging.
 *
 * <p>Timings are the suggested ones from the design (in ticks, 20 per second) with random variation, and some optional stages are left out
 * at random, so no two moments look the same; a typical one lasts two to five seconds.
 */
public final class CuriosityMachine {
    public record Step(CuriosityStage stage, int ticks) {}

    /** Every stage lasts this much longer than the base timings below (a moment is now roughly three to eight seconds). */
    private static final float LENGTH_FACTOR = 1.6F;

    private final CuriosityVariant variant;
    private final CuriosityRng rng;
    private final List<Step> steps = new ArrayList<>();
    private int index;
    private int ticksLeft;
    private boolean pointPulse;
    private boolean pointFired;
    private boolean waitDecided;
    private boolean secondPointInserted;
    private boolean interrupted;

    private CuriosityMachine(CuriosityVariant variant, CuriosityRng rng) {
        this.variant = variant;
        this.rng = rng;
    }

    /** @param playerNearby whether there is someone to look back at; without one the look-at-player stage is skipped */
    public static CuriosityMachine create(CuriosityVariant variant, boolean playerNearby, CuriosityRng rng) {
        CuriosityMachine m = new CuriosityMachine(variant, rng);
        boolean glance = playerNearby && !rng.chance(0.10F);   // now and then the glance at the player is skipped
        switch (variant) {
            case A_ORDINARY -> {
                m.add(CuriosityStage.NOTICE, 4, 12);
                m.add(CuriosityStage.ENTER_SNEAK, 4, 8);
                m.add(CuriosityStage.OBSERVE, 10, 24);
                m.add(CuriosityStage.POINT, 6, 12);
                if (glance) {
                    m.add(CuriosityStage.LOOK_AT_PLAYER, 8, 20);
                }
                m.add(CuriosityStage.LOOK_AT_TARGET_AGAIN, 8, 16);
                if (rng.chance(0.20F)) {
                    m.add(CuriosityStage.SECOND_POINT, 6, 12);
                }
            }
            case B_EXCITED -> {
                m.add(CuriosityStage.NOTICE, 4, 12);
                m.add(CuriosityStage.ENTER_SNEAK, 4, 8);
                m.add(CuriosityStage.POINT, 6, 12);
                if (glance) {
                    m.add(CuriosityStage.LOOK_AT_PLAYER, 8, 20);
                }
                m.add(CuriosityStage.SECOND_POINT, 6, 12);
                m.add(CuriosityStage.TRACK, 20, 50);
            }
            case C_CAUTIOUS -> {
                m.add(CuriosityStage.NOTICE, 8, 20);
                m.add(CuriosityStage.ENTER_SNEAK, 4, 8);
                m.add(CuriosityStage.OBSERVE, 12, 30);
                if (glance) {
                    m.add(CuriosityStage.LOOK_AT_PLAYER, 8, 20);
                }
                m.add(CuriosityStage.POINT, 6, 12);
                m.add(CuriosityStage.OBSERVE, 20, 40);
            }
            case D_MOVING -> {
                m.add(CuriosityStage.NOTICE, 4, 12);
                m.add(CuriosityStage.ENTER_SNEAK, 4, 8);
                m.add(CuriosityStage.POINT, 6, 12);
                if (glance) {
                    m.add(CuriosityStage.LOOK_AT_PLAYER, 8, 20);
                }
                m.add(CuriosityStage.LOOK_AT_TARGET_AGAIN, 8, 16);
                m.add(CuriosityStage.TRACK, 30, 60);
            }
            case E_SHARED -> {
                m.add(CuriosityStage.NOTICE, 4, 12);
                m.add(CuriosityStage.ENTER_SNEAK, 4, 8);
                m.add(CuriosityStage.POINT, 6, 12);
                if (glance) {
                    m.add(CuriosityStage.LOOK_AT_PLAYER, 8, 20);
                }
                m.add(CuriosityStage.LOOK_AT_TARGET_AGAIN, 8, 16);
                m.add(CuriosityStage.WAIT, 10, 20);
            }
        }
        m.add(CuriosityStage.FINISH, 4, 8);
        m.ticksLeft = m.steps.get(0).ticks();
        return m;
    }

    private void add(CuriosityStage stage, int min, int max) {
        steps.add(new Step(stage, Math.round(rng.range(min, max) * LENGTH_FACTOR)));
    }

    /**
     * Advances one tick.
     *
     * @param playerLookingAtTarget whether the player is looking toward the target right now; only the shared-discovery wait uses it:
     *                              if they are, the clone keeps watching a little longer, if not it points once more
     */
    public void tick(boolean playerLookingAtTarget) {
        pointPulse = false;
        if (done()) {
            return;
        }
        CuriosityStage stage = stage();
        if ((stage == CuriosityStage.POINT || stage == CuriosityStage.SECOND_POINT) && !pointFired) {
            pointFired = true;
            pointPulse = true;
        }
        if (stage == CuriosityStage.WAIT && !waitDecided) {
            waitDecided = true;
            if (playerLookingAtTarget) {
                ticksLeft += Math.round(rng.range(14, 24) * LENGTH_FACTOR);
            } else if (!secondPointInserted) {
                steps.add(index + 1, new Step(CuriosityStage.SECOND_POINT, Math.round(rng.range(6, 12) * LENGTH_FACTOR)));
                secondPointInserted = true;
            }
        }
        ticksLeft--;
        if (ticksLeft <= 0) {
            index++;
            if (index < steps.size()) {
                ticksLeft = steps.get(index).ticks();
                pointFired = false;
                waitDecided = false;
            }
        }
    }

    /** Ends the moment at once (damage, danger, a command, the owner walking off). The game code stands the clone back up. */
    public void interrupt() {
        interrupted = true;
        index = steps.size();
        pointPulse = false;
    }

    public boolean done() {
        return index >= steps.size();
    }

    public boolean wasInterrupted() {
        return interrupted;
    }

    public CuriosityStage stage() {
        return done() ? CuriosityStage.DONE : steps.get(index).stage();
    }

    public boolean sneaking() {
        return !done() && stage().sneaking();
    }

    public CuriosityStage.Gaze gaze() {
        return stage().gaze();
    }

    /** True for exactly one tick at the start of each pointing stage: the moment to swing the arm. */
    public boolean pointPulse() {
        return pointPulse;
    }

    /** Whether the head should follow the target's movement every tick. */
    public boolean tracking() {
        return !done() && stage() == CuriosityStage.TRACK;
    }

    /** Cautious moments turn the head slowly instead of snapping. */
    public boolean slowLook() {
        return variant == CuriosityVariant.C_CAUTIOUS && !done();
    }

    public CuriosityVariant variant() {
        return variant;
    }

    public int plannedTicks() {
        int total = 0;
        for (Step s : steps) {
            total += s.ticks();
        }
        return total;
    }

    public List<Step> steps() {
        return List.copyOf(steps);
    }
}

package com.clonewars.streamend.entity.ai;

import javax.annotation.Nullable;

import com.clonewars.streamend.ai.CloneBehavior;
import com.clonewars.streamend.clone.CloneMode;
import com.clonewars.streamend.entity.CloneEntity;

import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;

/**
 * Mimicry: stand next to your owner and the clone copies them. When the owner sneaks it sneaks too, when the owner stands up it does, when
 * the owner jumps it does a little hop of its own, and when the owner swings an arm (a punch, mining, placing a block) it swings too. Every copy comes after a small random delay, and that is the cute part: it is never in
 * perfect step, it reacts a moment late like it just noticed.
 *
 * <p>The goal takes no movement or look control, so it runs alongside everything else, and only plays when the clone is calm (nothing to fight,
 * no curious moment, no scare, no one else using its sneak).
 */
public class MimicOwnerGoal extends Goal {
    private static final double START_DISTANCE = 8.0;
    private static final double COPY_DISTANCE = 4.5;
    private static final double STOP_DISTANCE = 10.0;
    private static final int SNEAK_DELAY_MIN = 3;
    private static final int SNEAK_DELAY_MAX = 16;
    private static final int HOP_DELAY_MIN = 4;
    private static final int HOP_DELAY_MAX = 18;
    private static final int HOP_COOLDOWN = 12;
    private static final double HOP_POWER = 0.3;

    private final CloneEntity clone;
    @Nullable
    private Player owner;
    private boolean wantSneak;
    private int sneakDelay = -1;
    private boolean sneaking;
    private int hopDelay = -1;
    private int hopCooldown;
    private boolean ownerWasOnGround;
    private boolean ownerWasSwinging;
    private int swingDelay = -1;
    private double ownerLastY;

    public MimicOwnerGoal(CloneEntity clone) {
        this.clone = clone;   // no flags: it never blocks walking or looking
    }

    private boolean calm() {
        CloneMode mode = clone.getMode();
        return !clone.isRemoteControlled() && mode != CloneMode.RETURN && mode != CloneMode.SIT && clone.getActivity() == CloneBehavior.Activity.MODE
                && !clone.isCuriosityActive() && clone.getTarget() == null && !clone.isThreatened() && !clone.isInWater() && !clone.isPassenger();
    }

    @Nullable
    private Player closeOwner(double range) {
        Player candidate = clone.getOwnerPlayer();
        return candidate != null && candidate.isAlive() && !candidate.isSpectator() && candidate.level() == clone.level()
                && clone.distanceToSqr(candidate) <= range * range ? candidate : null;
    }

    @Override
    public boolean canUse() {
        if (!calm()) {
            return false;
        }
        owner = closeOwner(START_DISTANCE);
        return owner != null;
    }

    @Override
    public boolean canContinueToUse() {
        owner = closeOwner(STOP_DISTANCE);
        return owner != null && calm();
    }

    @Override
    public void start() {
        wantSneak = false;
        sneakDelay = -1;
        sneaking = false;
        hopDelay = -1;
        hopCooldown = 0;
        swingDelay = -1;
        if (owner != null) {
            ownerWasSwinging = owner.swinging;
            ownerWasOnGround = owner.onGround();
            ownerLastY = owner.getY();
        }
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (owner == null) {
            return;
        }
        boolean near = clone.distanceToSqr(owner) <= COPY_DISTANCE * COPY_DISTANCE;

        // --- sneak: copy the owner's, a random moment late ---
        boolean ownerSneaking = near && owner.isShiftKeyDown() && !owner.isPassenger() && !owner.getAbilities().flying;
        if (ownerSneaking != wantSneak) {
            wantSneak = ownerSneaking;
            sneakDelay = SNEAK_DELAY_MIN + clone.getRandom().nextInt(SNEAK_DELAY_MAX - SNEAK_DELAY_MIN + 1);
        }
        if (sneakDelay >= 0 && --sneakDelay < 0) {
            applySneak(wantSneak);
        }
        if (sneaking) {
            if (!clone.hasSneakClaim(this)) {
                sneaking = false;   // something more important took the sneak
            } else if (!clone.isShiftKeyDown()) {
                clone.setShiftKeyDown(true);   // something cleared it (a new order, the end of a curious moment): keep copying
            }
        }

        // --- jump: a little hop of its own, a random moment late ---
        double y = owner.getY();
        double rise = y - ownerLastY;
        if (near && ownerWasOnGround && !owner.onGround() && rise > 0.25 && rise < 0.6 && hopDelay < 0 && hopCooldown <= 0
                && !owner.isInWater() && !owner.isPassenger() && !owner.getAbilities().flying) {
            hopDelay = HOP_DELAY_MIN + clone.getRandom().nextInt(HOP_DELAY_MAX - HOP_DELAY_MIN + 1);
        }
        ownerWasOnGround = owner.onGround();
        ownerLastY = y;
        if (hopCooldown > 0) {
            hopCooldown--;
        }

        // --- swing: the owner punches or mines or places something, it swings its arm too, a moment late ---
        if (near && owner.swinging && !ownerWasSwinging && swingDelay < 0 && !clone.swinging) {
            swingDelay = 3 + clone.getRandom().nextInt(10);
        }
        ownerWasSwinging = owner.swinging;
        if (swingDelay >= 0 && --swingDelay < 0 && !clone.swinging) {
            clone.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        }
        if (hopDelay >= 0 && --hopDelay < 0) {
            clone.hop(HOP_POWER);
            hopCooldown = HOP_COOLDOWN;
        }
    }

    private void applySneak(boolean on) {
        if (on) {
            if (clone.claimSneak(this)) {
                clone.setShiftKeyDown(true);
                sneaking = true;
            }
        } else if (sneaking) {
            release();
        }
    }

    private void release() {
        sneaking = false;
        if (clone.hasSneakClaim(this)) {
            if (!clone.isCuriosityActive()) {
                clone.setShiftKeyDown(false);
            }
            clone.releaseSneak(this);
        }
    }

    @Override
    public void stop() {
        release();
        owner = null;
        wantSneak = false;
        sneakDelay = -1;
        hopDelay = -1;
        swingDelay = -1;
    }
}

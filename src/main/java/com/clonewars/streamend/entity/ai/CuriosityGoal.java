package com.clonewars.streamend.entity.ai;

import java.util.EnumSet;
import java.util.Optional;

import javax.annotation.Nullable;

import com.clonewars.streamend.ai.CloneBehavior;
import com.clonewars.streamend.ai.curiosity.CuriosityMachine;
import com.clonewars.streamend.ai.curiosity.CuriosityRng;
import com.clonewars.streamend.ai.curiosity.CuriosityStage;
import com.clonewars.streamend.ai.curiosity.CuriosityTiming;
import com.clonewars.streamend.ai.curiosity.CuriosityVariant;
import com.clonewars.streamend.ai.curiosity.GazeMath;
import com.clonewars.streamend.clone.CloneMode;
import com.clonewars.streamend.config.ServerConfig;
import com.clonewars.streamend.entity.CloneEntity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Curiosity: when nothing more important is happening, a clone may stop for something that catches its attention. It turns to it, crouches,
 * points with the ordinary arm swing (purely cosmetic: it never damages anything), looks back at its owner as if to share the discovery, looks
 * at it again, and then stands up and carries on with whatever its mode was.
 *
 * <p>The timing and variations come from {@link CuriosityMachine}; this class does the sneaking, looking and swinging, and watches for reasons to
 * stop at once: damage, a target or threat, a new order, the thing leaving or turning dangerous, the owner walking off (in follow mode), or the
 * target being outside the area the mode allows. In wander mode it first walks up to the target; in the other modes it watches from where it stands.
 */
public class CuriosityGoal extends Goal {
    private enum Phase { APPROACH, PLAY }

    private static final int INSPECT_COOLDOWN_TICKS = 2400;
    private static final double APPROACH_RANGE = 4.5;
    private static final double GAZE_TOLERANCE_DEGREES = 25.0;
    private static final double EXCITED_HOP_POWER = 0.28;

    private final CloneEntity clone;
    private final CuriosityRng rng;
    @Nullable
    private CuriosityTarget found;
    @Nullable
    private CuriosityTarget target;
    @Nullable
    private CuriosityMachine machine;
    @Nullable
    private Player observer;
    private Phase phase = Phase.PLAY;
    private int approachTicks;
    private boolean aborted;
    private int jitterBeat;
    private int jitterSide;
    private int jitterFore;
    private boolean jiggles;   // only some curious moments get the twitchy sidesteps
    private static final float JIGGLE_CHANCE = 0.6F;

    public CuriosityGoal(CloneEntity clone) {
        this.clone = clone;
        this.rng = () -> clone.getRandom().nextFloat();
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (!ServerConfig.CURIOSITY_ENABLED.get() || !clone.isCurious()) {
            return false;
        }
        if (!CloneBehavior.curiosityAllowed(clone.getMode(), clone.getTarget() != null, clone.isThreatened(), clone.isCritical(), true)) {
            return false;
        }
        if (HideBehindOwnerGoal.frightened(clone)) {
            return false;   // a creeper or lit TNT close by: no time for sightseeing
        }
        if (clone.getActivity() != CloneBehavior.Activity.MODE && clone.getActivity() != CloneBehavior.Activity.CURIOSITY) {
            return false;
        }
        long now = clone.level().getGameTime();
        if (now < clone.curiosityReadyAt() || clone.hurtTime > 0 || clone.isPassenger() || !clone.onGround() || clone.isInWater()) {
            return false;
        }
        if ((clone.tickCount / 2 + clone.getId()) % 10 != 0) {
            return false;   // once a second, staggered between clones. Goals are only polled on even ticks, so count in pairs of ticks (an odd entity id never lined up before)
        }
        Player owner = nearbyOwner();
        if (clone.getMode() == CloneMode.FOLLOW && owner == null) {
            return false;   // a follower only gets curious while its owner is around to share it with
        }
        Optional<CuriosityTarget> scanned = CuriosityScanner.scan(clone, ServerConfig.CURIOSITY_RADIUS.get(), now);
        if (scanned.isEmpty() || !withinArea(scanned.get().position())) {
            return false;
        }
        found = scanned.get();
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        return machine != null && !machine.done() && !aborted;
    }

    @Override
    public void start() {
        target = found;
        found = null;
        aborted = false;
        clone.consumeCuriosityInterrupt();   // drop a stale request (e.g. from the mode change at deploy) so it cannot end this moment at once
        approachTicks = 0;
        jitterBeat = 0;
        jiggles = clone.getRandom().nextFloat() < JIGGLE_CHANCE;
        if (target == null) {
            aborted = true;
            return;
        }
        observer = nearbyOwner();
        boolean playerNearby = observer != null;
        CuriosityVariant variant = CuriosityVariant.choose(target.dangerous(), target.novel() || target.rare(), target.moving(), playerNearby, rng);
        machine = CuriosityMachine.create(variant, playerNearby, rng);
        long now = clone.level().getGameTime();
        clone.interestMemory().markInspected(target.key(), now, INSPECT_COOLDOWN_TICKS);
        clone.interestMemory().markSeen(target.typeKey());
        clone.setCuriosityActive(true);
        phase = clone.getMode() == CloneMode.WANDER && !clone.isHolding() && !target.dangerous()
                && clone.position().distanceTo(target.position()) > APPROACH_RANGE ? Phase.APPROACH : Phase.PLAY;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (target == null || machine == null) {
            aborted = true;
            return;
        }
        if (shouldAbort()) {
            machine.interrupt();
            aborted = true;
            return;
        }
        Vec3 at = target.position();
        if (phase == Phase.APPROACH) {
            clone.getLookControl().setLookAt(at.x, at.y, at.z, 10.0F, 40.0F);
            if (clone.position().distanceTo(at) <= 3.5 || ++approachTicks > 160) {
                clone.getNavigation().stop();
                phase = Phase.PLAY;
            } else if (approachTicks % 10 == 1) {
                boolean ok = target.entity() != null
                        ? clone.getNavigation().moveTo(target.entity(), 0.9)
                        : clone.getNavigation().moveTo(at.x, at.y, at.z, 0.9);
                if (!ok) {
                    machine.interrupt();
                    aborted = true;
                }
            }
            return;
        }

        clone.getNavigation().stop();
        boolean gaze = observer != null && GazeMath.lookingToward(observer.getEyePosition().x, observer.getEyePosition().y, observer.getEyePosition().z,
                observer.getLookAngle().x, observer.getLookAngle().y, observer.getLookAngle().z, at.x, at.y, at.z, GAZE_TOLERANCE_DEGREES);
        machine.tick(gaze);
        clone.setShiftKeyDown(machine.sneaking());
        float turnSpeed = machine.slowLook() ? 4.0F : 14.0F;
        switch (machine.gaze()) {
            case TARGET -> {   // re-read every tick, so it follows a moving target
                clone.getLookControl().setLookAt(at.x, at.y, at.z, turnSpeed, 85.0F);
                turnBodyToward(at, machine.slowLook() ? 6.0F : 16.0F);   // the whole body faces it, not just the head
            }
            case PLAYER -> {
                if (observer != null) {
                    clone.getLookControl().setLookAt(observer.getX(), observer.getEyeY(), observer.getZ(), turnSpeed, 40.0F);
                }
            }
            case NONE -> { }
        }
        // In about six moments out of ten, while it studies the thing it twitches: quick, uneven sidesteps and little pauses, facing it, like it cannot keep still
        if (jiggles && machine.sneaking() && machine.gaze() == CuriosityStage.Gaze.TARGET) {
            if (--jitterBeat <= 0) {
                jitterBeat = 1 + clone.getRandom().nextInt(3);
                int roll = clone.getRandom().nextInt(8);
                jitterSide = roll < 2 ? 0 : (roll % 2 == 0 ? 1 : -1);   // now and then a stop between the jerks
                jitterFore = clone.getRandom().nextInt(3) - 1;
            }
            if (jitterSide != 0) {
                clone.getMoveControl().strafe(0.2F * jitterFore, 0.6F * jitterSide);
            } else {
                stopSliding();
            }
        } else {
            stopSliding();
        }
        if (machine.pointPulse()) {
            clone.swing(InteractionHand.MAIN_HAND);   // the ordinary arm swing; no attack, no block interaction
            if (machine.variant() == CuriosityVariant.B_EXCITED) {
                clone.hop(EXCITED_HOP_POWER);   // something rare or new: a small hop on each point
            }
        }
    }

    /** MoveControl clears the forward input when a strafe ends but leaves the sideways one set, so without this the clone keeps sliding. */
    private void stopSliding() {
        clone.setXxa(0.0F);
        clone.setZza(0.0F);
    }

    @Override
    public void stop() {
        stopSliding();
        clone.setShiftKeyDown(false);
        clone.setCuriosityActive(false);
        clone.getNavigation().stop();
        clone.setCuriosityReadyAt(clone.level().getGameTime() + CuriosityTiming.cooldownTicks(rng, ServerConfig.CURIOSITY_COOLDOWN_SECONDS.get()));
        machine = null;
        target = null;
        found = null;
        observer = null;
    }

    /** Turns the body (not only the head) toward a point, so the clone really faces what it is looking at. */
    private void turnBodyToward(Vec3 at, float maxStep) {
        double dx = at.x - clone.getX();
        double dz = at.z - clone.getZ();
        if (dx * dx + dz * dz < 1.0E-4) {
            return;
        }
        float yaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F;
        float turned = Mth.approachDegrees(clone.yBodyRot, yaw, maxStep);
        clone.yBodyRot = turned;
        clone.setYRot(turned);
    }

    /** Reasons to end the moment at once. */
    private boolean shouldAbort() {
        if (clone.consumeCuriosityInterrupt() || clone.hurtTime > 0 || clone.getTarget() != null || clone.isCritical() || clone.isThreatened()) {
            return true;
        }
        if (!clone.getMode().allowsCuriosity() || !clone.isCurious() || !ServerConfig.CURIOSITY_ENABLED.get()) {
            return true;
        }
        if (HideBehindOwnerGoal.frightened(clone)) {
            return true;   // a creeper or lit TNT came close: stop looking and go hide
        }
        if (!(clone.level() instanceof ServerLevel level) || target == null || !target.stillThere(level)) {
            return true;
        }
        Vec3 at = target.position();
        double distance = clone.position().distanceTo(at);
        if (distance > ServerConfig.CURIOSITY_RADIUS.get() + 4.0 || !withinArea(at)) {
            return true;
        }
        if (target.dangerous()) {
            // stays at a safe distance and drops it the moment it comes close or turns on the clone or its owner
            if (distance < 6.0) {
                return true;
            }
            if (target.entity() instanceof Mob mob && (mob.getTarget() == clone || (observer != null && mob.getTarget() == observer))) {
                return true;
            }
        }
        Player owner = clone.getOwnerPlayer();
        return clone.getMode() == CloneMode.FOLLOW && owner != null && clone.distanceToSqr(owner) > 12.0 * 12.0;   // the owner has walked on: catch up
    }

    /** The target must be inside the area the mode allows (the owner's surroundings, the stay spot, the wander radius). */
    private boolean withinArea(Vec3 pos) {
        double limit = switch (clone.getMode()) {
            case STAY -> ServerConfig.STAY_RADIUS.get() + 6.0;
            case WANDER -> ServerConfig.WANDER_RADIUS.get() + 4.0;
            case FOLLOW -> 14.0;
            default -> 16.0;
        };
        return clone.postPosition().distanceTo(pos) <= limit;
    }

    @Nullable
    private Player nearbyOwner() {
        Player owner = clone.getOwnerPlayer();
        return owner != null && clone.distanceToSqr(owner) <= 16.0 * 16.0 ? owner : null;
    }
}

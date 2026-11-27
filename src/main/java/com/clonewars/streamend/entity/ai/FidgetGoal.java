package com.clonewars.streamend.entity.ai;

import java.util.EnumSet;

import javax.annotation.Nullable;

import com.clonewars.streamend.ai.CloneBehavior;
import com.clonewars.streamend.ai.CloneOrders;
import com.clonewars.streamend.clone.CloneMode;
import com.clonewars.streamend.entity.CloneEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Small signs of life, so a clone that is not busy never just stands like a statue. Now and then, when nothing more important is going on:
 * <ul>
 *   <li>CIRCLE: sprint-jumps a half circle around its owner (IDLE and FOLLOW, owner close by);</li>
 *   <li>STROLL: takes a short walk within a few blocks of where it was left, looking about as it goes (IDLE; also IDLE, FOLLOW and STAY when it has
 *       stood in one place for 7 to 15 seconds).</li>
 * </ul>
 * (The jittery shuffle belongs to the curious moment, see {@link CuriosityGoal}.) It never runs while fighting, curious, holding or hurt, and any
 * more important goal (following, curiosity, combat) simply takes over.
 */
public class FidgetGoal extends Goal {
    private enum Kind { CIRCLE, STROLL }

    private static final double NEAR_OWNER = 10.0;
    private static final double FOLLOW_REST_DISTANCE = 5.0;
    private static final double SPRINT_HOP_SPEED = 0.27;
    private static final double STILL_RADIUS = 1.5;     // moving less than this counts as staying in place
    private static final int STILL_MIN_TICKS = 140;     // after 7 to 15 seconds in one place it gets restless
    private static final int STILL_MAX_TICKS = 300;

    private final CloneEntity clone;
    private Kind kind = Kind.CIRCLE;
    private long nextAt;
    private int ticksLeft;
    private int side = 1;
    private int repath;
    private int failures;
    private Vec3 stillAt = Vec3.ZERO;
    private long stillSince;
    private int stillLimit = STILL_MIN_TICKS;
    private int glanceTicks;
    @Nullable
    private Vec3 glanceAt;
    private double radius = 3.0;
    @Nullable
    private Player owner;
    @Nullable
    private Vec3 anchor;
    @Nullable
    private Vec3 pick;

    public FidgetGoal(CloneEntity clone) {
        this.clone = clone;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    private boolean calm() {
        CloneMode mode = clone.getMode();
        return (mode == CloneMode.IDLE || mode == CloneMode.FOLLOW || mode == CloneMode.STAY)
                && clone.getActivity() == CloneBehavior.Activity.MODE && !clone.isHolding() && !clone.isCuriosityActive()
                && clone.getTarget() == null && !clone.isThreatened() && !clone.isInWater() && !clone.isPassenger();
    }

    @Override
    public boolean canUse() {
        if (clone.getMode() != CloneMode.IDLE) {
            anchor = null;
        }
        long now = clone.level().getGameTime();
        if (nextAt == 0L) {
            nextAt = now + 40 + clone.getRandom().nextInt(60);
            stillSince = now;
            stillAt = clone.position();
            return false;
        }
        if (clone.position().distanceToSqr(stillAt) > STILL_RADIUS * STILL_RADIUS) {
            stillAt = clone.position();   // it moved: the stillness count starts over
            stillSince = now;
            stillLimit = STILL_MIN_TICKS + clone.getRandom().nextInt(STILL_MAX_TICKS - STILL_MIN_TICKS + 1);
        }
        boolean restless = now - stillSince >= stillLimit;
        if ((now < nextAt && !restless) || !calm() || !clone.onGround() || !clone.getNavigation().isDone()) {
            return false;
        }
        CloneMode mode = clone.getMode();
        Player candidate = clone.getOwnerPlayer();
        double distance = candidate == null ? Double.MAX_VALUE : Math.sqrt(clone.distanceToSqr(candidate));
        if (mode == CloneMode.FOLLOW && distance > FOLLOW_REST_DISTANCE && distance != Double.MAX_VALUE) {
            return false;   // the follow goal is about to walk it over
        }
        boolean near = candidate != null && !candidate.isSpectator() && distance <= NEAR_OWNER;
        boolean canCircle = near && distance >= 1.5 && mode != CloneMode.STAY;
        float roll = clone.getRandom().nextFloat();
        owner = near ? candidate : null;
        if (restless) {
            kind = Kind.STROLL;   // it has stood in one place for 7 to 15 seconds: time to wander off a little and look around
            return true;
        }
        Kind chosen = null;
        if (mode == CloneMode.IDLE) {
            chosen = canCircle && roll < 0.35F ? Kind.CIRCLE : roll < 0.80F ? Kind.STROLL : null;
        } else if (mode == CloneMode.FOLLOW) {
            chosen = canCircle && roll < 0.50F ? Kind.CIRCLE : null;
        }
        if (chosen == null) {
            nextAt = now + 100 + clone.getRandom().nextInt(200);   // nothing this time: look again later
            return false;
        }
        kind = chosen;
        return true;
    }

    @Override
    public void start() {
        failures = 0;
        repath = 0;
        side = clone.getRandom().nextBoolean() ? 1 : -1;
        pick = null;
        switch (kind) {
            case CIRCLE -> {
                ticksLeft = 80 + clone.getRandom().nextInt(80);
                radius = owner == null ? 3.0 : Mth.clamp(Math.sqrt(clone.distanceToSqr(owner)), 2.5, 4.5);
            }
            case STROLL -> {
                ticksLeft = 120;
                glanceTicks = 0;
                CloneMode mode = clone.getMode();
                double limit = mode == CloneMode.IDLE ? 5.0 : 3.5;   // a follower or a stayer only drifts a few blocks
                if (mode == CloneMode.IDLE) {
                    if (anchor == null || clone.position().distanceToSqr(anchor) > 100.0) {
                        anchor = clone.position();
                    }
                } else if (mode == CloneMode.FOLLOW && owner != null) {
                    anchor = owner.position();
                } else if (mode == CloneMode.STAY && clone.orders().stayPost() != CloneOrders.NONE) {
                    anchor = Vec3.atBottomCenterOf(BlockPos.of(clone.orders().stayPost()));
                } else {
                    anchor = clone.position();
                }
                Vec3 spot = LandRandomPos.getPos(clone, 6, 3);
                if (spot == null || spot.distanceTo(anchor) > limit) {
                    spot = LandRandomPos.getPosTowards(clone, 6, 3, anchor);
                }
                if (spot != null && spot.distanceTo(anchor) > limit + 2.0) {
                    spot = null;
                }
                if (spot == null || !clone.getNavigation().moveTo(spot.x, spot.y, spot.z, 0.7)) {
                    ticksLeft = 0;
                } else {
                    pick = spot;
                }
            }
        }
    }

    @Override
    public boolean canContinueToUse() {
        if (ticksLeft <= 0 || !calm()) {
            return false;
        }
        return switch (kind) {
            case CIRCLE -> owner != null && owner.isAlive() && owner.level() == clone.level() && clone.distanceToSqr(owner) <= 6.0 * 6.0;
            case STROLL -> !clone.getNavigation().isDone();
        };
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        ticksLeft--;
        switch (kind) {
            case CIRCLE -> {
                if (owner == null) {
                    ticksLeft = 0;
                    return;
                }
                clone.getLookControl().setLookAt(owner, 20.0F, 40.0F);
                // sprint-jumps along the circle itself (not a path to a point on it): the point to run toward is a little ahead of it on the circle
                double angle = Math.atan2(clone.getZ() - owner.getZ(), clone.getX() - owner.getX()) + side * 0.55;
                clone.sprintHop(new Vec3(owner.getX() + Math.cos(angle) * radius, clone.getY(), owner.getZ() + Math.sin(angle) * radius), SPRINT_HOP_SPEED, false);
                if (clone.horizontalCollision && ++failures >= 12) {
                    ticksLeft = 0;   // something is in the way
                }
            }
            case STROLL -> {
                if (pick != null && clone.position().distanceToSqr(pick) < 1.5 * 1.5) {
                    ticksLeft = 0;
                }
                // looks about as it ambles: a glance to one side or the other every second or two
                if (--glanceTicks <= 0) {
                    glanceTicks = 20 + clone.getRandom().nextInt(30);
                    float yaw = clone.getYRot() + (clone.getRandom().nextFloat() * 2.0F - 1.0F) * 85.0F;
                    glanceAt = clone.getEyePosition().add(Vec3.directionFromRotation(-5.0F + clone.getRandom().nextFloat() * 20.0F, yaw).scale(6.0));
                }
                if (glanceAt != null) {
                    clone.getLookControl().setLookAt(glanceAt.x, glanceAt.y, glanceAt.z, 8.0F, 20.0F);
                }
            }
        }
    }

    @Override
    public void stop() {
        stillSince = clone.level().getGameTime();   // whatever it did counts as a change: the next restless spell is 7 to 15 seconds away
        stillAt = clone.position();
        stillLimit = STILL_MIN_TICKS + clone.getRandom().nextInt(STILL_MAX_TICKS - STILL_MIN_TICKS + 1);
        glanceAt = null;
        clone.setSprinting(false);
        clone.getNavigation().stop();
        long gap = switch (kind) {
            case CIRCLE -> 300 + clone.getRandom().nextInt(400);
            case STROLL -> 160 + clone.getRandom().nextInt(300);
        };
        nextAt = clone.level().getGameTime() + gap;
        owner = null;
        pick = null;
    }
}

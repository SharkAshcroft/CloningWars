package com.clonewars.streamend.entity.ai;

import java.util.EnumSet;
import java.util.List;

import javax.annotation.Nullable;

import com.clonewars.streamend.ai.CloneBehavior;
import com.clonewars.streamend.entity.CloneEntity;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Idle looking: when a clone has nothing to do it does not stare at nothing. Every second or two it either turns its head to something nearby
 * (a player, an animal, a mob, a dropped item, anything it can see and that it has not just looked at) and keeps its eyes on it for a few
 * seconds, or glances off to a random side. This is plain looking, separate from the curious moment ({@link CuriosityGoal}): no sneaking, no
 * pointing, no stopping. It only takes control of the head, so it also works while the clone walks.
 */
public class LookAroundGoal extends Goal {
    private static final double RANGE = 12.0;
    private static final int MAX_CANDIDATES = 12;
    private static final int REMEMBERED = 3;
    private static final float GLANCE_CHANCE = 0.25F;
    private static final float FOLLOW_GAZE_CHANCE = 0.2F;   // now and then it looks where its owner is looking

    private final CloneEntity clone;
    private final int[] recent = new int[REMEMBERED];
    private int recentNext;
    private long nextAt;
    private int ticksLeft;
    @Nullable
    private Entity watched;
    @Nullable
    private Vec3 glance;

    public LookAroundGoal(CloneEntity clone) {
        this.clone = clone;
        setFlags(EnumSet.of(Flag.LOOK));
        java.util.Arrays.fill(recent, -1);
    }

    private boolean calm() {
        return clone.getActivity() == CloneBehavior.Activity.MODE && clone.getTarget() == null && !clone.isThreatened()
                && !clone.isCuriosityActive() && clone.hurtTime <= 0 && !clone.isPassenger();
    }

    @Override
    public boolean canUse() {
        long now = clone.level().getGameTime();
        if (nextAt == 0L) {
            nextAt = now + 10 + clone.getRandom().nextInt(30);
        }
        if (now < nextAt || !calm()) {
            return false;
        }
        Player ownerWatching = clone.getOwnerPlayer();
        if (ownerWatching != null && ownerWatching.isAlive() && !ownerWatching.isSpectator() && ownerWatching.level() == clone.level()
                && clone.distanceToSqr(ownerWatching) <= 10.0 * 10.0 && clone.getRandom().nextFloat() < FOLLOW_GAZE_CHANCE) {
            watched = null;   // it looks where its owner is looking
            glance = ownerWatching.getEyePosition().add(ownerWatching.getLookAngle().scale(10.0));
            ticksLeft = 25 + clone.getRandom().nextInt(35);
            return true;
        }
        Entity pick = clone.getRandom().nextFloat() < GLANCE_CHANCE ? null : pickEntity();
        if (pick != null) {
            watched = pick;
            glance = null;
            ticksLeft = 40 + clone.getRandom().nextInt(60);
        } else {
            watched = null;
            float yaw = clone.getYRot() + (clone.getRandom().nextFloat() * 2.0F - 1.0F) * 80.0F;
            float pitch = -8.0F + clone.getRandom().nextFloat() * 22.0F;
            glance = clone.getEyePosition().add(Vec3.directionFromRotation(pitch, yaw).scale(6.0));
            ticksLeft = 16 + clone.getRandom().nextInt(30);
        }
        return true;
    }

    /** A visible, living-or-dropped thing nearby, weighted toward players and things that move, skipping the last few it looked at. */
    @Nullable
    private Entity pickEntity() {
        List<Entity> found = clone.level().getEntities(clone, clone.getBoundingBox().inflate(RANGE, RANGE / 2.0, RANGE),
                e -> e.isAlive() && !e.isSpectator() && !e.isInvisible() && (e instanceof LivingEntity || e instanceof ItemEntity));
        Entity best = null;
        double bestWeight = 0.0;
        int checked = 0;
        for (Entity e : found) {
            if (checked >= MAX_CANDIDATES) {
                break;
            }
            if (clone.distanceToSqr(e) > RANGE * RANGE || !clone.hasLineOfSight(e)) {
                continue;
            }
            checked++;
            double weight = e instanceof Player ? 3.0 : e.getDeltaMovement().horizontalDistanceSqr() > 0.002 ? 2.0 : 1.0;
            weight *= 0.5 + clone.getRandom().nextDouble();
            if (wasRecent(e.getId())) {
                weight *= 0.1;   // it only goes back to the same thing when nothing else is around
            }
            if (weight > bestWeight) {
                bestWeight = weight;
                best = e;
            }
        }
        return best;
    }

    private boolean wasRecent(int id) {
        for (int r : recent) {
            if (r == id) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean canContinueToUse() {
        if (ticksLeft <= 0 || !calm()) {
            return false;
        }
        return watched == null || (watched.isAlive() && clone.distanceToSqr(watched) <= (RANGE + 3.0) * (RANGE + 3.0));
    }

    @Override
    public void start() {
        if (watched != null) {
            recent[recentNext] = watched.getId();
            recentNext = (recentNext + 1) % REMEMBERED;
        }
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        ticksLeft--;
        if (watched != null) {
            Vec3 at = watched instanceof LivingEntity living ? living.getEyePosition() : watched.position().add(0.0, watched.getBbHeight() * 0.5, 0.0);
            clone.getLookControl().setLookAt(at.x, at.y, at.z, 12.0F, 30.0F);   // re-read every tick, so it follows a moving thing
        } else if (glance != null) {
            clone.getLookControl().setLookAt(glance.x, glance.y, glance.z, 8.0F, 20.0F);
        }
    }

    @Override
    public void stop() {
        watched = null;
        glance = null;
        nextAt = clone.level().getGameTime() + 20 + clone.getRandom().nextInt(50);   // a second or two to a few seconds until the next look
    }
}

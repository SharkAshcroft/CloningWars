package com.clonewars.streamend.entity.ai;

import java.util.EnumSet;

import javax.annotation.Nullable;

import com.clonewars.streamend.ai.CloneBehavior;
import com.clonewars.streamend.ai.CloneOrders;
import com.clonewars.streamend.ai.StuckTracker;
import com.clonewars.streamend.ai.UnreachableMemory;
import com.clonewars.streamend.clone.CloneMode;
import com.clonewars.streamend.config.ServerConfig;
import com.clonewars.streamend.entity.CloneEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.phys.Vec3;

/**
 * WANDER mode: strolls to random spots on dry land within {@code wanderRadius} of where it was set, resting between strolls. If it has drifted
 * out of the radius it heads back toward the origin. A spot it could not reach is not picked again for 30 seconds.
 */
public class WanderGoal extends Goal {
    private final CloneEntity clone;
    private int cooldown = 40;
    @Nullable
    private Vec3 destination;
    private boolean failedStart;
    private final StuckTracker stuck = new StuckTracker(0.3, 50);
    private final UnreachableMemory<Long> unreachable = new UnreachableMemory<>(16);

    public WanderGoal(CloneEntity clone) {
        this.clone = clone;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    private boolean active() {
        return clone.getMode() == CloneMode.WANDER && clone.getActivity() == CloneBehavior.Activity.MODE && !clone.isHolding();
    }

    private Vec3 origin() {
        long origin = clone.orders().wanderOrigin();
        return origin == CloneOrders.NONE ? clone.position() : Vec3.atBottomCenterOf(BlockPos.of(origin));
    }

    @Override
    public boolean canUse() {
        if (!active()) {
            return false;
        }
        if (cooldown > 0) {
            cooldown--;
            return false;
        }
        double radius = ServerConfig.WANDER_RADIUS.get();
        Vec3 origin = origin();
        Vec3 pick = clone.position().distanceTo(origin) > radius
                ? LandRandomPos.getPosTowards(clone, 10, 6, origin)
                : LandRandomPos.getPos(clone, 10, 6);
        if (pick == null || pick.distanceTo(origin) > radius * 1.2
                || unreachable.isBlocked(BlockPos.containing(pick).asLong(), clone.level().getGameTime())) {
            cooldown = 20;
            return false;
        }
        destination = pick;
        return true;
    }

    @Override
    public void start() {
        failedStart = destination == null || !clone.getNavigation().moveTo(destination.x, destination.y, destination.z, 0.8);
        if (failedStart && destination != null) {
            unreachable.fail(BlockPos.containing(destination).asLong(), clone.level().getGameTime(), 600);
        }
        stuck.reset();
    }

    @Override
    public boolean canContinueToUse() {
        return active() && !failedStart && !clone.getNavigation().isDone();
    }

    @Override
    public void tick() {
        if (destination != null && stuck.update(clone.getX(), clone.getY(), clone.getZ(), true)) {
            unreachable.fail(BlockPos.containing(destination).asLong(), clone.level().getGameTime(), 600);
            clone.getNavigation().stop();
        }
    }

    @Override
    public void stop() {
        cooldown = 40 + clone.getRandom().nextInt(120);   // a rest between strolls
        destination = null;
        failedStart = false;
        stuck.reset();
    }
}

package com.clonewars.streamend.entity.ai;

import java.util.EnumSet;

import com.clonewars.streamend.ai.CloneBehavior;
import com.clonewars.streamend.ai.CloneOrders;
import com.clonewars.streamend.ai.StuckTracker;
import com.clonewars.streamend.clone.CloneMode;
import com.clonewars.streamend.config.ServerConfig;
import com.clonewars.streamend.entity.CloneEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

/** STAY mode: remain at the spot it was given. If pushed (or after looking at something) more than {@code stayRadius} away, it walks back. */
public class StayGoal extends Goal {
    private final CloneEntity clone;
    private int repath;
    private long giveUpUntil;
    private final StuckTracker stuck = new StuckTracker(0.3, 60);

    public StayGoal(CloneEntity clone) {
        this.clone = clone;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    private boolean active() {
        return clone.getMode() == CloneMode.STAY && clone.getActivity() == CloneBehavior.Activity.MODE && !clone.isHolding()
                && clone.orders().stayPost() != CloneOrders.NONE && clone.level().getGameTime() >= giveUpUntil;
    }

    private Vec3 post() {
        return Vec3.atBottomCenterOf(BlockPos.of(clone.orders().stayPost()));
    }

    @Override
    public boolean canUse() {
        double radius = ServerConfig.STAY_RADIUS.get();
        return active() && clone.position().distanceToSqr(post()) > radius * radius;
    }

    @Override
    public boolean canContinueToUse() {
        return active() && clone.position().distanceToSqr(post()) > 1.5 * 1.5;
    }

    @Override
    public void start() {
        repath = 0;
        stuck.reset();
    }

    @Override
    public void stop() {
        clone.getNavigation().stop();
    }

    @Override
    public void tick() {
        Vec3 post = post();
        if (--repath <= 0) {
            repath = 20;
            if (!clone.getNavigation().moveTo(post.x, post.y, post.z, 1.0)) {
                giveUpUntil = clone.level().getGameTime() + 400;
                clone.getNavigation().stop();
                return;
            }
        }
        if (stuck.update(clone.getX(), clone.getY(), clone.getZ(), !clone.getNavigation().isDone())) {
            giveUpUntil = clone.level().getGameTime() + 400;
            clone.getNavigation().stop();
        }
    }
}

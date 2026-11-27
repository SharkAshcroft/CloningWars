package com.clonewars.streamend.entity.ai;

import java.util.EnumSet;

import com.clonewars.streamend.ai.CloneBehavior;
import com.clonewars.streamend.ai.CloneOrders;
import com.clonewars.streamend.ai.StuckTracker;
import com.clonewars.streamend.clone.CloneMode;
import com.clonewars.streamend.entity.CloneEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

/** GUARD mode: hold the guard post. After a fight (or if pushed away) the clone walks back to it. Fighting itself is handled by targeting and combat. */
public class GuardGoal extends Goal {
    private final CloneEntity clone;
    private int repath;
    private long giveUpUntil;
    private final StuckTracker stuck = new StuckTracker(0.3, 60);

    public GuardGoal(CloneEntity clone) {
        this.clone = clone;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    private boolean active() {
        return clone.getMode() == CloneMode.GUARD && clone.getActivity() == CloneBehavior.Activity.MODE && !clone.isHolding()
                && clone.orders().guardPost() != CloneOrders.NONE && clone.level().getGameTime() >= giveUpUntil;
    }

    private Vec3 post() {
        return Vec3.atBottomCenterOf(BlockPos.of(clone.orders().guardPost()));
    }

    @Override
    public boolean canUse() {
        return active() && clone.position().distanceToSqr(post()) > 3.5 * 3.5;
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
                giveUp();
                return;
            }
        }
        if (stuck.update(clone.getX(), clone.getY(), clone.getZ(), !clone.getNavigation().isDone())) {
            giveUp();
        }
    }

    /** The post cannot be reached from here: stand where it is for a while instead of pushing at it. */
    private void giveUp() {
        giveUpUntil = clone.level().getGameTime() + 400;
        clone.getNavigation().stop();
    }
}

package com.clonewars.streamend.entity.ai;

import java.util.EnumSet;

import com.clonewars.streamend.ai.CloneBehavior;
import com.clonewars.streamend.entity.CloneEntity;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Self-preservation: a badly hurt clone that is in trouble drops its target and runs, to its owner if it can, otherwise away from whatever
 * hit it. This beats every other behaviour, including a hold order and patrolling.
 */
public class CloneRetreatGoal extends Goal {
    private final CloneEntity clone;
    private int repath;

    public CloneRetreatGoal(CloneEntity clone) {
        this.clone = clone;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        return clone.getActivity() == CloneBehavior.Activity.RETREAT;
    }

    @Override
    public boolean canContinueToUse() {
        return clone.getActivity() == CloneBehavior.Activity.RETREAT;
    }

    @Override
    public void start() {
        clone.setTarget(null);
        clone.getNavigation().stop();
        clone.setShiftKeyDown(false);
        repath = 0;
    }

    @Override
    public void tick() {
        if (--repath > 0) {
            return;
        }
        repath = 10;
        Player owner = clone.getOwnerPlayer();
        if (owner != null && clone.distanceToSqr(owner) > 9.0) {
            clone.getNavigation().moveTo(owner, 1.4);
            return;
        }
        LivingEntity threat = clone.getLastHurtByMob();
        Vec3 from = threat != null ? threat.position() : clone.position();
        Vec3 away = DefaultRandomPos.getPosAway(clone, 14, 7, from);
        if (away != null) {
            clone.getNavigation().moveTo(away.x, away.y, away.z, 1.4);
        }
    }
}

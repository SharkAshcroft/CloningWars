package com.clonewars.streamend.entity.ai;

import java.util.EnumSet;
import java.util.Optional;

import com.clonewars.streamend.ai.CloneBehavior;
import com.clonewars.streamend.ai.StuckTracker;
import com.clonewars.streamend.clone.CloneManager;
import com.clonewars.streamend.clone.CloneMode;
import com.clonewars.streamend.clone.Notifier;
import com.clonewars.streamend.clone.storage.CloneStorage;
import com.clonewars.streamend.clone.storage.StorageResult;
import com.clonewars.streamend.entity.CloneEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

/**
 * RETURN mode: walk back to the home tank and go in. Unlike the recall command this really walks. When it arrives it is put into the tank
 * by the normal store rules; if the tank is gone, full or unreachable it tells the owner and goes back to following.
 */
public class ReturnHomeGoal extends Goal {
    private static final double ARRIVAL_DISTANCE = 3.5;

    private final CloneEntity clone;
    private int repath;
    private int stuckCount;
    private final StuckTracker stuck = new StuckTracker(0.3, 80);

    public ReturnHomeGoal(CloneEntity clone) {
        this.clone = clone;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    private boolean active() {
        return clone.getMode() == CloneMode.RETURN && clone.getActivity() == CloneBehavior.Activity.RETURNING && !clone.isHolding();
    }

    @Override
    public boolean canUse() {
        return active();
    }

    @Override
    public boolean canContinueToUse() {
        return active();
    }

    @Override
    public void start() {
        repath = 0;
        stuckCount = 0;
        stuck.reset();
    }

    @Override
    public void stop() {
        clone.getNavigation().stop();
    }

    @Override
    public void tick() {
        Optional<BlockPos> home = CloneStorage.homePosition(clone);
        if (home.isEmpty()) {
            giveUp("message.clonewars.clone.return_no_home");
            return;
        }
        BlockPos tank = home.get();
        Vec3 centre = new Vec3(tank.getX() + 1.0, tank.getY() + 0.5, tank.getZ() + 1.0);
        if (clone.position().distanceTo(centre) <= ARRIVAL_DISTANCE) {
            StorageResult result = CloneStorage.storeAtHome(clone);
            if (result != StorageResult.OK) {
                giveUp(result.translationKey());
            }
            return;   // on success this entity is already gone
        }
        if (--repath <= 0) {
            repath = 20;
            clone.getNavigation().moveTo(tank.getX() + 1.0, tank.getY(), tank.getZ() + 1.0, 1.1);
        }
        if (stuck.update(clone.getX(), clone.getY(), clone.getZ(), !clone.getNavigation().isDone())) {
            if (++stuckCount >= 3) {
                giveUp("message.clonewars.clone.return_blocked");
            } else {
                repath = 0;
            }
        }
    }

    private void giveUp(String messageKey) {
        if (clone.getServer() != null) {
            Notifier.tell(clone.getServer(), clone.getOwnerId(), messageKey);
            Notifier.tell(clone.getServer(), clone.getOwnerId(), "message.clonewars.clone.return_failed", clone.getName().getString());
        }
        CloneManager.applyMode(clone, CloneMode.FOLLOW);
    }
}

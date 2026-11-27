package com.clonewars.streamend.entity.ai;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;

import javax.annotation.Nullable;

import com.clonewars.streamend.ai.CloneBehavior;
import com.clonewars.streamend.ai.StuckTracker;
import com.clonewars.streamend.ai.UnreachableMemory;
import com.clonewars.streamend.clone.CloneMode;
import com.clonewars.streamend.config.ServerConfig;
import com.clonewars.streamend.entity.CloneEntity;

import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

/**
 * PICKUP mode: collect dropped items within {@code pickupRadius} into the clone's own inventory (never the owner's). Skips items still in
 * their pickup delay, brand new drops, items it has no room for, and items it could not reach lately. When nothing is left it just follows.
 */
public class PickupGoal extends Goal {
    private final CloneEntity clone;
    @Nullable
    private ItemEntity item;
    private int repath;
    private final StuckTracker stuck = new StuckTracker(0.3, 60);
    private final UnreachableMemory<Integer> unreachable = new UnreachableMemory<>(16);

    public PickupGoal(CloneEntity clone) {
        this.clone = clone;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    private boolean active() {
        return clone.getMode() == CloneMode.PICKUP && clone.getActivity() == CloneBehavior.Activity.MODE && !clone.isHolding()
                && ServerConfig.PICKUP_ENABLED.get();
    }

    @Override
    public boolean canUse() {
        if (!active() || (clone.tickCount / 2 + clone.getId()) % 5 != 0) {
            return false;
        }
        int radius = ServerConfig.PICKUP_RADIUS.get();
        long now = clone.level().getGameTime();
        Player owner = clone.getOwnerPlayer();
        AABB box = clone.getBoundingBox().inflate(radius, 2.0, radius);
        List<ItemEntity> items = clone.level().getEntitiesOfClass(ItemEntity.class, box, i -> usable(i, owner, now));
        item = items.stream().min(Comparator.comparingDouble(clone::distanceToSqr)).orElse(null);
        return item != null;
    }

    private boolean usable(ItemEntity candidate, @Nullable Player owner, long now) {
        return candidate.isAlive() && !candidate.hasPickUpDelay() && candidate.tickCount > 40
                && !unreachable.isBlocked(candidate.getId(), now)
                && clone.getInventory().canAddItem(candidate.getItem())
                && (owner == null || candidate.distanceToSqr(owner) <= 32.0 * 32.0);
    }

    @Override
    public boolean canContinueToUse() {
        return active() && item != null && item.isAlive();
    }

    @Override
    public void start() {
        repath = 0;
        stuck.reset();
    }

    @Override
    public void stop() {
        item = null;
        clone.getNavigation().stop();
    }

    @Override
    public void tick() {
        if (item == null) {
            return;
        }
        if (clone.distanceToSqr(item) < 1.5 * 1.5) {
            pickUp(item);
            item = null;
            return;
        }
        if (--repath <= 0) {
            repath = 10;
            if (!clone.getNavigation().moveTo(item, 1.1)) {
                unreachable.fail(item.getId(), clone.level().getGameTime(), 600);
                item = null;
                return;
            }
        }
        if (stuck.update(clone.getX(), clone.getY(), clone.getZ(), !clone.getNavigation().isDone())) {
            unreachable.fail(item.getId(), clone.level().getGameTime(), 600);
            item = null;
        }
    }

    private void pickUp(ItemEntity target) {
        ItemStack stack = target.getItem();
        int before = stack.getCount();
        ItemStack rest = clone.getInventory().addItem(stack.copy());
        int taken = before - rest.getCount();
        if (taken > 0) {
            clone.take(target, taken);
        }
        if (rest.isEmpty()) {
            target.discard();
        } else {
            target.setItem(rest);
        }
    }
}

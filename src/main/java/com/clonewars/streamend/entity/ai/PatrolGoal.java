package com.clonewars.streamend.entity.ai;

import java.util.EnumSet;

import com.clonewars.streamend.ai.CloneBehavior;
import com.clonewars.streamend.ai.CloneOrders;
import com.clonewars.streamend.ai.StuckTracker;
import com.clonewars.streamend.ai.UnreachableMemory;
import com.clonewars.streamend.clone.CloneMode;
import com.clonewars.streamend.entity.CloneEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

/**
 * PATROL mode: walk between the saved waypoints in order, pausing a moment at each. A waypoint that cannot be reached (no path, or the clone
 * gets stuck) is skipped and not retried for half a minute, so the clone never keeps pushing at an impossible one.
 */
public class PatrolGoal extends Goal {
    private static final double ARRIVAL = 2.5;

    private final CloneEntity clone;
    private int pause;
    private int repath;
    private final StuckTracker stuck = new StuckTracker(0.3, 60);
    private final UnreachableMemory<Long> unreachable = new UnreachableMemory<>(CloneOrders.MAX_WAYPOINTS);

    public PatrolGoal(CloneEntity clone) {
        this.clone = clone;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    private boolean active() {
        return clone.getMode() == CloneMode.PATROL && clone.getActivity() == CloneBehavior.Activity.MODE && !clone.isHolding()
                && clone.orders().waypointCount() >= 2;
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
        pause = 0;
        repath = 0;
        stuck.reset();
    }

    @Override
    public void stop() {
        clone.getNavigation().stop();
    }

    @Override
    public void tick() {
        if (pause > 0) {
            pause--;
            return;
        }
        CloneOrders orders = clone.orders();
        long waypoint = orders.currentWaypoint();
        if (waypoint == CloneOrders.NONE) {
            return;
        }
        long now = clone.level().getGameTime();
        if (unreachable.isBlocked(waypoint, now)) {
            orders.advance();
            pause = 20;   // a short breather so a patrol with every waypoint blocked does not spin
            return;
        }
        Vec3 centre = Vec3.atBottomCenterOf(BlockPos.of(waypoint));
        if (clone.position().distanceToSqr(centre) < ARRIVAL * ARRIVAL) {
            orders.advance();
            pause = 40 + clone.getRandom().nextInt(41);
            clone.getNavigation().stop();
            stuck.reset();
            return;
        }
        if (--repath <= 0) {
            repath = 20;
            if (!clone.getNavigation().moveTo(centre.x, centre.y, centre.z, 0.9)) {
                skip(orders, waypoint, now);
                return;
            }
        }
        if (stuck.update(clone.getX(), clone.getY(), clone.getZ(), !clone.getNavigation().isDone())) {
            skip(orders, waypoint, now);
        }
    }

    private void skip(CloneOrders orders, long waypoint, long now) {
        unreachable.fail(waypoint, now, 600);
        orders.advance();
        clone.getNavigation().stop();
        pause = 20;
        stuck.reset();
    }
}

package com.clonewars.streamend.entity.ai;

import java.util.EnumSet;
import java.util.Optional;

import javax.annotation.Nullable;

import com.clonewars.streamend.ai.CloneBehavior;
import com.clonewars.streamend.ai.StuckTracker;
import com.clonewars.streamend.ai.TeleportGovernor;
import com.clonewars.streamend.clone.CloneMode;
import com.clonewars.streamend.clone.storage.CloneBodies;
import com.clonewars.streamend.config.ServerConfig;
import com.clonewars.streamend.entity.CloneEntity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Stays near the owner in the owner-following modes (FOLLOW, DEFEND, HUNT, PICKUP), each with its own comfortable distance. It walks with
 * normal pathfinding and only teleports when that clearly is not working: the owner is far away, the path keeps failing, or the clone is
 * stuck. Teleporting is capped by a {@link TeleportGovernor} (a gap between jumps and a limit per minute) so it can never become a loop,
 * and only lands on a safe spot.
 *
 * <p>The following is loose: instead of walking straight at the owner like a train car, the clone aims for a point a little off to one side of
 * them, and that point drifts slowly (the side now and then changes), so it trails along beside and behind rather than exactly in line.
 */
public class FollowOwnerCloneGoal extends Goal {
    private static final double TELEPORT_DISTANCE = 24.0;
    private static final int REPATH_TICKS = 10;
    private static final int STUCK_TICKS = 100;
    private static final int PATH_FAILURES_BEFORE_TELEPORT = 5;
    private static final double SPRINT_HOP_SPEED = 0.32;
    private static final double SIDE_OFFSET = 2.0;     // how far off to the side it trails, on average
    private static final double SIDE_DRIFT = 1.1;      // how far that wanders either way

    private final CloneEntity clone;
    private final double speed;
    @Nullable
    private Player owner;
    private int repath;
    private int pathFailures;
    private final StuckTracker stuck = new StuckTracker(0.4, STUCK_TICKS);
    private final TeleportGovernor governor = new TeleportGovernor(100, 3, 1200);
    private boolean catchingUp;   // far behind: sprint-jumps until it is close again
    private int side = 1;
    private int sideTimer;
    private final double phase;

    public FollowOwnerCloneGoal(CloneEntity clone, double speed) {
        this.clone = clone;
        this.speed = speed;
        this.phase = clone.getRandom().nextDouble() * Math.PI * 2.0;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    private double startDistance() {
        return switch (clone.getMode()) {
            case DEFEND -> 5.0;
            case HUNT -> 12.0;
            case PICKUP -> 10.0;
            default -> 6.0;
        };
    }

    private double stopDistance() {
        return switch (clone.getMode()) {
            case DEFEND -> 2.5;
            case HUNT -> 6.0;
            case PICKUP -> 5.0;
            default -> 3.0;
        };
    }

    private boolean active() {
        return clone.getMode().followsOwner() && clone.getActivity() == CloneBehavior.Activity.MODE && !clone.isHolding();
    }

    @Override
    public boolean canUse() {
        if (!active()) {
            return false;
        }
        Player candidate = clone.getOwnerPlayer();
        if (candidate == null || candidate.isSpectator() || !candidate.isAlive()) {
            return false;
        }
        double start = startDistance();
        if (clone.distanceToSqr(candidate) < start * start) {
            return false;
        }
        owner = candidate;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        double stop = stopDistance();
        return active() && owner != null && owner.isAlive() && !owner.isSpectator() && owner.level() == clone.level()
                && clone.distanceToSqr(owner) > stop * stop;
    }

    @Override
    public void start() {
        repath = 0;
        pathFailures = 0;
        stuck.reset();
        catchingUp = false;
        pickSide();
    }

    private void pickSide() {
        side = clone.getRandom().nextBoolean() ? 1 : -1;
        sideTimer = 30 + clone.getRandom().nextInt(60);   // counted in repaths (every 10 ticks): stays on one side for 15 to 45 seconds
    }

    /**
     * A point beside the owner rather than on them: perpendicular to the line from the clone to the owner, pulled a little toward the clone,
     * with a slowly wandering distance. Null when the clone is right on top of the owner.
     */
    @Nullable
    private Vec3 looseSpot() {
        double dx = owner.getX() - clone.getX();
        double dz = owner.getZ() - clone.getZ();
        double length = Math.sqrt(dx * dx + dz * dz);
        if (length < 1.0E-3) {
            return null;
        }
        double nx = dx / length;
        double nz = dz / length;
        long t = clone.level().getGameTime();
        double wander = Math.sin(t * 0.035 + phase) * 0.7 + Math.sin(t * 0.017 + phase * 1.7) * 0.3;
        double scale = clone.getMode() == CloneMode.DEFEND ? 0.5 : 1.0;   // a defender stays tighter on its owner
        double lateral = side * (SIDE_OFFSET + SIDE_DRIFT * wander) * scale;
        return new Vec3(owner.getX() - nx * 0.8 - nz * lateral, owner.getY(), owner.getZ() - nz * 0.8 + nx * lateral);
    }

    @Override
    public void stop() {
        clone.setSprinting(false);
        catchingUp = false;
        owner = null;
        clone.getNavigation().stop();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (owner == null) {
            return;
        }
        CloneMode mode = clone.getMode();
        if (mode == CloneMode.FOLLOW || mode == CloneMode.DEFEND) {
            clone.getLookControl().setLookAt(owner, 10.0F, (float) clone.getMaxHeadXRot());
        }
        double gap = clone.distanceToSqr(owner);
        if (!catchingUp && gap > 12.0 * 12.0) {
            catchingUp = true;
        } else if (catchingUp && gap < 7.0 * 7.0) {
            catchingUp = false;
        }
        clone.setSprinting(catchingUp || (owner.isSprinting() && gap > 3.0 * 3.0));   // it sprints along when its owner does
        if (catchingUp) {
            clone.sprintHop(owner.position(), SPRINT_HOP_SPEED, true);   // bunny-hops after the owner when left far behind
        }
        boolean stuckNow = stuck.update(clone.getX(), clone.getY(), clone.getZ(), !clone.getNavigation().isDone());
        if (--repath > 0 && !stuckNow) {
            return;
        }
        repath = REPATH_TICKS;
        boolean tooFar = clone.distanceToSqr(owner) > TELEPORT_DISTANCE * TELEPORT_DISTANCE;
        if ((tooFar || stuckNow || pathFailures >= PATH_FAILURES_BEFORE_TELEPORT) && tryTeleport()) {
            return;
        }
        double hurry = catchingUp ? 1.3 : 1.0;   // catch up at a jog when left far behind
        if (--sideTimer <= 0) {
            pickSide();
        }
        double pace = speed * hurry * (1.0 + 0.06 * Math.sin(clone.level().getGameTime() * 0.05 + phase));   // a slightly uneven pace
        Vec3 spot = looseSpot();
        boolean ok = (spot != null && clone.getNavigation().moveTo(spot.x, spot.y, spot.z, pace)) || clone.getNavigation().moveTo(owner, pace);
        pathFailures = ok ? 0 : pathFailures + 1;
    }

    private boolean tryTeleport() {
        if (owner == null || !ServerConfig.ALLOW_TELEPORT_RECOVERY.get() || !(clone.level() instanceof ServerLevel level) || !owner.onGround()) {
            return false;
        }
        long now = level.getGameTime();
        if (!governor.canTeleport(now)) {
            return false;
        }
        Optional<Vec3> spot = CloneBodies.findNear(level, owner.blockPosition(), 2);
        if (spot.isEmpty()) {
            return false;
        }
        clone.getNavigation().stop();
        clone.teleportTo(spot.get().x, spot.get().y, spot.get().z);
        clone.fallDistance = 0.0F;
        governor.record(now);
        pathFailures = 0;
        stuck.reset();
        return true;
    }
}

package com.clonewars.streamend.entity.ai;

import java.util.EnumSet;

import javax.annotation.Nullable;

import com.clonewars.streamend.ai.CloneBehavior;
import com.clonewars.streamend.entity.CloneEntity;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.MinecartTNT;
import net.minecraft.world.phys.Vec3;

/**
 * Getting scared: when a creeper or a lit TNT comes close, a clone that is following its owner does not just keep trotting along, it ducks behind
 * them. It goes to the spot on the far side of the owner (away from the danger), crouches there and keeps its eyes on the thing. A moment after
 * the danger is gone (or far enough away) it stands up and carries on. It never fights the thing: this is only a reaction.
 */
public class HideBehindOwnerGoal extends Goal {
    /** The danger this close sets it off. */
    public static final double START_DISTANCE = 8.0;
    private static final double KEEP_DISTANCE = 11.0;
    private static final double BEHIND_OWNER = 1.7;
    private static final double MAX_OWNER_DISTANCE = 24.0;
    private static final int LINGER_TICKS = 30;
    private static final int REPATH_TICKS = 5;
    private static final int FAILURES_BEFORE_GIVING_UP = 6;

    private final CloneEntity clone;
    @Nullable
    private Player owner;
    @Nullable
    private Entity danger;
    private int linger;
    private int repath;
    private int failures;
    private long giveUpUntil;

    public HideBehindOwnerGoal(CloneEntity clone) {
        this.clone = clone;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    /** The nearest creeper or lit TNT (primed block or TNT minecart) within {@code range} of the clone, or null. */
    @Nullable
    public static Entity nearestDanger(CloneEntity clone, double range) {
        var box = clone.getBoundingBox().inflate(range);
        Entity best = null;
        double bestDistance = range * range;
        for (Creeper creeper : clone.level().getEntitiesOfClass(Creeper.class, box, Entity::isAlive)) {
            double d = clone.distanceToSqr(creeper);
            if (d <= bestDistance) {
                best = creeper;
                bestDistance = d;
            }
        }
        for (PrimedTnt tnt : clone.level().getEntitiesOfClass(PrimedTnt.class, box, Entity::isAlive)) {
            double d = clone.distanceToSqr(tnt);
            if (d <= bestDistance) {
                best = tnt;
                bestDistance = d;
            }
        }
        for (MinecartTNT cart : clone.level().getEntitiesOfClass(MinecartTNT.class, box, c -> c.isAlive() && c.isPrimed())) {
            double d = clone.distanceToSqr(cart);
            if (d <= bestDistance) {
                best = cart;
                bestDistance = d;
            }
        }
        return best;
    }

    /** Whether a clone in an owner-following mode would be frightened right now (curiosity uses this to let go of a cautious look). */
    public static boolean frightened(CloneEntity clone) {
        return clone.getMode().followsOwner() && nearestDanger(clone, START_DISTANCE) != null;
    }

    private boolean active() {
        return clone.getMode().followsOwner() && clone.getActivity() == CloneBehavior.Activity.MODE && !clone.isHolding()
                && !clone.isPassenger() && !clone.isInWater();
    }

    private boolean ownerUsable(@Nullable Player candidate) {
        return candidate != null && candidate.isAlive() && !candidate.isSpectator() && candidate.level() == clone.level()
                && clone.distanceToSqr(candidate) <= MAX_OWNER_DISTANCE * MAX_OWNER_DISTANCE;
    }

    @Override
    public boolean canUse() {
        if (!active() || clone.tickCount % 4 != 0 || clone.level().getGameTime() < giveUpUntil) {
            return false;
        }
        Player candidate = clone.getOwnerPlayer();
        if (!ownerUsable(candidate)) {
            return false;
        }
        Entity found = nearestDanger(clone, START_DISTANCE);
        if (found == null) {
            return false;
        }
        owner = candidate;
        danger = found;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        if (!active() || !ownerUsable(owner) || failures >= FAILURES_BEFORE_GIVING_UP) {
            return false;
        }
        if (danger != null && danger.isAlive() && clone.distanceToSqr(danger) <= KEEP_DISTANCE * KEEP_DISTANCE) {
            linger = LINGER_TICKS;
            return true;
        }
        return linger > 0;   // peeks out a moment later, not the very second it is safe
    }

    @Override
    public void start() {
        linger = LINGER_TICKS;
        repath = 0;
        failures = 0;
        clone.takeSneak(this);
        clone.requestCuriosityInterrupt();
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
        if (danger != null && (!danger.isAlive() || clone.distanceToSqr(danger) > KEEP_DISTANCE * KEEP_DISTANCE)) {
            danger = null;
        }
        if (danger == null) {
            Entity again = nearestDanger(clone, KEEP_DISTANCE);   // maybe another one is close
            if (again != null) {
                danger = again;
            } else {
                --linger;
            }
        }
        Vec3 watch = danger != null ? danger.position().add(0.0, danger.getBbHeight() * 0.6, 0.0) : null;
        if (watch != null) {
            clone.getLookControl().setLookAt(watch.x, watch.y, watch.z, 30.0F, 40.0F);
        }
        Vec3 spot = hideSpot();
        double distance = clone.position().distanceTo(spot);
        if (distance > 0.9) {
            clone.setShiftKeyDown(false);   // runs there upright, ducks once it is behind
            if (--repath <= 0) {
                repath = REPATH_TICKS;
                boolean ok = clone.getNavigation().moveTo(spot.x, spot.y, spot.z, 1.3);
                failures = ok ? 0 : failures + 1;
            }
        } else {
            clone.getNavigation().stop();
            clone.setShiftKeyDown(true);
            failures = 0;
        }
    }

    /** On the far side of the owner from the danger (or just behind them if the danger has gone). */
    private Vec3 hideSpot() {
        Vec3 ownerPos = owner.position();
        double dx;
        double dz;
        if (danger != null) {
            dx = ownerPos.x - danger.getX();
            dz = ownerPos.z - danger.getZ();
        } else {
            dx = ownerPos.x - clone.getX();
            dz = ownerPos.z - clone.getZ();
        }
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1.0E-3) {
            dx = -Math.sin(Math.toRadians(owner.getYRot()));
            dz = Math.cos(Math.toRadians(owner.getYRot()));
            len = 1.0;
        }
        return new Vec3(ownerPos.x + dx / len * BEHIND_OWNER, ownerPos.y, ownerPos.z + dz / len * BEHIND_OWNER);
    }

    @Override
    public void stop() {
        if (failures >= FAILURES_BEFORE_GIVING_UP) {
            giveUpUntil = clone.level().getGameTime() + 200;   // cannot get behind them (a wall, say): leave it for a while
        }
        clone.getNavigation().stop();
        if (clone.hasSneakClaim(this)) {
            if (!clone.isCuriosityActive()) {
                clone.setShiftKeyDown(false);
            }
            clone.releaseSneak(this);
        }
        owner = null;
        danger = null;
        linger = 0;
    }
}

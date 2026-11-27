package com.clonewars.streamend.entity.ai;

import java.util.EnumSet;

import javax.annotation.Nullable;

import com.clonewars.streamend.ai.CloneBehavior;
import com.clonewars.streamend.entity.CloneEntity;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.vehicle.MinecartTNT;
import net.minecraft.world.phys.Vec3;

/**
 * Staying alive in a fight: when something is about to blow up (a creeper that is swelling or has been lit, a lit TNT block or TNT minecart, or in
 * a fight a creeper that has got too close) the clone stops whatever it is doing, including attacking, and sprint-jumps away from it until it is
 * clear of the blast. This beats everything but swimming. A follower that is not fighting does not run: it ducks behind its owner instead
 * ({@link HideBehindOwnerGoal}).
 */
public class AvoidBlastGoal extends Goal {
    private static final double LIT_RANGE = 8.0;        // a lit fuse or a swelling creeper this close is a reason to run
    private static final double LIT_CLEAR = 10.0;       // ... and it keeps running until this far away
    private static final double CLOSE_CREEPER = 4.0;    // an unlit creeper this close will light any moment (only matters in a fight)
    private static final double CLOSE_CLEAR = 6.5;
    private static final double SPRINT_HOP_SPEED = 0.32;
    private static final int MAX_TICKS = 120;

    private final CloneEntity clone;
    @Nullable
    private Entity danger;
    private boolean lit;
    private int repath;
    private int ticks;
    @Nullable
    private Vec3 away;

    public AvoidBlastGoal(CloneEntity clone) {
        this.clone = clone;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    private static boolean isLit(Entity e) {
        if (e instanceof Creeper creeper) {
            return creeper.getSwellDir() > 0 || creeper.isIgnited();
        }
        if (e instanceof MinecartTNT cart) {
            return cart.isPrimed();
        }
        return e instanceof PrimedTnt;
    }

    /** The most worrying thing within {@code range}: a lit one counts at {@code range}, an unlit creeper only when {@code includeClose} and within 4 blocks. */
    @Nullable
    private Entity worst(double range, boolean includeClose, double closeRange) {
        var box = clone.getBoundingBox().inflate(range);
        Entity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Entity e : clone.level().getEntities(clone, box, x -> x.isAlive() && (x instanceof Creeper || x instanceof PrimedTnt || x instanceof MinecartTNT))) {
            double d = clone.distanceToSqr(e);
            boolean worrying = isLit(e) ? d <= range * range : includeClose && e instanceof Creeper && d <= closeRange * closeRange;
            if (worrying && d < bestDistance) {
                best = e;
                bestDistance = d;
            }
        }
        return best;
    }

    private boolean fighting() {
        return clone.getActivity() == CloneBehavior.Activity.COMBAT || clone.getTarget() != null;
    }

    @Override
    public boolean canUse() {
        if (clone.isPassenger() || clone.isInWater() || clone.tickCount % 2 != 0) {
            return false;
        }
        boolean fight = fighting();
        if (!fight && clone.getMode().followsOwner()) {
            return false;   // not fighting and following its owner: it ducks behind them instead
        }
        Entity found = worst(LIT_RANGE, fight, CLOSE_CREEPER);
        if (found == null) {
            return false;
        }
        danger = found;
        lit = isLit(found);
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        if (clone.isPassenger() || clone.isInWater() || ticks > MAX_TICKS || danger == null || !danger.isAlive()) {
            return false;
        }
        // lit things must be left well behind; an unlit creeper only needs some room
        if (lit && !isLit(danger)) {
            lit = false;   // it calmed down
        }
        double clear = lit ? LIT_CLEAR : CLOSE_CLEAR;
        if (clone.distanceToSqr(danger) > clear * clear) {
            Entity another = worst(LIT_RANGE, fighting(), CLOSE_CREEPER);   // maybe a second one is near
            if (another == null) {
                return false;
            }
            danger = another;
            lit = isLit(another);
        }
        return true;
    }

    @Override
    public void start() {
        ticks = 0;
        repath = 0;
        away = null;
        clone.getNavigation().stop();
        clone.setShiftKeyDown(false);
        clone.stopUsingItem();   // drops a drawn bow
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (danger == null) {
            return;
        }
        ticks++;
        clone.getLookControl().setLookAt(danger.getX(), danger.getY() + danger.getBbHeight() * 0.6, danger.getZ(), 30.0F, 40.0F);
        if (--repath <= 0 || away == null) {
            repath = 8;
            Vec3 from = danger.position();
            Vec3 pick = DefaultRandomPos.getPosAway(clone, 14, 6, from);
            if (pick == null) {   // no pathable spot: straight away from it
                Vec3 dir = clone.position().subtract(from);
                double len = Math.sqrt(dir.x * dir.x + dir.z * dir.z);
                dir = len < 1.0E-3 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(dir.x / len, 0.0, dir.z / len);
                pick = clone.position().add(dir.scale(10.0));
            }
            away = pick;
            clone.getNavigation().moveTo(pick.x, pick.y, pick.z, 1.3);
        }
        clone.sprintHop(away, SPRINT_HOP_SPEED, true);
    }

    @Override
    public void stop() {
        clone.setSprinting(false);
        clone.getNavigation().stop();
        danger = null;
        away = null;
    }
}

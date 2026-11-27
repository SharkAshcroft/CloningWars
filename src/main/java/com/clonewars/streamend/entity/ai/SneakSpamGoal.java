package com.clonewars.streamend.entity.ai;

import java.util.EnumSet;

import javax.annotation.Nullable;

import com.clonewars.streamend.ai.CloneBehavior;
import com.clonewars.streamend.ai.curiosity.GazeMath;
import com.clonewars.streamend.clone.CloneMode;
import com.clonewars.streamend.entity.CloneEntity;

import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Playing along: when a player stares at the clone for a moment, it sometimes answers by tapping sneak for a second or so, looking back at
 * them. Only some stares get an answer (and never twice in a row within about ten seconds), so it stays a surprise instead of a tic.
 */
public class SneakSpamGoal extends Goal {
    private static final double RANGE = 10.0;
    private static final double GAZE_TOLERANCE_DEGREES = 12.0;
    private static final int STARE_TICKS = 14;
    private static final float CHANCE = 0.4F;
    private static final int PHASE_MIN_TICKS = 2;   // every down and every up lasts a random 2 to 4 ticks
    private static final int PHASE_MAX_TICKS = 4;

    private final CloneEntity clone;
    private long nextAt;
    private int stare;
    private boolean rolled;
    private int taps;
    private int timer;   // ticks left in the current phase (sneak down or sneak up)
    private boolean down;
    @Nullable
    private Player watcher;

    public SneakSpamGoal(CloneEntity clone) {
        this.clone = clone;
        setFlags(EnumSet.of(Flag.LOOK));
    }

    private boolean calm() {
        return clone.getMode() != CloneMode.RETURN && !clone.isSitting() && clone.getActivity() == CloneBehavior.Activity.MODE
                && !clone.isCuriosityActive() && clone.getTarget() == null && !clone.isThreatened() && !clone.isInWater() && !clone.isPassenger();
    }

    @Nullable
    private Player starer() {
        Player player = clone.level().getNearestPlayer(clone, RANGE);
        if (player == null || player.isSpectator() || !player.hasLineOfSight(clone)) {
            return null;
        }
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        Vec3 me = clone.position().add(0.0, clone.getBbHeight() * 0.6, 0.0);
        return GazeMath.lookingToward(eye.x, eye.y, eye.z, look.x, look.y, look.z, me.x, me.y, me.z, GAZE_TOLERANCE_DEGREES) ? player : null;
    }

    @Override
    public boolean canUse() {
        long now = clone.level().getGameTime();
        if (nextAt == 0L) {
            nextAt = now + 100;
        }
        if (now < nextAt || !calm() || !clone.sneakFree()) {
            return false;   // someone else (a scare, mimicry) is using the sneak
        }
        Player player = starer();
        if (player == null) {
            stare = 0;
            rolled = false;
            return false;
        }
        stare += 2;   // goals are polled every other tick
        if (stare >= 100) {
            stare = STARE_TICKS;
            rolled = false;   // a long stare gets another chance
        }
        if (stare < STARE_TICKS || rolled) {
            return false;
        }
        rolled = true;
        if (clone.getRandom().nextFloat() >= CHANCE) {
            return false;
        }
        watcher = player;
        return true;
    }

    @Override
    public void start() {
        taps = 4 + clone.getRandom().nextInt(3);   // four to six taps
        timer = 0;
        down = false;
        clone.claimSneak(this);
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;   // otherwise a running goal is only ticked every other tick, which halved the speed
    }

    @Override
    public boolean canContinueToUse() {
        return taps > 0 && calm() && clone.hasSneakClaim(this) && watcher != null && watcher.isAlive() && clone.distanceToSqr(watcher) <= (RANGE + 2.0) * (RANGE + 2.0);
    }

    @Override
    public void tick() {
        if (watcher != null) {
            clone.getLookControl().setLookAt(watcher, 30.0F, 40.0F);
        }
        timer--;
        if (timer <= 0) {
            timer = PHASE_MIN_TICKS + clone.getRandom().nextInt(PHASE_MAX_TICKS - PHASE_MIN_TICKS + 1);   // a new random 2 to 4 ticks for every phase
            down = !down;
            clone.setShiftKeyDown(down);
            if (!down) {
                taps--;
            }
        }
    }

    @Override
    public void stop() {
        if (clone.hasSneakClaim(this) && !clone.isCuriosityActive()) {
            clone.setShiftKeyDown(false);
        }
        clone.releaseSneak(this);
        watcher = null;
        stare = 0;
        rolled = false;
        nextAt = clone.level().getGameTime() + 200 + clone.getRandom().nextInt(300);
    }
}

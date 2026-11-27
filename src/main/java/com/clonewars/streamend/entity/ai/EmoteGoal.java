package com.clonewars.streamend.entity.ai;

import java.util.EnumSet;

import javax.annotation.Nullable;

import com.clonewars.streamend.ai.CloneBehavior;
import com.clonewars.streamend.clone.CloneMode;
import com.clonewars.streamend.entity.CloneEntity;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Little bits of personality, short gestures that make a clone feel alive. Some answer something that just happened:
 * <ul>
 *   <li>GREET: its owner has come back after being away for a while: it waves and hops;</li>
 *   <li>CELEBRATE: it just won a fight: hops and swings its arm, looking up;</li>
 *   <li>WORRY: its owner just got hurt: it looks at them and hops anxiously.</li>
 * </ul>
 * Others happen now and then, on their own, when it is standing about with nothing to do (every 8 to 20 seconds or so):
 * <ul>
 *   <li>SHADOW_PUNCH: a few practice swings;</li>
 *   <li>HOP: one or two small hops on the spot;</li>
 *   <li>HEAD_SHAKE: looks quickly left and right, as if checking around;</li>
 *   <li>LOOK_UP: looks up at the sky for a bit;</li>
 *   <li>SPIN: turns a full circle on the spot;</li>
 *   <li>KICK_DIRT: looks down and scuffs at the ground;</li>
 *   <li>SNEAK_BOUNCE: bobs down and up three times, like a little squat;</li>
 *   <li>WAVE_AT_PLAYER: when a player is nearby it looks at them and waves;</li>
 *   <li>SHIVER: in the rain, it hunches and shivers (looking up at the sky now and then too).</li>
 * </ul>
 * It only ever plays when the clone is calm (not fighting, curious, holding, hurt or frightened), and anything more important interrupts it.
 */
public class EmoteGoal extends Goal {
    public enum Emote { GREET, CELEBRATE, WORRY, SHADOW_PUNCH, HOP, HEAD_SHAKE, LOOK_UP, SPIN, KICK_DIRT, WAVE_AT_PLAYER, SNEAK_BOUNCE, SHIVER }

    private static final double FAR_FROM_OWNER = 16.0;
    private static final double BACK_CLOSE = 6.0;
    private static final int AWAY_TICKS = 100;
    private static final double HOP_POWER = 0.32;

    private final CloneEntity clone;
    @Nullable
    private Emote current;
    private int t;
    private int length;
    private boolean doubleHop;
    @Nullable
    private Player waveTarget;
    private int shakeSign = 1;
    private float baseYaw;
    private long nextIdleAt;
    private long farSince;
    private long worryCooldownUntil;
    private float lastOwnerHealth = -1.0F;

    public EmoteGoal(CloneEntity clone) {
        this.clone = clone;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    private boolean calm() {
        CloneMode mode = clone.getMode();
        return mode != CloneMode.SIT && mode != CloneMode.RETURN && clone.getActivity() == CloneBehavior.Activity.MODE && !clone.isHolding()
                && !clone.isCuriosityActive() && clone.getTarget() == null && !clone.isThreatened() && !clone.isInWater() && !clone.isPassenger()
                && !HideBehindOwnerGoal.frightened(clone);
    }

    /** Notices things about the owner that are worth a reaction (they come back, they get hurt). */
    private void watchOwner(long now) {
        Player owner = clone.getOwnerPlayer();
        if (owner == null || !owner.isAlive() || owner.level() != clone.level()) {
            farSince = 0L;
            lastOwnerHealth = -1.0F;
            return;
        }
        double d2 = clone.distanceToSqr(owner);
        if (d2 > FAR_FROM_OWNER * FAR_FROM_OWNER) {
            if (farSince == 0L) {
                farSince = now;
            }
        } else if (farSince != 0L && d2 <= BACK_CLOSE * BACK_CLOSE) {
            if (now - farSince >= AWAY_TICKS) {
                clone.queueEmote(Emote.GREET);
            }
            farSince = 0L;
        }
        float health = owner.getHealth();
        if (lastOwnerHealth >= 0.0F && health < lastOwnerHealth - 0.5F && now >= worryCooldownUntil && d2 <= 12.0 * 12.0) {
            clone.queueEmote(Emote.WORRY);
            worryCooldownUntil = now + 200;
        }
        lastOwnerHealth = health;
    }

    @Override
    public boolean canUse() {
        long now = clone.level().getGameTime();
        if (nextIdleAt == 0L) {
            nextIdleAt = now + 100 + clone.getRandom().nextInt(200);
        }
        watchOwner(now);
        if (!calm() || !clone.onGround()) {
            return false;
        }
        Emote chosen = clone.takeEmote(now);
        if (chosen == null && now >= nextIdleAt && clone.getNavigation().isDone()) {
            chosen = pickIdle();
            nextIdleAt = now + 160 + clone.getRandom().nextInt(240);
        }
        if (chosen == null) {
            return false;
        }
        current = chosen;
        return true;
    }

    /** An idle gesture, with the fitting ones (a player to wave at, rain to shiver in) added to the pool so they come up more often. */
    private Emote pickIdle() {
        java.util.List<Emote> pool = new java.util.ArrayList<>(java.util.List.of(Emote.SHADOW_PUNCH, Emote.HOP, Emote.HEAD_SHAKE, Emote.LOOK_UP,
                Emote.SPIN, Emote.KICK_DIRT, Emote.SNEAK_BOUNCE));
        Player near = clone.level().getNearestPlayer(clone, 10.0);
        if (near != null && !near.isSpectator() && clone.hasLineOfSight(near)) {
            waveTarget = near;
            pool.add(Emote.WAVE_AT_PLAYER);
            pool.add(Emote.WAVE_AT_PLAYER);
        }
        if (clone.level().isRainingAt(clone.blockPosition())) {
            pool.add(Emote.SHIVER);
            pool.add(Emote.SHIVER);
            pool.add(Emote.SHIVER);
            pool.add(Emote.LOOK_UP);
        }
        return pool.get(clone.getRandom().nextInt(pool.size()));
    }

    @Override
    public boolean canContinueToUse() {
        return current != null && t < length && calm();
    }

    @Override
    public void start() {
        t = 0;
        clone.getNavigation().stop();
        baseYaw = clone.getYRot();
        shakeSign = clone.getRandom().nextBoolean() ? 1 : -1;
        doubleHop = clone.getRandom().nextBoolean();
        length = switch (current) {
            case GREET -> 40;
            case CELEBRATE -> 36;
            case WORRY -> 26;
            case SHADOW_PUNCH -> 30;
            case HOP -> 24;
            case HEAD_SHAKE -> 30;
            case LOOK_UP -> 40;
            case SPIN -> 32;
            case KICK_DIRT -> 28;
            case WAVE_AT_PLAYER -> 40;
            case SNEAK_BOUNCE -> 26;
            case SHIVER -> 30;
        };
        if ((current == Emote.SNEAK_BOUNCE || current == Emote.SHIVER) && !clone.claimSneak(this)) {
            length = 0;   // someone else is using the sneak: skip this one
        }
        if (current == Emote.WAVE_AT_PLAYER && (waveTarget == null || !waveTarget.isAlive())) {
            length = 0;
        }
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    private void hop() {
        clone.hop(HOP_POWER);
    }

    private void swing() {
        clone.swing(InteractionHand.MAIN_HAND);
    }

    private Vec3 pointAhead(float yaw, float pitch, double distance) {
        return clone.getEyePosition().add(Vec3.directionFromRotation(pitch, yaw).scale(distance));
    }

    private void lookAt(Vec3 point, float yawSpeed, float pitchSpeed) {
        clone.getLookControl().setLookAt(point.x, point.y, point.z, yawSpeed, pitchSpeed);
    }

    @Override
    public void tick() {
        if (current == null) {
            return;
        }
        t++;
        Player owner = clone.getOwnerPlayer();
        switch (current) {
            case GREET -> {
                if (owner != null) {
                    clone.getLookControl().setLookAt(owner, 30.0F, 40.0F);
                }
                if (t == 2 || t == 16) {
                    hop();
                    swing();   // a wave
                }
                if (t == 30) {
                    swing();
                }
            }
            case CELEBRATE -> {
                lookAt(pointAhead(baseYaw, -35.0F, 4.0), 20.0F, 30.0F);
                if (t == 2 || t == 14 || t == 26) {
                    hop();
                    swing();
                }
            }
            case WORRY -> {
                if (owner != null) {
                    clone.getLookControl().setLookAt(owner, 30.0F, 40.0F);
                }
                if (t == 2) {
                    hop();
                }
            }
            case SHADOW_PUNCH -> {
                lookAt(pointAhead(baseYaw, 10.0F, 3.0), 15.0F, 20.0F);
                if (t == 2 || t == 10 || t == 18) {
                    swing();
                }
            }
            case HOP -> {
                if (t == 2 || (doubleHop && t == 14)) {
                    hop();
                }
            }
            case HEAD_SHAKE -> {
                float side = ((t / 6) % 2 == 0 ? 1.0F : -1.0F) * shakeSign;
                lookAt(pointAhead(baseYaw + side * 70.0F, 0.0F, 5.0), 40.0F, 20.0F);
            }
            case LOOK_UP -> lookAt(pointAhead(baseYaw, -60.0F, 5.0), 10.0F, 20.0F);
            case SPIN -> {
                float yaw = baseYaw + shakeSign * 360.0F * t / length;
                clone.setYRot(yaw);
                clone.yBodyRot = yaw;
                clone.yHeadRot = yaw;
            }
            case KICK_DIRT -> {
                lookAt(pointAhead(baseYaw, 55.0F, 2.5), 15.0F, 25.0F);
                if (t == 6 || t == 16) {
                    swing();
                }
            }
            case WAVE_AT_PLAYER -> {
                if (waveTarget != null) {
                    clone.getLookControl().setLookAt(waveTarget, 30.0F, 40.0F);
                }
                if (t == 4 || t == 14 || t == 24) {
                    swing();
                }
            }
            case SNEAK_BOUNCE -> clone.setShiftKeyDown(((t + 2) / 4) % 2 == 1);   // down four ticks, up four ticks, three times
            case SHIVER -> {
                clone.setShiftKeyDown((t / 2) % 2 == 0);   // quick little trembles
                lookAt(pointAhead(baseYaw, 25.0F, 4.0), 10.0F, 15.0F);
            }
        }
    }

    @Override
    public void stop() {
        if (clone.hasSneakClaim(this)) {
            if (!clone.isCuriosityActive()) {
                clone.setShiftKeyDown(false);
            }
            clone.releaseSneak(this);
        }
        waveTarget = null;
        current = null;
    }
}

package com.clonewars.streamend.entity.ai;

import com.clonewars.streamend.ai.CloneBehavior;
import com.clonewars.streamend.entity.CloneEntity;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Melee combat. Damage comes from the clone's attack attribute, which includes whatever weapon it holds (it picks the best one from its inventory when the fight starts). Strikes from a player's reach (3 blocks), not only at point-blank. Only runs while the behaviour
 * priority says COMBAT. With a hold order it does not move but still strikes anything within reach.
 */
public class CloneAttackGoal extends MeleeAttackGoal {
    /** A player's reach: it can strike from this far (eye to the nearest point of the target), instead of having to stand in its face. */
    private static final double REACH = 3.0;
    /** It stops walking once it is this close, like a player who has got within reach and stands there. */
    private static final double COMFORT = 2.5;

    private final CloneEntity clone;
    private int holdCooldown;

    public CloneAttackGoal(CloneEntity clone) {
        super(clone, 1.2, true);
        this.clone = clone;
    }

    @Override
    public boolean canUse() {
        return clone.getActivity() == CloneBehavior.Activity.COMBAT && super.canUse();
    }

    @Override
    public void start() {
        clone.stopUsingItem();
        CloneArsenal.equipBestMelee(clone);   // the best sword, axe or tool in its inventory goes into its hand
        super.start();
    }

    @Override
    public void stop() {
        LivingEntity target = clone.getTarget();
        boolean won = target != null && !target.isAlive() && clone.isAlive();
        super.stop();
        if (won) {
            clone.queueEmote(EmoteGoal.Emote.CELEBRATE);
        }
    }

    @Override
    public boolean canContinueToUse() {
        return clone.getActivity() == CloneBehavior.Activity.COMBAT && super.canContinueToUse();
    }

    /** Distance from the clone's eyes to the nearest point of the target's body. */
    private double reachDistance(LivingEntity target) {
        Vec3 eye = clone.getEyePosition();
        AABB box = target.getBoundingBox();
        double dx = Math.max(Math.max(box.minX - eye.x, 0.0), eye.x - box.maxX);
        double dy = Math.max(Math.max(box.minY - eye.y, 0.0), eye.y - box.maxY);
        double dz = Math.max(Math.max(box.minZ - eye.z, 0.0), eye.z - box.maxZ);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    @Override
    protected boolean canPerformAttack(LivingEntity target) {
        return isTimeToAttack() && reachDistance(target) <= REACH && clone.getSensing().hasLineOfSight(target);
    }

    @Override
    public void tick() {
        LivingEntity target = clone.getTarget();
        if (!clone.isHolding() || target == null) {
            super.tick();
            if (target != null && reachDistance(target) <= COMFORT && clone.getSensing().hasLineOfSight(target)) {
                clone.getNavigation().stop();   // within reach: stand and fight instead of walking into its face
            }
            return;
        }
        // hold position: stand still, face the target, and swing only when it comes within reach
        clone.getNavigation().stop();
        clone.getLookControl().setLookAt(target, 30.0F, 30.0F);
        if (holdCooldown > 0) {
            holdCooldown--;
        }
        if (holdCooldown <= 0 && reachDistance(target) <= REACH) {
            holdCooldown = 20;
            clone.swing(InteractionHand.MAIN_HAND);
            clone.doHurtTarget(target);
        }
    }
}

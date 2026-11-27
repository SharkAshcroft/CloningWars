package com.clonewars.streamend.entity.ai;

import java.util.List;

import javax.annotation.Nullable;

import com.clonewars.streamend.ai.TargetPolicy;
import com.clonewars.streamend.clone.Aggression;
import com.clonewars.streamend.clone.CloneMode;
import com.clonewars.streamend.config.ServerConfig;
import com.clonewars.streamend.entity.CloneEntity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.ZombifiedPiglin;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Chooses a clone's attack target, every half second. It collects candidates (what hurt the owner, what hurt the clone, what the owner is
 * fighting, hostile mobs nearby), lets {@link TargetPolicy} score them, and applies the anti-flapping rules so a clone does not keep swapping
 * targets. It never targets players, other clones, tamed animals, anything outside the clone's leash, or (when starting a fight itself)
 * creepers, endermen, wardens and neutral piglins. A badly hurt clone does not fight at all.
 */
public final class CloneTargeting {
    private static final int RECENT_TICKS = 100;
    private static final int MAX_CANDIDATES = 48;

    private record Candidate(LivingEntity entity, double score) {}

    private CloneTargeting() {}

    public static void update(CloneEntity clone) {
        if (!(clone.level() instanceof ServerLevel level) || !clone.isAlive()) {
            return;
        }
        LivingEntity current = clone.getTarget();
        if (clone.isTargetingPaused()) {
            if (current != null) {
                clone.setTarget(null);
            }
            return;
        }
        Aggression aggression = clone.getAggression();
        CloneMode mode = clone.getMode();
        if (!TargetPolicy.mayDefendSelf(aggression) || clone.isCritical() || mode == CloneMode.RETURN) {
            if (current != null) {
                clone.setTarget(null);
            }
            return;
        }
        Player owner = clone.getOwnerPlayer();
        Vec3 post = clone.postPosition();
        double leash = clone.leash();
        boolean helpOwner = owner != null && TargetPolicy.assistsOwnerIn(mode)
                && (TargetPolicy.mayAssist(clone.isAssisting(), aggression) || mode == CloneMode.DEFEND);
        boolean initiate = TargetPolicy.mayInitiate(mode, aggression);

        boolean currentValid = current != null && isValid(clone, current);
        if (currentValid && !TargetPolicy.withinLeash(current.position().distanceTo(post), leash)) {
            clone.setTarget(null);   // it has led the clone too far from its post: give up instead of chasing across the map
            current = null;
            currentValid = false;
        }

        Candidate best = null;
        if (helpOwner) {
            LivingEntity attacker = owner.getLastHurtByMob();
            if (attacker != null && owner.tickCount - owner.getLastHurtByMobTimestamp() < RECENT_TICKS) {
                best = better(best, clone, attacker, TargetPolicy.Kind.ATTACKER_OF_OWNER, post, leash);
            }
            LivingEntity victim = owner.getLastHurtMob();
            if (victim != null && owner.tickCount - owner.getLastHurtMobTimestamp() < RECENT_TICKS) {   // whatever the owner hits, hostile or not
                best = better(best, clone, victim, TargetPolicy.Kind.OWNER_TARGET, post, leash);
            }
        }
        LivingEntity self = clone.getLastHurtByMob();
        if (self != null && clone.tickCount - clone.getLastHurtByMobTimestamp() < RECENT_TICKS) {
            best = better(best, clone, self, TargetPolicy.Kind.ATTACKER_OF_SELF, post, leash);
        }

        double radius = ServerConfig.AI_SEARCH_RADIUS.get();
        AABB box = clone.getBoundingBox().inflate(radius);
        if (owner != null && mode.followsOwner()) {
            box = box.minmax(owner.getBoundingBox().inflate(radius));
        } else if (mode == CloneMode.GUARD || mode == CloneMode.STAY || mode == CloneMode.WANDER) {
            box = box.minmax(new AABB(post, post).inflate(Math.min(radius, leash)));
        }
        List<Mob> nearby = level.getEntitiesOfClass(Mob.class, box, m -> m != clone && m.isAlive());
        int seen = 0;
        for (Mob mob : nearby) {
            if (++seen > MAX_CANDIDATES) {
                break;
            }
            LivingEntity theirTarget = mob.getTarget();
            if (theirTarget == clone || (helpOwner && theirTarget == owner)) {
                best = better(best, clone, mob, TargetPolicy.Kind.THREAT, post, leash);
            } else if (initiate && mob instanceof Enemy && !neverStartFightWith(clone, mob)) {
                boolean nearOwner = owner != null && mob.distanceToSqr(owner) < 16.0 * 16.0;
                best = better(best, clone, mob, nearOwner ? TargetPolicy.Kind.HOSTILE_NEAR_OWNER : TargetPolicy.Kind.HOSTILE_IN_RANGE, post, leash);
            }
        }

        if (best == null) {
            if (current != null && !currentValid) {
                clone.setTarget(null);
            }
            return;
        }
        if (best.entity() == current) {
            clone.updateTargetScore(best.score());
            return;
        }
        double currentScore = currentValid ? clone.getTargetScore() : 0.0;
        if (TargetPolicy.shouldSwitch(currentValid, currentScore, best.score(), clone.tickCount - clone.lastTargetSwitch())) {
            clone.setTarget(best.entity());
            clone.noteTargetSwitch(best.score());
        }
    }

    @Nullable
    private static Candidate better(@Nullable Candidate best, CloneEntity clone, LivingEntity entity, TargetPolicy.Kind kind, Vec3 post, double leash) {
        if (!isValid(clone, entity) || !TargetPolicy.withinLeash(entity.position().distanceTo(post), leash)) {
            return best;
        }
        double score = TargetPolicy.score(kind, Math.sqrt(clone.distanceToSqr(entity)));
        return best == null || score > best.score() ? new Candidate(entity, score) : best;
    }

    /** What a clone may attack at all: living mobs, but never players, other clones, or anything somebody has tamed. */
    static boolean isValid(CloneEntity clone, LivingEntity target) {
        if (!(target instanceof Mob) || !target.isAlive() || target.isRemoved() || target.level() != clone.level() || target.isInvulnerable()) {
            return false;
        }
        if (target instanceof CloneEntity || target instanceof Player) {
            return false;
        }
        if (target instanceof Creeper && !clone.hasBowAndArrows()) {
            return false;   // it only takes on a creeper from a distance, with a bow and arrows
        }
        return !(target instanceof OwnableEntity pet && pet.getOwnerUUID() != null);
    }

    private static boolean neverStartFightWith(CloneEntity clone, Mob mob) {
        return (mob instanceof Creeper && !clone.hasBowAndArrows()) || mob instanceof EnderMan || mob instanceof Warden || mob instanceof ZombifiedPiglin;
    }
}

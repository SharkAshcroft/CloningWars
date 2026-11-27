package com.clonewars.streamend.entity.ai;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import javax.annotation.Nullable;

import com.clonewars.streamend.ai.curiosity.InterestCategory;
import com.clonewars.streamend.ai.curiosity.InterestMemory;
import com.clonewars.streamend.ai.curiosity.InterestScore;
import com.clonewars.streamend.entity.CloneEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.AbstractFish;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Looks around for something worth stopping for. It is called about once a second per clone and keeps the work small: at most 40 nearby
 * entities (animals, other mobs, dropped items, minecarts, boats) and ten random block samples (flowers, beehives, bells). Anything the clone
 * has looked at lately scores zero, so it does not keep returning to the same thing. Only loaded chunks are ever touched.
 */
public final class CuriosityScanner {
    private static final Set<String> RARE = Set.of("minecraft:axolotl", "minecraft:panda", "minecraft:fox", "minecraft:ocelot", "minecraft:parrot",
            "minecraft:frog", "minecraft:goat", "minecraft:allay", "minecraft:sniffer", "minecraft:camel", "minecraft:armadillo", "minecraft:turtle");
    private static final int MAX_ENTITIES = 40;
    private static final int BLOCK_SAMPLES = 10;

    private CuriosityScanner() {}

    public static Optional<CuriosityTarget> scan(CloneEntity clone, int radius, long now) {
        if (!(clone.level() instanceof ServerLevel level)) {
            return Optional.empty();
        }
        InterestMemory memory = clone.interestMemory();
        CuriosityTarget best = null;

        AABB box = clone.getBoundingBox().inflate(radius, radius / 2.0, radius);
        List<Entity> entities = level.getEntities(clone, box, e -> candidate(clone, e));
        int examined = 0;
        for (Entity entity : entities) {
            if (++examined > MAX_ENTITIES) {
                break;
            }
            InterestCategory category = categorize(entity);
            String typeKey = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString();
            String key = "e:" + entity.getUUID();
            boolean novel = memory.isNovel(typeKey);
            boolean rare = RARE.contains(typeKey);
            int score = InterestScore.score(category, Math.sqrt(clone.distanceToSqr(entity)), radius, novel, rare, memory.isRecent(key, now));
            if (!InterestScore.interesting(score) || !clone.hasLineOfSight(entity)) {
                continue;
            }
            if (best == null || score > best.score()) {
                boolean moving = entity.getDeltaMovement().horizontalDistanceSqr() > 0.002;
                best = new CuriosityTarget(entity, null, category, key, typeKey, score, novel, rare, moving, entity instanceof Enemy);
            }
        }

        RandomSource random = clone.getRandom();
        int span = Math.min(radius, 6);
        for (int i = 0; i < BLOCK_SAMPLES; i++) {
            BlockPos pos = clone.blockPosition().offset(random.nextInt(span * 2 + 1) - span, random.nextInt(5) - 2, random.nextInt(span * 2 + 1) - span);
            if (!level.isLoaded(pos)) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (!(state.is(BlockTags.FLOWERS) || state.is(BlockTags.BEEHIVES) || state.is(Blocks.BELL))) {
                continue;
            }
            String typeKey = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
            String key = "b:" + pos.asLong();
            boolean novel = memory.isNovel(typeKey);
            int score = InterestScore.score(InterestCategory.BLOCK, Math.sqrt(clone.distanceToSqr(Vec3.atCenterOf(pos))), radius, novel, false,
                    memory.isRecent(key, now));
            if (InterestScore.interesting(score) && (best == null || score > best.score())) {
                best = new CuriosityTarget(null, pos.immutable(), InterestCategory.BLOCK, key, typeKey, score, novel, false, false, false);
            }
        }
        return Optional.ofNullable(best);
    }

    private static boolean candidate(CloneEntity clone, @Nullable Entity e) {
        if (e == null || e == clone || !e.isAlive() || e.isSpectator() || e.isInvisible() || e instanceof Player || e instanceof CloneEntity || e instanceof ArmorStand) {
            return false;
        }
        return e instanceof LivingEntity || e instanceof ItemEntity || e instanceof AbstractMinecart || e instanceof Boat;
    }

    private static InterestCategory categorize(Entity e) {
        if (e instanceof Enemy) {
            return InterestCategory.HOSTILE;
        }
        if (e instanceof Animal) {
            return InterestCategory.ANIMAL;
        }
        if (e instanceof AbstractFish || e instanceof ItemEntity || e instanceof AbstractMinecart || e instanceof Boat) {
            return InterestCategory.MOVING_OBJECT;
        }
        return InterestCategory.UNFAMILIAR_MOB;
    }
}

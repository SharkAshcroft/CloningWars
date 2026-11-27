package com.clonewars.streamend.clone.storage;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import javax.annotation.Nullable;

import com.clonewars.streamend.CloneWars;
import com.clonewars.streamend.clone.CloneRecord;
import com.clonewars.streamend.entity.CloneEntity;
import com.clonewars.streamend.registry.ModEntities;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Turns a clone entity into frozen data and back, and finds a safe place to put a body down. Server thread only. */
public final class CloneBodies {
    private CloneBodies() {}

    /** The clone's complete entity data (identity, owner, skin, health, equipment, inventory), or null if it cannot be saved. */
    @Nullable
    public static CompoundTag freeze(CloneEntity clone) {
        CompoundTag tag = new CompoundTag();
        if (!clone.save(tag) || !tag.contains("id")) {
            return null;
        }
        return tag;
    }

    /**
     * Rebuilds a clone entity from frozen data. It is not added to the world. Returns empty if the data is unreadable or
     * does not belong to this clone (wrong id or owner), so corrupted data can never turn into somebody else's clone.
     */
    public static Optional<CloneEntity> thaw(CompoundTag body, ServerLevel level, CloneRecord record) {
        try {
            Optional<Entity> entity = EntityType.create(body.copy(), level);
            if (entity.isPresent() && entity.get() instanceof CloneEntity clone
                    && clone.getCloneId().filter(record.cloneId::equals).isPresent()
                    && record.ownerId.equals(clone.getOwnerId())) {
                return Optional.of(clone);
            }
        } catch (RuntimeException e) {
            CloneWars.LOGGER.error("Could not read the frozen body of clone {}", record.cloneId, e);
        }
        return Optional.empty();
    }

    /** A brand-new clone body for an embryo, never added to the world. Its caller freezes it straight away. */
    @Nullable
    public static CloneEntity blank(ServerLevel level) {
        return ModEntities.CLONE.get().create(level);
    }

    /**
     * A standing place for a clone near the tank at {@code master} (the ring of blocks around its 2 x 2 footprint), nearest to
     * {@code near} if given. A spot needs room for the body, a solid floor, and no liquid or fire.
     */
    public static Optional<Vec3> findSpot(ServerLevel level, BlockPos master, @Nullable Vec3 near) {
        Vec3 center = Vec3.atCenterOf(master).add(0.5, 0.0, 0.5);
        Vec3 target = near != null ? near : center;
        List<Vec3> candidates = new ArrayList<>();
        for (int dy = 0; dy >= -1; dy--) {
            for (int dx = -1; dx <= 2; dx++) {
                for (int dz = -1; dz <= 2; dz++) {
                    boolean inside = dx >= 0 && dx <= 1 && dz >= 0 && dz <= 1;
                    if (!inside) {
                        candidates.add(new Vec3(master.getX() + dx + 0.5, master.getY() + dy, master.getZ() + dz + 0.5));
                    }
                }
            }
        }
        for (int dy = 1; dy <= 1; dy++) {   // a step up, last resort
            for (int dx = -1; dx <= 2; dx++) {
                for (int dz = -1; dz <= 2; dz++) {
                    if (!(dx >= 0 && dx <= 1 && dz >= 0 && dz <= 1)) {
                        candidates.add(new Vec3(master.getX() + dx + 0.5, master.getY() + dy, master.getZ() + dz + 0.5));
                    }
                }
            }
        }
        candidates.sort((a, b) -> Double.compare(a.distanceToSqr(target), b.distanceToSqr(target)));
        for (Vec3 spot : candidates) {
            if (isSafe(level, spot)) {
                return Optional.of(spot);
            }
        }
        return Optional.empty();
    }

    /** The nearest safe standing spot within {@code radius} blocks of {@code center} (used when a clone has to join its owner). */
    public static Optional<Vec3> findNear(ServerLevel level, BlockPos center, int radius) {
        Vec3 target = Vec3.atBottomCenterOf(center);
        List<Vec3> candidates = new ArrayList<>();
        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    candidates.add(new Vec3(center.getX() + dx + 0.5, center.getY() + dy, center.getZ() + dz + 0.5));
                }
            }
        }
        candidates.sort((a, b) -> Double.compare(a.distanceToSqr(target), b.distanceToSqr(target)));
        for (Vec3 spot : candidates) {
            if (isSafe(level, spot)) {
                return Optional.of(spot);
            }
        }
        return Optional.empty();
    }

    public static boolean isSafe(ServerLevel level, Vec3 feet) {
        AABB box = ModEntities.CLONE.get().getDimensions().makeBoundingBox(feet.x, feet.y, feet.z);
        if (!level.getWorldBorder().isWithinBounds(box) || !level.noCollision(box)) {
            return false;
        }
        BlockPos at = BlockPos.containing(feet.x, feet.y + 0.1, feet.z);
        BlockPos floor = at.below();
        BlockState floorState = level.getBlockState(floor);
        if (!floorState.blocksMotion()) {
            return false;
        }
        if (floorState.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK) || floorState.is(net.minecraft.world.level.block.Blocks.CACTUS)
                || floorState.is(net.minecraft.world.level.block.Blocks.CAMPFIRE) || floorState.is(net.minecraft.world.level.block.Blocks.SOUL_CAMPFIRE)) {
            return false;
        }
        for (BlockPos p : new BlockPos[] {at, at.above()}) {
            FluidState fluid = level.getFluidState(p);
            if (!fluid.isEmpty() || fluid.is(FluidTags.LAVA)) {
                return false;
            }
            BlockState state = level.getBlockState(p);
            if (state.is(net.minecraft.world.level.block.Blocks.FIRE) || state.is(net.minecraft.world.level.block.Blocks.SOUL_FIRE)
                    || state.is(net.minecraft.world.level.block.Blocks.WITHER_ROSE) || state.is(net.minecraft.world.level.block.Blocks.SWEET_BERRY_BUSH)) {
                return false;
            }
        }
        return true;
    }
}

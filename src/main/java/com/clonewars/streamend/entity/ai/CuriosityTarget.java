package com.clonewars.streamend.entity.ai;

import javax.annotation.Nullable;

import com.clonewars.streamend.ai.curiosity.InterestCategory;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Something a clone found interesting: an entity or a block, what kind of thing it is, and what made it worth a look. */
public record CuriosityTarget(@Nullable Entity entity, @Nullable BlockPos block, InterestCategory category, String key, String typeKey,
                              int score, boolean novel, boolean rare, boolean moving, boolean dangerous) {

    /** Where to look and point: the middle of the entity, or the middle of the block. */
    public Vec3 position() {
        return entity != null ? entity.position().add(0.0, entity.getBbHeight() * 0.6, 0.0) : Vec3.atCenterOf(block);
    }

    /** Still there: the entity is alive, or the block is still the same kind of block. */
    public boolean stillThere(ServerLevel level) {
        if (entity != null) {
            return entity.isAlive() && !entity.isRemoved();
        }
        return block != null && level.isLoaded(block)
                && BuiltInRegistries.BLOCK.getKey(level.getBlockState(block).getBlock()).toString().equals(typeKey);
    }
}

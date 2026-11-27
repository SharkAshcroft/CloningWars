package com.clonewars.streamend.registry;

import com.clonewars.streamend.CloneWars;
import com.clonewars.streamend.blockentity.CloneTankBlockEntity;
import com.clonewars.streamend.blockentity.ControlPanelBlockEntity;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITY_TYPES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, CloneWars.MODID);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CloneTankBlockEntity>> CLONE_TANK =
            BLOCK_ENTITY_TYPES.register("clone_tank", () ->
                    BlockEntityType.Builder.of(CloneTankBlockEntity::new, ModBlocks.CLONE_TANK.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ControlPanelBlockEntity>> CONTROL_PANEL =
            BLOCK_ENTITY_TYPES.register("control_panel", () ->
                    BlockEntityType.Builder.of(ControlPanelBlockEntity::new, ModBlocks.CONTROL_PANEL.get()).build(null));

    private ModBlockEntities() {}
}

package com.clonewars.streamend.blockentity;

import com.clonewars.streamend.registry.ModBlockEntities;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Sits in the monitor half of a control panel. It stores nothing: it exists so that the monitor can have a renderer, which reads the stats
 * from the clone tank next to it (the tank already syncs what the client needs to see).
 */
public class ControlPanelBlockEntity extends BlockEntity {
    public ControlPanelBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CONTROL_PANEL.get(), pos, state);
    }
}

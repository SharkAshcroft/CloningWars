package com.clonewars.streamend.registry;

import com.clonewars.streamend.CloneWars;
import com.clonewars.streamend.block.CloneTankBlock;
import com.clonewars.streamend.block.ControlPanelBlock;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(CloneWars.MODID);

    private static BlockBehaviour.Properties lab() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.METAL)
                .strength(3.5f, 6.0f)
                .sound(SoundType.METAL)
                .requiresCorrectToolForDrops();
    }

    public static final DeferredBlock<Block> DNA_SEQUENCER =
            BLOCKS.registerSimpleBlock("dna_sequencer", lab());
    public static final DeferredBlock<Block> CLONE_FABRICATOR =
            BLOCKS.registerSimpleBlock("clone_fabricator", lab());
    /** Not pushable by pistons and explosion-proof: tearing one part off would collapse the multiblock and lose the item. */
    public static final DeferredBlock<CloneTankBlock> CLONE_TANK =
            BLOCKS.registerBlock("clone_tank", CloneTankBlock::new,
                    lab().noOcclusion()
                            .lightLevel(state -> 10)
                            .pushReaction(PushReaction.BLOCK)
                            .strength(3.5f, 1200.0f));

    /** Two blocks tall (console below, monitor above); how a clone tank is used. The monitor half gives off a little light. */
    public static final DeferredBlock<ControlPanelBlock> CONTROL_PANEL =
            BLOCKS.registerBlock("control_panel", ControlPanelBlock::new,
                    lab().noOcclusion()
                            .lightLevel(state -> state.getValue(ControlPanelBlock.HALF) == DoubleBlockHalf.UPPER ? 7 : 0)
                            .pushReaction(PushReaction.BLOCK));

    private ModBlocks() {}
}

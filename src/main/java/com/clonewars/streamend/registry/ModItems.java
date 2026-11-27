package com.clonewars.streamend.registry;

import com.clonewars.streamend.CloneWars;
import com.clonewars.streamend.item.CloneEmbryoItem;
import com.clonewars.streamend.item.GeneticSamplerItem;
import com.clonewars.streamend.item.RemoteControllerItem;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(CloneWars.MODID);

    public static final DeferredItem<BlockItem> DNA_SEQUENCER =
            ITEMS.registerSimpleBlockItem("dna_sequencer", ModBlocks.DNA_SEQUENCER);
    public static final DeferredItem<BlockItem> CLONE_FABRICATOR =
            ITEMS.registerSimpleBlockItem("clone_fabricator", ModBlocks.CLONE_FABRICATOR);
    public static final DeferredItem<BlockItem> CLONE_TANK =
            ITEMS.registerSimpleBlockItem("clone_tank", ModBlocks.CLONE_TANK);
    public static final DeferredItem<BlockItem> CONTROL_PANEL =
            ITEMS.registerSimpleBlockItem("control_panel", ModBlocks.CONTROL_PANEL);

    public static final DeferredItem<GeneticSamplerItem> GENETIC_SAMPLER =
            ITEMS.registerItem("genetic_sampler", GeneticSamplerItem::new, new Item.Properties().stacksTo(1));
    public static final DeferredItem<CloneEmbryoItem> CLONE_EMBRYO =
            ITEMS.registerItem("clone_embryo", CloneEmbryoItem::new, new Item.Properties().stacksTo(16));
    public static final DeferredItem<RemoteControllerItem> REMOTE_CONTROLLER =
            ITEMS.registerItem("remote_controller", RemoteControllerItem::new, new Item.Properties().stacksTo(1));

    private ModItems() {}
}

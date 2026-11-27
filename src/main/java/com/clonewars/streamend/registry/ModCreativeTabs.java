package com.clonewars.streamend.registry;

import com.clonewars.streamend.CloneWars;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModCreativeTabs {
    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, CloneWars.MODID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAIN = TABS.register("main",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.clonewars"))
                    .withTabsBefore(CreativeModeTabs.COMBAT)
                    .icon(() -> ModItems.CLONE_TANK.get().getDefaultInstance())
                    .displayItems((parameters, output) -> {
                        output.accept(ModItems.GENETIC_SAMPLER.get());
                        output.accept(ModItems.DNA_SEQUENCER.get());
                        output.accept(ModItems.CLONE_FABRICATOR.get());
                        output.accept(ModItems.CLONE_TANK.get());
                        output.accept(ModItems.CONTROL_PANEL.get());
                        output.accept(ModItems.REMOTE_CONTROLLER.get());
                    })
                    .build());

    private ModCreativeTabs() {}
}

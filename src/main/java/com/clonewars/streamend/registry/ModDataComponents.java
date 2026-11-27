package com.clonewars.streamend.registry;

import com.clonewars.streamend.CloneWars;
import com.clonewars.streamend.clone.CloneTemplate;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModDataComponents {
    public static final DeferredRegister<DataComponentType<?>> COMPONENTS =
            DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, CloneWars.MODID);

    /** The sample stored on a Genetic Sampler. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CloneTemplate>> CLONE_TEMPLATE =
            COMPONENTS.register("clone_template", () -> DataComponentType.<CloneTemplate>builder()
                    .persistent(CloneTemplate.CODEC)
                    .networkSynchronized(CloneTemplate.STREAM_CODEC)
                    .build());

    private ModDataComponents() {}
}

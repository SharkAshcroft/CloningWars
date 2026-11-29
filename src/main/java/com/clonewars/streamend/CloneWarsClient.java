package com.clonewars.streamend;

import com.clonewars.streamend.client.render.CloneRenderer;
import com.clonewars.streamend.client.render.CloneTankRenderer;
import com.clonewars.streamend.client.render.ControlPanelRenderer;
import com.clonewars.streamend.client.remote.RemoteClient;
import com.clonewars.streamend.client.screen.CloneInventoryScreen;
import com.clonewars.streamend.client.screen.CloneTankScreen;
import com.clonewars.streamend.registry.ModBlockEntities;
import com.clonewars.streamend.registry.ModDataComponents;
import com.clonewars.streamend.registry.ModItems;
import com.clonewars.streamend.registry.ModMenus;
import com.clonewars.streamend.registry.ModEntities;

import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

/** Client-only entry point. This class is never loaded on a dedicated server. */
@Mod(value = CloneWars.MODID, dist = Dist.CLIENT)
public class CloneWarsClient {
    public CloneWarsClient(IEventBus modEventBus, ModContainer container) {
        // Mods screen > CloneWars > Config. Option names are translated in en_us.json.
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        modEventBus.addListener(CloneWarsClient::registerRenderers);
        modEventBus.addListener(CloneWarsClient::registerScreens);
        modEventBus.addListener(CloneWarsClient::clientSetup);
        // Stage 5: remote control (key, input, camera)
        modEventBus.addListener(RemoteClient::registerKeys);
        NeoForge.EVENT_BUS.addListener(RemoteClient::onClientTick);
        NeoForge.EVENT_BUS.addListener(RemoteClient::onMovementInput);
        NeoForge.EVENT_BUS.addListener(RemoteClient::onInteraction);
        NeoForge.EVENT_BUS.addListener(RemoteClient::onScreenOpening);
        NeoForge.EVENT_BUS.addListener(RemoteClient::onScreenKey);
        NeoForge.EVENT_BUS.addListener(RemoteClient::onScreenMouse);
        NeoForge.EVENT_BUS.addListener(RemoteClient::onClientTickPre);
        NeoForge.EVENT_BUS.addListener(RemoteClient::onScroll);
        NeoForge.EVENT_BUS.addListener(RemoteClient::onRenderArm);
        NeoForge.EVENT_BUS.addListener(RemoteClient::onRenderGui);
        NeoForge.EVENT_BUS.addListener(RemoteClient::onRenderFrame);
        NeoForge.EVENT_BUS.addListener(RemoteClient::onLoggingOut);
    }

    private static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.CLONE.get(), CloneRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.CLONE_TANK.get(), CloneTankRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.CONTROL_PANEL.get(), ControlPanelRenderer::new);
    }

    /** The Genetic Sampler shows its filled texture while it holds a sample (the item model's "clonewars:filled" override). */
    private static void clientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> ItemProperties.register(ModItems.GENETIC_SAMPLER.get(), ResourceLocation.fromNamespaceAndPath(CloneWars.MODID, "filled"),
                (stack, level, entity, seed) -> stack.has(ModDataComponents.CLONE_TEMPLATE.get()) ? 1.0F : 0.0F));
    }

    private static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(ModMenus.CLONE_TANK.get(), CloneTankScreen::new);
        event.register(ModMenus.CLONE_INVENTORY.get(), CloneInventoryScreen::new);
    }
}

package com.clonewars.streamend;

import org.slf4j.Logger;

import com.clonewars.streamend.clone.CloneEvents;
import com.clonewars.streamend.remote.RemoteControl;
import net.minecraft.server.level.ServerPlayer;
import com.clonewars.streamend.command.ModCommands;
import com.clonewars.streamend.config.ServerConfig;
import com.clonewars.streamend.network.ModNetwork;
import com.clonewars.streamend.network.PingService;
import com.clonewars.streamend.registry.ModBlockEntities;
import com.clonewars.streamend.registry.ModBlocks;
import com.clonewars.streamend.registry.ModCreativeTabs;
import com.clonewars.streamend.registry.ModDataComponents;
import com.clonewars.streamend.registry.ModEntities;
import com.clonewars.streamend.registry.ModMenus;
import com.clonewars.streamend.registry.ModItems;
import com.mojang.logging.LogUtils;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * Common (client + dedicated server) entry point. Nothing in this class or the classes it
 * references may touch client-only code; client setup lives in {@link CloneWarsClient}.
 */
@Mod(CloneWars.MODID)
public class CloneWars {
    public static final String MODID = "clonewars";
    public static final Logger LOGGER = LogUtils.getLogger();

    public CloneWars(IEventBus modEventBus, ModContainer modContainer) {
        ModBlocks.BLOCKS.register(modEventBus);
        ModItems.ITEMS.register(modEventBus);
        ModCreativeTabs.TABS.register(modEventBus);
        ModDataComponents.COMPONENTS.register(modEventBus);
        ModEntities.ENTITY_TYPES.register(modEventBus);
        ModBlockEntities.BLOCK_ENTITY_TYPES.register(modEventBus);
        ModMenus.MENUS.register(modEventBus);

        modEventBus.addListener(ModNetwork::registerPayloads);
        modEventBus.addListener(ModEntities::registerAttributes);

        NeoForge.EVENT_BUS.addListener(this::onRegisterCommands);
        NeoForge.EVENT_BUS.addListener(CloneEvents::onEntityJoin);
        NeoForge.EVENT_BUS.addListener(CloneEvents::onEntityInteract);
        NeoForge.EVENT_BUS.addListener(CloneEvents::onServerStopped);
        NeoForge.EVENT_BUS.addListener(CloneEvents::onServerTick);
        NeoForge.EVENT_BUS.addListener(CloneEvents::onPlayerLoggedIn);
        NeoForge.EVENT_BUS.addListener(this::onPlayerLoggedOut);

        // Gameplay values live in a SERVER config so they are per-world and synced in multiplayer.
        modContainer.registerConfig(ModConfig.Type.SERVER, ServerConfig.SPEC);
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        ModCommands.register(event.getDispatcher());
    }

    private void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        PingService.forget(event.getEntity().getUUID());
        if (event.getEntity() instanceof ServerPlayer player) {
            RemoteControl.onLogout(player);
        }
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }

    /** Logs only when the debugLogging option is enabled (safe to call before the config loads). */
    public static void debug(String message, Object... args) {
        if (ServerConfig.debugLogging()) {
            LOGGER.info("[debug] " + message, args);
        }
    }
}

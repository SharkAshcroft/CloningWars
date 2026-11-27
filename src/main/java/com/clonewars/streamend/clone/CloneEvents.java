package com.clonewars.streamend.clone;

import com.clonewars.streamend.clone.storage.CloneStorage;
import com.clonewars.streamend.remote.RemoteControl;
import com.clonewars.streamend.entity.CloneEntity;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

public final class CloneEvents {
    private CloneEvents() {}

    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof CloneEntity clone) {
            CloneManager.onJoin(clone, event);
        }
    }

    /**
     * Only the owner may interact with a clone at all. This also stops other players from renaming it with a name
     * tag or applying other item interactions, which would otherwise bypass the owner check in the entity.
     */
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getLevel().isClientSide() || !(event.getTarget() instanceof CloneEntity clone)) {
            return;
        }
        Player player = event.getEntity();
        if (clone.isOwnedBy(player)) {
            return;
        }
        event.setCancellationResult(InteractionResult.FAIL);
        event.setCanceled(true);
        if (player instanceof ServerPlayer serverPlayer && event.getHand() == InteractionHand.MAIN_HAND) {
            serverPlayer.displayClientMessage(Component.translatable("message.clonewars.clone.not_owner"), true);
        }
    }

    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            CloneManager.deliverLossNotices(player);
            Notifier.deliver(player);
            CloneStorage.reconcile(player.server);
            RemoteControl.reconcileAll(player.server);
            int unhoused = CloneStorage.unhoused(player.server, player.getUUID()).size();
            if (unhoused > 0) {
                player.sendSystemMessage(Component.translatable("message.clonewars.tank.unhoused_notice", unhoused));
            }
        }
    }

    /** Every 30 seconds, checks that the tanks clones are filed under still exist (chunks may have changed while unloaded). */
    public static void onServerTick(ServerTickEvent.Post event) {
        RemoteControl.tick(event.getServer());
        if (event.getServer().getTickCount() % 600 == 0) {
            CloneStorage.reconcile(event.getServer());
            RemoteControl.reconcileAll(event.getServer());
        }
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        CloneManager.clearLoaded();
        RemoteControl.clear();
    }
}

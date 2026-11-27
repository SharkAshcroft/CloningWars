package com.clonewars.streamend.clone;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Tells an owner something about their clones: at once if they are online, otherwise at their next login. */
public final class Notifier {
    private Notifier() {}

    /** @param args plain values only (names, numbers); they are stored as text if the owner is offline */
    public static void tell(MinecraftServer server, @Nullable UUID owner, String key, Object... args) {
        if (owner == null) {
            return;
        }
        ServerPlayer player = server.getPlayerList().getPlayer(owner);
        if (player != null) {
            player.sendSystemMessage(Component.translatable(key, args));
            return;
        }
        List<String> text = new ArrayList<>();
        for (Object arg : args) {
            text.add(String.valueOf(arg));
        }
        CloneRegistry.get(server).addNotice(owner, key, text);
    }

    /** Delivers everything queued while the player was away. */
    public static void deliver(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        for (CloneRegistry.Notice notice : CloneRegistry.get(server).drainNotices(player.getUUID())) {
            player.sendSystemMessage(Component.translatable(notice.key(), notice.args().toArray()));
        }
    }
}

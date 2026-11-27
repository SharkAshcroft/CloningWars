package com.clonewars.streamend.network;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.clonewars.streamend.CloneWars;

import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.server.level.ServerPlayer;

/**
 * Server-side bookkeeping for the network self-test. It shows the pattern every later packet
 * follows: the server issues the state, and a client message is accepted only if it matches it.
 */
public final class PingService {
    private static final Map<UUID, Long> PENDING = new ConcurrentHashMap<>();

    private PingService() {}

    public static void start(ServerPlayer player) {
        long nonce = player.getRandom().nextLong();
        PENDING.put(player.getUUID(), nonce);
        PacketDistributor.sendToPlayer(player, new PingPayload(nonce));
        CloneWars.debug("ping issued to {}", player.getGameProfile().getName());
    }

    /** @return true if the nonce is the one issued to this player (and consumes it). */
    public static boolean complete(ServerPlayer player, long nonce) {
        return PENDING.remove(player.getUUID(), nonce);
    }

    public static void forget(UUID player) {
        PENDING.remove(player);
    }
}

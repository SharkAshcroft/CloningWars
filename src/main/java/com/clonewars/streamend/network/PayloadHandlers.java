package com.clonewars.streamend.network;

import com.clonewars.streamend.CloneWars;
import com.clonewars.streamend.remote.RemoteControl;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Payload handlers. Kept free of client-only classes so they are safe on a dedicated server. */
public final class PayloadHandlers {
    private PayloadHandlers() {}

    /** Runs on the client: just echo the nonce back. */
    public static void onPing(PingPayload payload, IPayloadContext context) {
        context.reply(new PongPayload(payload.nonce()));
    }

    /** Runs on the server: something chosen in the roster panel. */
    public static void onRosterAction(RosterActionPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) {
            RemoteControl.handleAction(player, payload.cloneId(), payload.action());
        }
    }

    /** Runs on the server: this tick's keys and view from a player remote controlling a clone (ignored if they are not). */
    public static void onRemoteInput(RemoteInputPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) {
            RemoteControl.onInput(player, payload.input());
        }
    }

    /** Runs on the server: validate before acting. */
    public static void onPong(PongPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }
        if (!PingService.complete(player, payload.nonce())) {
            CloneWars.debug("rejected unsolicited pong from {}", player.getGameProfile().getName());
            return;
        }
        player.displayClientMessage(Component.translatable("message.clonewars.ping.ok"), false);
    }
}

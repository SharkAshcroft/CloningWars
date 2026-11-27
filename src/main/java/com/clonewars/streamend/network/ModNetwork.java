package com.clonewars.streamend.network;

import com.clonewars.streamend.client.ClientPayloadHandlers;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class ModNetwork {
    /** Bump when any payload's wire format changes; mismatched clients are refused on connect. */
    public static final String PROTOCOL_VERSION = "2";

    private ModNetwork() {}

    public static void registerPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(PROTOCOL_VERSION);
        registrar.playToClient(PingPayload.TYPE, PingPayload.STREAM_CODEC, PayloadHandlers::onPing);
        registrar.playToServer(PongPayload.TYPE, PongPayload.STREAM_CODEC, PayloadHandlers::onPong);
        // Stage 5: remote control
        registrar.playToClient(RosterPayload.TYPE, RosterPayload.STREAM_CODEC, ClientPayloadHandlers::onRoster);
        registrar.playToClient(RemoteStatePayload.TYPE, RemoteStatePayload.STREAM_CODEC, ClientPayloadHandlers::onRemoteState);
        registrar.playToClient(RemoteHotbarPayload.TYPE, RemoteHotbarPayload.STREAM_CODEC, ClientPayloadHandlers::onRemoteHotbar);
        registrar.playToServer(RosterActionPayload.TYPE, RosterActionPayload.STREAM_CODEC, PayloadHandlers::onRosterAction);
        registrar.playToServer(RemoteInputPayload.TYPE, RemoteInputPayload.STREAM_CODEC, PayloadHandlers::onRemoteInput);
    }
}

package com.clonewars.streamend.client;

import com.clonewars.streamend.client.remote.RemoteClient;
import com.clonewars.streamend.client.screen.RosterScreen;
import com.clonewars.streamend.network.RemoteHotbarPayload;
import com.clonewars.streamend.network.RemoteStatePayload;
import com.clonewars.streamend.network.RosterPayload;

import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Handlers for packets that only matter on the client. They are kept out of the common handler class so a dedicated server never loads client code. */
public final class ClientPayloadHandlers {
    private ClientPayloadHandlers() {}

    public static void onRoster(RosterPayload payload, IPayloadContext context) {
        RosterScreen.open(payload.entries());
    }

    public static void onRemoteHotbar(RemoteHotbarPayload payload, IPayloadContext context) {
        RemoteClient.onHotbar(payload.stacks(), payload.selected());
    }

    public static void onRemoteState(RemoteStatePayload payload, IPayloadContext context) {
        RemoteClient.onState(payload.entityId(), payload.name(), payload.range(), payload.degrades());
    }
}

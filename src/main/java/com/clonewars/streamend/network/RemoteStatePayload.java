package com.clonewars.streamend.network;

import com.clonewars.streamend.CloneWars;

import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import io.netty.buffer.ByteBuf;

/** Server to client: remote control started (the clone's entity id, name, the range and whether the signal degrades) or ended (entity id -1). The client switches its camera. */
public record RemoteStatePayload(int entityId, String name, int range, boolean degrades) implements CustomPacketPayload {
    public static final Type<RemoteStatePayload> TYPE = new Type<>(CloneWars.id("remote_state"));
    public static final StreamCodec<ByteBuf, RemoteStatePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, RemoteStatePayload::entityId,
            ByteBufCodecs.STRING_UTF8, RemoteStatePayload::name,
            ByteBufCodecs.VAR_INT, RemoteStatePayload::range,
            ByteBufCodecs.BOOL, RemoteStatePayload::degrades,
            RemoteStatePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

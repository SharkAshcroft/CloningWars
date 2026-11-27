package com.clonewars.streamend.network;

import com.clonewars.streamend.CloneWars;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server to client: asks the client to answer with a {@link PongPayload} carrying the same nonce. */
public record PingPayload(long nonce) implements CustomPacketPayload {
    public static final Type<PingPayload> TYPE = new Type<>(CloneWars.id("ping"));
    public static final StreamCodec<ByteBuf, PingPayload> STREAM_CODEC =
            ByteBufCodecs.VAR_LONG.map(PingPayload::new, PingPayload::nonce);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

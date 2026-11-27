package com.clonewars.streamend.network;

import com.clonewars.streamend.CloneWars;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client to server: reply to a {@link PingPayload}. The server only accepts the nonce it issued. */
public record PongPayload(long nonce) implements CustomPacketPayload {
    public static final Type<PongPayload> TYPE = new Type<>(CloneWars.id("pong"));
    public static final StreamCodec<ByteBuf, PongPayload> STREAM_CODEC =
            ByteBufCodecs.VAR_LONG.map(PongPayload::new, PongPayload::nonce);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

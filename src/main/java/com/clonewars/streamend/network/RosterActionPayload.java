package com.clonewars.streamend.network;

import java.util.UUID;

import com.clonewars.streamend.CloneWars;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client to server: something chosen in the roster panel (or the release key). The server checks ownership and everything else itself. */
public record RosterActionPayload(UUID cloneId, int action) implements CustomPacketPayload {
    public static final int CONTROL = 0;
    // 1 was RECALL (removed from the controller); the ids below keep their numbers
    public static final int TOGGLE_FOLLOW = 2;
    public static final int RELEASE = 3;
    public static final int REFRESH = 4;
    public static final int DROP_ONE = 5;
    public static final int DROP_STACK = 6;
    public static final int OPEN_INVENTORY = 7;
    public static final int SWAP_HANDS = 8;

    public static final Type<RosterActionPayload> TYPE = new Type<>(CloneWars.id("roster_action"));
    public static final StreamCodec<ByteBuf, RosterActionPayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, RosterActionPayload::cloneId,
            ByteBufCodecs.VAR_INT, RosterActionPayload::action,
            RosterActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

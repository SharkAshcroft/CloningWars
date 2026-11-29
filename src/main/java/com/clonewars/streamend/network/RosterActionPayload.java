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
    // while a clone's own screen (a chest, a crafting table...) is open: close it with the clone doing the tidying, throw the cursor stack, throw a slot's item.
    // The numbers ride in the id: DROP_CARRIED uses its low half (0 = all, 1 = one), DROP_SLOT uses the high half for the menu slot and the low half the same way.
    public static final int CLOSE_MENU = 9;
    public static final int DROP_CARRIED = 10;
    public static final int DROP_SLOT = 11;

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

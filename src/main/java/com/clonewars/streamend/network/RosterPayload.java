package com.clonewars.streamend.network;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.clonewars.streamend.CloneWars;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server to client: the player's clones for the roster panel (opens it, or refreshes it if it is already open). */
public record RosterPayload(List<Entry> entries) implements CustomPacketPayload {
    /** One clone as the panel shows it. {@code distance} is negative when it is not in the player's dimension or not loaded. */
    public record Entry(UUID id, String name, String state, float health, float maxHealth, String dimension, int x, int y, int z, boolean loaded,
            float distance, boolean canControl, boolean controlling, String mode) {}

    public static final Type<RosterPayload> TYPE = new Type<>(CloneWars.id("roster"));
    public static final StreamCodec<FriendlyByteBuf, RosterPayload> STREAM_CODEC = StreamCodec.of(RosterPayload::encode, RosterPayload::decode);

    private static void encode(FriendlyByteBuf buf, RosterPayload payload) {
        buf.writeVarInt(payload.entries().size());
        for (Entry e : payload.entries()) {
            buf.writeUUID(e.id());
            buf.writeUtf(e.name(), 64);
            buf.writeUtf(e.state(), 32);
            buf.writeFloat(e.health());
            buf.writeFloat(e.maxHealth());
            buf.writeUtf(e.dimension(), 128);
            buf.writeInt(e.x());
            buf.writeInt(e.y());
            buf.writeInt(e.z());
            buf.writeBoolean(e.loaded());
            buf.writeFloat(e.distance());
            buf.writeBoolean(e.canControl());
            buf.writeBoolean(e.controlling());
            buf.writeUtf(e.mode(), 32);
        }
    }

    private static RosterPayload decode(FriendlyByteBuf buf) {
        int count = Math.min(buf.readVarInt(), 256);
        List<Entry> entries = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            entries.add(new Entry(buf.readUUID(), buf.readUtf(64), buf.readUtf(32), buf.readFloat(), buf.readFloat(), buf.readUtf(128), buf.readInt(),
                    buf.readInt(), buf.readInt(), buf.readBoolean(), buf.readFloat(), buf.readBoolean(), buf.readBoolean(), buf.readUtf(32)));
        }
        return new RosterPayload(entries);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

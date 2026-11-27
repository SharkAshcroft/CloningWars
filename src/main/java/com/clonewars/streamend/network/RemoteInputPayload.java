package com.clonewars.streamend.network;

import com.clonewars.streamend.CloneWars;
import com.clonewars.streamend.remote.RemoteInput;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client to server, every tick while remote controlling: the keys and the view. The server clamps everything in it. */
public record RemoteInputPayload(RemoteInput input) implements CustomPacketPayload {
    public static final Type<RemoteInputPayload> TYPE = new Type<>(CloneWars.id("remote_input"));
    public static final StreamCodec<FriendlyByteBuf, RemoteInputPayload> STREAM_CODEC = StreamCodec.of(RemoteInputPayload::encode, RemoteInputPayload::decode);

    private static void encode(FriendlyByteBuf buf, RemoteInputPayload payload) {
        RemoteInput in = payload.input();
        buf.writeFloat(in.forward());
        buf.writeFloat(in.strafe());
        buf.writeFloat(in.yaw());
        buf.writeFloat(in.pitch());
        int flags = (in.jump() ? 1 : 0) | (in.sneak() ? 2 : 0) | (in.sprint() ? 4 : 0) | (in.attack() ? 8 : 0) | (in.use() ? 16 : 0);
        buf.writeByte(flags);
        buf.writeByte(in.hotbar());
    }

    private static RemoteInputPayload decode(FriendlyByteBuf buf) {
        float forward = buf.readFloat();
        float strafe = buf.readFloat();
        float yaw = buf.readFloat();
        float pitch = buf.readFloat();
        int flags = buf.readByte();
        int hotbar = buf.readByte();
        return new RemoteInputPayload(new RemoteInput(forward, strafe, (flags & 1) != 0, (flags & 2) != 0, (flags & 4) != 0, (flags & 8) != 0,
                (flags & 16) != 0, yaw, pitch, hotbar));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

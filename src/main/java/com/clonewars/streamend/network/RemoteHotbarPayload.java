package com.clonewars.streamend.network;

import java.util.List;

import com.clonewars.streamend.CloneWars;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;

/**
 * Server to client while remote controlling: what is in the clone's nine hotbar slots (the held item shown in the selected slot) and which slot is
 * selected, so the HUD can show a real hotbar. Sent only when something in it changed.
 */
public record RemoteHotbarPayload(List<ItemStack> stacks, int selected) implements CustomPacketPayload {
    public static final Type<RemoteHotbarPayload> TYPE = new Type<>(CloneWars.id("remote_hotbar"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RemoteHotbarPayload> STREAM_CODEC = StreamCodec.composite(
            ItemStack.OPTIONAL_LIST_STREAM_CODEC, RemoteHotbarPayload::stacks,
            ByteBufCodecs.VAR_INT, RemoteHotbarPayload::selected,
            RemoteHotbarPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

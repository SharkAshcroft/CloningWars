package com.clonewars.streamend.skin;

import java.util.Collection;
import java.util.Optional;

import com.mojang.authlib.properties.Property;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Server state captured on the server thread before any async work starts. */
public record ResolveContext(Optional<OnlinePlayer> onlinePlayer) {
    /** @param texturesProperty base64 "textures" profile property, or null if the server supplies none */
    public record OnlinePlayer(String name, String texturesProperty) {}

    public static ResolveContext empty() {
        return new ResolveContext(Optional.empty());
    }

    /** Must be called on the server thread. */
    public static ResolveContext snapshot(MinecraftServer server, String name) {
        ServerPlayer player = server.getPlayerList().getPlayerByName(name);
        if (player == null) {
            return empty();
        }
        Collection<Property> props = player.getGameProfile().getProperties().get("textures");
        String value = props.isEmpty() ? null : props.iterator().next().value();
        return new ResolveContext(Optional.of(new OnlinePlayer(player.getGameProfile().getName(), value)));
    }
}

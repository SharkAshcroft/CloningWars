package com.clonewars.streamend.skin;

import java.util.Optional;

/**
 * Skin of a player who is online on THIS server, read from the profile properties the server already holds.
 * Works for online-mode servers and for offline/proxy servers that attach textures (skin plugins). Aternos is just
 * a host: whatever the server's configuration supplies is what you get. Offline-mode names are not verified identities.
 */
public final class ServerPlayerSkinProvider implements SkinProvider {
    @Override
    public String id() {
        return "server";
    }

    @Override
    public boolean cacheable() {
        return false;   // depends on who is online right now
    }

    @Override
    public SkinResult resolve(String input, SkinSettings settings, ResolveContext context) {
        if (context.onlinePlayer().isEmpty()) {
            return SkinResult.failure(id(), SkinStatus.NOT_FOUND, "player is not online on this server");
        }
        ResolveContext.OnlinePlayer player = context.onlinePlayer().get();
        if (player.texturesProperty() == null) {
            return SkinResult.failure(id(), SkinStatus.NO_TEXTURE, "this server supplies no skin for the player");
        }
        Optional<TexturesJson.SkinTexture> texture = TexturesJson.parseBase64(player.texturesProperty());
        if (texture.isEmpty()) {
            return SkinResult.failure(id(), SkinStatus.NO_TEXTURE, "server skin data has no skin texture");
        }
        return SkinResult.ok(id(), "server:" + player.name(), player.name(), texture.get().url(), texture.get().slim());
    }
}

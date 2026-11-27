package com.clonewars.streamend.skin;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

/** Official Minecraft profiles: name -> UUID -> session server profile -> textures property. Public endpoints, no login. */
public final class MojangSkinProvider implements SkinProvider {
    private static final String LOOKUP = "https://api.mojang.com/minecraft/profile/lookup/name/";
    private static final String PROFILE = "https://sessionserver.mojang.com/session/minecraft/profile/";

    @Override
    public String id() {
        return "mojang";
    }

    @Override
    public boolean usesBackoff() {
        return true;
    }

    @Override
    public SkinResult resolve(String input, SkinSettings settings, ResolveContext context) {
        if (!input.matches("[A-Za-z0-9_]{1,16}")) {
            return SkinResult.failure(id(), SkinStatus.INVALID_INPUT, "not a valid Minecraft username");
        }
        try {
            SafeHttp.Response lookup = SafeHttp.get(LOOKUP + URLEncoder.encode(input, StandardCharsets.UTF_8),
                    16_384, settings.timeout(), "application/json");
            SkinResult early = statusFailure(lookup.status());
            if (early != null) {
                return early;
            }
            JsonObject profile = JsonParser.parseString(new String(lookup.body(), StandardCharsets.UTF_8)).getAsJsonObject();
            String rawId = profile.get("id").getAsString();
            String name = profile.has("name") ? profile.get("name").getAsString() : input;
            String uuid = dashed(rawId);

            SafeHttp.Response session = SafeHttp.get(PROFILE + rawId, 65_536, settings.timeout(), "application/json");
            early = statusFailure(session.status());
            if (early != null) {
                return early;
            }
            JsonObject sessionProfile = JsonParser.parseString(new String(session.body(), StandardCharsets.UTF_8)).getAsJsonObject();
            JsonArray properties = sessionProfile.has("properties") ? sessionProfile.getAsJsonArray("properties") : new JsonArray();
            for (JsonElement e : properties) {
                JsonObject property = e.getAsJsonObject();
                if ("textures".equals(property.get("name").getAsString())) {
                    Optional<TexturesJson.SkinTexture> texture = TexturesJson.parseBase64(property.get("value").getAsString());
                    if (texture.isPresent()) {
                        return SkinResult.ok(id(), "mojang:" + uuid, name, texture.get().url(), texture.get().slim());
                    }
                }
            }
            return SkinResult.failure(id(), SkinStatus.NO_TEXTURE, "account has no custom skin");
        } catch (IOException | JsonParseException | IllegalStateException | NullPointerException | ClassCastException e) {
            return SkinResult.failure(id(), SkinStatus.UNAVAILABLE, e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private SkinResult statusFailure(int status) {
        if (status == 200) {
            return null;
        }
        if (status == 204 || status == 404) {
            return SkinResult.failure(id(), SkinStatus.NOT_FOUND, "no such profile");
        }
        if (status == 429) {
            return SkinResult.failure(id(), SkinStatus.RATE_LIMITED, "Mojang rate limit");
        }
        return SkinResult.failure(id(), SkinStatus.UNAVAILABLE, "HTTP " + status);
    }

    static String dashed(String hex) {
        if (hex.length() != 32) {
            return hex;
        }
        return hex.substring(0, 8) + "-" + hex.substring(8, 12) + "-" + hex.substring(12, 16) + "-"
                + hex.substring(16, 20) + "-" + hex.substring(20);
    }
}

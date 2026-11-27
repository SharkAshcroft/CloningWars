package com.clonewars.streamend.skin;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

/** Parses the textures JSON used by Mojang (inside a base64 property) and by Ely.by's /textures endpoint. */
public final class TexturesJson {
    public record SkinTexture(String url, boolean slim) {}

    private TexturesJson() {}

    public static Optional<SkinTexture> parseBase64(String base64) {
        if (base64 == null || base64.isEmpty() || base64.length() > 16_384) {
            return Optional.empty();
        }
        try {
            return parse(new String(Base64.getDecoder().decode(base64), StandardCharsets.UTF_8));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** Accepts both {"textures":{"SKIN":{...}}} and {"SKIN":{...}}. */
    public static Optional<SkinTexture> parse(String json) {
        try {
            JsonElement element = JsonParser.parseString(json);
            if (!element.isJsonObject()) {
                return Optional.empty();
            }
            JsonObject root = element.getAsJsonObject();
            JsonObject textures = root.has("textures") && root.get("textures").isJsonObject()
                    ? root.getAsJsonObject("textures") : root;
            if (!textures.has("SKIN") || !textures.get("SKIN").isJsonObject()) {
                return Optional.empty();
            }
            JsonObject skin = textures.getAsJsonObject("SKIN");
            if (!skin.has("url") || !skin.get("url").isJsonPrimitive()) {
                return Optional.empty();
            }
            boolean slim = false;
            if (skin.has("metadata") && skin.get("metadata").isJsonObject()) {
                JsonObject metadata = skin.getAsJsonObject("metadata");
                if (metadata.has("model") && metadata.get("model").isJsonPrimitive()) {
                    slim = "slim".equalsIgnoreCase(metadata.get("model").getAsString());
                }
            }
            return Optional.of(new SkinTexture(skin.get("url").getAsString(), slim));
        } catch (JsonParseException | IllegalStateException | UnsupportedOperationException e) {
            return Optional.empty();
        }
    }
}

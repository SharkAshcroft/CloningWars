package com.clonewars.streamend.skin;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * Ely.by skins system (https://docs.ely.by/en/skins-system.html). Uses /textures/{nickname} for the skin URL and
 * model, and falls back to /skins/{nickname}.png when the JSON is unusable. Note from the docs: Ely.by proxies
 * premium Minecraft skins for names it has no local skin for, so results can overlap with the Mojang provider.
 */
public final class ElyBySkinProvider implements SkinProvider {
    private static final String BASE = "https://skinsystem.ely.by";

    @Override
    public String id() {
        return "elyby";
    }

    @Override
    public boolean usesBackoff() {
        return true;
    }

    @Override
    public SkinResult resolve(String input, SkinSettings settings, ResolveContext context) {
        if (!input.matches("[\\p{L}\\p{N}_.\\- ]{1,64}")) {
            return SkinResult.failure(id(), SkinStatus.INVALID_INPUT, "not a valid Ely.by nickname");
        }
        String encoded = URLEncoder.encode(input, StandardCharsets.UTF_8).replace("+", "%20");
        String identity = "ely.by:" + input;
        boolean jsonWithoutSkin = false;
        try {
            SafeHttp.Response textures = SafeHttp.get(BASE + "/textures/" + encoded, 16_384, settings.timeout(), "application/json");
            int status = textures.status();
            if (status == 204 || status == 404) {
                return SkinResult.failure(id(), SkinStatus.NOT_FOUND, "no textures for this nickname");
            }
            if (status == 429) {
                return SkinResult.failure(id(), SkinStatus.RATE_LIMITED, "Ely.by rate limit");
            }
            if (status == 200) {
                Optional<TexturesJson.SkinTexture> texture =
                        TexturesJson.parse(new String(textures.body(), StandardCharsets.UTF_8));
                if (texture.isPresent()) {
                    return SkinResult.ok(id(), identity, input, texture.get().url(), texture.get().slim());
                }
                jsonWithoutSkin = true;   // e.g. a cape but no skin: try the plain skin image
            }
        } catch (IOException e) {
            // fall through to the image endpoint
        }
        try {
            String url = BASE + "/skins/" + encoded + ".png";
            SafeHttp.Response png = SafeHttp.get(url, 65_536, settings.timeout(), "image/png");
            if (png.status() == 404) {
                return SkinResult.failure(id(), jsonWithoutSkin ? SkinStatus.NO_TEXTURE : SkinStatus.NOT_FOUND, "no skin image");
            }
            if (png.status() == 200 && PngInfo.read(png.body()).filter(PngInfo::isSkinSized).isPresent()) {
                return SkinResult.ok(id(), identity, input, url, false);
            }
            return SkinResult.failure(id(), SkinStatus.UNAVAILABLE, "skin image endpoint returned HTTP " + png.status());
        } catch (IOException e) {
            return SkinResult.failure(id(), SkinStatus.UNAVAILABLE, "IOException: " + e.getMessage());
        }
    }
}

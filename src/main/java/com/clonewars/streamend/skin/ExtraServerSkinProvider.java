package com.clonewars.streamend.skin;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/** A skin server configured in extraSkinServers (id|https://host/{name}|png or json). */
public final class ExtraServerSkinProvider implements SkinProvider {
    private final SkinSettings.ExtraServer server;

    public ExtraServerSkinProvider(SkinSettings.ExtraServer server) {
        this.server = server;
    }

    @Override
    public String id() {
        return server.id();
    }

    @Override
    public boolean usesBackoff() {
        return true;
    }

    @Override
    public SkinResult resolve(String input, SkinSettings settings, ResolveContext context) {
        if (!input.matches("[\\p{L}\\p{N}_.\\- ]{1,64}")) {
            return SkinResult.failure(id(), SkinStatus.INVALID_INPUT, "invalid nickname");
        }
        String url = server.template().replace("{name}", URLEncoder.encode(input, StandardCharsets.UTF_8).replace("+", "%20"));
        boolean json = server.format().equals("json");
        try {
            SafeHttp.Response response = SafeHttp.get(url, json ? 16_384 : 65_536, settings.timeout(), json ? "application/json" : "image/png");
            int status = response.status();
            if (status == 204 || status == 404) {
                return SkinResult.failure(id(), SkinStatus.NOT_FOUND, "no skin");
            }
            if (status == 429) {
                return SkinResult.failure(id(), SkinStatus.RATE_LIMITED, "rate limited");
            }
            if (status != 200) {
                return SkinResult.failure(id(), SkinStatus.UNAVAILABLE, "HTTP " + status);
            }
            String identity = id() + ":" + input;
            if (json) {
                Optional<TexturesJson.SkinTexture> texture = TexturesJson.parse(new String(response.body(), StandardCharsets.UTF_8));
                return texture.isPresent()
                        ? SkinResult.ok(id(), identity, input, texture.get().url(), texture.get().slim())
                        : SkinResult.failure(id(), SkinStatus.NO_TEXTURE, "response has no skin");
            }
            if (PngInfo.read(response.body()).filter(PngInfo::isSkinSized).isEmpty()) {
                return SkinResult.failure(id(), SkinStatus.NO_TEXTURE, "response is not a 64x64/64x32 PNG");
            }
            return SkinResult.ok(id(), identity, input, url, false);
        } catch (IOException e) {
            return SkinResult.failure(id(), SkinStatus.UNAVAILABLE, "IOException: " + e.getMessage());
        }
    }
}

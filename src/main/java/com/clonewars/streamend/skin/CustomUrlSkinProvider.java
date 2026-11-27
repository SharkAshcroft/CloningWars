package com.clonewars.streamend.skin;

import java.io.IOException;
import java.net.URI;

/** A direct URL to a 64x64 or 64x32 PNG, limited to hosts on customSkinHostAllowlist. Input: "https://... [slim]". */
public final class CustomUrlSkinProvider implements SkinProvider {
    @Override
    public String id() {
        return "custom";
    }

    @Override
    public SkinResult resolve(String input, SkinSettings settings, ResolveContext context) {
        if (!settings.allowCustom()) {
            return SkinResult.failure(id(), SkinStatus.DISABLED, "custom skin URLs are disabled in the config");
        }
        String[] parts = input.trim().split("\\s+");
        boolean slim = parts.length > 1 && parts[1].equalsIgnoreCase("slim");
        try {
            URI uri = UrlValidator.validate(parts[0]);
            if (!UrlValidator.hostAllowed(uri, settings.hostAllowlist())) {
                return SkinResult.failure(id(), SkinStatus.DISABLED, "host is not on customSkinHostAllowlist");
            }
            SafeHttp.Response response = SafeHttp.get(uri.toString(), 65_536, settings.timeout(), "image/png");
            if (response.status() == 404) {
                return SkinResult.failure(id(), SkinStatus.NOT_FOUND, "no file at that URL");
            }
            if (response.status() != 200) {
                return SkinResult.failure(id(), SkinStatus.UNAVAILABLE, "HTTP " + response.status());
            }
            if (PngInfo.read(response.body()).filter(PngInfo::isSkinSized).isEmpty()) {
                return SkinResult.failure(id(), SkinStatus.INVALID_INPUT, "not a 64x64 or 64x32 PNG");
            }
            return SkinResult.ok(id(), "custom:" + uri, "", uri.toString(), slim);
        } catch (IOException e) {
            return SkinResult.failure(id(), SkinStatus.INVALID_INPUT, e.getMessage());
        }
    }
}

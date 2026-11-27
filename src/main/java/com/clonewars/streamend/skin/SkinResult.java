package com.clonewars.streamend.skin;

/**
 * Normalised result every provider returns.
 *
 * @param providerId  id of the provider that produced this result (never "auto")
 * @param identity    provider-qualified identity, e.g. "mojang:069a79f4-..." or "ely.by:Name"
 * @param displayName human-readable player name (may be empty)
 * @param textureUrl  https URL of the 64x64 / 64x32 skin PNG, empty when there is none
 * @param slim        true for the slim (Alex-style) model
 * @param detail      short technical note for logs and debugging
 */
public record SkinResult(SkinStatus status, String providerId, String identity, String displayName,
                         String textureUrl, boolean slim, String detail) {
    public static final int MAX_URL_LENGTH = 512;

    public static SkinResult ok(String providerId, String identity, String displayName, String url, boolean slim) {
        if (url == null || url.isEmpty() || url.length() > MAX_URL_LENGTH) {
            return failure(providerId, SkinStatus.UNAVAILABLE, "texture URL missing or too long");
        }
        return new SkinResult(SkinStatus.OK, providerId, identity, displayName == null ? "" : displayName, url, slim, "");
    }

    public static SkinResult failure(String providerId, SkinStatus status, String detail) {
        return new SkinResult(status, providerId, "", "", "", false, detail == null ? "" : detail);
    }

    public boolean hasTexture() {
        return status == SkinStatus.OK && !textureUrl.isEmpty();
    }
}

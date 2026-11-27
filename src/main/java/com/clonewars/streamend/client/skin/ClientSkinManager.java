package com.clonewars.streamend.client.skin;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.Optional;
import java.util.LinkedHashMap;
import java.util.UUID;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import com.clonewars.streamend.CloneWars;
import com.clonewars.streamend.entity.CloneEntity;
import com.clonewars.streamend.skin.PngInfo;
import com.clonewars.streamend.skin.SafeHttp;
import com.clonewars.streamend.skin.SkinDiskCache;
import com.clonewars.streamend.skin.SkinService;
import com.mojang.blaze3d.platform.NativeImage;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.loading.FMLPaths;

/**
 * Downloads, validates and caches clone skins on the client. The URL comes from the server; every download goes
 * through the same checks as the server (public HTTPS hosts only, size cap, PNG header, 64x64 or 64x32). While a
 * skin loads, or if it fails, the default skin is shown, so a clone is never invisible. All state is touched on the
 * render thread only.
 */
public final class ClientSkinManager {
    private static final int MAX_TEXTURES = 64;
    private static final long RETRY_AFTER_MS = 30_000L;

    private enum State { LOADING, READY, FAILED }

    private static final class Entry {
        State state = State.LOADING;
        ResourceLocation texture;
        long failedAt;
    }

    private static SkinDiskCache diskCache;
    private static final LinkedHashMap<String, Entry> ENTRIES = new LinkedHashMap<>(32, 0.75f, true);

    private ClientSkinManager() {}

    public static ResourceLocation textureFor(CloneEntity clone) {
        return textureFor(clone.getSkinUrl(), clone.getCloneId().orElse(clone.getUUID()));
    }

    /** Slim only when the downloaded skin is the one being drawn; while loading, the fallback skin's own model is used. */
    public static boolean isSlim(CloneEntity clone) {
        return isSlim(clone.getSkinUrl(), clone.isSlimSkin(), clone.getCloneId().orElse(clone.getUUID()));
    }

    /** Texture for a skin URL (empty or still downloading: the stable default skin for {@code fallbackId}). Used by the tank too. */
    public static ResourceLocation textureFor(String url, UUID fallbackId) {
        if (!url.isEmpty()) {
            ResourceLocation loaded = lookup(url);
            if (loaded != null) {
                return loaded;
            }
        }
        return DefaultPlayerSkin.get(fallbackId).texture();
    }

    public static boolean isSlim(String url, boolean slimFlag, UUID fallbackId) {
        if (!url.isEmpty() && lookup(url) != null) {
            return slimFlag;
        }
        return DefaultPlayerSkin.get(fallbackId).model() == PlayerSkin.Model.SLIM;
    }

    private static ResourceLocation lookup(String url) {
        Entry entry = ENTRIES.get(url);
        if (entry == null) {
            entry = new Entry();
            ENTRIES.put(url, entry);
            download(url, entry);
            trim();
            return null;
        }
        if (entry.state == State.READY) {
            return entry.texture;
        }
        if (entry.state == State.FAILED && System.currentTimeMillis() - entry.failedAt > RETRY_AFTER_MS) {
            entry.state = State.LOADING;
            download(url, entry);
        }
        return null;
    }

    /** Skins are kept in <game dir>/clonewars/skin-cache so they survive restarts and still load offline. */
    private static synchronized SkinDiskCache diskCache() {
        if (diskCache == null) {
            diskCache = new SkinDiskCache(FMLPaths.GAMEDIR.get().resolve("clonewars").resolve("skin-cache"), 256, Duration.ofDays(7));
        }
        return diskCache;
    }

    private static void download(String url, Entry entry) {
        CompletableFuture.supplyAsync(() -> {
            SkinDiskCache cache = diskCache();
            Optional<byte[]> cached = cache.read(url, false);
            if (cached.isPresent()) {
                return cached.get();
            }
            try {
                SafeHttp.Response response = SafeHttp.get(url, 65_536, Duration.ofSeconds(10), "image/png");
                if (response.status() != 200) {
                    throw new IOException("HTTP " + response.status());
                }
                if (PngInfo.read(response.body()).filter(PngInfo::isSkinSized).isEmpty()) {
                    throw new IOException("not a 64x64 or 64x32 PNG");
                }
                cache.write(url, response.body());
                return response.body();
            } catch (IOException e) {
                Optional<byte[]> stale = cache.read(url, true);   // network failed: an old copy beats a default skin
                if (stale.isPresent()) {
                    return stale.get();
                }
                throw new CompletionException(e);
            }
        }, SkinService.executor()).whenComplete((bytes, error) ->
                Minecraft.getInstance().execute(() -> finish(url, entry, bytes, error)));
    }

    private static void finish(String url, Entry entry, byte[] bytes, Throwable error) {
        if (error != null || bytes == null) {
            fail(entry, url, error == null ? "no data" : String.valueOf(error.getCause() != null ? error.getCause() : error));
            return;
        }
        try {
            NativeImage image = SkinImageProcessor.process(NativeImage.read(new ByteArrayInputStream(bytes)));
            if (ENTRIES.get(url) != entry) {      // evicted while loading
                image.close();
                return;
            }
            ResourceLocation id = CloneWars.id("skins/" + hash(url));
            Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(image));
            entry.texture = id;
            entry.state = State.READY;
        } catch (IOException | RuntimeException e) {
            fail(entry, url, e.toString());
        }
    }

    private static void fail(Entry entry, String url, String why) {
        entry.state = State.FAILED;
        entry.failedAt = System.currentTimeMillis();
        CloneWars.debug("clone skin download failed for {}: {}", url, why);
    }

    private static void trim() {
        Iterator<Map.Entry<String, Entry>> it = ENTRIES.entrySet().iterator();
        while (ENTRIES.size() > MAX_TEXTURES && it.hasNext()) {
            Map.Entry<String, Entry> eldest = it.next();
            if (eldest.getValue().state == State.LOADING) {
                continue;
            }
            if (eldest.getValue().texture != null) {
                Minecraft.getInstance().getTextureManager().release(eldest.getValue().texture);
            }
            it.remove();
        }
    }

    private static String hash(String url) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(url.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            return Integer.toHexString(url.hashCode()) + Integer.toHexString(url.length());
        }
    }
}

package com.clonewars.streamend.skin;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.clonewars.streamend.CloneWars;

import net.minecraft.server.MinecraftServer;

/**
 * Entry point for skin lookups. {@link #resolve} must be called on the server thread; all network work runs on
 * a small daemon pool, identical requests share one in-flight lookup, and the returned future never fails.
 */
public final class SkinService {
    private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(4, runnable -> {
        Thread thread = new Thread(runnable, "clonewars-skin");
        thread.setDaemon(true);
        return thread;
    });
    private static final SkinCache CACHE = new SkinCache();
    private static final ProviderBackoff BACKOFF = new ProviderBackoff();
    private static final ConcurrentHashMap<String, CompletableFuture<SkinResult>> IN_FLIGHT = new ConcurrentHashMap<>();

    private SkinService() {}

    /** Shared worker pool (also used by the client for texture downloads). */
    public static ExecutorService executor() {
        return EXECUTOR;
    }

    public static CompletableFuture<SkinResult> resolve(MinecraftServer server, String providerId, String input) {
        SkinSettings settings = SkinSettings.fromConfig();
        String pid = SkinProviders.normalize(providerId);
        String name = input == null ? "" : input.trim();
        if (name.isEmpty()) {
            return CompletableFuture.completedFuture(SkinResult.failure(pid, SkinStatus.INVALID_INPUT, "empty name"));
        }
        if (!SkinProviders.isAuto(pid) && SkinProviders.get(pid, settings) == null) {
            return CompletableFuture.completedFuture(SkinResult.failure(pid, SkinStatus.INVALID_INPUT, "unknown provider '" + providerId + "'"));
        }
        ResolveContext context = ResolveContext.snapshot(server, name);

        String key = pid + "|" + name.toLowerCase(Locale.ROOT);
        CompletableFuture<SkinResult> mine = new CompletableFuture<>();
        CompletableFuture<SkinResult> existing = IN_FLIGHT.putIfAbsent(key, mine);
        if (existing != null) {
            return existing;
        }
        CompletableFuture.supplyAsync(() -> run(pid, name, settings, context), EXECUTOR).whenComplete((result, error) -> {
            IN_FLIGHT.remove(key);
            if (error != null || result == null) {
                mine.complete(SkinResult.failure(pid, SkinStatus.UNAVAILABLE, String.valueOf(error)));
            } else {
                mine.complete(result);
            }
        });
        return mine;
    }

    private static SkinResult run(String pid, String name, SkinSettings settings, ResolveContext context) {
        if (!SkinProviders.isAuto(pid)) {
            return resolveOne(SkinProviders.get(pid, settings), name, settings, context);
        }
        SkinResult noTexture = null;
        SkinResult unavailable = null;
        List<String> order = settings.order();
        long deadline = System.nanoTime() + settings.timeout().toNanos() * 3;   // do not chain slow providers forever
        for (String rawId : order) {
            if (System.nanoTime() > deadline) {
                break;
            }
            SkinProvider provider = SkinProviders.get(SkinProviders.normalize(rawId), settings);
            if (provider == null || provider.id().equals("custom")) {
                continue;
            }
            SkinResult result = resolveOne(provider, name, settings, context);
            if (result.hasTexture()) {
                if (settings.debug()) {
                    CloneWars.LOGGER.info("[debug] auto skin for '{}' supplied by {}", name, result.providerId());
                }
                return result;
            }
            if (result.status() == SkinStatus.NO_TEXTURE && noTexture == null) {
                noTexture = result;
            } else if (result.status() == SkinStatus.UNAVAILABLE || result.status() == SkinStatus.RATE_LIMITED) {
                unavailable = result;
            }
        }
        if (noTexture != null) {
            return noTexture;
        }
        if (unavailable != null) {
            return unavailable;
        }
        return SkinResult.failure("auto", SkinStatus.NOT_FOUND, "no provider knows '" + name + "'");
    }

    private static SkinResult resolveOne(SkinProvider provider, String name, SkinSettings settings, ResolveContext context) {
        String key = provider.id() + ":" + name.toLowerCase(Locale.ROOT);
        if (provider.cacheable()) {
            var fresh = CACHE.fresh(key, settings.cacheTtl());
            if (fresh.isPresent()) {
                return fresh.get();
            }
        }
        boolean guarded = provider.usesBackoff();
        if (guarded && BACKOFF.isPaused(provider.id())) {
            var stale = CACHE.stale(key);
            if (stale.isPresent()) {
                return stale.get();
            }
            long seconds = (BACKOFF.remainingMillis(provider.id()) + 999) / 1000;
            return SkinResult.failure(provider.id(), SkinStatus.UNAVAILABLE, "paused after repeated failures, retry in " + seconds + "s");
        }
        SkinResult result;
        try {
            result = provider.resolve(name, settings, context);
        } catch (RuntimeException e) {
            result = SkinResult.failure(provider.id(), SkinStatus.UNAVAILABLE, "internal error: " + e);
        }
        if (guarded) {
            switch (result.status()) {
                case OK, NOT_FOUND, NO_TEXTURE -> BACKOFF.onSuccess(provider.id());
                case RATE_LIMITED -> BACKOFF.onRateLimited(provider.id());
                case UNAVAILABLE -> BACKOFF.onFailure(provider.id());
                default -> { }
            }
        }
        if (!provider.cacheable()) {
            return result;
        }
        switch (result.status()) {
            case OK, NOT_FOUND, NO_TEXTURE -> CACHE.put(key, result, settings.cacheMaxEntries());
            case UNAVAILABLE, RATE_LIMITED -> {
                var stale = CACHE.stale(key);
                if (stale.isPresent()) {
                    if (settings.debug()) {
                        CloneWars.LOGGER.info("[debug] {} unavailable for '{}', using cached skin", provider.id(), name);
                    }
                    return stale.get();
                }
            }
            default -> { }
        }
        return result;
    }
}

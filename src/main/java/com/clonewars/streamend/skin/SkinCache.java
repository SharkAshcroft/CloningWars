package com.clonewars.streamend.skin;

import java.time.Duration;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Bounded LRU cache of lookup results. Successful results expire after the configured TTL but are kept as
 * "stale" fallbacks, so a provider outage never loses a skin we already resolved. Misses (not found / no
 * texture) are remembered briefly so a typo is not re-requested over and over.
 */
public final class SkinCache {
    private static final long NEGATIVE_TTL_MS = 60_000L;

    private record Entry(SkinResult result, long storedAt) {}

    private final LinkedHashMap<String, Entry> map = new LinkedHashMap<>(64, 0.75f, true);

    public synchronized Optional<SkinResult> fresh(String key, Duration ttl) {
        Entry e = map.get(key);
        if (e == null) {
            return Optional.empty();
        }
        long age = System.currentTimeMillis() - e.storedAt();
        long limit = e.result().hasTexture() ? ttl.toMillis() : NEGATIVE_TTL_MS;
        return age <= limit ? Optional.of(e.result()) : Optional.empty();
    }

    /** A previously resolved valid skin, however old. */
    public synchronized Optional<SkinResult> stale(String key) {
        Entry e = map.get(key);
        return e != null && e.result().hasTexture() ? Optional.of(e.result()) : Optional.empty();
    }

    public synchronized void put(String key, SkinResult result, int maxEntries) {
        map.put(key, new Entry(result, System.currentTimeMillis()));
        Iterator<Map.Entry<String, Entry>> it = map.entrySet().iterator();
        while (map.size() > maxEntries && it.hasNext()) {
            it.next();
            it.remove();
        }
    }

    public synchronized int size() {
        return map.size();
    }
}

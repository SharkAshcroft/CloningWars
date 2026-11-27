package com.clonewars.streamend.ai;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Remembers destinations a clone failed to reach, for a while, so it does not pick the same unreachable spot again and again.
 * Small and bounded: the entry that expires soonest is dropped when it is full.
 */
public final class UnreachableMemory<K> {
    private final int capacity;
    private final Map<K, Long> blockedUntil = new HashMap<>();

    public UnreachableMemory(int capacity) {
        this.capacity = Math.max(1, capacity);
    }

    public void fail(K key, long now, int ticks) {
        prune(now);
        blockedUntil.put(key, now + ticks);
        while (blockedUntil.size() > capacity) {
            K soonest = null;
            long soonestAt = Long.MAX_VALUE;
            for (Map.Entry<K, Long> e : blockedUntil.entrySet()) {
                if (e.getValue() < soonestAt) {
                    soonestAt = e.getValue();
                    soonest = e.getKey();
                }
            }
            blockedUntil.remove(soonest);
        }
    }

    public boolean isBlocked(K key, long now) {
        Long until = blockedUntil.get(key);
        return until != null && until > now;
    }

    public void prune(long now) {
        Iterator<Map.Entry<K, Long>> it = blockedUntil.entrySet().iterator();
        while (it.hasNext()) {
            if (it.next().getValue() <= now) {
                it.remove();
            }
        }
    }

    public int size() {
        return blockedUntil.size();
    }

    public void clear() {
        blockedUntil.clear();
    }
}

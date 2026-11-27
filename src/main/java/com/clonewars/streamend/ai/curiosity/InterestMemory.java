package com.clonewars.streamend.ai.curiosity;

import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** What a clone has already looked at, and which kinds of thing it has met before. Bounded; it forgets the oldest. */
public final class InterestMemory {
    private static final int MAX_INSPECTED = 64;
    private static final int MAX_SEEN = 128;

    private final Map<String, Long> inspectedUntil = new HashMap<>();
    private final Set<String> seenTypes = new LinkedHashSet<>();

    public boolean isRecent(String key, long now) {
        Long until = inspectedUntil.get(key);
        return until != null && until > now;
    }

    public void markInspected(String key, long now, int cooldownTicks) {
        Iterator<Map.Entry<String, Long>> it = inspectedUntil.entrySet().iterator();
        while (it.hasNext()) {
            if (it.next().getValue() <= now) {
                it.remove();
            }
        }
        inspectedUntil.put(key, now + cooldownTicks);
        while (inspectedUntil.size() > MAX_INSPECTED) {
            String soonest = null;
            long soonestAt = Long.MAX_VALUE;
            for (Map.Entry<String, Long> e : inspectedUntil.entrySet()) {
                if (e.getValue() < soonestAt) {
                    soonestAt = e.getValue();
                    soonest = e.getKey();
                }
            }
            inspectedUntil.remove(soonest);
        }
    }

    public boolean isNovel(String typeKey) {
        return !seenTypes.contains(typeKey);
    }

    /** @return true if this kind of thing had not been seen before */
    public boolean markSeen(String typeKey) {
        boolean added = seenTypes.add(typeKey);
        while (seenTypes.size() > MAX_SEEN) {
            Iterator<String> it = seenTypes.iterator();
            it.next();
            it.remove();
        }
        return added;
    }
}

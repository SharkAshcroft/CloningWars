package com.clonewars.streamend.skin;

import java.util.HashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * Pauses a skin provider that is failing, so an outage or rate limit is not hammered with requests and
 * "auto" falls through to the next provider quickly. Three failures in a row pause it for 30 seconds,
 * doubling up to 5 minutes; a rate-limit answer pauses it for 60 seconds; any good answer resets it.
 */
public final class ProviderBackoff {
    static final int FAILURES_BEFORE_PAUSE = 3;
    static final long BASE_PAUSE_MS = 30_000L;
    static final long MAX_PAUSE_MS = 300_000L;
    static final long RATE_LIMIT_PAUSE_MS = 60_000L;

    private record State(int failures, long blockedUntil) {}

    private final Map<String, State> states = new HashMap<>();
    private final LongSupplier clock;

    public ProviderBackoff() {
        this(System::currentTimeMillis);
    }

    public ProviderBackoff(LongSupplier clock) {
        this.clock = clock;
    }

    public synchronized long remainingMillis(String providerId) {
        State s = states.get(providerId);
        return s == null ? 0 : Math.max(0, s.blockedUntil() - clock.getAsLong());
    }

    public synchronized boolean isPaused(String providerId) {
        return remainingMillis(providerId) > 0;
    }

    public synchronized void onSuccess(String providerId) {
        states.remove(providerId);
    }

    public synchronized void onRateLimited(String providerId) {
        State s = states.get(providerId);
        int failures = s == null ? 0 : s.failures();
        states.put(providerId, new State(failures, clock.getAsLong() + RATE_LIMIT_PAUSE_MS));
    }

    public synchronized void onFailure(String providerId) {
        State s = states.get(providerId);
        int failures = (s == null ? 0 : s.failures()) + 1;
        long blockedUntil = s == null ? 0 : s.blockedUntil();
        if (failures >= FAILURES_BEFORE_PAUSE) {
            int doublings = Math.min(failures - FAILURES_BEFORE_PAUSE, 10);
            long pause = Math.min(BASE_PAUSE_MS << doublings, MAX_PAUSE_MS);
            blockedUntil = clock.getAsLong() + pause;
        }
        states.put(providerId, new State(failures, blockedUntil));
    }
}

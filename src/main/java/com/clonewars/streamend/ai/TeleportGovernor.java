package com.clonewars.streamend.ai;

import java.util.ArrayDeque;

/**
 * Limits teleport recovery so it can never become a teleport loop: a minimum gap between teleports and a maximum number inside a
 * sliding window.
 */
public final class TeleportGovernor {
    private final int cooldownTicks;
    private final int maxPerWindow;
    private final int windowTicks;
    private final ArrayDeque<Long> recent = new ArrayDeque<>();
    private long last = Long.MIN_VALUE / 2;

    public TeleportGovernor(int cooldownTicks, int maxPerWindow, int windowTicks) {
        this.cooldownTicks = cooldownTicks;
        this.maxPerWindow = Math.max(1, maxPerWindow);
        this.windowTicks = windowTicks;
    }

    public boolean canTeleport(long now) {
        if (now - last < cooldownTicks) {
            return false;
        }
        while (!recent.isEmpty() && now - recent.peekFirst() >= windowTicks) {
            recent.pollFirst();
        }
        return recent.size() < maxPerWindow;
    }

    public void record(long now) {
        last = now;
        recent.addLast(now);
    }
}

package com.clonewars.streamend.ai;

import java.util.ArrayList;
import java.util.List;

/**
 * The positions a clone's orders refer to: a guard post, a stay spot, a wander origin and a list of patrol waypoints. Positions are
 * opaque longs (the game packs a block position into one), so this class needs no Minecraft types and is tested on its own.
 */
public final class CloneOrders {
    public static final long NONE = Long.MIN_VALUE;
    public static final int MAX_WAYPOINTS = 8;
    public static final int DEFAULT_GUARD_RADIUS = 10;

    public enum AddResult { ADDED, DUPLICATE, FULL }

    private long guardPost = NONE;
    private int guardRadius = DEFAULT_GUARD_RADIUS;
    private long stayPost = NONE;
    private long wanderOrigin = NONE;
    private final List<Long> waypoints = new ArrayList<>();
    private int patrolIndex;

    public long guardPost() {
        return guardPost;
    }

    public int guardRadius() {
        return guardRadius;
    }

    public void setGuard(long post, int radius) {
        this.guardPost = post;
        this.guardRadius = Math.max(2, Math.min(64, radius));
    }

    public long stayPost() {
        return stayPost;
    }

    public void setStayPost(long post) {
        this.stayPost = post;
    }

    public long wanderOrigin() {
        return wanderOrigin;
    }

    public void setWanderOrigin(long origin) {
        this.wanderOrigin = origin;
    }

    public List<Long> waypoints() {
        return List.copyOf(waypoints);
    }

    public int waypointCount() {
        return waypoints.size();
    }

    public AddResult addWaypoint(long pos) {
        if (waypoints.size() >= MAX_WAYPOINTS) {
            return AddResult.FULL;
        }
        if (!waypoints.isEmpty() && waypoints.get(waypoints.size() - 1) == pos) {
            return AddResult.DUPLICATE;   // standing still and adding twice does not make two waypoints
        }
        waypoints.add(pos);
        return AddResult.ADDED;
    }

    /** @param index 1-based, as shown to the player */
    public boolean removeWaypoint(int index) {
        if (index < 1 || index > waypoints.size()) {
            return false;
        }
        waypoints.remove(index - 1);
        if (patrolIndex >= waypoints.size()) {
            patrolIndex = 0;
        }
        return true;
    }

    public void clearWaypoints() {
        waypoints.clear();
        patrolIndex = 0;
    }

    /** The waypoint the clone is heading for, or NONE if there are none. */
    public long currentWaypoint() {
        return waypoints.isEmpty() ? NONE : waypoints.get(Math.floorMod(patrolIndex, waypoints.size()));
    }

    public int patrolIndex() {
        return patrolIndex;
    }

    /** Moves on to the next waypoint, wrapping round. */
    public void advance() {
        if (!waypoints.isEmpty()) {
            patrolIndex = (patrolIndex + 1) % waypoints.size();
        }
    }

    // ---- saving ----

    public long[] waypointArray() {
        long[] out = new long[waypoints.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = waypoints.get(i);
        }
        return out;
    }

    /** Restores the waypoints from saved data, ignoring anything beyond the limit. */
    public void restoreWaypoints(long[] saved, int index) {
        waypoints.clear();
        if (saved != null) {
            for (int i = 0; i < saved.length && i < MAX_WAYPOINTS; i++) {
                waypoints.add(saved[i]);
            }
        }
        patrolIndex = waypoints.isEmpty() ? 0 : Math.floorMod(index, waypoints.size());
    }
}

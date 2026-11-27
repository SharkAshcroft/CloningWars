package com.clonewars.streamend.ai;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import com.clonewars.streamend.ai.curiosity.CuriosityMachine;
import com.clonewars.streamend.ai.curiosity.CuriosityRng;
import com.clonewars.streamend.ai.curiosity.CuriosityStage;
import com.clonewars.streamend.ai.curiosity.CuriosityTiming;
import com.clonewars.streamend.ai.curiosity.CuriosityVariant;
import com.clonewars.streamend.ai.curiosity.GazeMath;
import com.clonewars.streamend.ai.curiosity.InterestCategory;
import com.clonewars.streamend.ai.curiosity.InterestMemory;
import com.clonewars.streamend.ai.curiosity.InterestScore;
import com.clonewars.streamend.clone.Aggression;
import com.clonewars.streamend.clone.CloneMode;

/** Checks the companion AI's decision logic (priorities, targeting, stuck handling, orders, curiosity) without Minecraft. */
public class AiSelfTest {
    static int pass, fail;

    static void check(String name, boolean ok) {
        if (ok) pass++;
        else { fail++; System.out.println("FAIL: " + name); }
    }

    static CuriosityRng rng(long seed) {
        Random r = new Random(seed);
        return r::nextFloat;
    }

    public static void main(String[] args) {
        modes();
        priorities();
        targeting();
        guards();
        orders();
        curiosityMachine();
        curiosityChoice();
        interest();
        System.out.println("ai selftest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }

    // ---------------------------------------------------------------- modes
    static void modes() {
        check("IDLE stays ordinal 0 and FOLLOW ordinal 1 (synced to clients)", CloneMode.IDLE.ordinal() == 0 && CloneMode.FOLLOW.ordinal() == 1);
        for (CloneMode m : CloneMode.values()) {
            check("mode round trip by name: " + m, CloneMode.byName(m.name().toLowerCase()) == m);
            check("mode round trip by ordinal: " + m, CloneMode.byOrdinal(m.ordinal()) == m);
        }
        check("unknown mode names fall back to IDLE", CloneMode.byName("nonsense") == CloneMode.IDLE && CloneMode.byName(null) == CloneMode.IDLE && CloneMode.byOrdinal(999) == CloneMode.IDLE);
        check("only IDLE is not active", CloneMode.IDLE.isActive() == false && CloneMode.SIT.isActive() && CloneMode.PATROL.isActive());
        check("curiosity modes are idle, follow, stay and wander",
                CloneMode.IDLE.allowsCuriosity() && CloneMode.FOLLOW.allowsCuriosity() && CloneMode.STAY.allowsCuriosity() && CloneMode.WANDER.allowsCuriosity()
                        && !CloneMode.GUARD.allowsCuriosity() && !CloneMode.PATROL.allowsCuriosity() && !CloneMode.HUNT.allowsCuriosity()
                        && !CloneMode.RETURN.allowsCuriosity() && !CloneMode.SIT.allowsCuriosity() && !CloneMode.DEFEND.allowsCuriosity() && !CloneMode.PICKUP.allowsCuriosity());
        check("owner-following modes", CloneMode.FOLLOW.followsOwner() && CloneMode.DEFEND.followsOwner() && CloneMode.HUNT.followsOwner() && CloneMode.PICKUP.followsOwner()
                && !CloneMode.STAY.followsOwner() && !CloneMode.GUARD.followsOwner() && !CloneMode.WANDER.followsOwner());
        check("aggression names", Aggression.byName("aggressive") == Aggression.AGGRESSIVE && Aggression.byName("junk") == Aggression.DEFENSIVE && Aggression.byName(null) == Aggression.DEFENSIVE);
    }

    // ----------------------------------------------------------- priorities
    static void priorities() {
        boolean[] tf = {false, true};
        int cases = 0, bad = 0;
        for (CloneMode mode : CloneMode.values()) for (boolean hold : tf) for (boolean hasTarget : tf) for (boolean inLeash : tf)
        for (boolean critical : tf) for (boolean threatened : tf) for (boolean wanted : tf) for (boolean enabled : tf) {
            CloneBehavior.Activity a = CloneBehavior.choose(new CloneBehavior.Inputs(mode, hold, hasTarget, inLeash, critical, threatened, wanted, enabled));
            cases++;
            boolean retreat = critical && threatened;
            boolean combat = !retreat && hasTarget && inLeash && mode != CloneMode.RETURN;
            boolean returning = !retreat && !combat && mode == CloneMode.RETURN;
            boolean curious = !retreat && !combat && !returning && enabled && wanted && mode.allowsCuriosity() && !hasTarget && !threatened && !critical;
            CloneBehavior.Activity expected = retreat ? CloneBehavior.Activity.RETREAT : combat ? CloneBehavior.Activity.COMBAT
                    : returning ? CloneBehavior.Activity.RETURNING : curious ? CloneBehavior.Activity.CURIOSITY : CloneBehavior.Activity.MODE;
            if (a != expected) {
                bad++;
                if (bad < 4) System.out.println("  mismatch " + mode + " hold=" + hold + " target=" + hasTarget + " leash=" + inLeash + " crit=" + critical
                        + " threat=" + threatened + " wanted=" + wanted + " enabled=" + enabled + " got " + a + " expected " + expected);
            }
        }
        check("priority table matches the rules in all " + cases + " combinations", bad == 0);
        check("a critically hurt patrolling clone retreats", CloneBehavior.choose(new CloneBehavior.Inputs(CloneMode.PATROL, false, true, true, true, true, false, true)) == CloneBehavior.Activity.RETREAT);
        check("survival beats a hold order", CloneBehavior.choose(new CloneBehavior.Inputs(CloneMode.STAY, true, true, true, true, true, false, true)) == CloneBehavior.Activity.RETREAT);
        check("an emergency defence beats ordinary following", CloneBehavior.choose(new CloneBehavior.Inputs(CloneMode.FOLLOW, false, true, true, false, true, true, true)) == CloneBehavior.Activity.COMBAT);
        check("curiosity never interrupts a fight", CloneBehavior.choose(new CloneBehavior.Inputs(CloneMode.FOLLOW, false, true, true, false, true, true, true)) != CloneBehavior.Activity.CURIOSITY);
        check("curiosity happens when nothing else is going on", CloneBehavior.choose(new CloneBehavior.Inputs(CloneMode.WANDER, false, false, false, false, false, true, true)) == CloneBehavior.Activity.CURIOSITY);
        check("a clone out of its leash does not chase", CloneBehavior.choose(new CloneBehavior.Inputs(CloneMode.FOLLOW, false, true, false, false, false, false, true)) == CloneBehavior.Activity.MODE);
        check("hold stops walking but not the retreat", !CloneBehavior.movementAllowed(CloneBehavior.Activity.MODE, true) && CloneBehavior.movementAllowed(CloneBehavior.Activity.RETREAT, true)
                && CloneBehavior.movementAllowed(CloneBehavior.Activity.MODE, false) && !CloneBehavior.movementAllowed(CloneBehavior.Activity.COMBAT, true));
        check("critical line", CloneBehavior.isCritical(4F, 20F, 25) && !CloneBehavior.isCritical(5F, 20F, 25) && !CloneBehavior.isCritical(0F, 20F, 25)
                && !CloneBehavior.isCritical(1F, 20F, 0) && !CloneBehavior.isCritical(1F, 0F, 25));
        check("curiosityAllowed matches the table", CloneBehavior.curiosityAllowed(CloneMode.FOLLOW, false, false, false, true)
                && !CloneBehavior.curiosityAllowed(CloneMode.FOLLOW, true, false, false, true) && !CloneBehavior.curiosityAllowed(CloneMode.GUARD, false, false, false, true)
                && !CloneBehavior.curiosityAllowed(CloneMode.FOLLOW, false, false, false, false));
    }

    // ------------------------------------------------------------ targeting
    static void targeting() {
        check("an attacker of the owner outranks everything", TargetPolicy.score(TargetPolicy.Kind.ATTACKER_OF_OWNER, 10) > TargetPolicy.score(TargetPolicy.Kind.ATTACKER_OF_SELF, 10)
                && TargetPolicy.score(TargetPolicy.Kind.ATTACKER_OF_SELF, 10) > TargetPolicy.score(TargetPolicy.Kind.THREAT, 10)
                && TargetPolicy.score(TargetPolicy.Kind.THREAT, 10) > TargetPolicy.score(TargetPolicy.Kind.OWNER_TARGET, 10)
                && TargetPolicy.score(TargetPolicy.Kind.OWNER_TARGET, 10) > TargetPolicy.score(TargetPolicy.Kind.HOSTILE_NEAR_OWNER, 10)
                && TargetPolicy.score(TargetPolicy.Kind.HOSTILE_NEAR_OWNER, 10) > TargetPolicy.score(TargetPolicy.Kind.HOSTILE_IN_RANGE, 10));
        check("nearer targets score higher and scores stay positive", TargetPolicy.score(TargetPolicy.Kind.THREAT, 2) > TargetPolicy.score(TargetPolicy.Kind.THREAT, 20)
                && TargetPolicy.score(TargetPolicy.Kind.HOSTILE_IN_RANGE, 9999) >= 1.0);
        check("a lost target is replaced at once", TargetPolicy.shouldSwitch(false, 50, 1, 0));
        check("a valid target is kept for a slightly better one", !TargetPolicy.shouldSwitch(true, 60, 70, 100));
        check("a much better target replaces a valid one after the cooldown", TargetPolicy.shouldSwitch(true, 40, 100, 100));
        check("never switches inside the cooldown", !TargetPolicy.shouldSwitch(true, 10, 1000, TargetPolicy.SWITCH_COOLDOWN_TICKS - 1));
        Random wobble = new Random(7);
        int switchesWithPolicy = 0, switchesNaive = 0, sinceSwitch = 0;
        double current = 60;
        boolean naiveOnA = true;
        for (int tick = 0; tick < 2000; tick++) {
            double a = 60 + wobble.nextGaussian() * 6, b = 60 + wobble.nextGaussian() * 6;
            if ((a > b) != naiveOnA) { naiveOnA = !naiveOnA; switchesNaive++; }
            double best = Math.max(a, b);
            sinceSwitch++;
            if (TargetPolicy.shouldSwitch(true, current, best, sinceSwitch) && Math.abs(best - current) > 0.001) { current = best; switchesWithPolicy++; sinceSwitch = 0; }
        }
        check("hysteresis stops target flapping (policy " + switchesWithPolicy + " switches vs naive " + switchesNaive + ")", switchesWithPolicy * 10 < switchesNaive);
        for (CloneMode m : CloneMode.values()) {
            check("leash is positive for " + m, TargetPolicy.leash(m, 24, 10, 3, 16) > 0);
        }
        check("hunters range further than followers, sitters least", TargetPolicy.leash(CloneMode.HUNT, 24, 10, 3, 16) > TargetPolicy.leash(CloneMode.FOLLOW, 24, 10, 3, 16)
                && TargetPolicy.leash(CloneMode.SIT, 24, 10, 3, 16) <= TargetPolicy.leash(CloneMode.FOLLOW, 24, 10, 3, 16));
        check("guard leash follows its radius", TargetPolicy.leash(CloneMode.GUARD, 24, 20, 3, 16) > TargetPolicy.leash(CloneMode.GUARD, 24, 5, 3, 16));
        check("within leash", TargetPolicy.withinLeash(10, 12) && !TargetPolicy.withinLeash(13, 12));
        check("passive clones never start or join fights", !TargetPolicy.mayInitiate(CloneMode.GUARD, Aggression.PASSIVE) && !TargetPolicy.mayAssist(true, Aggression.PASSIVE) && !TargetPolicy.mayDefendSelf(Aggression.PASSIVE));
        check("aggressive clones start fights anywhere", TargetPolicy.mayInitiate(CloneMode.FOLLOW, Aggression.AGGRESSIVE) && TargetPolicy.mayInitiate(CloneMode.WANDER, Aggression.AGGRESSIVE));
        check("defensive followers do not start fights but guards and hunters do", !TargetPolicy.mayInitiate(CloneMode.FOLLOW, Aggression.DEFENSIVE)
                && !TargetPolicy.mayInitiate(CloneMode.STAY, Aggression.DEFENSIVE) && TargetPolicy.mayInitiate(CloneMode.GUARD, Aggression.DEFENSIVE)
                && TargetPolicy.mayInitiate(CloneMode.HUNT, Aggression.DEFENSIVE) && TargetPolicy.mayInitiate(CloneMode.DEFEND, Aggression.DEFENSIVE));
        check("only clones that are with their owner join the owner's fights", TargetPolicy.assistsOwnerIn(CloneMode.FOLLOW) && TargetPolicy.assistsOwnerIn(CloneMode.HUNT)
                && !TargetPolicy.assistsOwnerIn(CloneMode.IDLE) && !TargetPolicy.assistsOwnerIn(CloneMode.STAY) && !TargetPolicy.assistsOwnerIn(CloneMode.GUARD));
        check("assist can be switched off", !TargetPolicy.mayAssist(false, Aggression.AGGRESSIVE) && TargetPolicy.mayAssist(true, Aggression.DEFENSIVE));
    }

    // ------------------------------------------------- stuck / memory / teleport
    static void guards() {
        StuckTracker moving = new StuckTracker(0.5, 40);
        boolean everStuck = false;
        for (int i = 0; i < 500; i++) everStuck |= moving.update(i * 0.2, 64, 0, true);
        check("a clone that is walking is never stuck", !everStuck);
        StuckTracker stuck = new StuckTracker(0.5, 40);
        int stuckAt = -1;
        for (int i = 0; i < 100 && stuckAt < 0; i++) if (stuck.update(10, 64, 10, true)) stuckAt = i;
        check("a clone pushing against a wall is stuck after the limit (tick " + stuckAt + ")", stuckAt == 40);
        StuckTracker idle = new StuckTracker(0.5, 40);
        boolean idleStuck = false;
        for (int i = 0; i < 200; i++) idleStuck |= idle.update(1, 1, 1, false);
        check("standing still on purpose is not stuck", !idleStuck);
        StuckTracker jitter = new StuckTracker(0.5, 40);
        int jitterStuck = 0;
        for (int i = 0; i < 200; i++) if (jitter.update(5 + (i % 2) * 0.1, 64, 5, true)) jitterStuck++;
        check("jiggling in place still counts as stuck", jitterStuck >= 4);
        StuckTracker twice = new StuckTracker(0.5, 10);
        int times = 0;
        for (int i = 0; i < 35; i++) if (twice.update(0, 0, 0, true)) times++;
        check("it fires again only after another full limit", times == 3);

        UnreachableMemory<Long> mem = new UnreachableMemory<>(3);
        mem.fail(1L, 100, 50);
        check("a failed spot is blocked", mem.isBlocked(1L, 120) && !mem.isBlocked(2L, 120));
        check("and forgiven after its time", !mem.isBlocked(1L, 150) && !mem.isBlocked(1L, 151));
        mem.fail(1L, 0, 1000); mem.fail(2L, 0, 500); mem.fail(3L, 0, 800); mem.fail(4L, 0, 900);
        check("memory is bounded and drops the soonest to expire", mem.size() == 3 && !mem.isBlocked(2L, 1) && mem.isBlocked(1L, 1) && mem.isBlocked(4L, 1));
        mem.clear();
        check("memory can be cleared", mem.size() == 0);

        TeleportGovernor gov = new TeleportGovernor(100, 3, 1200);
        check("first teleport is allowed", gov.canTeleport(0));
        gov.record(0);
        check("not again inside the cooldown", !gov.canTeleport(50));
        check("allowed after the cooldown", gov.canTeleport(100));
        gov.record(100); gov.record(250);
        check("at most three inside the window (no teleport loop)", !gov.canTeleport(400));
        check("the window slides on", gov.canTeleport(1300));
        int teleports = 0;
        TeleportGovernor loop = new TeleportGovernor(100, 3, 1200);
        for (long t = 0; t < 12000; t++) if (loop.canTeleport(t)) { loop.record(t); teleports++; }
        check("over 10 minutes a stuck clone teleports at most 3 per minute (" + teleports + ")", teleports <= 3 * 10 + 3);
    }

    // --------------------------------------------------------------- orders
    static void orders() {
        CloneOrders o = new CloneOrders();
        check("no waypoints at first", o.waypointCount() == 0 && o.currentWaypoint() == CloneOrders.NONE && o.guardPost() == CloneOrders.NONE);
        check("add waypoints", o.addWaypoint(10) == CloneOrders.AddResult.ADDED && o.addWaypoint(20) == CloneOrders.AddResult.ADDED && o.waypointCount() == 2);
        check("adding the same spot twice in a row is ignored", o.addWaypoint(20) == CloneOrders.AddResult.DUPLICATE && o.waypointCount() == 2);
        for (int i = 0; i < 20; i++) o.addWaypoint(100 + i);
        check("waypoints are capped at " + CloneOrders.MAX_WAYPOINTS, o.waypointCount() == CloneOrders.MAX_WAYPOINTS && o.addWaypoint(999) == CloneOrders.AddResult.FULL);
        o.clearWaypoints(); o.addWaypoint(1); o.addWaypoint(2); o.addWaypoint(3);
        check("patrol starts at the first waypoint", o.currentWaypoint() == 1);
        o.advance(); o.advance();
        check("patrol advances in order", o.currentWaypoint() == 3);
        o.advance();
        check("patrol wraps round", o.currentWaypoint() == 1);
        o.advance(); o.advance();
        check("removing the last waypoint while heading for it wraps the index", o.removeWaypoint(3) && o.currentWaypoint() == 1 && o.waypointCount() == 2);
        check("bad indexes are refused", !o.removeWaypoint(0) && !o.removeWaypoint(3) && o.waypointCount() == 2);
        long[] saved = o.waypointArray();
        CloneOrders back = new CloneOrders();
        back.restoreWaypoints(saved, 1);
        check("waypoints survive saving", back.waypointCount() == 2 && back.currentWaypoint() == 2 && java.util.Arrays.equals(back.waypointArray(), saved));
        back.restoreWaypoints(new long[50], 0);
        check("a corrupt save cannot exceed the cap", back.waypointCount() == CloneOrders.MAX_WAYPOINTS);
        back.restoreWaypoints(null, 5);
        check("a missing save is empty", back.waypointCount() == 0 && back.currentWaypoint() == CloneOrders.NONE);
        o.setGuard(77, 1000);
        check("guard radius is limited", o.guardPost() == 77 && o.guardRadius() == 64);
        o.setGuard(77, 0);
        check("and has a minimum", o.guardRadius() == 2);
        o.setStayPost(5); o.setWanderOrigin(6);
        check("stay and wander anchors", o.stayPost() == 5 && o.wanderOrigin() == 6);
    }

    // -------------------------------------------------------------- curiosity
    static final Set<CuriosityStage> SNEAK_STAGES = Set.of(CuriosityStage.ENTER_SNEAK, CuriosityStage.OBSERVE, CuriosityStage.POINT, CuriosityStage.LOOK_AT_PLAYER,
            CuriosityStage.LOOK_AT_TARGET_AGAIN, CuriosityStage.SECOND_POINT, CuriosityStage.TRACK, CuriosityStage.WAIT);

    record Run(List<CuriosityStage> stages, int ticks, int pulses, boolean sneakContiguous, boolean sneakMatchesStage, boolean gazeOk) {}

    static Run run(CuriosityMachine m, boolean gaze) {
        List<CuriosityStage> stages = new ArrayList<>();
        int ticks = 0, pulses = 0;
        boolean began = false, ended = false, contiguous = true, matches = true, gazeOk = true;
        while (!m.done() && ticks < 5000) {
            CuriosityStage s = m.stage();
            if (stages.isEmpty() || stages.get(stages.size() - 1) != s) stages.add(s);
            boolean sneaking = m.sneaking();
            if (sneaking != SNEAK_STAGES.contains(s)) matches = false;
            if (sneaking) { if (ended) contiguous = false; began = true; } else if (began) ended = true;
            CuriosityStage.Gaze g = m.gaze();
            if (s == CuriosityStage.LOOK_AT_PLAYER ? g != CuriosityStage.Gaze.PLAYER : s == CuriosityStage.FINISH ? g != CuriosityStage.Gaze.NONE : g != CuriosityStage.Gaze.TARGET) gazeOk = false;
            m.tick(gaze);
            if (m.pointPulse()) pulses++;
            ticks++;
        }
        return new Run(stages, ticks, pulses, contiguous, matches, gazeOk);
    }

    static long count(List<CuriosityStage> s, CuriosityStage x) {
        return s.stream().filter(v -> v == x).count();
    }

    static void curiosityMachine() {
        Map<CuriosityVariant, int[]> bounds = new EnumMap<>(CuriosityVariant.class);
        bounds.put(CuriosityVariant.A_ORDINARY, new int[] {4 + 4 + 10 + 6 + 8 + 4, 12 + 8 + 24 + 12 + 20 + 16 + 12 + 8});
        bounds.put(CuriosityVariant.B_EXCITED, new int[] {4 + 4 + 6 + 6 + 20 + 4, 12 + 8 + 12 + 20 + 12 + 50 + 8});
        bounds.put(CuriosityVariant.C_CAUTIOUS, new int[] {8 + 4 + 12 + 6 + 20 + 4, 20 + 8 + 30 + 20 + 12 + 40 + 8});
        bounds.put(CuriosityVariant.D_MOVING, new int[] {4 + 4 + 6 + 8 + 30 + 4, 12 + 8 + 12 + 20 + 16 + 60 + 8});
        bounds.put(CuriosityVariant.E_SHARED, new int[] {4 + 4 + 6 + 8 + 10 + 4, 12 + 8 + 12 + 20 + 16 + 20 + 24 + 12 + 8});
        for (CuriosityVariant v : CuriosityVariant.values()) {
            for (boolean player : new boolean[] {true, false}) {
                int bad = 0, shapeBad = 0, minSeen = Integer.MAX_VALUE, maxSeen = 0;
                Set<String> signatures = new HashSet<>();
                long totalTicks = 0;
                for (long seed = 0; seed < 1500; seed++) {
                    CuriosityMachine m = CuriosityMachine.create(v, player, rng(seed));
                    Run r = run(m, false);
                    totalTicks += r.ticks();
                    minSeen = Math.min(minSeen, r.ticks());
                    maxSeen = Math.max(maxSeen, r.ticks());
                    signatures.add(m.steps().toString());
                    List<CuriosityStage> s = r.stages();
                    boolean shape = s.get(0) == CuriosityStage.NOTICE && s.get(1) == CuriosityStage.ENTER_SNEAK && s.get(s.size() - 1) == CuriosityStage.FINISH
                            && (player || count(s, CuriosityStage.LOOK_AT_PLAYER) == 0) && count(s, CuriosityStage.LOOK_AT_PLAYER) <= 1
                            && r.sneakContiguous() && r.sneakMatchesStage() && r.gazeOk();
                    long points = count(s, CuriosityStage.POINT) + count(s, CuriosityStage.SECOND_POINT);
                    if (r.pulses() != points) shape = false;
                    switch (v) {
                        case A_ORDINARY -> shape &= points >= 1 && points <= 2 && count(s, CuriosityStage.OBSERVE) == 1;
                        case B_EXCITED -> shape &= points == 2 && count(s, CuriosityStage.TRACK) == 1;
                        case C_CAUTIOUS -> shape &= points == 1 && count(s, CuriosityStage.OBSERVE) == 2 && m.slowLook() == false;
                        case D_MOVING -> shape &= points == 1 && count(s, CuriosityStage.TRACK) == 1 && count(s, CuriosityStage.LOOK_AT_TARGET_AGAIN) == 1;
                        case E_SHARED -> shape &= points == 2 && count(s, CuriosityStage.WAIT) == 1;
                    }
                    if (!shape) shapeBad++;
                    int[] b = bounds.get(v);
                    boolean inBounds = r.ticks() >= Math.round(b[0] * 1.6F) - 12 && r.ticks() <= Math.round(b[1] * 1.6F) + 40;   // stages are 1.6 times the base timings
                    if (!inBounds) bad++;
                }
                check(v + (player ? " with a player" : " alone") + ": every run has the right shape (bad " + shapeBad + ")", shapeBad == 0);
                check(v + (player ? " with a player" : " alone") + ": every run is within its timing (" + minSeen + ".." + maxSeen + " ticks)", bad == 0);
                check(v + (player ? " with a player" : " alone") + ": moments differ from one another (" + signatures.size() + " distinct)", signatures.size() > 40);
                if (v == CuriosityVariant.A_ORDINARY && player) {
                    double avg = totalTicks / 1500.0;
                    check("a typical ordinary moment lasts 4 to 8 seconds (average " + avg / 20.0 + " s)", avg >= 80 && avg <= 160);
                }
            }
        }
        CuriosityMachine pose = CuriosityMachine.create(CuriosityVariant.A_ORDINARY, true, rng(1));
        check("a new moment starts by noticing, not sneaking", pose.stage() == CuriosityStage.NOTICE && !pose.sneaking());
        int looking = 0, notLooking = 0;
        long lookTicks = 0, ignoreTicks = 0;
        for (long seed = 0; seed < 300; seed++) {
            Run a = run(CuriosityMachine.create(CuriosityVariant.E_SHARED, true, rng(seed)), true);
            Run b = run(CuriosityMachine.create(CuriosityVariant.E_SHARED, true, rng(seed)), false);
            looking += (int) (count(a.stages(), CuriosityStage.POINT) + count(a.stages(), CuriosityStage.SECOND_POINT));
            notLooking += (int) (count(b.stages(), CuriosityStage.POINT) + count(b.stages(), CuriosityStage.SECOND_POINT));
            lookTicks += a.ticks(); ignoreTicks += b.ticks();
        }
        check("if the player looks too, it points once and lingers (" + looking + " points in 300)", looking == 300);
        check("if the player ignores it, it points once more (" + notLooking + " points in 300)", notLooking == 600);
        check("looking together keeps it watching (avg " + lookTicks / 300 + " vs " + ignoreTicks / 300 + ")", lookTicks / 300 >= ignoreTicks / 300 - 4);
        int interruptBad = 0;
        for (CuriosityVariant v : CuriosityVariant.values()) {
            for (long seed = 0; seed < 100; seed++) {
                int length = run(CuriosityMachine.create(v, true, rng(seed)), false).ticks();
                for (int cut = 0; cut < length; cut += 3) {
                    CuriosityMachine m = CuriosityMachine.create(v, true, rng(seed));
                    for (int i = 0; i < cut; i++) m.tick(false);
                    m.interrupt();
                    m.tick(false);
                    if (!m.done() || m.sneaking() || m.pointPulse() || !m.wasInterrupted() || m.stage() != CuriosityStage.DONE || m.slowLook() || m.tracking()) interruptBad++;
                }
            }
        }
        check("an interruption ends the moment at once from any point (bad " + interruptBad + ")", interruptBad == 0);
        CuriosityMachine finished = CuriosityMachine.create(CuriosityVariant.A_ORDINARY, true, rng(3));
        while (!finished.done()) finished.tick(false);
        finished.tick(false);
        check("a finished machine stays finished and quiet", finished.done() && !finished.sneaking() && !finished.pointPulse() && !finished.wasInterrupted());
        check("the same seed gives the same moment", CuriosityMachine.create(CuriosityVariant.B_EXCITED, true, rng(42)).steps().equals(CuriosityMachine.create(CuriosityVariant.B_EXCITED, true, rng(42)).steps()));
        CuriosityMachine slow = CuriosityMachine.create(CuriosityVariant.C_CAUTIOUS, true, rng(5));
        check("the cautious variant turns slowly, the others do not", slow.slowLook() && !CuriosityMachine.create(CuriosityVariant.A_ORDINARY, true, rng(5)).slowLook());
        CuriosityMachine d = CuriosityMachine.create(CuriosityVariant.D_MOVING, true, rng(6));
        boolean sawTrack = false;
        while (!d.done()) { sawTrack |= d.tracking(); d.tick(false); }
        check("the moving-target variant tracks it with its head", sawTrack);
    }

    static void curiosityChoice() {
        int trials = 6000;
        int excited = 0, moving = 0, shared = 0, ordinary = 0, dangerNotC = 0;
        Random r = new Random(11);
        CuriosityRng rng = r::nextFloat;
        for (int i = 0; i < trials; i++) {
            if (CuriosityVariant.choose(true, true, true, true, rng) != CuriosityVariant.C_CAUTIOUS) dangerNotC++;
            if (CuriosityVariant.choose(false, true, false, true, rng) == CuriosityVariant.B_EXCITED) excited++;
            if (CuriosityVariant.choose(false, false, true, true, rng) == CuriosityVariant.D_MOVING) moving++;
            if (CuriosityVariant.choose(false, false, false, true, rng) == CuriosityVariant.E_SHARED) shared++;
            if (CuriosityVariant.choose(false, false, false, false, rng) == CuriosityVariant.A_ORDINARY) ordinary++;
        }
        check("danger always means the cautious variant", dangerNotC == 0);
        check("something new or rare is usually excited (" + excited * 100 / trials + "%)", excited > trials * 0.75 && excited < trials * 0.85);
        check("something moving usually gets tracked (" + moving * 100 / trials + "%)", moving > trials * 0.75 && moving < trials * 0.85);
        check("with the player nearby, about a quarter are shared (" + shared * 100 / trials + "%)", shared > trials * 0.21 && shared < trials * 0.29);
        check("alone with something ordinary it is always the ordinary one", ordinary == trials);
    }

    static void interest() {
        check("a close animal is interesting", InterestScore.interesting(InterestScore.score(InterestCategory.ANIMAL, 3, 8, false, false, false)));
        check("an animal at the edge of range still is", InterestScore.interesting(InterestScore.score(InterestCategory.ANIMAL, 8, 8, false, false, false)));
        check("nothing beyond the radius", InterestScore.score(InterestCategory.UNFAMILIAR_MOB, 8.5, 8, true, true, false) == 0);
        check("closer is better", InterestScore.score(InterestCategory.BLOCK, 2, 8, false, false, false) > InterestScore.score(InterestCategory.BLOCK, 7, 8, false, false, false));
        check("new beats familiar and rare beats common", InterestScore.score(InterestCategory.ANIMAL, 5, 8, true, false, false) > InterestScore.score(InterestCategory.ANIMAL, 5, 8, false, false, false)
                && InterestScore.score(InterestCategory.ANIMAL, 5, 8, false, true, false) > InterestScore.score(InterestCategory.ANIMAL, 5, 8, false, false, false));
        check("something just inspected is worth nothing", InterestScore.score(InterestCategory.ANIMAL, 1, 8, true, true, true) == 0);
        boolean allPositiveClose = true;
        for (InterestCategory c : InterestCategory.values()) allPositiveClose &= InterestScore.interesting(InterestScore.score(c, 2, 8, false, false, false));
        check("every kind of thing is interesting when it is close", allPositiveClose);
        check("a plain far-away sound is not worth stopping for", !InterestScore.interesting(InterestScore.score(InterestCategory.SOUND, 8, 8, false, false, false)));

        InterestMemory mem = new InterestMemory();
        check("nothing is recent at first and every type is new", !mem.isRecent("cow#1", 0) && mem.isNovel("minecraft:cow"));
        check("marking a type seen reports it as new once", mem.markSeen("minecraft:cow") && !mem.markSeen("minecraft:cow") && !mem.isNovel("minecraft:cow"));
        mem.markInspected("cow#1", 100, 500);
        check("a target stays recent for its cooldown", mem.isRecent("cow#1", 400) && !mem.isRecent("cow#1", 600) && !mem.isRecent("cow#2", 400));
        for (int i = 0; i < 500; i++) { mem.markInspected("k" + i, i, 10_000); mem.markSeen("t" + i); }
        check("memory is bounded", mem.isRecent("k499", 500) && !mem.isRecent("k0", 500) && mem.isNovel("t0") && !mem.isNovel("t499"));

        check("player looking straight at it", GazeMath.lookingToward(0, 0, 0, 0, 0, 1, 0, 0, 5, 20));
        check("player looking the other way", !GazeMath.lookingToward(0, 0, 0, 0, 0, -1, 0, 0, 5, 20));
        check("a little off still counts, a lot off does not", GazeMath.lookingToward(0, 0, 0, Math.sin(Math.toRadians(15)), 0, Math.cos(Math.toRadians(15)), 0, 0, 5, 20)
                && !GazeMath.lookingToward(0, 0, 0, Math.sin(Math.toRadians(40)), 0, Math.cos(Math.toRadians(40)), 0, 0, 5, 20));
        check("degenerate cases are safe", GazeMath.lookingToward(1, 1, 1, 0, 0, 1, 1, 1, 1, 20) && !GazeMath.lookingToward(0, 0, 0, 0, 0, 0, 0, 0, 5, 20));
        int low = Integer.MAX_VALUE, high = 0;
        Random r = new Random(3);
        for (int i = 0; i < 5000; i++) { int t = CuriosityTiming.cooldownTicks(r::nextFloat, 20); low = Math.min(low, t); high = Math.max(high, t); }
        check("cooldowns run from 20 s up to 35 s (" + low + ".." + high + " ticks)", low >= 400 && high <= 700 && low < 420 && high > 680);
        check("a cooldown of 0 is allowed", CuriosityTiming.cooldownTicks(r::nextFloat, 0) == 0);
    }
}

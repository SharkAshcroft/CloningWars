package com.clonewars.streamend.tank;

import com.clonewars.streamend.clone.CloneState;

/** Checks the tank's Minecraft-free logic: progress maths, nutrient accounting, healing, and that tank phases agree with the state machine. */
public class TankSelfTest {
    static int pass, fail;
    static void check(String name, boolean ok) { if (ok) pass++; else { fail++; System.out.println("FAIL: " + name); } }

    public static void main(String[] args) {
        // progress maths
        check("permille 0", TankLogic.permille(0, 1200) == 0);
        check("permille half", TankLogic.permille(600, 1200) == 500);
        check("permille full", TankLogic.permille(1200, 1200) == 1000);
        check("permille clamps over", TankLogic.permille(5000, 1200) == 1000);
        check("permille negative", TankLogic.permille(-5, 1200) == 0);
        check("permille zero max", TankLogic.permille(0, 0) == 1000);
        check("permille huge no overflow", TankLogic.permille(2_000_000_000, 2_100_000_000) == 952);
        check("seconds rounds up", TankLogic.secondsLeft(0, 21) == 2);
        check("seconds done", TankLogic.secondsLeft(100, 100) == 0);
        check("seconds fits a short", TankLogic.secondsLeft(0, 2_000_000_000) == Short.MAX_VALUE);

        // nutrient intake
        check("takes item when it fits", TankLogic.canTakeItem(0, 2000, 400));
        check("takes item up to capacity", TankLogic.canTakeItem(1600, 2000, 400));
        check("refuses past capacity", !TankLogic.canTakeItem(1601, 2000, 400));
        check("refuses zero-value item", !TankLogic.canTakeItem(0, 2000, 0));
        check("no int overflow", !TankLogic.canTakeItem(Integer.MAX_VALUE, Integer.MAX_VALUE, 5));

        // incubation without a nutrient requirement: exactly maxTicks ticks, nutrient untouched
        int ticks = 0, n = 0;
        TankLogic.IncubationStep s = null;
        while (n < 100000) {
            s = TankLogic.incubate(ticks, 1200, 7, false);
            ticks = s.ticks(); n++;
            if (s.done()) break;
        }
        check("incubation finishes after exactly 1200 ticks", s.done() && n == 1200 && ticks == 1200);
        check("incubation leaves nutrient alone when not required", s.nutrient() == 7);
        check("finished incubation stays finished", TankLogic.incubate(1200, 1200, 0, true).done());

        // incubation with a nutrient requirement: stalls without losing progress, resumes when fed
        TankLogic.IncubationStep a = TankLogic.incubate(100, 1200, 0, true);
        check("stalls with no nutrient", a.stalled() && a.ticks() == 100 && !a.done());
        TankLogic.IncubationStep b = TankLogic.incubate(100, 1200, 3, true);
        check("grows and spends one nutrient", !b.stalled() && b.ticks() == 101 && b.nutrient() == 2);
        int t = 0, nut = 50, spent = 0;
        for (int i = 0; i < 200; i++) {
            TankLogic.IncubationStep x = TankLogic.incubate(t, 1200, nut, true);
            spent += nut - x.nutrient(); t = x.ticks(); nut = x.nutrient();
            check("nutrient never negative", nut >= 0);
        }
        check("progress equals nutrient spent", t == 50 && spent == 50);

        // recovery
        float h = 4.0F; int nutrient = 1000; int steps = 0;
        TankLogic.RecoveryStep r = null;
        while (steps < 100000) {
            r = TankLogic.recover(h, 20.0F, nutrient, 1.0);
            check("health never decreases", r.health() >= h);
            check("health never exceeds max", r.health() <= 20.0F);
            h = r.health(); nutrient = r.nutrient(); steps++;
            if (r.done()) break;
        }
        check("recovery reaches full health", r.done() && h == 20.0F);
        check("recovery takes about 16 s at 1 HP/s", steps >= 318 && steps <= 322);
        check("recovery spends one nutrient per tick", nutrient == 1000 - steps);
        TankLogic.RecoveryStep dry = TankLogic.recover(5.0F, 20.0F, 0, 1.0);
        check("no nutrient, no healing", dry.stalled() && dry.health() == 5.0F && !dry.done());
        check("no healing at 0 HP/s", TankLogic.recover(5.0F, 20.0F, 100, 0.0).stalled());
        check("already full counts as done", TankLogic.recover(20.0F, 20.0F, 0, 1.0).done());

        // deploy health rule
        check("0% rule always allows", TankLogic.healthyEnough(0.5F, 20.0F, 0));
        check("25% rule allows exactly 25%", TankLogic.healthyEnough(5.0F, 20.0F, 25));
        check("25% rule refuses below", !TankLogic.healthyEnough(4.9F, 20.0F, 25));
        check("100% rule needs full health", TankLogic.healthyEnough(20.0F, 20.0F, 100) && !TankLogic.healthyEnough(19.9F, 20.0F, 100));
        check("bad max health is not healthy", !TankLogic.healthyEnough(5.0F, 0.0F, 25));
        check("fraction clamps", TankLogic.healthFraction(30.0F, 20.0F) == 1.0F && TankLogic.healthFraction(-1.0F, 20.0F) == 0.0F);

        // tank phases and the state machine must agree about who is inside a tank
        for (CloneState state : CloneState.values()) {
            boolean inside = TankPhase.of(state).occupied();
            check("phase/housed agree for " + state, inside == state.isHoused());
            check("housed clones have a body only in the registry: " + state, !state.isHoused() || !state.hasBody());
        }
        check("phase ordinal round trip", TankPhase.byOrdinal(TankPhase.RECOVERING.ordinal()) == TankPhase.RECOVERING);
        check("bad ordinal is empty", TankPhase.byOrdinal(99) == TankPhase.EMPTY && TankPhase.byOrdinal(-1) == TankPhase.EMPTY);
        check("only incubation is incubation mode", TankPhase.INCUBATING.isIncubation() && !TankPhase.STORED.isIncubation());

        // lifecycle paths the tank uses
        check("embryo grows", CloneState.INCUBATING.canTransitionTo(CloneState.READY));
        check("ready clone deploys", CloneState.READY.canTransitionTo(CloneState.DEPLOYED));
        check("deployed clone is recalled then stored", CloneState.DEPLOYED.canTransitionTo(CloneState.RECALLING) && CloneState.RECALLING.canTransitionTo(CloneState.STORED));
        check("autonomous clone is recalled", CloneState.AUTONOMOUS.canTransitionTo(CloneState.RECALLING));
        check("stored clone deploys", CloneState.STORED.canTransitionTo(CloneState.DEPLOYED));
        check("stored clone recovers and returns to stored", CloneState.STORED.canTransitionTo(CloneState.RECOVERING) && CloneState.RECOVERING.canTransitionTo(CloneState.STORED));
        check("recovering clone can still be deployed", CloneState.RECOVERING.canTransitionTo(CloneState.DEPLOYED));
        check("no skipping incubation", !CloneState.INCUBATING.canTransitionTo(CloneState.DEPLOYED) && !CloneState.INCUBATING.canTransitionTo(CloneState.STORED));
        check("a deployed clone cannot be stored without recalling", !CloneState.DEPLOYED.canTransitionTo(CloneState.STORED));
        check("a stored clone cannot go back to incubating", !CloneState.STORED.canTransitionTo(CloneState.INCUBATING));
        for (CloneState state : CloneState.values()) {
            check("dead is final: " + state, state == CloneState.DEAD || !CloneState.DEAD.canTransitionTo(state));
        }


        {   // scoped so these helper variables cannot clash with the ones above
        // ---- stored-clone decision (no flapping when healing is off) ----
        check("healing off: nothing to start", TankLogic.storedAction(true, 5, 20, 1000, 0.0) == TankLogic.StoredAction.NONE);
        check("healing off and no nutrient: nothing to wait for", TankLogic.storedAction(true, 5, 20, 0, 0.0) == TankLogic.StoredAction.NONE);
        check("auto-recover off", TankLogic.storedAction(false, 5, 20, 1000, 1.0) == TankLogic.StoredAction.NONE);
        check("healthy clone", TankLogic.storedAction(true, 20, 20, 1000, 1.0) == TankLogic.StoredAction.NONE);
        check("injured with nutrient starts recovering", TankLogic.storedAction(true, 5, 20, 1, 1.0) == TankLogic.StoredAction.START_RECOVERY);
        check("injured without nutrient waits", TankLogic.storedAction(true, 5, 20, 0, 1.0) == TankLogic.StoredAction.WAIT_FOR_NUTRIENT);
        // the flap the review found: STORED -> RECOVERING -> STORED -> ... every tick when hp/s = 0
        int flips = 0;
        boolean recovering = false;
        for (int tick = 0; tick < 200; tick++) {
            if (!recovering) {
                if (TankLogic.storedAction(true, 5, 20, 500, 0.0) == TankLogic.StoredAction.START_RECOVERY) { recovering = true; flips++; }
            } else {
                TankLogic.RecoveryStep flapStep = TankLogic.recover(5, 20, 500, 0.0);
                if (flapStep.done() || flapStep.stalled()) { recovering = false; flips++; }
            }
        }
        check("no state flapping with healing at 0 (flips=" + flips + ")", flips == 0);

        // ---- catch-up ticks ----
        check("consecutive ticks: no catch-up", TankLogic.catchUpTicks(100, 101, 100000) == 0);
        check("small lag: no catch-up", TankLogic.catchUpTicks(100, 110, 100000) == 0);
        check("exactly at the threshold: none", TankLogic.catchUpTicks(100, 100 + 1 + TankLogic.CATCH_UP_THRESHOLD, 100000) == 0);
        check("long gap: caught up", TankLogic.catchUpTicks(100, 5101, 100000) == 5000);
        check("gap is capped", TankLogic.catchUpTicks(100, 1_000_101, 72000) == 72000);
        check("no previous tick: none", TankLogic.catchUpTicks(-1, 5000, 100000) == 0);
        check("cap of zero disables it", TankLogic.catchUpTicks(0, 5000, 0) == 0);

        // catch-up incubation equals ticking one at a time (every combination)
        int incubationCases = 0, incubationBad = 0;
        for (int start : new int[] {0, 1, 500, 1199, 1200}) {
            for (int nutIn : new int[] {0, 1, 50, 700, 5000}) {
                for (boolean req : new boolean[] {false, true}) {
                    for (long elapsed : new long[] {0, 1, 19, 300, 700, 1199, 1200, 5000, 100000}) {
                        int tk = start, nu = nutIn;
                        for (long i = 0; i < elapsed; i++) {
                            TankLogic.IncubationStep one = TankLogic.incubate(tk, 1200, nu, req);
                            tk = one.ticks(); nu = one.nutrient();
                            if (one.done()) break;
                        }
                        TankLogic.IncubationStep jump = TankLogic.catchUpIncubation(start, 1200, nutIn, req, elapsed);
                        incubationCases++;
                        if (jump.ticks() != tk || jump.nutrient() != nu || jump.done() != (tk >= 1200)) {
                            incubationBad++;
                            if (incubationBad < 4) System.out.println("  mismatch start=" + start + " nutrient=" + nutIn + " req=" + req + " elapsed=" + elapsed
                                    + " loop=(" + tk + "," + nu + ") jump=(" + jump.ticks() + "," + jump.nutrient() + ")");
                        }
                    }
                }
            }
        }
        check("catch-up incubation matches the tick-by-tick result in all " + incubationCases + " cases", incubationBad == 0);
        check("catch-up never grows past the end", TankLogic.catchUpIncubation(1000, 1200, 0, false, 1_000_000_000L).ticks() == 1200);
        check("catch-up stalls without nutrient", TankLogic.catchUpIncubation(100, 1200, 30, true, 500).ticks() == 130
                && TankLogic.catchUpIncubation(100, 1200, 30, true, 500).stalled());

        // catch-up recovery equals ticking one at a time (to within float rounding and one nutrient)
        int recoveryCases = 0, recoveryBad = 0;
        for (float hp : new float[] {0.5F, 5F, 19.9F, 20F}) {
            for (int nutIn2 : new int[] {0, 1, 10, 200, 5000}) {
                for (double rate : new double[] {0.0, 0.5, 1.0, 4.0}) {
                    for (long elapsed : new long[] {0, 1, 19, 100, 600, 5000}) {
                        float hh = hp; int nu2 = nutIn2;
                        for (long i = 0; i < elapsed; i++) {
                            TankLogic.RecoveryStep one = TankLogic.recover(hh, 20F, nu2, rate);
                            hh = one.health(); nu2 = one.nutrient();
                            if (one.done() || one.stalled()) break;
                        }
                        TankLogic.RecoveryStep jump = TankLogic.catchUpRecovery(hp, 20F, nutIn2, rate, elapsed);
                        recoveryCases++;
                        boolean healthOk = Math.abs(jump.health() - hh) < 0.06F;
                        boolean nutrientOk = Math.abs(jump.nutrient() - nu2) <= 1;
                        if (!healthOk || !nutrientOk || jump.health() > 20F || jump.health() < hp || jump.nutrient() < 0) {
                            recoveryBad++;
                            if (recoveryBad < 4) System.out.println("  mismatch hp=" + hp + " nutrient=" + nutIn2 + " rate=" + rate + " elapsed=" + elapsed
                                    + " loop=(" + hh + "," + nu2 + ") jump=(" + jump.health() + "," + jump.nutrient() + ")");
                        }
                    }
                }
            }
        }
        check("catch-up recovery matches the tick-by-tick result in all " + recoveryCases + " cases", recoveryBad == 0);
        check("catch-up heals fully when it can", TankLogic.catchUpRecovery(1F, 20F, 100000, 1.0, 100000).done()
                && TankLogic.catchUpRecovery(1F, 20F, 100000, 1.0, 100000).health() == 20F);
        check("catch-up does not heal without nutrient", TankLogic.catchUpRecovery(5F, 20F, 0, 1.0, 5000).health() == 5F);


        // ---- emergency recall rule ----
        check("emergency: off at 0", !TankLogic.shouldEmergencyRecall(1F, 20F, 0));
        check("emergency: healthy clone", !TankLogic.shouldEmergencyRecall(20F, 20F, 20));
        check("emergency: just below the line", TankLogic.shouldEmergencyRecall(3.9F, 20F, 20));
        check("emergency: exactly on the line does not trigger", !TankLogic.shouldEmergencyRecall(4F, 20F, 20));
        check("emergency: dead clone never", !TankLogic.shouldEmergencyRecall(0F, 20F, 20));
        check("emergency: bad max health never", !TankLogic.shouldEmergencyRecall(1F, 0F, 20));
        check("emergency: scales with max health", TankLogic.shouldEmergencyRecall(19F, 100F, 20) && !TankLogic.shouldEmergencyRecall(21F, 100F, 20));
        // a clone just deployed at the minimum deploy health must not be sent straight back (defaults: deploy >= 25, recall < 20)
        check("emergency: default recall line is below the default deploy line", !TankLogic.shouldEmergencyRecall(5F, 20F, 20) && TankLogic.healthyEnough(5F, 20F, 25));


        // ---- PixelGrid: building a face pixel by pixel ----
        {
            // head front face: 8 x 8 texels at (8..16, 8..16) of a 64 texture, 0.5 x 0.5 blocks, facing +z
            float[] qx = {0, 0.5F, 0.5F, 0}, qy = {0, 0, 0.5F, 0.5F}, qz = {0, 0, 0, 0};
            float[] qu = {8 / 64F, 16 / 64F, 16 / 64F, 8 / 64F}, qv = {8 / 64F, 8 / 64F, 16 / 64F, 16 / 64F};
            java.util.List<float[]> px = com.clonewars.streamend.client.render.PixelGrid.subdivide(qx, qy, qz, qu, qv, 64F, 0.05F);
            check("8x8 face makes 64 pixels", px.size() == 64);
            double area = 0;
            java.util.Set<String> texels = new java.util.HashSet<>();
            boolean uvInside = true, windingKept = true;
            for (float[] p : px) {
                // area of each pixel quad (shoelace on x/y since this face lies in z = 0)
                double quadArea = 0;
                for (int c = 0; c < 4; c++) { int nx = (c + 1) % 4; quadArea += p[c * 3] * p[nx * 3 + 1] - p[nx * 3] * p[c * 3 + 1]; }
                area += quadArea / 2;
                if (quadArea <= 0) windingKept = false;     // the source quad is counter-clockwise; every pixel must be too
                float cu = (p[12] + p[14] + p[16] + p[18]) / 4, cv = (p[13] + p[15] + p[17] + p[19]) / 4;
                texels.add((int) Math.floor(cu * 64) + "," + (int) Math.floor(cv * 64));
                for (int c = 0; c < 4; c++) {
                    float uu = p[12 + c * 2] * 64, vv = p[13 + c * 2] * 64;
                    if (uu < 8 || uu > 16 || vv < 8 || vv > 16) uvInside = false;
                }
            }
            check("pixels tile the face exactly (area " + area + ")", Math.abs(area - 0.25) < 1e-4);
            check("each pixel samples its own texel (" + texels.size() + " distinct)", texels.size() == 64);
            check("pixel texture coordinates stay inside the face's region", uvInside);
            check("pixel winding matches the face", windingKept);
            // flipped texture (mirrored cube): same count, still one texel each
            float[] fu = {16 / 64F, 8 / 64F, 8 / 64F, 16 / 64F};
            java.util.List<float[]> flipped = com.clonewars.streamend.client.render.PixelGrid.subdivide(qx, qy, qz, fu, qv, 64F, 0.05F);
            java.util.Set<String> ft = new java.util.HashSet<>();
            for (float[] p : flipped) ft.add((int) Math.floor((p[12] + p[14] + p[16] + p[18]) / 4 * 64) + "," + (int) Math.floor((p[13] + p[15] + p[17] + p[19]) / 4 * 64));
            check("a mirrored face still gives 64 distinct texels", flipped.size() == 64 && ft.size() == 64);
            // pixel (0,0) of the unflipped face is at the quad's first corner and carries the first texel's colour position
            float[] first = px.get(0);
            check("first pixel starts at corner 0", Math.abs(first[0]) < 1e-6 && Math.abs(first[1]) < 1e-6 && first[12] * 64 > 8 && first[12] * 64 < 9);
            // 4 x 12 side face of an arm, and a 1-texel-wide sliver
            float[] ax = {0, 0.25F, 0.25F, 0}, ay = {0, 0, 0.75F, 0.75F}, az = {0, 0, 0, 0};
            float[] au = {40 / 64F, 44 / 64F, 44 / 64F, 40 / 64F}, av = {20 / 64F, 20 / 64F, 32 / 64F, 32 / 64F};
            check("4x12 arm face makes 48 pixels", com.clonewars.streamend.client.render.PixelGrid.subdivide(ax, ay, az, au, av, 64F, 0.05F).size() == 48);
            float[] su = {40 / 64F, 41 / 64F, 41 / 64F, 40 / 64F}, sv = {20 / 64F, 20 / 64F, 21 / 64F, 21 / 64F};
            check("a one-texel face makes one pixel", com.clonewars.streamend.client.render.PixelGrid.subdivide(ax, ay, az, su, sv, 64F, 0.05F).size() == 1);
            // a whole player (classic): head 6 faces of 8x8, body, 2 arms, 2 legs: the surface texel count of the base layer
            int total = 6 * 64                                  // head
                    + 2 * (8 * 12) + 2 * (4 * 12) + 2 * (8 * 4)  // body
                    + 2 * (2 * (4 * 12) + 2 * (4 * 12) + 2 * (4 * 4))   // both arms
                    + 2 * (2 * (4 * 12) + 2 * (4 * 12) + 2 * (4 * 4));  // both legs
            check("expected base-layer pixel budget is about 1.6k (" + total + ")", total > 1500 && total < 1800);
        }

        // ---- feed from food ----
        check("a 6-nutrition food is one standard item", TankLogic.foodUnits(6, 400) == 400);
        check("a 3-nutrition food is half", TankLogic.foodUnits(3, 400) == 200);
        check("a rich food is worth more", TankLogic.foodUnits(8, 400) == 533 && TankLogic.foodUnits(20, 400) == 1333);
        check("food is always worth at least 1", TankLogic.foodUnits(0, 400) == 1 && TankLogic.foodUnits(-5, 400) == 1 && TankLogic.foodUnits(1, 3) == 1);
        check("no overflow on huge values", TankLogic.foodUnits(Integer.MAX_VALUE, Integer.MAX_VALUE) > 0);
        check("a food fits an empty tank, but a full one refuses it", TankLogic.canTakeItem(0, 2000, TankLogic.foodUnits(4, 400))
                && !TankLogic.canTakeItem(1900, 2000, TankLogic.foodUnits(4, 400)));

        // ---- clone modes ----
        check("mode by name", com.clonewars.streamend.clone.CloneMode.byName("follow") == com.clonewars.streamend.clone.CloneMode.FOLLOW
                && com.clonewars.streamend.clone.CloneMode.byName("junk") == com.clonewars.streamend.clone.CloneMode.IDLE
                && com.clonewars.streamend.clone.CloneMode.byName(null) == com.clonewars.streamend.clone.CloneMode.IDLE);
        check("mode ordinal round trip", com.clonewars.streamend.clone.CloneMode.byOrdinal(com.clonewars.streamend.clone.CloneMode.FOLLOW.ordinal()) == com.clonewars.streamend.clone.CloneMode.FOLLOW
                && com.clonewars.streamend.clone.CloneMode.byOrdinal(99) == com.clonewars.streamend.clone.CloneMode.IDLE);
        check("idle is not active, follow is", !com.clonewars.streamend.clone.CloneMode.IDLE.isActive() && com.clonewars.streamend.clone.CloneMode.FOLLOW.isActive());

        }

        System.out.println("tank selftest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}

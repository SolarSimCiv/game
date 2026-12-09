package net.notaglitch.SolarSim;

import java.util.HashMap;

public class CoopSyncRunner {
    static Body findNatural(SimView v, String name) {
        for (Body b : v.bodies) {
            if (b.alive && b.craft == 0 && name.equals(b.name)) return b;
        }
        return null;
    }

    static void run(CoopSyncTest p) throws Exception {
        SimView a = p.va, b = p.vb;
        CivView.starEventsOn = false;

        // Start a real SolarSimRelay on a dedicated loopback port
        Thread rt = new Thread(() -> {
            try {
                Class.forName("SolarSimRelay").getMethod("main", String[].class).invoke(null, (Object) new String[]{"47701", "--no-browser", "--no-upnp"});
            } catch (Exception e) {
                e.printStackTrace();
            }
        });
        rt.setDaemon(true);
        rt.start();
        Thread.sleep(500);

        a.prefs().edit().putString("relay", "127.0.0.1:47701").commit();
        b.prefs().edit().putString("relay", "127.0.0.1:47701").commit();

        p.tap(a, SimView.U_T_NEW);
        p.tap(a, SimView.U_T_MULTI);
        p.tap(a, SimView.U_T_HOST);
        p.tap(a, SimView.U_T_HOST_NEW);
        a.cSeed = 7919 * 7;
        a.cDirty = true;
        p.tap(a, SimView.U_C_CREATE);
        p.frames(5);
        p.tap(a, CivView.C_TUT_SKIP);
        a.selected = null;
        p.frames(2);

        long t0 = System.currentTimeMillis();
        while (a.coop.net.relayCode == null && System.currentTimeMillis() - t0 < 10000) p.pump(100);
        String code = a.coop.net.relayCode;
        if (code == null) throw new AssertionError("host never got relay code");

        // Advance host simulation significantly BEFORE joiner connects so planets/moons orbit far away from t=0
        a.speedIdx = 6; // 4.0 days/s
        for (int i = 0; i < 400; i++) a.advance();
        Body vis = a.civView.spawnVisitor(1, false, null);
        Body homeA0 = findNatural(a, a.civ.homeBody);
        if (homeA0 == null) throw new AssertionError("no home body on host");
        double modMass = homeA0.m + 1.25;
        homeA0.m = modMass;
        homeA0.updateRadius();
        a.paused = true; // freeze on host right at join moment for exact initial comparison

        // 1. Late-join planet/moon/orbit/comet sync via relay
        b.loadRelay();
        b.joinRelay(code);
        t0 = System.currentTimeMillis();
        while ((b.coop == null || !b.coop.started) && System.currentTimeMillis() - t0 < 20000) p.pump(100);
        if (b.coop == null || !b.coop.started) throw new AssertionError("joiner failed to join via relay");
        p.pump(600);

        HashMap<String, Body> bMap = new HashMap<>();
        int aNat = 0, bNat = 0;
        for (Body ba : a.bodies) if (ba.alive && ba.craft == 0) aNat++;
        for (Body bb : b.bodies) {
            if (bb.alive && bb.craft == 0) {
                bNat++;
                bMap.put(bb.name + "|" + bb.seed, bb);
            }
        }
        p.log("Late-join natural bodies: host=" + aNat + " joiner=" + bNat);
        if (aNat != bNat) throw new AssertionError("natural body count mismatch on late join: " + aNat + " vs " + bNat);

        double maxPosGap = 0, maxVelGap = 0;
        for (Body ba : a.bodies) {
            if (!ba.alive || ba.craft != 0) continue;
            Body bb = bMap.get(ba.name + "|" + ba.seed);
            if (bb == null) bb = findNatural(b, ba.name);
            if (bb == null) throw new AssertionError("missing body on joiner: " + ba.name);
            double pg = Math.hypot(ba.x - bb.x, ba.y - bb.y);
            double vg = Math.hypot(ba.vx - bb.vx, ba.vy - bb.vy);
            maxPosGap = Math.max(maxPosGap, pg);
            maxVelGap = Math.max(maxVelGap, vg);
            if (pg > 0.05) throw new AssertionError("late-join position gap too large for " + ba.name + ": " + pg);
            if (vg > 0.01) throw new AssertionError("late-join velocity gap too large for " + ba.name + ": " + vg);
            if (Math.abs(ba.m - bb.m) > 1e-6) throw new AssertionError("mass mismatch for " + ba.name);
            if (ba.impactor != bb.impactor) throw new AssertionError("impactor mismatch for " + ba.name);
        }
        p.log(String.format("Late-join maxPosGap=%.5f maxVelGap=%.5f visitor=%s", maxPosGap, maxVelGap, vis == null ? "none" : vis.name));

        // 2. Bidirectional time slowing, speeding up, and pausing via relay
        a.onUi(1); // unpause via host UI
        p.pump(500);
        if (b.paused) throw new AssertionError("joiner did not unpause when host resumed");

        // Host slows down
        a.onUi(2);
        int expected = a.speedIdx;
        p.pump(400);
        if (b.speedIdx != expected) throw new AssertionError("joiner speedIdx=" + b.speedIdx + " expected host " + expected);

        // Joiner speeds up twice via UI
        b.onUi(3);
        b.onUi(3);
        int reqSpeed = b.speedIdx;
        p.pump(600);
        if (a.speedIdx != reqSpeed) throw new AssertionError("host speedIdx=" + a.speedIdx + " did not adopt joiner speed " + reqSpeed);
        // Hold for 2.2s (> 2 snapshot cycles) to verify speed stays at reqSpeed and doesn't revert
        p.pump(2200);
        if (a.speedIdx != reqSpeed || b.speedIdx != reqSpeed) {
            throw new AssertionError("speed reverted: host=" + a.speedIdx + " joiner=" + b.speedIdx + " expected=" + reqSpeed);
        }

        // Joiner pauses and unpauses
        b.onUi(1);
        p.pump(500);
        if (!a.paused || !b.paused) throw new AssertionError("joiner pause failed: host=" + a.paused + " joiner=" + b.paused);
        p.pump(1200);
        if (!a.paused || !b.paused) throw new AssertionError("pause reverted");
        b.onUi(1);
        p.pump(500);
        if (a.paused || b.paused) throw new AssertionError("joiner resume failed: host=" + a.paused + " joiner=" + b.paused);
        p.log("Bidirectional time sync OK: speedIdx=" + a.speedIdx + " pace=" + String.format("%.3f", b.coop.pace));

        // 3. Live bombardment slug / object sync & continuous orbit sync via relay
        Body slug = new Body("Slug Test", homeA0.x + 25.0, homeA0.y - 10.0, homeA0.vx + 0.4, homeA0.vy + 0.2, 0.08, 0xFFB8B0A8, false).type(0);
        slug.impactor = 3;
        slug.debris = true;
        slug.updateRadius();
        a.bodies.add(slug);
        a.coop.markSysDirty();
        p.pump(1200);
        Body slugB = findNatural(b, "Slug Test");
        if (slugB == null) throw new AssertionError("bombardment slug did not sync to joiner");
        if (slugB.impactor != 3) throw new AssertionError("slug impactor mismatch: " + slugB.impactor);

        // 4. Galaxy-level rogue & event sync (storm + news without duplicates)
        SimView.Rogue rg = new SimView.Rogue();
        rg.gx = a.currentSystem.hx + 3.0;
        rg.gy = a.currentSystem.hy - 2.0;
        rg.gvx = 0.05;
        rg.gvy = -0.03;
        rg.line = SimView.bodyLine(new Body("Wanderer", 0, 0, 0, 0, 4.0, 0xFF88AAFF, false).type(3));
        rg.name = "Wanderer";
        rg.color = 0xFF88AAFF;
        a.rogues.add(rg);

        int storms0 = b.storms.size();
        int news0 = b.civView.newsQ.size();
        a.civView.flare(a.currentSystem, 2.4, true);
        a.civView.news("TEST RELAY EVENT", "All clients received this event cleanly.");
        p.pump(1800);

        boolean rogueSynced = false;
        for (SimView.Rogue r : b.rogues) if ("Wanderer".equals(r.name)) rogueSynced = true;
        if (!rogueSynced) throw new AssertionError("galaxy rogue did not sync via relay");
        if (b.storms.size() <= storms0) throw new AssertionError("great storm did not sync via relay");
        int matchingNews = 0;
        for (String[] q : b.civView.newsQ) if ("TEST RELAY EVENT".equals(q[0])) matchingNews++;
        if (matchingNews != 1) throw new AssertionError("expected 1 TEST RELAY EVENT on joiner, got " + matchingNews);
        if (b.civView.newsQ.size() - news0 < 2) throw new AssertionError("expected both storm and custom news on joiner");

        // 5. Verify enterSystem() preserves speedIdx when re-entering a saved system
        a.speedIdx = 5;
        a.storeCurrentSystem();
        a.currentSystem.saved = a.wrapSavedSystem(a.currentSystem, a.simTime, a.liveBodiesText());
        a.enterSystem(a.currentSystem);
        if (a.speedIdx != 5) throw new AssertionError("enterSystem reset speedIdx to " + a.speedIdx + " instead of keeping 5");

        p.log("ALL RELAY SYNC CHECKS PASSED");
        b.toTitle();
        p.pump(800);
        a.toTitle();
        p.pump(300);
    }
}

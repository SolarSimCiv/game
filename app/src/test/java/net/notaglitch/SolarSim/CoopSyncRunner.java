package net.notaglitch.SolarSim;

import android.view.MotionEvent;
import java.util.HashMap;

public class CoopSyncRunner {
    static Body findNatural(SimView v, String name) {
        for (Body b : v.bodies) {
            if (b.alive && b.craft == 0 && name.equals(b.name)) return b;
        }
        return null;
    }

    static Civ.CraftRec findCraft(SimView v, String name) {
        if (v.civ == null) return null;
        for (Civ.CraftRec k : v.civ.crafts) {
            if (name.equals(k.name)) return k;
        }
        return null;
    }

    static double moonPhaseErrDeg(Body moonA, Body parA, double tA, Body moonB, Body parB, double tB) {
        double rx = moonA.x - parA.x, ry = moonA.y - parA.y;
        double rvx = moonA.vx - parA.vx, rvy = moonA.vy - parA.vy;
        double r2 = Math.max(1e-6, rx * rx + ry * ry);
        double omega = (rx * rvy - ry * rvx) / r2;
        double angA = Math.atan2(ry, rx);
        double angB = Math.atan2(moonB.y - parB.y, moonB.x - parB.x);
        return Math.toDegrees(Math.abs(Coop.wrapPi((angA + omega * (tB - tA)) - angB)));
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
        a.cName = "SyncTest";
        a.cType = 0;
        a.cStars = 120;
        a.cHab = 50;
        a.cLanes = 1;
        a.cHaz = 0;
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

        // 2b. Live joiner smoothness check across multiple SYS/SNAP updates (no sawtooth pulls, steady pace)
        String hbName = b.civ.homeBody;
        java.util.ArrayList<Double> hbSteps = new java.util.ArrayList<>();
        Body prevHb = findNatural(b, hbName);
        double prevHx = prevHb.x, prevHy = prevHb.y;
        double paceMin = b.coop.pace, paceMax = b.coop.pace;
        long smoothEnd = System.currentTimeMillis() + 2500;
        while ((System.currentTimeMillis() < smoothEnd || hbSteps.size() < 20) && hbSteps.size() < 240) {
            p.frames(1);
            Thread.sleep(15);
            Body hb = findNatural(b, hbName);
            if (hb != null && hb == prevHb) {
                double scale = Math.max(0.25, b.coop.smoothFrameScale * b.coop.pace);
                hbSteps.add(Math.hypot(hb.x - prevHx, hb.y - prevHy) / scale);
            }
            if (hb != null) {
                prevHb = hb;
                prevHx = hb.x;
                prevHy = hb.y;
            }
            paceMin = Math.min(paceMin, b.coop.pace);
            paceMax = Math.max(paceMax, b.coop.pace);
        }
        java.util.ArrayList<Double> sortedSteps = new java.util.ArrayList<>(hbSteps);
        java.util.Collections.sort(sortedSteps);
        double medStep = sortedSteps.isEmpty() ? 0 : sortedSteps.get(sortedSteps.size() / 2);
        int homeJumps = 0;
        double maxJump = 0;
        for (double st : hbSteps) {
            maxJump = Math.max(maxJump, st);
            if (st > 3.0 * medStep + 1e-5) homeJumps++;
        }
        p.log(String.format("Joiner smoothness: samples=%d medStep=%.5f maxStep=%.5f jumps=%d paceRange=%.3f..%.3f",
                hbSteps.size(), medStep, maxJump, homeJumps, paceMin, paceMax));
        if (homeJumps > 0) {
            throw new AssertionError("joiner planet jittered across SYS/SNAP: jumps=" + homeJumps + " max=" + maxJump + " med=" + medStep);
        }
        if (paceMax - paceMin >= 0.25) {
            throw new AssertionError("joiner pace pulsed too widely: " + paceMin + ".." + paceMax);
        }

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
        rg.gx = 900.0;
        rg.gy = -900.0;
        rg.gvx = 0.001;
        rg.gvy = -0.001;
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

        // 6. Host launches Orbital Station via UI/launchWith -> joiner sees it promptly over relay
        a.civ.res[Civ.METAL] += 500;
        a.civ.res[Civ.FUEL] += 500;
        p.pump(600);
        Body homeA = findNatural(a, a.civ.homeBody);
        double hostOrbR = Math.max(homeA.r * 3.0, homeA.r + 0.5);
        double hostOrbV = Math.sqrt(homeA.m / hostOrbR);
        double hostAng = 0, hostClear = -1;
        for (int k = 0; k < 8; k++) {
            double ang = k * Math.PI / 4.0;
            double sx = homeA.x + hostOrbR * Math.cos(ang), sy = homeA.y + hostOrbR * Math.sin(ang);
            double minD = Double.MAX_VALUE;
            for (Body wb : a.bodies) if (wb.craft == 0 && wb.alive && wb != homeA) minD = Math.min(minD, Math.hypot(sx - wb.x, sy - wb.y) - wb.r);
            if (minD > hostClear) { hostClear = minD; hostAng = ang; }
        }
        double hcx = Math.cos(hostAng), hsy = Math.sin(hostAng);
        double[] stHost = new double[]{homeA.x + hostOrbR * hcx, homeA.y + hostOrbR * hsy, homeA.vx - hsy * hostOrbV, homeA.vy + hcx * hostOrbV, 1.0};
        Civ.CraftRec hostStation = a.civView.launchWith(homeA, stHost, Civ.K_STATION);
        if (hostStation == null) throw new AssertionError("host launchWith failed");
        p.pump(800);
        Civ.CraftRec hostStationOnJoiner = findCraft(b, hostStation.name);
        if (hostStationOnJoiner == null || !(hostStationOnJoiner.body instanceof Body) || !((Body) hostStationOnJoiner.body).alive) {
            throw new AssertionError("host-launched orbital station did not sync to joiner: " + hostStation.name);
        }
        p.log("Host-launched station synced to joiner: " + hostStation.name);

        // 6b. Co-op shuttle sync under different host/joiner zoom levels (world positions must match & stay bounded)
        a.zoom = 60.0;
        b.zoom = 180.0;
        p.frames(3);
        if (a.civView.ships.isEmpty()) throw new AssertionError("expected active host co-op shuttles");
        double maxShuttleGap = 0;
        for (java.util.Map.Entry<Long, CivView.Ship> e : a.civView.ships.entrySet()) {
            CivView.Ship sb = b.civView.ships.get(e.getKey());
            if (sb == null) throw new AssertionError("joiner missing co-op shuttle id=" + e.getKey());
            CivView.Ship sa = e.getValue();
            double gap = Math.hypot(sa.x - sb.x, sa.y - sb.y);
            maxShuttleGap = Math.max(maxShuttleGap, gap);
            if (gap > 0.5) {
                throw new AssertionError("co-op shuttle diverged under zoom/lag: gap=" + gap);
            }
            if (Math.hypot(sb.x - homeA.x, sb.y - homeA.y) > 40.0) {
                throw new AssertionError("co-op shuttle flung far from host planet: x=" + sb.x + " y=" + sb.y);
            }
        }
        p.log(String.format("Co-op shuttles synced cleanly under 60x vs 180x zoom: count=%d maxGap=%.4f", a.civView.ships.size(), maxShuttleGap));

        // 7. Joiner launches Orbital Station via launchWith even if host immediately broadcasts SNAP -> NOT wiped, syncs to host
        Body homeB = findNatural(b, b.civ.homeBody);
        double orbR = Math.max(homeB.r * 3.0, homeB.r + 0.5);
        double orbV = Math.sqrt(homeB.m / orbR);
        double bestAng = 0, bestClear = -1;
        for (int k = 0; k < 8; k++) {
            double ang = k * Math.PI / 4.0;
            double sx = homeB.x + orbR * Math.cos(ang), sy = homeB.y + orbR * Math.sin(ang);
            double minD = Double.MAX_VALUE;
            for (Body wb : b.bodies) {
                if (wb.craft == 0 && wb.alive && wb != homeB) {
                    minD = Math.min(minD, Math.hypot(sx - wb.x, sy - wb.y) - wb.r);
                }
            }
            if (minD > bestClear) {
                bestClear = minD;
                bestAng = ang;
            }
        }
        double cx = Math.cos(bestAng), syA = Math.sin(bestAng);
        double[] stJoin = new double[]{homeB.x + orbR * cx, homeB.y + orbR * syA, homeB.vx - syA * orbV, homeB.vy + cx * orbV, 1.0};
        // Make launchWith NOT get overwritten if SNAP arrives: test both immediate push and SNAP resilience
        Civ.CraftRec joinStation = b.civView.launchWith(homeB, stJoin, Civ.K_STATION);
        if (joinStation == null) throw new AssertionError("joiner launchWith failed");
        a.coop.sendSnapshots(); // host sends SNAP right away
        p.pump(700);
        Civ.CraftRec joinStationOnJoiner = findCraft(b, joinStation.name);
        Civ.CraftRec joinStationOnHost = findCraft(a, joinStation.name);
        if (joinStationOnJoiner == null || !(joinStationOnJoiner.body instanceof Body) || !((Body) joinStationOnJoiner.body).alive) {
            throw new AssertionError("joiner orbital station was wiped locally: " + joinStation.name);
        }
        if (joinStationOnHost == null || !(joinStationOnHost.body instanceof Body) || !((Body) joinStationOnHost.body).alive) {
            throw new AssertionError("joiner orbital station did not sync to host: " + joinStation.name);
        }
        p.log("Joiner-launched station survived SNAP & synced to host: " + joinStation.name);

        // Let the orbital station settle onto rails on both clients
        p.pump(800);

        // 8. Joiner clicks Burn (C_BURN) on Orbital Station, zooms in (exercises drawZones clipping), drags, draws, releases -> no crash & syncs burn!
        joinStationOnJoiner = findCraft(b, joinStation.name);
        Body stationBodyB = (Body) joinStationOnJoiner.body;
        b.selected = stationBodyB;
        b.follow = true;
        b.zoom = 250.0; // zoomed in tightly on orbital station to stress drawZones giant rings
        p.frames(2);
        b.civView.onUi(CivView.C_BURN);
        if (b.civView.mode != CivView.M_BURN || b.civView.burnCraft != stationBodyB) {
            throw new AssertionError("C_BURN did not enter M_BURN on orbital station");
        }
        p.frames(2);
        double dvBeforeBurn = joinStationOnJoiner.dv;
        p.ev(b, MotionEvent.ACTION_DOWN, 540f, 900f);
        p.frames(1);
        p.ev(b, MotionEvent.ACTION_MOVE, 660f, 1020f);
        p.frames(3); // draws aim prediction & capture zones on canvas
        p.ev(b, MotionEvent.ACTION_UP, 660f, 1020f);
        p.frames(2);
        joinStationOnJoiner = findCraft(b, joinStation.name);
        if (joinStationOnJoiner.dv >= dvBeforeBurn - 1e-6) {
            throw new AssertionError("doBurn on joiner orbital station did not spend dv");
        }
        p.pump(700);
        joinStationOnHost = findCraft(a, joinStation.name);
        if (joinStationOnHost == null || Math.abs(joinStationOnHost.dv - joinStationOnJoiner.dv) > 0.02) {
            throw new AssertionError("joiner orbital station burn dv did not sync to host: host="
                    + (joinStationOnHost == null ? -1 : joinStationOnHost.dv) + " joiner=" + joinStationOnJoiner.dv);
        }
        p.log(String.format("Joiner orbital station Burn synced cleanly: dv=%.2f", joinStationOnHost.dv));

        // 9. Joiner refuels and scraps the craft -> verify both refuel and removal sync to host
        b.civView.refuel(stationBodyB);
        p.pump(700);
        joinStationOnJoiner = findCraft(b, joinStation.name);
        joinStationOnHost = findCraft(a, joinStation.name);
        if (joinStationOnHost == null || Math.abs(joinStationOnHost.dv - joinStationOnJoiner.dv) > 0.02) {
            throw new AssertionError("joiner refuel did not sync to host");
        }
        b.selected = (Body) joinStationOnJoiner.body;
        b.civView.onUi(CivView.C_SCRAP);
        b.civView.onUi(CivView.C_SCRAP); // double tap confirms scrap
        p.pump(700);
        if (findCraft(a, joinStation.name) != null) {
            throw new AssertionError("scrapped craft still present on host");
        }
        p.log("Joiner refuel & scrap synced to host");

        // 10. Joiner drops a pod from a settled orbital station -> visual pod syncs to host
        // Put host-launched station into orbit if needed and select a solid world to mine or port
        p.pump(600);
        hostStationOnJoiner = findCraft(b, hostStation.name);
        if (hostStationOnJoiner != null && hostStationOnJoiner.body instanceof Body) {
            Body stB = (Body) hostStationOnJoiner.body;
            Body dropTarget = null;
            for (Body wb : b.bodies) {
                if (wb.craft == 0 && wb.alive && !wb.star && Civ.solid(wb.ptype) && b.civView.dropBlock(wb, Civ.P_MINE) == null) {
                    dropTarget = wb;
                    break;
                }
            }
            if (dropTarget != null) {
                int hostPods0 = a.civView.pods.size();
                b.civView.startDrop(stB, dropTarget, Civ.P_MINE);
                long podWaitEnd = System.currentTimeMillis() + 1500;
                while (System.currentTimeMillis() < podWaitEnd && a.civView.pods.size() <= hostPods0) {
                    p.frames(1);
                    Thread.sleep(15);
                }
                if (a.civView.pods.size() <= hostPods0) {
                    throw new AssertionError("joiner drop pod visual did not sync to host");
                }
                p.frames(60);
                p.pump(500);
                if (a.civ.colony(a.currentSystem.index, dropTarget.name) == null) {
                    throw new AssertionError("landed drop pod colony did not sync to host");
                }
                p.log("Joiner drop pod synced visually & landed colony on host: " + dropTarget.name);
            }
        }

        // 11. Large galaxy buildLanes performance & loadGalState rebuild check (prevents join crash)
        long gT0 = System.currentTimeMillis();
        Galaxy big = new Galaxy("BigTest", 12345L, 0, 1000, 15, 1, Galaxy.GEN);
        long gDt = System.currentTimeMillis() - gT0;
        if (big.systems.size() < 900 || big.laneCount <= 0) {
            throw new AssertionError("large galaxy generation invalid");
        }
        p.log("1000-star Galaxy generated with buildLanes in " + gDt + "ms lanes=" + big.laneCount);

        // 11b. Moon phase & orbital radius convergence (parent-relative polar sync)
        Body moonA = null, parA = null;
        for (Body mb : a.bodies) {
            if (mb.alive && mb.craft == 0 && mb.moon) {
                Body mp = Coop.findParent(a.bodies, mb);
                if (mp != null) { moonA = mb; parA = mp; break; }
            }
        }
        if (moonA == null) {
            moonA = a.moon(homeA, homeA.name + " Test I", Math.max(homeA.r * 3.2, 2.5), 0.02, 0xFFCCCCCC, false);
            parA = homeA;
            a.coop.markSysDirty();
            p.pump(600);
        }
        Body moonB = findNatural(b, moonA.name);
        Body parB = findNatural(b, parA.name);
        if (moonB == null || parB == null) throw new AssertionError("moon or parent missing on joiner");
        double pert = 0.38; // ~22 deg
        double ca0 = Math.cos(pert), sa0 = Math.sin(pert);
        double mrx = moonB.x - parB.x, mry = moonB.y - parB.y, mvx = moonB.vx - parB.vx, mvy = moonB.vy - parB.vy;
        moonB.x = parB.x + mrx * ca0 - mry * sa0;
        moonB.y = parB.y + mrx * sa0 + mry * ca0;
        moonB.vx = parB.vx + mvx * ca0 - mvy * sa0;
        moonB.vy = parB.vy + mvx * sa0 + mvy * ca0;
        long convMin = System.currentTimeMillis() + 2000;
        long convMax = System.currentTimeMillis() + 6000;
        double angErrDeg = 180, radErrPct = 1;
        while (true) {
            p.frames(1);
            Thread.sleep(15);
            long now = System.currentTimeMillis();
            if (now >= convMin) {
                moonA = findNatural(a, moonA.name); parA = findNatural(a, parA.name);
                moonB = findNatural(b, moonA.name); parB = findNatural(b, parA.name);
                double radA = Math.hypot(moonA.x - parA.x, moonA.y - parA.y);
                double radB = Math.hypot(moonB.x - parB.x, moonB.y - parB.y);
                angErrDeg = moonPhaseErrDeg(moonA, parA, a.simTime, moonB, parB, b.simTime);
                radErrPct = Math.abs(radB - radA) / Math.max(1e-6, radA);
                if ((angErrDeg <= 2.2 && radErrPct <= 0.02) || now >= convMax) break;
            }
        }
        p.frames(5);
        moonA = findNatural(a, moonA.name); parA = findNatural(a, parA.name);
        moonB = findNatural(b, moonA.name); parB = findNatural(b, parA.name);
        double radA = Math.hypot(moonA.x - parA.x, moonA.y - parA.y);
        double radB = Math.hypot(moonB.x - parB.x, moonB.y - parB.y);
        angErrDeg = moonPhaseErrDeg(moonA, parA, a.simTime, moonB, parB, b.simTime);
        radErrPct = Math.abs(radB - radA) / Math.max(1e-6, radA);
        p.log(String.format("Moon 22-deg convergence: angErr=%.2f deg radErr=%.3f%%", angErrDeg, radErrPct * 100.0));
        if (angErrDeg > 3.5 || radErrPct > 0.03 || Math.abs(a.simTime - b.simTime) > 0.25) {
            throw new AssertionError("moon failed to converge cleanly: angErr=" + angErrDeg + " radErr=" + radErrPct);
        }
        double snapPert = 2.1; // ~120 deg -> hard snap
        double ca1 = Math.cos(snapPert), sa1 = Math.sin(snapPert);
        mrx = moonB.x - parB.x; mry = moonB.y - parB.y; mvx = moonB.vx - parB.vx; mvy = moonB.vy - parB.vy;
        moonB.x = parB.x + mrx * ca1 - mry * sa1;
        moonB.y = parB.y + mrx * sa1 + mry * ca1;
        moonB.vx = parB.vx + mvx * ca1 - mvy * sa1;
        moonB.vy = parB.vy + mvx * sa1 + mvy * ca1;
        long snapMin = System.currentTimeMillis() + 600;
        long snapMax = System.currentTimeMillis() + 3000;
        double snapErrDeg = 180;
        while (true) {
            p.frames(1);
            Thread.sleep(15);
            long now = System.currentTimeMillis();
            if (now >= snapMin) {
                moonA = findNatural(a, moonA.name); parA = findNatural(a, parA.name);
                moonB = findNatural(b, moonA.name); parB = findNatural(b, parA.name);
                snapErrDeg = moonPhaseErrDeg(moonA, parA, a.simTime, moonB, parB, b.simTime);
                if (snapErrDeg <= 2.2 || now >= snapMax) break;
            }
        }
        p.log(String.format("Moon 120-deg snap recovery: angErr=%.2f deg", snapErrDeg));
        if (snapErrDeg > 3.5 || Math.abs(a.simTime - b.simTime) > 0.25) {
            throw new AssertionError("moon large-angle snap failed: angErr=" + snapErrDeg);
        }

        // 11c. simTime clock phase-lock & shuttle direction sync
        a.paused = false;
        a.zoom = 60.0;
        b.zoom = 180.0;
        b.simTime -= 0.08;
        long clkMin = System.currentTimeMillis() + 2000;
        long clkMax = System.currentTimeMillis() + 5000;
        while (true) {
            p.frames(1);
            Thread.sleep(15);
            long now = System.currentTimeMillis();
            if (now >= clkMin && (Math.abs(a.simTime - b.simTime) < 0.12 || now >= clkMax)) break;
        }
        p.frames(2);
        double clockDiff = Math.abs(a.simTime - b.simTime);
        p.log(String.format("Co-op simTime clock diff=%.4f shuttles=%d", clockDiff, a.civView.ships.size()));
        if (clockDiff >= 0.15) {
            throw new AssertionError("simTime phase-lock diverged: diff=" + clockDiff);
        }
        if (a.civView.ships.isEmpty()) throw new AssertionError("expected active co-op shuttles for direction check");
        boolean needShuttleRetry = false;
        for (java.util.Map.Entry<Long, CivView.Ship> e : a.civView.ships.entrySet()) {
            CivView.Ship sa = e.getValue(), sb = b.civView.ships.get(e.getKey());
            if (sb != null && sa.back != sb.back) {
                needShuttleRetry = true;
                break;
            }
        }
        if (needShuttleRetry) p.frames(3);
        for (java.util.Map.Entry<Long, CivView.Ship> e : a.civView.ships.entrySet()) {
            CivView.Ship sa = e.getValue(), sb = b.civView.ships.get(e.getKey());
            if (sb == null) throw new AssertionError("missing shuttle on joiner id=" + e.getKey());
            double sGap = Math.hypot(sa.x - sb.x, sa.y - sb.y);
            if (sGap >= 0.85 || sa.back != sb.back) {
                throw new AssertionError("shuttle phase/direction mismatch: gap=" + sGap + " back=" + sa.back + "/" + sb.back);
            }
        }

        // 11d. Focus-loss (low FPS) & click-back-in recovery without pace spike
        long tBase = 1_000_000_000L;
        b.coop.resetFrameClock();
        b.coop.lastAdvNs = tBase;
        double fs60 = b.coop.frameScaleAt(tBase + 16_666_667L);
        double fs15 = b.coop.frameScaleAt(tBase + 16_666_667L + 66_666_667L);
        b.coop.pace = 3.0;
        double fsBack = b.coop.frameScaleAt(tBase + 16_666_667L + 66_666_667L + 16_666_667L);
        if (Math.abs(fs60 - 1.0) > 0.15 || Math.abs(fs15 - 4.0) > 0.5 || fsBack > 1.3 || Math.abs(b.coop.pace - 1.0) > 1e-6) {
            throw new AssertionError(String.format("frameScale transition check failed: fs60=%.3f fs15=%.3f fsBack=%.3f pace=%.3f",
                    fs60, fs15, fsBack, b.coop.pace));
        }
        a.speedIdx = 3; // 1 day/s normal speed for focus-loss FPS recovery check
        p.pump(400);
        a.coop.resetFrameClock();
        b.coop.resetFrameClock();
        double lowFpsMaxPace = 0;
        for (int tick = 0; tick < 24; tick++) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper();
            p.draw(a, p.ba, "A");
            if (tick % 2 == 0) p.draw(b, p.bb, "B");
            Thread.sleep(15);
            if (b.coop != null) lowFpsMaxPace = Math.max(lowFpsMaxPace, b.coop.pace);
        }
        long recMin = System.currentTimeMillis() + 2000;
        long recMax = System.currentTimeMillis() + 5500;
        double homeGapAfter = 999, moonGapDeg = 180;
        while (true) {
            p.frames(1);
            Thread.sleep(15);
            long now = System.currentTimeMillis();
            if (now >= recMin) {
                homeA = findNatural(a, a.civ.homeBody);
                homeB = findNatural(b, b.civ.homeBody);
                homeGapAfter = Math.hypot(homeA.x - homeB.x, homeA.y - homeB.y);
                moonA = findNatural(a, moonA.name); parA = findNatural(a, parA.name);
                moonB = findNatural(b, moonA.name); parB = findNatural(b, parA.name);
                moonGapDeg = moonPhaseErrDeg(moonA, parA, a.simTime, moonB, parB, b.simTime);
                if ((homeGapAfter <= 0.6 && moonGapDeg <= 5.0 && b.coop.pace >= 0.5 && b.coop.pace <= 2.0) || now >= recMax) {
                    break;
                }
            }
        }
        p.log(String.format("Focus-loss recovery: fs15=%.2f lowFpsMaxPace=%.3f resumedPace=%.3f homeGap=%.3f moonDeg=%.2f",
                fs15, lowFpsMaxPace, b.coop.pace, homeGapAfter, moonGapDeg));
        if (lowFpsMaxPace > 2.5 || b.coop.pace < 0.5 || b.coop.pace > 2.0 || homeGapAfter > 0.6 || moonGapDeg > 5.0) {
            throw new AssertionError("focus loss/resume unstable: maxPace=" + lowFpsMaxPace + " now=" + b.coop.pace
                    + " homeGap=" + homeGapAfter + " moonDeg=" + moonGapDeg);
        }

        // 11e. Co-op Autopilot Interplanetary Launch (must escape launch planet without substep recapture)
        Body otherPlanet = null;
        for (Body wb : a.bodies) {
            if (wb.alive && wb.craft == 0 && !wb.star && !wb.moon && !wb.debris && wb != homeA) {
                otherPlanet = wb;
                break;
            }
        }
        if (otherPlanet == null) throw new AssertionError("no second planet in system for autopilot test");
        a.civ.res[Civ.CR] += 50000;
        a.civ.res[Civ.METAL] += 500;
        a.civ.res[Civ.FUEL] += 500;
        p.pump(600);
        double expectedDv = b.civ.craftDv(Civ.K_STATION);
        homeB = findNatural(b, b.civ.homeBody);
        double escAngB = 0, bestClrB = -1;
        double launchRB = homeB.r * 1.18 + 0.08;
        for (int k = 0; k < 8; k++) {
            double ang = k * Math.PI / 4.0;
            double lx = homeB.x + launchRB * Math.cos(ang), ly = homeB.y + launchRB * Math.sin(ang);
            double md = Double.MAX_VALUE;
            for (Body wb : b.bodies) if (wb.alive && wb.craft == 0 && wb != homeB) md = Math.min(md, Math.hypot(lx - wb.x, ly - wb.y) - wb.r);
            if (md > bestClrB) { bestClrB = md; escAngB = ang; }
        }
        double escVB = Math.sqrt(2.2 * homeB.m / launchRB);
        double[] stEscB = new double[]{
                homeB.x + launchRB * Math.cos(escAngB), homeB.y + launchRB * Math.sin(escAngB),
                homeB.vx + escVB * Math.cos(escAngB), homeB.vy + escVB * Math.sin(escAngB), 1.0
        };
        Civ.CraftRec joinAuto = b.civView.launchWith(homeB, stEscB, Civ.K_STATION, otherPlanet.name);
        if (joinAuto == null) throw new AssertionError("joiner autopilot test launch failed");
        p.pump(1200);
        Civ.CraftRec joinAutoOnHost = findCraft(a, joinAuto.name);
        Civ.CraftRec joinAutoOnJoin = findCraft(b, joinAuto.name);
        if (joinAutoOnHost == null || joinAutoOnJoin == null || !(joinAutoOnHost.body instanceof Body) || !((Body) joinAutoOnHost.body).alive) {
            throw new AssertionError("joiner autopilot station lost after launch: " + joinAuto.name);
        }
        if (joinAutoOnHost.orbit || joinAutoOnJoin.orbit
                || !otherPlanet.name.equals(joinAutoOnHost.autoTarget) || !otherPlanet.name.equals(joinAutoOnJoin.autoTarget)
                || !homeB.name.equals(joinAutoOnHost.origin)
                || joinAutoOnHost.dv < expectedDv - 0.01) {
            throw new AssertionError("joiner autopilot recaptured at launch planet: hostOrbit=" + joinAutoOnHost.orbit
                    + " joinOrbit=" + joinAutoOnJoin.orbit + " target=" + joinAutoOnHost.autoTarget
                    + " origin=" + joinAutoOnHost.origin + " dv=" + joinAutoOnHost.dv);
        }
        p.log("Joiner autopilot escaped launch planet cleanly: " + joinAuto.name + " -> " + otherPlanet.name);

        homeA = findNatural(a, a.civ.homeBody);
        double launchRA = homeA.r * 1.18 + 0.08;
        double escVA = Math.sqrt(2.2 * homeA.m / launchRA);
        double[] stEscA = new double[]{
                homeA.x + launchRA * Math.cos(escAngB), homeA.y + launchRA * Math.sin(escAngB),
                homeA.vx + escVA * Math.cos(escAngB), homeA.vy + escVA * Math.sin(escAngB), 1.0
        };
        Civ.CraftRec hostAuto = a.civView.launchWith(homeA, stEscA, Civ.K_STATION, otherPlanet.name);
        if (hostAuto == null) throw new AssertionError("host autopilot test launch failed");
        p.pump(1200);
        Civ.CraftRec hostAutoOnHost = findCraft(a, hostAuto.name);
        Civ.CraftRec hostAutoOnJoin = findCraft(b, hostAuto.name);
        if (hostAutoOnHost == null || hostAutoOnJoin == null || !(hostAutoOnJoin.body instanceof Body) || !((Body) hostAutoOnJoin.body).alive) {
            throw new AssertionError("host autopilot station lost on joiner: " + hostAuto.name);
        }
        if (hostAutoOnHost.orbit || hostAutoOnJoin.orbit
                || !otherPlanet.name.equals(hostAutoOnHost.autoTarget) || !otherPlanet.name.equals(hostAutoOnJoin.autoTarget)
                || !homeA.name.equals(hostAutoOnJoin.origin)
                || hostAutoOnHost.dv < expectedDv - 0.01) {
            throw new AssertionError("host autopilot recaptured at launch planet: hostOrbit=" + hostAutoOnHost.orbit
                    + " joinOrbit=" + hostAutoOnJoin.orbit + " target=" + hostAutoOnJoin.autoTarget
                    + " origin=" + hostAutoOnJoin.origin + " dv=" + hostAutoOnHost.dv);
        }
        p.log("Host autopilot escaped launch planet cleanly: " + hostAuto.name + " -> " + otherPlanet.name);

        // 11f. Menu button keeps co-op room alive in background & Continue Co-op resumes cleanly
        a.uiHidden = false;
        b.uiHidden = false;
        a.paused = false;
        p.frames(2);
        p.tap(a, SimView.U_MENU_GAME);
        if (a.screen != 1 || a.coop == null || a.coop.net.players() != 2 || b.coop == null || !b.coop.started) {
            throw new AssertionError("host Menu closed co-op room instead of keeping it in background: screen="
                    + a.screen + " players=" + (a.coop == null ? 0 : a.coop.net.players()));
        }
        double dayBefore = a.civ.day;
        p.pump(1200);
        if (a.civ.day <= dayBefore || a.coop == null || a.coop.net.players() != 2) {
            throw new AssertionError("background co-op room stalled while host was in menu: dayBefore="
                    + dayBefore + " now=" + a.civ.day);
        }
        p.tap(a, SimView.U_T_CONTINUE);
        if (a.screen != 0 || a.coop == null || a.coop.net.players() != 2) {
            throw new AssertionError("Continue Co-op failed to return host to live game");
        }
        p.tap(b, SimView.U_MENU_GAME);
        if (b.screen != 1 || b.coop == null || !b.coop.started || a.coop.net.players() != 2) {
            throw new AssertionError("joiner Menu disconnected co-op prematurely");
        }
        p.tap(b, SimView.U_T_CONTINUE);
        if (b.screen != 0 || b.coop == null || !b.coop.started) {
            throw new AssertionError("Continue Co-op failed to return joiner to live game");
        }
        p.tap(b, SimView.U_MENU_GAME);
        p.tap(b, SimView.U_T_LEAVE_COOP);
        p.pump(1000);
        if (b.coop != null || a.coop.net.players() != 1) {
            throw new AssertionError("Leave Co-op did not disconnect cleanly: players=" + a.coop.net.players());
        }
        p.log("Background Menu & Continue Co-op verified for host and joiner");

        p.log("ALL RELAY SYNC CHECKS PASSED");
        b.toTitle();
        p.pump(800);
        a.toTitle();
        p.pump(300);
    }
}

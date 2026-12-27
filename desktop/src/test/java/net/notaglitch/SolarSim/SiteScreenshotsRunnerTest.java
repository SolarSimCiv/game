package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.content.Context;
import android.graphics.Canvas;
import android.util.DisplayMetrics;
import android.view.MotionEvent;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.*;
import java.util.*;
import net.notaglitch.SolarSim.mods.GameContentRegistry.BuildingDef;
import net.notaglitch.SolarSim.mods.HomeState;
import net.notaglitch.SolarSim.mods.JvmModBackend;
import net.notaglitch.SolarSim.mods.ModCivState.Placed;
import net.notaglitch.SolarSim.mods.ModManager;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.ModPlatform;
import net.notaglitch.solarsim.api.registry.TechDef;
import org.junit.Test;

/** Temporary screenshot generator for SolarSimCiv-website and mod galleries. Delete after inspection. */
public class SiteScreenshotsRunnerTest {
    private static final Path OUT = Path.of("../../SolarSimCiv-website/images/screens");
    private static final Path STAGE_GW = Path.of("../../mod-gallery-shots/groundwork");
    private static final Path STAGE_AF = Path.of("../../mod-gallery-shots/antimatter_frontier");
    private static final Path GW_MOD = Path.of("../../DawnOfAges/build/libs/dawn_of_ages-0.1.0.ssmod");
    private static final Path AF_MOD = Path.of("../../AntimatterFrontier/full/build/libs/antimatter_frontier-0.4.1.ssmod");

    private static BufferedImage render(SimView v, int frames) {
        BufferedImage img = new BufferedImage(v.getWidth(), v.getHeight(), BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < frames; i++) {
            Graphics2D g = img.createGraphics();
            g.setClip(0, 0, v.getWidth(), v.getHeight());
            v.onDraw(new Canvas(g));
            g.dispose();
        }
        return img;
    }

    private static void save(BufferedImage img, Path file) throws Exception {
        Files.createDirectories(file.getParent());
        javax.imageio.ImageIO.write(img, "png", file.toFile());
        System.out.println("SAVED " + file + " (" + img.getWidth() + "x" + img.getHeight() + ", " + Files.size(file) / 1024 + " KB)");
    }

    private static SimView newView(int w, int h) {
        DisplayMetrics dm = new DisplayMetrics();
        dm.widthPixels = w;
        dm.heightPixels = h;
        dm.density = h / 720f;
        SimView v = new SimView(new Context(dm));
        v.dp = h / 720f;
        v.desktopSetSize(w, h);
        return v;
    }

    private static void seedMidGameCiv(SimView v, int species, long seed, boolean revealAll) {
        v.screen = 1;
        v.openCreate();
        v.cName = "Aurelia";
        v.cSpecies = species;
        v.cType = 0;
        v.cStars = 280;
        v.cSeed = seed;
        v.cRivals = true;
        v.cReveal = revealAll;
        v.cDirty = true;
        v.createGalaxy();
        v.paused = false;

        Civ c = v.civ;
        // Unlock a realistic spread of early and mid technologies so the atlas looks vibrant
        for (int i = 0; i < Civ.TECHS.length; i++) {
            if (Civ.TECHS[i].tier <= 2 && i % 2 == 0) c.tech[i] = true;
            if (Civ.TECHS[i].tier == 0) c.tech[i] = true;
        }
        c.tech[Civ.AGE_TECH[1]] = true;
        c.tech[Civ.AGE_TECH[2]] = true;
        c.res[Civ.CR] = 48500;
        c.res[Civ.METAL] = 18400;
        c.res[Civ.FOOD] = 9200;
        c.res[Civ.VOL] = 5600;
        c.res[Civ.EXO] = 1420;
        c.res[Civ.SCI] = 3280;
        c.fleet = 128;
        c.day = 420;

        // Place rivals and expand a bit so the galaxy map looks alive
        Rivals.place(c, v.galaxy, v.civView);
        Random rnd = new Random(seed ^ 0x55AA);
        for (Civ.Rival r : c.rivals) {
            r.met = true;
            r.attitude = 25 + rnd.nextInt(50);
            for (int k = 0; k < 4; k++) Rivals.expand(c, v.galaxy, r, v.civView, rnd);
        }

        // Colonize a few nearby star systems & develop home colony
        Civ.Colony home = c.homeColony();
        if (home != null) {
            home.pop = 1420;
            home.farm = 6;
            home.mine = 5;
            home.port = true;
            home.tele = 2;
            home.sat = 4;
            home.plat = 3;
        }
        c.seen.add(c.homeSys);
        int added = 0;
        for (int sIdx : v.galaxy.systems.get(c.homeSys).links) {
            if (added >= 4) break;
            c.seen.add(sIdx);
            Galaxy.StarSys st = v.galaxy.systems.get(sIdx);
            if (!st.planets.isEmpty() && added < 3) {
                Galaxy.Planet p = st.planets.get(0);
                Civ.Colony col = new Civ.Colony(sIdx, st.name, p.name, p.type);
                col.pop = 180 + added * 95;
                col.farm = 2 + added;
                col.mine = 2 + (added % 2);
                col.port = added < 2;
                col.sat = 2;
                c.colonies.add(col);
                added++;
            }
            for (int l2 : st.links) {
                c.seen.add(l2);
                if (added < 4) for (int l3 : v.galaxy.systems.get(l2).links) c.seen.add(l3);
            }
        }
        // Reveal ~55% of the galaxy for an exciting map screenshot
        for (int i = 0; i < v.galaxy.systems.size(); i++) {
            if (i % 5 != 0) c.seen.add(i);
        }
    }

    @Test public void captureAllWebsiteAndModScreenshots() throws Exception {
        String oldData = System.getProperty("solarsim.data.dir");
        Path tmp = Files.createTempDirectory("solarsim-site-shots-");
        System.setProperty("solarsim.data.dir", tmp.toString());
        ModManager prevMm = ModManager.get();
        try {
            // ---------------- 1. MAIN GAME (5 shots, no VR observatory) ----------------
            ModManager emptyMm = new ModManager(new JvmModBackend(
                ModPlatform.DESKTOP, Files.createDirectories(tmp.resolve("empty-mods")).toFile(),
                Files.createDirectories(tmp.resolve("empty-cache")).toFile(), List.of(), null, null));
            ModManager.install(emptyMm);
            emptyMm.scanInstalledMods();

            SimView v = newView(1280, 720);
            seedMidGameCiv(v, Civ.SP_TERRESTRIAL, 4219L, true);
            v.follow = false;
            v.selected = null;
            v.civView.overlay = CivView.O_NONE;
            v.galaxyOpen = false;
            // Launch a couple visible orbital craft in the home system
            v.civ.launchCraft(Civ.K_SAT, v.civ.homeSys, v.civ.homeBody);
            v.civ.launchCraft(Civ.K_SHIP, v.civ.homeSys, v.civ.homeBody);
            v.civ.launchCraft(Civ.K_PROBE, v.civ.homeSys, v.civ.homeBody);
            v.civView.arriveLive();
            // Frame the whole home system nicely
            v.zoom = 0.72;
            v.panX = 0;
            v.panY = 0;
            v.paused = false;
            save(render(v, 18), OUT.resolve("screen-1.png"));

            // screen-2: Galaxy map
            v.galaxyOpen = true;
            v.civView.overlay = CivView.O_NONE;
            v.galZoom = 0.85f;
            v.galPanX = 0;
            v.galPanY = 0;
            save(render(v, 16), OUT.resolve("screen-2.png"));

            // screen-3: Colony / Fleet & Worlds panel
            v.galaxyOpen = false;
            v.civView.openOverlay(CivView.O_COLONIES);
            save(render(v, 10), OUT.resolve("screen-3.png"));

            // screen-4: Technology Atlas (render enough frames so procedural icons rasterize cleanly)
            v.civView.openOverlay(CivView.O_RESEARCH);
            v.civView.techTree.zoomAt(0.72f, 640, 360);
            save(render(v, 95), OUT.resolve("screen-4.png"));

            // screen-5: Co-op room with visible room code & connected players
            SimView coopView = newView(1280, 720);
            seedMidGameCiv(coopView, Civ.SP_TERRESTRIAL, 4219L, true);
            java.lang.reflect.Constructor<Net> made = Net.class.getDeclaredConstructor(boolean.class, String.class, String.class);
            made.setAccessible(true);
            Net net = made.newInstance(true, "4821", "CommanderNova");
            net.relayCode = "K7P2QX";
            try (ServerSocket ss = new ServerSocket(0, 4, InetAddress.getLoopbackAddress())) {
                try (Socket a = new Socket(InetAddress.getLoopbackAddress(), ss.getLocalPort());
                     Socket sa = ss.accept();
                     Socket b = new Socket(InetAddress.getLoopbackAddress(), ss.getLocalPort());
                     Socket sb = ss.accept()) {
                    Net.Peer p1 = new Net.Peer(sa);
                    p1.id = 1; p1.name = "StarCaptain"; p1.alive = true; p1.sys = coopView.civ.homeSys;
                    Net.Peer p2 = new Net.Peer(sb);
                    p2.id = 2; p2.name = "OrbitPilot"; p2.alive = true; p2.sys = coopView.civ.homeSys;
                    net.peers.add(p1);
                    net.peers.add(p2);
                    coopView.coop = new Coop(coopView, net);
                    coopView.coop.started = true;
                    coopView.codeShown = true;
                    coopView.openGamePauseMenu();
                    // Tap Players button (index 2) to display the room codes & roster
                    coopView.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_DOWN, coopView.gamePauseActionRect(2).centerX(), coopView.gamePauseActionRect(2).centerY()));
                    coopView.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_UP, coopView.gamePauseActionRect(2).centerX(), coopView.gamePauseActionRect(2).centerY()));
                    render(coopView, 3);
                    coopView.codeShown = true;
                    save(render(coopView, 6), OUT.resolve("screen-5.png"));
                }
            }

            // ---------------- 2. SOLARSIM: GROUNDWORK ----------------
            Path gwDev = Files.createDirectories(tmp.resolve("gw-dev"));
            Files.copy(GW_MOD, gwDev.resolve("dawn_of_ages-0.1.0.ssmod"));
            ModManager gwMm = new ModManager(new JvmModBackend(
                ModPlatform.DESKTOP, Files.createDirectories(tmp.resolve("gw-mods")).toFile(),
                Files.createDirectories(tmp.resolve("gw-cache")).toFile(), List.of(gwDev.toFile()), null, null));
            ModManager.install(gwMm);
            gwMm.scanInstalledMods();

            for (int idx = 0; idx < 2; idx++) {
                int sp = idx == 0 ? Civ.SP_TERRESTRIAL : Civ.SP_AQUATIC;
                SimView gv = newView(1280, 720);
                gv.screen = 1;
                gv.openCreate();
                gv.cSpecies = sp;
                gv.cName = idx == 0 ? "Groundwork" : "Abyssal";
                gv.cType = 0;
                gv.cStars = 200;
                gv.cSeed = 700 + sp;
                gv.cDirty = true;
                gv.cMode = "dawn_of_ages:dawn";
                gv.createGalaxy();
                Civ gc = gv.civ;
                Body home = gv.civView.find(gc.homeBody);
                PlanetMap pm = PlanetMap.of(gv.renderer, home);
                Homeland.look(pm);
                HomeState h = gc.modState.home;
                Random r = new Random(700 + sp);
                // Place starting settlement and play ahead to Early Modern Age
                BuildingDef camp = PlanetMap.def("dawn_of_ages:camp");
                double[] spot = pm.findSpot(gc, camp, h.place, gv.renderer, home, 1, 0.3, Math.PI);
                if (spot != null) ModBuildings.place(gc, camp, h.place, gv.renderer, home, spot[0], spot[1]);
                for (int t = 1; t < 12500 && Homeland.on(gc); t++) {
                    Homeland.step(gc, gv.galaxy, pm);
                    gc.events.clear();
                    if (t % 15 == 0) {
                        var ev = ModGameplay.pendingEvent(gc);
                        if (ev != null) {
                            for (var ch : ev.choices()) if (ModGameplay.chooseEvent(gc, ev, ch)) break;
                            continue;
                        }
                        if (h.plague > 0 && h.response == 0) { h.response = 2; continue; }
                        for (String grp : Homeland.groups(gc)) if (!h.choices.containsKey(grp) || h.revolt && grp.equals("government")) {
                            var opts = Homeland.options(gc, grp);
                            opts.removeIf(d -> Homeland.chooseBlock(gc, d) != null);
                            if (!opts.isEmpty()) { Homeland.choose(gc, opts.get(r.nextInt(opts.size()))); break; }
                        }
                        TechDef best = null;
                        for (TechDef td : ModGameplay.techs(gc)) if (ModGameplay.researchBlock(gc, td) == null && (best == null || td.scienceCost() < best.scienceCost())) best = td;
                        if (best != null) { ModGameplay.research(gc, best); continue; }
                        for (var goal : Ages.now(gc).goals()) if (goal.type().equals("building") && !GameModes.met(gc, goal)) {
                            for (BuildingDef bd : ModBuildings.definitions()) if (bd.map() != null && (bd.id().equals(goal.target()) || goal.target().path().equals(bd.map().group())) && (bd.requiredTech() == null || ModGameplay.unlocked(gc, bd.requiredTech()))) {
                                if (ModBuildings.mapBlock(gc, bd, h.place) == null) {
                                    var towns = Homeland.settlements(gc);
                                    Placed from = towns.isEmpty() ? null : towns.get(r.nextInt(towns.size()));
                                    double[] s2 = pm.findSpot(gc, bd, h.place, gv.renderer, home, from == null ? 1 : from.lon, from == null ? 0.3 : from.lat, 1.4);
                                    if (s2 != null) ModBuildings.place(gc, bd, h.place, gv.renderer, home, s2[0], s2[1]);
                                }
                                break;
                            }
                        }
                        var s = Homeland.sums(gc);
                        for (BuildingDef bd : ModBuildings.definitions()) {
                            if (bd.map() == null || ModBuildings.mapBlock(gc, bd, h.place) != null) continue;
                            if (bd.map().settlement() && h.people <= 0.7 * s.room && !h.countries.isEmpty()) continue;
                            var towns = Homeland.settlements(gc);
                            Placed from = towns.isEmpty() ? null : towns.get(r.nextInt(towns.size()));
                            double[] s2 = pm.findSpot(gc, bd, h.place, gv.renderer, home, from == null ? 1 : from.lon, from == null ? 0.3 : from.lat, 1.4);
                            if (s2 != null) { ModBuildings.place(gc, bd, h.place, gv.renderer, home, s2[0], s2[1]); break; }
                        }
                    }
                }
                CivView w = gv.civView;
                w.overlay = CivView.O_NONE;
                w.homeFrame();
                String outName = idx == 0 ? "groundwork-1.png" : "groundwork-2.png";
                BufferedImage mapImg = render(gv, 8);
                save(mapImg, OUT.resolve(outName));
                save(mapImg, STAGE_GW.resolve(outName));

                if (idx == 0) {
                    w.openOverlay(CivView.O_RESEARCH);
                    w.techTree.zoomAt(0.001f, 640, 360);
                    BufferedImage treeImg = render(gv, 40);
                    save(treeImg, OUT.resolve("groundwork-3.png"));
                    save(treeImg, STAGE_GW.resolve("groundwork-3.png"));
                }
            }
            Path beside = Path.of("build/shots-for-you/map-beside-planet.png");
            if (Files.isRegularFile(beside)) {
                Files.createDirectories(STAGE_GW);
                Files.copy(beside, STAGE_GW.resolve("groundwork-4.png"), StandardCopyOption.REPLACE_EXISTING);
            }

            // ---------------- 3. SOLARSIM: ANTIMATTER FRONTIER ----------------
            Path afDev = Files.createDirectories(tmp.resolve("af-dev"));
            Files.copy(AF_MOD, afDev.resolve("antimatter_frontier-0.4.1.ssmod"));
            ModManager afMm = new ModManager(new JvmModBackend(
                ModPlatform.DESKTOP, Files.createDirectories(tmp.resolve("af-mods")).toFile(),
                Files.createDirectories(tmp.resolve("af-cache")).toFile(), List.of(afDev.toFile()), null, null));
            ModManager.install(afMm);
            afMm.scanInstalledMods();

            SimView av = newView(1280, 720);
            av.screen = 1;
            av.openCreate();
            // Select Crystalline species & Scarred Reach if offered
            for (int n = 0; n < Civ.NSPECIES + 3 && !av.createSpeciesName().equals("Crystalline"); n++)
                av.onScreenUi(SimView.U_C_SPEC_NEXT);
            av.cName = "Prism";
            av.cStars = 260;
            av.cSeed = 9182L;
            av.cRivals = true;
            av.cReveal = true;
            av.cDirty = true;
            for (int n = 0; n < 5; n++) {
                if (av.cMode.contains("crystal")) break;
                av.onScreenUi(SimView.U_C_MODE_NEXT);
            }
            av.createGalaxy();
            assertTrue("AF should activate", afMm.activeMods().stream().anyMatch(m -> m.id().equals("antimatter_frontier")));

            Civ ac = av.civ;
            ac.tech[Civ.AGE_TECH[1]] = true;
            ac.tech[Civ.AGE_TECH[2]] = true;
            ac.tech[Civ.AGE_TECH[3]] = true;
            ac.res[Civ.SCI] = 2400;
            ac.res[Civ.METAL] = 12000;
            ac.res[Civ.VOL] = 8000;
            ac.res[Civ.CR] = 25000;
            ac.res[Civ.EXO] = 950;
            ac.colonies.get(0).port = true;
            ac.modState.vanilla = ac.res;
            afMm.initializeCustomResources(ac.modState);
            // Unlock early antimatter techs & build Containment Rings + Antimatter Cruiser
            List<TechDef> afTechs = ModGameplay.techs();
            for (int i = 0; i < Math.min(6, afTechs.size()); i++) {
                ac.modState.unlockedTechs.add(afTechs.get(i).id().toString());
            }
            var amId = ModId.of("antimatter_frontier:antimatter");
            ac.modState.addResource(amId, 185);
            for (var bd : ModBuildings.definitions()) {
                if (bd.id().path().contains("containment_ring")) {
                    ModBuildings.build(ac, bd, ac.colonies.get(0));
                    ModBuildings.build(ac, bd, ac.colonies.get(0));
                }
            }
            if (!ModCraft.definitions().isEmpty()) {
                var cruiser = ModCraft.build(ac, ModCraft.definitions().get(0), ac.homeSys);
                if (cruiser != null) ModCraft.launch(ac, cruiser);
                av.civView.arriveLive();
            }
            // antimatter-1: Open the Antimatter Lab custom screen
            var gameButtons = SimView.modEntries("game");
            for (var e : gameButtons) {
                if (e.label.toLowerCase(Locale.ROOT).contains("antimatter")) {
                    e.action.run();
                    break;
                }
            }
            BufferedImage amLab = render(av, 24);
            save(amLab, OUT.resolve("antimatter-1.png"));
            save(amLab, STAGE_AF.resolve("antimatter-1.png"));

            // Close lab screen -> antimatter-2: Antimatter Research Galaxy beside main atlas
            av.onBack();
            av.civView.openOverlay(CivView.O_RESEARCH);
            // Focus on first AF mod node so the dwarf galaxy is framed nicely
            av.civView.techTree.onUi(TechTreeMap.MOD_FOCUS);
            av.civView.techTree.closeCard();
            BufferedImage amTree = render(av, 90);
            save(amTree, OUT.resolve("antimatter-2.png"));
            save(amTree, STAGE_AF.resolve("antimatter-2.png"));

            // antimatter-3: Crystal Age home system with Antimatter Cruiser & Containment Rings
            av.civView.overlay = CivView.O_NONE;
            av.galaxyOpen = false;
            av.follow = false;
            av.zoom = 1.05;
            av.panX = 0;
            av.panY = 0;
            BufferedImage amSys = render(av, 20);
            save(amSys, OUT.resolve("antimatter-3.png"));
            save(amSys, STAGE_AF.resolve("antimatter-3.png"));
        } finally {
            ModManager.install(prevMm);
            if (oldData == null) System.clearProperty("solarsim.data.dir");
            else System.setProperty("solarsim.data.dir", oldData);
        }
    }
}

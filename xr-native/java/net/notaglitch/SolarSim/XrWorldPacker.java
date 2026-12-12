package net.notaglitch.SolarSim;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.WeakHashMap;

/**
 * Packs what SimView shows into the native world snapshot (layout: xr-native/include/solarsim_xr.h) once per tick,
 * and bakes the planets' surfaces for the 3D globes, a few per tick so a new system doesn't stall a frame.
 *
 * The table shows exactly what the flat view would: centred on its camera, as wide as its screen. So world points
 * the native side reports are the same points a finger on the 2D view would touch.
 */
final class XrWorldPacker {
    /** surface texture size: 256 x 128 on Quest 3 / PC, 128 x 64 on Quest 2 */
    final int texW, texH;
    private final int[] albedo, emissive;
    private ByteBuffer buf = XrNative.allocate(64 * 1024);

    private final WeakHashMap<Body, Integer> ids = new WeakHashMap<>();
    private final WeakHashMap<Body, Object> bakedLook = new WeakHashMap<>();
    private final WeakHashMap<Body, Integer> texVersion = new WeakHashMap<>();
    private final ArrayDeque<Body> bakeQueue = new ArrayDeque<>();
    private final WeakHashMap<Body, Boolean> queued = new WeakHashMap<>();
    private int nextId = 1;
    /** ids: bodies count up from 1; shuttles and galaxy stars have their own ranges */
    private static final int SHUTTLE_ID_BASE = 1 << 29, GALAXY_ID_BASE = 1 << 30;

    XrWorldPacker(boolean lowQuality) {
        texW = lowQuality ? 128 : 256;
        texH = texW / 2;
        albedo = new int[texW * texH];
        emissive = new int[texW * texH];
    }

    /**
     * One game tick for an XR host: tickSimulation(), plus what the flat view does while it draws the world (it moves the
     * shuttles and convoys then). Returns the frame kind.
     */
    static int tick(SimView sim) {
        int kind = sim.tickSimulation();
        if (kind == SimView.FRAME_SYSTEM && sim.civView != null && sim.civActive()) sim.civView.updateShuttles();
        return kind;
    }

    int id(Body b) {
        Integer i = ids.get(b);
        if (i == null) {
            i = nextId++;
            if (nextId >= SHUTTLE_ID_BASE) nextId = 1;
            ids.put(b, i);
        }
        return i;
    }

    private static boolean globe(Body b) {
        return !b.star && !b.blackHole && b.craft == 0 && !b.debris;
    }

    private void ensure(int more) {
        if (buf.remaining() >= more) return;
        ByteBuffer bigger = XrNative.allocate(Math.max(buf.capacity() * 2, buf.position() + more + 4096));
        buf.flip();
        bigger.put(buf);
        buf = bigger;
    }

    /** the snapshot for this tick; its bytes are buffer()[0, returned length) */
    int pack(SimView sim) {
        buf.clear();
        ensure(XrNative.HEADER_BYTES);
        buf.position(XrNative.HEADER_BYTES); // the header is written last, when the counts are known
        int kind = sim.frameKind;
        int bodies = 0, paths = 0, points = 0, flags = 0, mainStar = -1;
        double cx, cy, extent;
        int w = Math.max(1, sim.getWidth());
        if (sim.paused) flags |= XrNative.SNAP_PAUSED;

        if (kind == SimView.FRAME_GALAXY && sim.galaxy != null) {
            cx = sim.gcx;
            cy = sim.gcy;
            extent = w / Math.max(1e-9, sim.gzoom);
            float r = (float) (2.2 * sim.dp / Math.max(1e-9, sim.gzoom));
            for (Galaxy.StarSys s : sim.galaxy.systems) {
                ensure(XrNative.BODY_BYTES);
                int f = s == sim.gSel ? XrNative.BODY_SELECTED : 0;
                if (s == sim.currentSystem) f |= XrNative.BODY_AIMED;
                XrNative.putBody(buf, GALAXY_ID_BASE + s.index, XrNative.BODY_GALAXY_STAR, s.color | 0xFF000000, f, s.x, s.y,
                        s == sim.currentSystem ? r * 1.6f : r, 0, 0, 0, 0, 0, 0, s == sim.gSel ? 1.4f : 0.8f);
                bodies++;
            }
        } else {
            cx = sim.camX;
            cy = sim.camY;
            extent = w / Math.max(1e-9, sim.zoom);
            BodyRenderer rr = sim.renderer;
            Civ civ = sim.civActive() ? sim.civ : null;
            int sysIndex = civ != null ? sim.currentSystem.index : -1;
            double heaviestStar = -1;
            if (kind == SimView.FRAME_SYSTEM) {
                for (Body b : sim.bodies) {
                    if (!b.alive) continue;
                    ensure(XrNative.BODY_BYTES);
                    int id = id(b);
                    int k;
                    if (b.blackHole) k = XrNative.BODY_BLACK_HOLE;
                    else if (b.star) k = XrNative.BODY_STAR;
                    else if (b.craft != 0) k = XrNative.BODY_CRAFT;
                    else if (b.debris) k = XrNative.BODY_DEBRIS;
                    else if (b.moon) k = XrNative.BODY_MOON;
                    else k = XrNative.BODY_PLANET;
                    if ((b.star || b.blackHole) && b.m > heaviestStar) {
                        heaviestStar = b.m;
                        mainStar = id;
                    }
                    int f = 0;
                    float spin = 0, tilt = 0, glow = 0;
                    int atmo = 0, ring = 0, tex = 0;
                    if (globe(b) && rr != null) {
                        spin = (float) rr.spinAngle(b);
                        tilt = rr.ringTilt(b);
                        atmo = rr.atmosphereColor(b);
                        if (atmo != 0) f |= XrNative.BODY_ATMOSPHERE;
                        if (b.rings) {
                            f |= XrNative.BODY_RINGS;
                            ring = rr.ringColor(b);
                        }
                        Integer v = texVersion.get(b);
                        tex = v != null ? v : 0;
                        if ((v == null || bakedLook.get(b) != b.look) && queued.get(b) == null) {
                            queued.put(b, Boolean.TRUE);
                            bakeQueue.add(b);
                        }
                        if (civ != null && civ.colony(sysIndex, b.name) != null) f |= XrNative.BODY_COLONY;
                    } else if (b.craft != 0) {
                        spin = (float) Math.atan2(b.vy, b.vx);
                        glow = b == sim.aimBody ? 1 : 0;
                    } else if (b.star) {
                        glow = 1 + Math.min(2f, b.flare);
                    }
                    if (b == sim.selected) f |= XrNative.BODY_SELECTED;
                    if (b == sim.aimBody) f |= XrNative.BODY_AIMED;
                    float radius = (float) (sim.screenRadius(b) / Math.max(1e-9, sim.zoom));
                    XrNative.putBody(buf, id, k, b.color | 0xFF000000, f, b.x, b.y, radius, spin, tilt, atmo, ring, tex, 0, glow);
                    bodies++;
                }
                // co-op and station shuttles (CivView flies them outside the body list)
                if (civ != null) {
                    float sr = (float) (2.0 * sim.dp / Math.max(1e-9, sim.zoom));
                    for (java.util.Map.Entry<Long, CivView.Ship> e : sim.civView.ships.entrySet()) {
                        CivView.Ship s = e.getValue();
                        if (!s.flying) continue; // docked: hidden in the station, as in the flat view
                        ensure(XrNative.BODY_BYTES);
                        float head = Float.isNaN(s.head) ? (float) Math.atan2(s.vy, s.vx) : s.head;
                        float thrust = (s.ax != 0 || s.ay != 0) ? 1 : 0;
                        XrNative.putBody(buf, SHUTTLE_ID_BASE | (int) (e.getKey() & 0x0FFFFFFF), XrNative.BODY_SHUTTLE, 0xFFD8E4F0, 0,
                                s.x, s.y, sr, head, 0, 0, 0, 0, 0, thrust);
                        bodies++;
                    }
                }
            }
            // ---- paths ----
            if (kind == SimView.FRAME_SYSTEM && sim.trails) {
                for (Body b : sim.bodies) {
                    int cnt = b.trailCount;
                    if (!b.alive || cnt < 2 || (b.debris && b.m < 0.3d && b.ptype != 9)) continue;
                    if (b.moon && sim.zoom < SimView.WIND_A) continue;
                    ensure(XrNative.PATH_BYTES + (cnt + 1) * 8);
                    XrNative.putPath(buf, ((b.moon || b.debris) ? 0x66000000 : 0x99000000) | (b.color & 0xFFFFFF), cnt + 1,
                            XrNative.PATH_TRAIL, 0);
                    int start = (b.trailHead - cnt + Body.TRAIL) % Body.TRAIL;
                    for (int q = 0; q < cnt; q++) {
                        int i = (start + q) % Body.TRAIL;
                        buf.putFloat((float) (b.trail[i * 2] - cx)).putFloat((float) (b.trail[i * 2 + 1] - cy));
                    }
                    buf.putFloat((float) (b.x - cx)).putFloat((float) (b.y - cy));
                    paths++;
                    points += cnt + 1;
                }
            }
            if (kind == SimView.FRAME_SYSTEM && civ != null) {
                CivView.AimSnapshot a = sim.civView.aimPrediction();
                if (a != null && a.valid && a.pathN >= 2) {
                    flags |= XrNative.SNAP_AIMING;
                    ensure(XrNative.PATH_BYTES + a.pathN * 8);
                    XrNative.putPath(buf, a.color | 0xFF000000, a.pathN, XrNative.PATH_PREDICTION, 0);
                    for (int i = 0; i < a.pathN; i++) buf.putFloat((float) (a.path[i * 2] - cx)).putFloat((float) (a.path[i * 2 + 1] - cy));
                    paths++;
                    points += a.pathN;
                    if (a.approach && a.caZone > 0) {
                        final int n = 49;
                        ensure(XrNative.PATH_BYTES + n * 8);
                        XrNative.putPath(buf, 0xCC66E0FF, n, XrNative.PATH_CAPTURE_RING, 0);
                        for (int i = 0; i < n; i++) {
                            double t = i * Math.PI * 2 / (n - 1);
                            buf.putFloat((float) (a.caTX + Math.cos(t) * a.caZone - cx)).putFloat((float) (a.caTY + Math.sin(t) * a.caZone - cy));
                        }
                        paths++;
                        points += n;
                    }
                }
            }
        }
        int end = buf.position();
        buf.position(0);
        XrNative.putHeader(buf, kind, bodies, paths, points, flags, mainStar, cx, cy, extent, sim.simTime);
        buf.position(end);
        return end;
    }

    ByteBuffer buffer() {
        return buf;
    }

    /** bakes up to `max` waiting planet surfaces and hands them to the native side */
    void bakeTextures(SimView sim, long handle, int max) {
        BodyRenderer rr = sim.renderer;
        if (rr == null) return;
        while (max > 0 && !bakeQueue.isEmpty()) {
            Body b = bakeQueue.poll();
            queued.remove(b);
            if (!b.alive || !sim.bodies.contains(b)) continue;
            rr.bakeSphereTextures(b, albedo, emissive, texW, texH);
            Integer v = texVersion.get(b);
            int version = v == null ? 1 : v + 1;
            texVersion.put(b, version);
            bakedLook.put(b, b.look);
            XrNative.nativeUploadBodyTexture(handle, id(b), version, albedo, emissive, texW, texH);
            max--;
        }
    }

    int pendingBakes() {
        return bakeQueue.size();
    }
}

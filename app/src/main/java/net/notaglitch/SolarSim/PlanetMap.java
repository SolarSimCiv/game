package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Random;
import net.notaglitch.SolarSim.mods.GameContentRegistry.BuildingDef;
import net.notaglitch.SolarSim.mods.ModCivState;
import net.notaglitch.solarsim.api.registry.MapRules;

/**
 * The ground of one world for the planet map: its regions, their climate and deposits, and where things can stand. It is
 * worked out from the world itself, the same on every device; what players build is in ModCivState.placed.
 *
 * Longitude and latitude are those the surface is painted with: 0 to 2 pi eastward, and -pi/2 at the top of the map.
 */
final class PlanetMap {
    static final int REGIONS = 120;
    static final int FROZEN = 0, COLD = 1, MILD = 2, DRY = 3, TROPIC = 4;
    static final String[] CLIMATES = {"Frozen", "Cold", "Mild", "Dry", "Tropical"}, GROUNDS = {"sea", "land", "rock"};
    /** no nearer to a pole than this: the flat map is stretched too far there */
    static final double POLE = Math.toRadians(80);
    static final double DEG = Math.PI / 180;

    final double[] lon = new double[REGIONS], lat = new double[REGIONS];
    final int[] zone = new int[REGIONS], climate = new int[REGIONS];
    /** of MapRules.DEPOSITS, or null */
    final String[] deposit = new String[REGIONS];
    final String[] name = new String[REGIONS];
    final int[][] next = new int[REGIONS][];

    private final double[] px = new double[REGIONS], py = new double[REGIONS], pz = new double[REGIONS];
    private final double wa, wb, wc;
    /** for each cell of a coarse grid, the regions a point in it can be in */
    private static final int GW = 72, GH = 36, NEAR = 7;
    private final short[] near = new short[GW * GH * NEAR];

    private static final LinkedHashMap<String, PlanetMap> cache = new LinkedHashMap<>();
    /** how many are kept: a Versus host whose players begin before space travel needs one for each */
    static int keep = 4;

    /** null for a world without ground */
    static PlanetMap of(BodyRenderer r, Body b) {
        if (b == null || b.star || b.blackHole || !Civ.solid(b.ptype)) return null;
        String key = b.name + "|" + b.seed + "|" + b.ptype;
        PlanetMap m = cache.get(key);
        if (m != null) return m;
        if (cache.size() >= keep) cache.remove(cache.keySet().iterator().next());
        cache.put(key, m = new PlanetMap(r, b));
        return m;
    }

    private PlanetMap(BodyRenderer r, Body b) {
        Random rnd = new Random(b.seed * 48271L + 11);
        wa = rnd.nextDouble() * 6.28;
        wb = rnd.nextDouble() * 6.28;
        wc = rnd.nextDouble() * 6.28;
        for (int i = 0; i < REGIONS; i++) { // evenly over the sphere, then each a little out of its place
            double y = 1 - 2 * (i + 0.5) / REGIONS;
            lat[i] = Math.max(-1.5, Math.min(1.5, Math.asin(y) + (rnd.nextDouble() - 0.5) * 0.14));
            lon[i] = wrap(i * 2.399963229728653 + (rnd.nextDouble() - 0.5) * 0.14 / Math.max(0.2, Math.cos(lat[i])));
            px[i] = Math.sin(lon[i]) * Math.cos(lat[i]);
            py[i] = Math.sin(lat[i]);
            pz[i] = Math.cos(lon[i]) * Math.cos(lat[i]);
        }
        double[] q = new double[3], best = new double[NEAR];
        for (int gy = 0; gy < GH; gy++) for (int gx = 0; gx < GW; gx++) {
            warp((gx + 0.5) * 2 * Math.PI / GW, -Math.PI / 2 + (gy + 0.5) * Math.PI / GH, q);
            java.util.Arrays.fill(best, -9);
            int at = (gy * GW + gx) * NEAR;
            for (int i = 0; i < REGIONS; i++) {
                double d = q[0] * px[i] + q[1] * py[i] + q[2] * pz[i];
                for (int k = 0; k < NEAR; k++) if (d > best[k]) {
                    for (int m = NEAR - 1; m > k; m--) {
                        best[m] = best[m - 1];
                        near[at + m] = near[at + m - 1];
                    }
                    best[k] = d;
                    near[at + k] = (short) i;
                    break;
                }
            }
        }
        neighbors();
        for (int i = 0; i < REGIONS; i++) {
            int[] seen = new int[3];
            for (int k = 0; k < 13; k++) {
                double a = k * 2.4, d = k == 0 ? 0 : 0.03 + 0.008 * k;
                double la = clampLat(lat[i] + Math.sin(a) * d), lo = wrap(lon[i] + Math.cos(a) * d / Math.max(0.15, Math.cos(la)));
                seen[r.zoneAt(b, (float) lo, (float) la)]++;
            }
            zone[i] = seen[Civ.Z_OCEAN] >= 7 ? Civ.Z_OCEAN : seen[Civ.Z_ROCK] > seen[Civ.Z_LAND] ? Civ.Z_ROCK : Civ.Z_LAND;
            double a = Math.abs(lat[i]);
            climate[i] = b.ptype == Body.P_ICE || a > 1.2 ? FROZEN : a > 0.85 ? COLD : a > 0.3 && a < 0.6 && rnd.nextInt(5) < 2 || b.ptype == Body.P_DESERT || b.ptype == Body.P_LAVA ? DRY : a < 0.32 ? TROPIC : MILD;
            deposit[i] = findDeposit(rnd, zone[i], climate[i]);
            name[i] = regionName(rnd);
        }
        everyDeposit(rnd);
    }

    private void neighbors() {
        ArrayList<ArrayList<Integer>> all = new ArrayList<>();
        for (int i = 0; i < REGIONS; i++) all.add(new ArrayList<>());
        final int W = 360, H = 180;
        int[] up = new int[W];
        for (int y = 0; y < H; y++) {
            int left = -1;
            for (int x = 0; x <= W; x++) {
                int here = regionAt((x % W + 0.5) * 2 * Math.PI / W, -Math.PI / 2 + (y + 0.5) * Math.PI / H);
                if (left >= 0) join(all, left, here);
                if (x < W) {
                    if (y > 0) join(all, up[x], here);
                    up[x] = here;
                }
                left = here;
            }
        }
        for (int i = 0; i < REGIONS; i++) {
            next[i] = new int[all.get(i).size()];
            for (int k = 0; k < next[i].length; k++) next[i][k] = all.get(i).get(k);
            java.util.Arrays.sort(next[i]);
        }
    }

    private static void join(ArrayList<ArrayList<Integer>> all, int a, int b) {
        if (a == b || all.get(a).contains(b)) return;
        all.get(a).add(b);
        all.get(b).add(a);
    }

    private static final String[] ON_LAND = {"game", "game", "fertile", "fertile", "fertile", "clay", "stone", "copper", "tin", "iron", "gold", "horses", "coal", "oil"},
            ON_ROCK = {"stone", "stone", "stone", "copper", "copper", "tin", "iron", "iron", "gold", "coal"},
            AT_SEA = {"fish", "fish", "fish", "fish", "fertile", "clay", "stone", "copper", "tin", "iron", "oil"};

    private static String findDeposit(Random r, int zone, int climate) {
        if (r.nextInt(100) >= (climate == FROZEN ? 45 : 78)) return null;
        String[] from = zone == Civ.Z_OCEAN ? AT_SEA : zone == Civ.Z_ROCK ? ON_ROCK : ON_LAND;
        String d = from[r.nextInt(from.length)];
        if (d.equals("fertile") && (climate == FROZEN || climate == DRY)) d = zone == Civ.Z_OCEAN ? "fish" : "game";
        return d;
    }

    /** every world has some of everything, so nobody is ever stuck without */
    private void everyDeposit(Random r) {
        for (String d : MapRules.DEPOSITS) {
            if (d.equals("fish") || d.equals("horses")) continue;
            int have = 0;
            for (String x : deposit) if (d.equals(x)) have++;
            for (int tries = 0; have < 3 && tries < 400; tries++) {
                int i = r.nextInt(REGIONS);
                if (deposit[i] != null || Math.abs(lat[i]) > POLE) continue;
                deposit[i] = d;
                have++;
            }
        }
    }

    private static final String[] HEAD = {"Ar", "Bel", "Cor", "Dal", "El", "Fen", "Gal", "Hal", "Il", "Jor", "Kel", "Lor", "Mar", "Nor", "Or", "Pel", "Quar", "Ran", "Sel", "Tal", "Ul", "Var", "Wen", "Yar", "Zel"},
            MID = {"a", "e", "i", "o", "u", "an", "en", "or", "ir", "al"}, TAIL = {"dra", "eth", "ia", "mar", "nor", "os", "ra", "sha", "tis", "un", "vale", "wyn", "dor", "mere", "kesh"};

    static String regionName(Random r) {
        String n = HEAD[r.nextInt(HEAD.length)];
        if (r.nextInt(3) == 0) n += MID[r.nextInt(MID.length)];
        return n + TAIL[r.nextInt(TAIL.length)];
    }

    static double wrap(double lon) {
        lon %= 2 * Math.PI;
        return lon < 0 ? lon + 2 * Math.PI : lon;
    }

    /** how far east b is of a, from -pi to pi */
    static double east(double a, double b) { double d = b - a; return d - 2 * Math.PI * Math.rint(d / (2 * Math.PI)); }

    static double clampLat(double lat) { return Math.max(-Math.PI / 2, Math.min(Math.PI / 2, lat)); }

    static double arc(double lon1, double lat1, double lon2, double lat2) {
        double c = Math.sin(lat1) * Math.sin(lat2) + Math.cos(lat1) * Math.cos(lat2) * Math.cos(lon1 - lon2);
        return Math.acos(Math.max(-1, Math.min(1, c)));
    }

    /** the point on the sphere, pushed about a little: that makes the borders between regions wander */
    private void warp(double lon, double lat, double[] out) {
        double cl = Math.cos(lat), x = Math.sin(lon) * cl, y = Math.sin(lat), z = Math.cos(lon) * cl;
        out[0] = x + 0.045 * Math.sin(9 * y + wa) + 0.018 * Math.sin(27 * z + wb) + 0.007 * Math.sin(71 * y + wc);
        out[1] = y + 0.045 * Math.sin(9 * z + wb) + 0.018 * Math.sin(27 * x + wc) + 0.007 * Math.sin(71 * z + wa);
        out[2] = z + 0.045 * Math.sin(9 * x + wc) + 0.018 * Math.sin(27 * y + wa) + 0.007 * Math.sin(71 * x + wb);
    }

    int regionAt(double lon, double lat) { return regionAt(lon, lat, new double[3]); }

    int regionAt(double lon, double lat, double[] q) {
        lon = wrap(lon);
        int gx = Math.min(GW - 1, (int) (lon / (2 * Math.PI) * GW)), gy = Math.max(0, Math.min(GH - 1, (int) ((lat + Math.PI / 2) / Math.PI * GH)));
        warp(lon, lat, q);
        int at = (gy * GW + gx) * NEAR, best = near[at];
        double most = -9;
        for (int k = 0; k < NEAR; k++) {
            int i = near[at + k];
            double d = q[0] * px[i] + q[1] * py[i] + q[2] * pz[i];
            if (d > most) {
                most = d;
                best = i;
            }
        }
        return best;
    }

    /** fast batch region lookup matching regionAt(lon, lat) bit-for-bit using precomputed column sin/cos */
    void fillRegions(short[] out, int w, int h, double lon0, double dLon, double lat0, double dLat, double[] sl, double[] cl) {
        int[] gx = new int[w];
        for (int x = 0; x < w; x++) {
            double lon = wrap(lon0 + (x + 0.5) * dLon / w);
            gx[x] = Math.min(GW - 1, (int) (lon / (2 * Math.PI) * GW));
        }
        for (int y = 0; y < h; y++) {
            double la = lat0 + (y + 0.5) * dLat / h;
            double cy = Math.cos(la), py = Math.sin(la);
            int gy = Math.max(0, Math.min(GH - 1, (int) ((la + Math.PI / 2) / Math.PI * GH)));
            int rowCell = gy * GW;
            int rowOff = y * w;
            double syx = 0.045 * Math.sin(9 * py + wa) + 0.007 * Math.sin(71 * py + wc);
            double syz = 0.018 * Math.sin(27 * py + wa);
            for (int x = 0; x < w; x++) {
                double x0 = sl[x] * cy, z0 = cl[x] * cy;
                double qx = x0 + syx + 0.018 * Math.sin(27 * z0 + wb);
                double qy = py + 0.045 * Math.sin(9 * z0 + wb) + 0.018 * Math.sin(27 * x0 + wc) + 0.007 * Math.sin(71 * z0 + wa);
                double qz = z0 + 0.045 * Math.sin(9 * x0 + wc) + syz + 0.007 * Math.sin(71 * x0 + wb);
                int at = (rowCell + gx[x]) * NEAR, best = near[at];
                double most = -9;
                for (int k = 0; k < NEAR; k++) {
                    int i = near[at + k];
                    double d = qx * px[i] + qy * this.py[i] + qz * pz[i];
                    if (d > most) {
                        most = d;
                        best = i;
                    }
                }
                out[rowOff + x] = (short) best;
            }
        }
    }

    // ---- putting things on it ----

    /** a building on the map that is a settlement itself, or isn't known any more */
    static boolean settles(String type) {
        BuildingDef d = def(type);
        return d == null || d.map() == null || d.map().settlement();
    }

    static List<ModCivState.Placed> placed(Civ c, String place) {
        List<ModCivState.Placed> all = c.modState.placed.get(place);
        return all == null ? List.of() : all;
    }

    static BuildingDef def(String id) {
        var mm = net.notaglitch.SolarSim.mods.ModManager.get();
        if (mm == null) return null;
        try {
            return mm.registries().buildings().get(net.notaglitch.solarsim.api.ModId.of(id)).orElse(null);
        } catch (RuntimeException damaged) {
            return null;
        }
    }

    /** whether a civilization's people live on a kind of ground: what suits them best always counts */
    static boolean livesOn(Civ c, int zone) {
        double best = Math.max(c.speciesZoneFit(0), Math.max(c.speciesZoneFit(1), c.speciesZoneFit(2)));
        double fit = c.speciesZoneFit(zone);
        return fit >= 0.2 || fit >= best;
    }

    /** an aquatic people playing the pre-space homeland ages */
    static boolean isAquaticHome(Civ c) {
        return c != null && Homeland.on(c) && c.speciesZoneFit(Civ.Z_OCEAN) >= 0.5 && c.speciesZoneFit(Civ.Z_LAND) < 0.2;
    }

    /** whether the player has built a Tidal Causeway (groundwork:tide_lock) on their owned homeworld shore */
    static boolean hasTideLock(Civ c) {
        if (c == null || !Homeland.on(c)) return false;
        var h = c.modState.home;
        for (ModCivState.Placed p : placed(c, h.place)) {
            if (!"groundwork:tide_lock".equals(p.type)) continue;
            if (h.owner.length > p.region && h.owner[p.region] != 0) continue;
            return true;
        }
        return false;
    }

    private static boolean hasShoreAccessTech(Civ c) {
        if (c == null || !Homeland.on(c)) return false;
        if (c.modState.unlockedTechs.contains("groundwork:shore_sleds") || hasTideLock(c)) return true;
        boolean shoreTechExists = false;
        for (var t : ModGameplay.techs()) {
            if ("groundwork:shore_sleds".equals(t.id().toString())) {
                shoreTechExists = true;
                break;
            }
        }
        return !shoreTechExists && c.modState.home.age >= 1
                && (c.modState.unlockedTechs.contains("groundwork:copper_smelting")
                || c.modState.unlockedTechs.contains("groundwork:dugout_boats"));
    }

    /** whether an aquatic people have crude Copper Age means to work on dry land and bare rock */
    static boolean aquaticLandAccess(Civ c) {
        return isAquaticHome(c) && hasShoreAccessTech(c);
    }

    /** whether a zone can host a "home" building (including crude aquatic shore access) */
    static boolean fitsHomeZone(Civ c, MapRules m, int zone) {
        return livesOn(c, zone)
                || ((zone == Civ.Z_LAND || zone == Civ.Z_ROCK) && aquaticLandAccess(c) && (!m.settlement() || hasTideLock(c)));
    }

    /** whether a "home" settlement requires a coastline check for aquatic peoples before a Tidal Causeway is built */
    static boolean aquaticNeedsCoastCheck(Civ c, MapRules m) {
        return m.settlement() && aquaticLandAccess(c) && !hasTideLock(c);
    }

    /** the ground at a point fits a building; or why it doesn't */
    static String groundBlock(Civ c, MapRules m, BodyRenderer r, Body b, double lon, double lat) {
        int z = r.zoneAt(b, (float) lon, (float) lat);
        boolean home = false;
        for (String g : m.ground()) {
            if (g.equals("ocean") && z == Civ.Z_OCEAN || g.equals("land") && z == Civ.Z_LAND || g.equals("rock") && z == Civ.Z_ROCK) return null;
            if (g.equals("home")) {
                if (fitsHomeZone(c, m, z)) return null;
                if ((z == Civ.Z_LAND || z == Civ.Z_ROCK) && aquaticNeedsCoastCheck(c, m) && coast(r, b, lon, lat, z)) return null;
                home = true;
            }
            if (g.equals("coast") && coast(r, b, lon, lat, z)) return null;
        }
        if (home) {
            if (isAquaticHome(c) && (z == Civ.Z_LAND || z == Civ.Z_ROCK)) {
                if (!aquaticLandAccess(c)) {
                    String techName = Ages.word(net.notaglitch.solarsim.api.ModId.of("groundwork:shore_sleds"), "Shore Sleds");
                    return "Aquatic people can't work " + (z == Civ.Z_ROCK ? "on bare rock" : "on dry land") + " yet (research " + techName + " in the Copper Age)";
                }
                if (m.settlement() && !hasTideLock(c)) {
                    String lockName = Ages.word(net.notaglitch.solarsim.api.ModId.of("groundwork:tide_lock"), "Tidal Causeway");
                    return "Inland settlements need a " + lockName + " on the coast first (or settle on the shore)";
                }
            }
            return c.speciesName() + " people can't live " + (z == Civ.Z_OCEAN ? "at sea" : z == Civ.Z_ROCK ? "on bare rock" : "on dry land");
        }
        if (m.ground().contains("coast")) return "Needs a coast: land with the sea beside it";
        return "Can't stand " + (z == Civ.Z_OCEAN ? "at sea" : z == Civ.Z_ROCK ? "on bare rock" : "on dry land");
    }

    private static boolean coast(BodyRenderer r, Body b, double lon, double lat, int z) {
        for (int k = 0; k < 8; k++) {
            double a = k * Math.PI / 4, la = clampLat(lat + Math.sin(a) * 2.5 * DEG);
            int other = r.zoneAt(b, (float) wrap(lon + Math.cos(a) * 2.5 * DEG / Math.max(0.2, Math.cos(la))), (float) la);
            if (other == Civ.Z_OCEAN != (z == Civ.Z_OCEAN)) return true;
        }
        return false;
    }

    /** how near two things may stand, in radians */
    static double gap(BuildingDef a, BuildingDef b) {
        if (b == null || b.map() == null) return DEG;
        MapRules m = a.map(), n = b.map();
        if (a.id().equals(b.id()) || m.settlement() && n.settlement()) return Math.max(m.spacing(), n.spacing()) * DEG;
        return 0.55 * (m.size() + n.size()) * DEG;
    }

    /** why a building can't stand at a point of this world, or null */
    String block(Civ c, BuildingDef d, String place, BodyRenderer r, Body b, double lon, double lat) {
        return block(c, d, place, r, b, lon, lat, null);
    }

    /** why a building can't stand at a point of this world, ignoring one existing placement (when moving it), or null */
    String block(Civ c, BuildingDef d, String place, BodyRenderer r, Body b, double lon, double lat, ModCivState.Placed ignore) {
        MapRules m = d.map();
        if (m == null) return "Has no place on the map";
        if (!Double.isFinite(lon) || !Double.isFinite(lat) || Math.abs(lat) > POLE) return "Too close to the pole";
        String no = groundBlock(c, m, r, b, lon, lat);
        if (no != null) return no;
        List<ModCivState.Placed> here = placed(c, place);
        for (ModCivState.Placed p : here) {
            if (p == ignore) continue;
            BuildingDef o = def(p.type);
            if (arc(lon, lat, p.lon, p.lat) < gap(d, o)) return "Too close to " + (p.name.isEmpty() ? o == null ? "another building" : Ages.word(o) : p.name);
        }
        int region = regionAt(lon, lat);
        String has = deposits(c, place)[region];
        if (m.needs() != null && !m.needs().equals(has)) return "Needs " + depositName(m.needs()) + " in the region";
        return Homeland.placeBlock(c, d, place, region, ignore);
    }

    /** the deposits as they are in this galaxy: the early ages make sure of some near where their people begin */
    String[] deposits(Civ c, String place) {
        var h = c.modState.home;
        return h != null && h.place.equals(place) && h.deposits.length == REGIONS ? h.deposits : deposit;
    }

    static String depositName(String d) {
        return switch (d) {
            case "fertile" -> "fertile ground";
            case "game" -> "wild herds";
            default -> d;
        };
    }

    private static boolean roomy(Civ c, String place, double lon, double lat, double room, ModCivState.Placed ignore) {
        for (ModCivState.Placed p : placed(c, place)) if (p != ignore && arc(lon, lat, p.lon, p.lat) < room) return false;
        return true;
    }

    /** whether anywhere in a region will do, as far as borders and what lies there go. Much quicker than to look at the ground */
    private boolean[] open(Civ c, BuildingDef d, String place, ModCivState.Placed ignore) {
        String[] has = deposits(c, place);
        boolean[] out = new boolean[REGIONS];
        for (int i = 0; i < REGIONS; i++) out[i] = (d.map().needs() == null || d.map().needs().equals(has[i])) && Homeland.placeBlock(c, d, place, i, ignore) == null;
        return out;
    }

    /** the nearest place to a point where a building can stand, as far as reach radians away, or null */
    double[] findSpot(Civ c, BuildingDef d, String place, BodyRenderer r, Body b, double lon, double lat, double reach) {
        return findSpot(c, d, place, r, b, lon, lat, reach, null);
    }

    double[] findSpot(Civ c, BuildingDef d, String place, BodyRenderer r, Body b, double lon, double lat, double reach, ModCivState.Placed ignore) {
        boolean[] open = open(c, d, place, ignore);
        boolean any = false;
        for (boolean o : open) any |= o;
        if (!any) return null;
        double[] s = findSpot(c, d, place, r, b, lon, lat, Math.min(reach, 0.3), ROOMY, open, ignore); // beside what stands there rather than on top of it
        return s != null ? s : findSpot(c, d, place, r, b, lon, lat, reach, 0, open, ignore);
    }

    private static final double ROOMY = 0.055;

    private double[] findSpot(Civ c, BuildingDef d, String place, BodyRenderer r, Body b, double lon, double lat, double reach, double room, boolean[] open, ModCivState.Placed ignore) {
        for (double dist = 0; dist <= reach; dist += dist < 0.25 ? 0.02 : 0.05) {
            int n = Math.max(1, (int) (2 * Math.PI * Math.sin(Math.min(dist, Math.PI / 2)) / 0.035));
            for (int k = 0; k < n; k++) {
                double a = k * 2 * Math.PI / n + dist * 9;
                double la = Math.asin(Math.max(-1, Math.min(1, Math.sin(lat) * Math.cos(dist) + Math.cos(lat) * Math.sin(dist) * Math.cos(a))));
                double lo = wrap(lon + Math.atan2(Math.sin(a) * Math.sin(dist) * Math.cos(lat), Math.cos(dist) - Math.sin(lat) * Math.sin(la)));
                if (open[regionAt(lo, la)] && (room == 0 || roomy(c, place, lo, la, room, ignore)) && block(c, d, place, r, b, lo, la, ignore) == null) return new double[]{lo, la};
            }
        }
        return null;
    }
}

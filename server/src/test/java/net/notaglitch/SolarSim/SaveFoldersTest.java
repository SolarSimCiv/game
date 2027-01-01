package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.content.Context;
import android.content.FileSharedPreferences;
import android.content.SharedPreferences;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class SaveFoldersTest {
    @Rule public TemporaryFolder dir = new TemporaryFolder();
    private static int count;

    private static String slot(String name, long at) { return name + "\t1\t200\t30\t2\t77\t-1\tHome\t" + at + "\t0,1\t0\t9"; }

    private SharedPreferences settings() { return FileSharedPreferences.open("folders-test-" + ++count); }
    private SaveFolders open(SharedPreferences s) { return new SaveFolders(s, new File(dir.getRoot(), "saves"), null); }
    private Path saves() { return dir.getRoot().toPath().resolve("saves"); }

    @Test public void everyNameFindsItsFolderAndBack() {
        for (String n : new String[]{"slot.3", "civ.3", "civ.mods.3", "civ.backup.3", "civ.backup.v24.3", "state.backup.3", "orbit.rate.3",
                "sys.3.17", "vs.3.player.ab-1", "wrd.3.my_mod.key.2", "mods.slot.3", "worldgen.3", "gstate.3", "guide.3", "syslist.3", "state.3"}) {
            String[] k = SaveFolders.split(n);
            assertNotNull(n, k);
            assertEquals("3", k[0]);
            assertEquals(n, SaveFolders.join(3, k[1]));
        }
        for (String n : new String[]{"slots", "nextSlot", "lastSlot", "server.slot", "vs.identity", "vs.commander", "opt.scale", "wrd.0.mod.a", "cfg.mod.3", "slot.x", "sys.3"})
            assertNull(n, SaveFolders.split(n));
    }

    @Test public void oldSavesMoveAndKeepEverything() throws Exception {
        SharedPreferences s = settings();
        String odd = " =a\\b\n\tc\r\n#\u00b7 \ud83d\ude80 ";
        s.edit().putString("slots", "1,2").putInt("nextSlot", 3).putInt("lastSlot", 2).putString("slot.1", slot("Alpha", 1)).putString("civ.1", odd)
                .putString("sys.1.17", odd).putString("syslist.1", "17").putString("vs.1.players", "x").putString("wrd.1.m.k", odd).putFloat("orbit.rate.1", 0.2f)
                .putString("civ.backup.v24.1", "old").putString("slot.2", slot("Alpha", 2)).putString("civ.2", "two").putString("cfg.m.k", "keep").commit();
        Map<String, ?> before = s.getAll();
        SaveFolders f = open(s);
        for (var e : before.entrySet()) assertEquals(e.getKey(), e.getValue(), f.getString(e.getKey(), null));
        assertEquals(0.2f, f.getFloat("orbit.rate.1", 0), 0);
        assertFalse("out of the settings", s.contains("civ.1") || s.contains("wrd.1.m.k") || s.contains("slot.2"));
        assertEquals("keep", s.getString("cfg.m.k", null));
        for (String file : new String[]{"world.txt", "players.txt", "mods.txt", "backup.txt"}) assertTrue(file, Files.isRegularFile(saves().resolve("Alpha").resolve(file)));
        assertTrue(Files.isRegularFile(saves().resolve("Alpha (2)/world.txt")));
        SaveFolders again = open(s);
        assertEquals(odd, again.getString("civ.1", null));
        assertEquals(odd, again.getString("wrd.1.m.k", null));
        assertEquals("1,2", again.getString("slots", ""));
    }

    @Test public void leftoversOfDeletedGalaxiesGoOnceThereIsACopy() throws Exception {
        SharedPreferences s = settings();
        s.edit().putString("slot.5", slot("Iota", 1)).putString("guide.5", "g").putString("guide.3", "left").putString("vs.3.players", "left")
                .putString("civ.4", "perhaps still wanted").commit();
        File file = ((SaveFolders.Placed) s).settingsFile(), copy = new File(file.getPath() + ".before-save-folders");
        copy.delete();
        SaveFolders f = new SaveFolders(s, new File(dir.getRoot(), "saves"), file);
        assertTrue(Files.readString(copy.toPath()).contains("guide.3"));
        assertEquals("g", f.getString("guide.5", null));
        assertFalse(s.contains("guide.3") || s.contains("vs.3.players"));
        assertTrue(s.contains("civ.4"));
        copy.delete();
    }

    @Test public void interruptedMoveIsFinished() throws Exception {
        SharedPreferences s = settings();
        s.edit().putString("slot.1", slot("Beta", 1)).putString("civ.1", "one").putInt("nextSlot", 2).commit();
        open(s);
        s.edit().putString("slot.1", slot("Beta", 1)).putString("civ.1", "one").commit(); // as if it stopped before clearing
        SaveFolders f = open(s);
        assertEquals("1", f.getString("slots", ""));
        assertEquals(1, saves().toFile().list().length);
        assertFalse(s.contains("civ.1"));
    }

    @Test public void anOldSaveAndAFolderWithTheSameNumberBothStay() throws Exception {
        SharedPreferences s = settings();
        open(s).edit().putString("slot.1", slot("New", 5)).putString("civ.1", "new").commit();
        s.edit().putString("slot.1", slot("Old", 1)).putString("civ.1", "old").putInt("nextSlot", 2).commit();
        SaveFolders f = open(s);
        assertEquals("old", f.getString("civ.1", null));
        assertEquals("new", f.getString("civ.2", null));
        assertEquals(3, f.getInt("nextSlot", 0));
    }

    @Test public void whatCannotBeWrittenStaysInTheSettings() throws Exception {
        Files.writeString(saves(), "a file where the folder should be");
        SharedPreferences s = settings();
        s.edit().putString("slot.1", slot("Gamma", 1)).putString("civ.1", "one").commit();
        SaveFolders f = open(s);
        assertEquals("one", f.getString("civ.1", null));
        assertEquals("1", f.getString("slots", ""));
        assertEquals("one", s.getString("civ.1", null));
        assertFalse(f.edit().putString("civ.1", "two").commit());
        Files.delete(saves());
        assertTrue(f.edit().putString("state.1", "x").commit());
        assertEquals("two", open(s).getString("civ.1", null));
        assertFalse(s.contains("civ.1"));
    }

    @Test public void foldersCanBeCopiedRenamedAndTakenAway() throws Exception {
        SharedPreferences s = settings();
        SaveFolders f = open(s);
        f.edit().putInt("nextSlot", 2).putString("slot.1", slot("Delta", 1)).putString("civ.1", "one").putString("vs.1.players", "p").commit();
        Path copy = saves().resolve("Delta - Copy");
        Files.createDirectories(copy);
        for (String n : new String[]{"world.txt", "players.txt"}) Files.copy(saves().resolve("Delta").resolve(n), copy.resolve(n));
        f.rescan();
        assertEquals("1,2", f.getString("slots", ""));
        assertEquals("p", f.getString("vs.2.players", null));
        assertEquals(3, f.getInt("nextSlot", 0));
        f.edit().putString("civ.2", "changed").commit();
        assertEquals("one", open(s).getString("civ.1", null));

        Files.move(saves().resolve("Delta"), saves().resolve("My galaxy"));
        f.rescan();
        assertEquals("one", f.getString("civ.1", null));
        f.edit().putString("civ.1", "later").commit();
        assertEquals("My galaxy", f.folderOf(1).getName());
        assertFalse(Files.exists(saves().resolve("Delta")));

        Files.move(saves().resolve("My galaxy"), dir.getRoot().toPath().resolve("elsewhere"));
        f.rescan();
        assertEquals("2", f.getString("slots", ""));
        f.edit().putString("civ.1", "still playing").commit(); // the galaxy being played is written again, whole
        assertEquals("p", open(s).getString("vs.1.players", null));
    }

    @Test public void deletingTakesTheFolderButNotOtherFiles() throws Exception {
        SaveFolders f = open(settings());
        f.edit().putString("slot.1", slot("Eps", 1)).putString("wrd.1.m.k", "v").commit();
        f.edit().putString("slot.2", slot("Zeta", 1)).commit();
        Files.writeString(saves().resolve("Zeta/notes.txt"), "mine");
        f.delete(1);
        f.delete(2);
        assertFalse(Files.exists(saves().resolve("Eps")));
        assertTrue(Files.exists(saves().resolve("Zeta/notes.txt")));
        assertEquals("", f.getString("slots", ""));
        assertNull(f.getString("wrd.1.m.k", null));
    }

    @Test public void aFileHalfReplacedIsReadFromTheOldOne() throws Exception {
        SharedPreferences s = settings();
        open(s).edit().putString("slot.1", slot("Eta", 1)).putString("civ.1", "safe").commit();
        Path w = saves().resolve("Eta/world.txt");
        Files.move(w, w.resolveSibling("world.txt.old"));
        Files.writeString(w.resolveSibling("world.txt.part"), "id=1\nci");
        SaveFolders f = open(s);
        assertEquals("safe", f.getString("civ.1", null));
        assertTrue(f.edit().putString("civ.1", "next").commit());
        assertEquals("next", open(s).getString("civ.1", null));
    }

    private static byte[] zip(String... namesAndTexts) throws Exception {
        var out = new java.io.ByteArrayOutputStream();
        try (var z = new java.util.zip.ZipOutputStream(out)) {
            for (int i = 0; i < namesAndTexts.length; i += 2) {
                z.putNextEntry(new java.util.zip.ZipEntry(namesAndTexts[i]));
                z.write(namesAndTexts[i + 1].getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
        }
        return out.toByteArray();
    }

    private static void refused(SaveFolders f, byte[] file, String why) {
        try {
            WorldFiles.add(f, file);
            fail("taken: " + why);
        } catch (java.io.IOException e) { assertEquals(why, e.getMessage()); }
    }

    @Test public void aWorldFileBecomesAGalaxyOfItsOwn() throws Exception {
        SaveFolders f = open(settings());
        f.edit().putInt("nextSlot", 2).putString("slot.1", slot("Kappa", 1)).commit();
        String text = "id=1\nslot=" + slot("Kappa", 2).replace("\t", "\\t") + "\nsys.4=x\nserver.code=1\nopt.scale=9\n";
        byte[] file = zip("world.json", "{}", "../../Kappa/world.txt", text, "../../Kappa/players.txt", "vs.players=p\n", "../evil.txt", "x");
        int id = WorldFiles.add(f, file);
        assertEquals(2, id);
        assertEquals("x", f.getString("sys.2.4", null));
        assertEquals("p", f.getString("vs.2.players", null));
        assertFalse("no settings from a file", f.contains("server.code") || f.contains("opt.scale"));
        assertEquals("the other one is as it was", slot("Kappa", 1), f.getString("slot.1", null));
        assertTrue(Files.isRegularFile(saves().resolve("Kappa (2)/world.txt")));
        assertArrayEquals(new String[]{"saves"}, dir.getRoot().list());
        assertEquals("the same one once more", 2, WorldFiles.add(f, file));
        assertEquals("1,2", f.getString("slots", ""));
    }

    @Test public void badWorldFilesAreRefused() throws Exception {
        SaveFolders f = open(settings());
        refused(f, "not a zip".getBytes(), "There's no galaxy in it");
        refused(f, zip("a.txt", "x"), "There's no galaxy in it");
        refused(f, zip("world.txt", "slot=a\\tb"), "Its galaxy can't be read");
        String big = "slot=" + slot("L", 1).replace("\t200\t", "\t999999\t").replace("\t", "\\t");
        refused(f, zip("world.txt", big), "Its galaxy can't be read");
        String good = "slot=" + slot("L", 1).replace("\t", "\\t");
        refused(f, zip("world.txt", good + "\nciv=civ999\\n"), "It may come from a newer version of the game");
        refused(f, zip("world.txt", good, "bomb", " ".repeat(WorldFiles.MAX_BYTES + 1)), "It's too large");
        byte[] whole = zip("world.txt", good + "\nciv=" + "abcdefgh".repeat(50));
        assertFalse(f.contains("slot.1"));
        try {
            WorldFiles.add(f, java.util.Arrays.copyOf(whole, 90));
            fail("half a file");
        } catch (java.io.IOException expected) { }
        assertEquals("", f.getString("slots", ""));
    }

    @Test public void theGameOpensAWorldFile() throws Exception {
        SimView v = new SimView(new Context() {
            @Override public SharedPreferences getSharedPreferences(String name, int mode) { return FileSharedPreferences.open("folders-open-" + name); }
        });
        v.poster = Runnable::run;
        v.desktopSetSize(1280, 720);
        v.screen = 1;
        v.openCreate();
        v.cName = "Traveller";
        v.cStars = 60;
        v.cDirty = true;
        v.createGalaxy();
        v.saveGame();
        int first = v.currentSlot;
        String world = Files.readString(v.prefs().folderOf(first).toPath().resolve("world.txt"));
        double day = v.civ.day;
        v.openWorldFile(zip("Traveller/world.txt", world));
        assertEquals("a game is never left for it", 0, v.screen);
        v.toTitle();
        v.deleteSlot(first);
        v.openWorldFile(zip("Traveller/world.txt", world));
        assertEquals("the list of galaxies opens", 3, v.screen);
        v.refreshSlots();
        v.loadSlot(v.slots.get(0).id);
        assertEquals("Traveller", v.galaxy.name);
        assertEquals(day, v.civ.day, 1e-9);
        v.toTitle();
        v.openWorldFile(new byte[10]);
        assertEquals(1, v.screen);
    }

    @Test public void namesSuitEverySystem() {
        assertEquals("a_b_c", SaveFolders.folderName("a/b\\c"));
        assertEquals("CON_", SaveFolders.folderName("CON"));
        assertEquals("Galaxy", SaveFolders.folderName("..."));
        assertEquals("Galaxy", SaveFolders.folderName("  "));
        assertFalse(SaveFolders.folderName("../../x").contains("."));
        assertEquals("\u661f", SaveFolders.folderName("\u661f"));
        SaveFolders.plainNames = true;
        try { assertEquals("Galaxy", SaveFolders.folderName("\u661f")); } finally { SaveFolders.plainNames = false; }
    }

    @Test public void savingLaterWritesTheSame() {
        SharedPreferences s = settings();
        SaveFolders f = open(s);
        java.util.ArrayDeque<Runnable> later = new java.util.ArrayDeque<>();
        SaveFolders.writer = later::add;
        try {
            f.edit().putString("slot.1", slot("Theta", 1)).apply();
            f.edit().putString("civ.1", "a").apply();
            assertEquals("once for both", 1, later.size());
            f.rescan();
            assertFalse("nobody waits for the disk", saves().toFile().exists());
            assertEquals("but it is listed", "1", f.getString("slots", ""));
            assertEquals("a", f.getString("civ.1", null));
            later.poll().run();
            assertEquals("a", open(s).getString("civ.1", null));
            f.edit().putString("civ.1", "b").apply();
            SaveFolders.flushAll();
            assertTrue(f.flush());
            assertEquals("b", open(s).getString("civ.1", null));
        } finally { SaveFolders.writer = null; }
    }

    @Test public void theGameSavesAndLoadsFromItsFolder() {
        SimView v = new SimView(new Context() {
            @Override public SharedPreferences getSharedPreferences(String name, int mode) { return FileSharedPreferences.open("folders-game-" + name); }
        });
        v.poster = Runnable::run;
        v.desktopSetSize(1280, 720);
        int first = -1;
        for (int i = 0; i < 14; i++) { // more than the twelve there used to be
            v.screen = 1;
            v.openCreate();
            v.cName = "Folder " + i;
            v.cStars = 60;
            v.cDirty = true;
            v.createGalaxy();
            v.saveGame();
            if (i == 0) first = v.currentSlot;
        }
        v.refreshSlots();
        assertEquals("none is deleted to make room", 14, v.slots.size());
        for (String key : FileSharedPreferences.open("folders-game-solarsim").getAll().keySet()) {
            assertNull("still among the settings: " + key, SaveFolders.split(key));
            assertFalse("a galaxy's own name that isn't known: " + key, key.matches(".*\\.\\d+(\\..*)?"));
        }
        v.onScreenUi(SimView.U_SLOT + first);
        assertEquals(first, v.currentSlot);
        assertEquals("Folder 0", v.galaxy.name);
        assertNotNull(v.civ);
    }
}

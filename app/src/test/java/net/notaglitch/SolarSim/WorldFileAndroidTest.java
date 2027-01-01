package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.content.Intent;
import android.net.Uri;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class WorldFileAndroidTest {
    @Test public void oldSavesMoveAndAFileOpensWithTheGame() throws Exception {
        var context = org.robolectric.RuntimeEnvironment.getApplication();
        String slot = "Old one\t1\t200\t30\t2\t77\t-1\tHome\t5\t0,1\t0\t9";
        context.getSharedPreferences("solarsim", 0).edit().putString("slots", "1").putInt("nextSlot", 2).putString("slot.1", slot).putFloat("orbit.rate.1", 0.2f).commit();
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(file)) {
            z.putNextEntry(new ZipEntry("Guest/world.txt"));
            z.write(("slot=" + slot.replace("Old one", "Guest").replace("\t", "\\t")).getBytes());
        }
        Uri uri = Uri.parse("content://downloads/7");
        Shadows.shadowOf(context.getContentResolver()).registerInputStream(uri, new ByteArrayInputStream(file.toByteArray()));
        Intent open = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/octet-stream");
        assertNotNull("the system offers the game for it", context.getPackageManager().resolveActivity(new Intent(open).setPackage(context.getPackageName()).addCategory(Intent.CATEGORY_DEFAULT), 0));
        var made = Robolectric.buildActivity(MainActivity.class, open).create();
        SimView sim = made.get().game();
        for (long end = System.currentTimeMillis() + 10_000; sim.slots.size() < 2 && System.currentTimeMillis() < end; Thread.sleep(20)) {
            ShadowLooper.idleMainLooper();
            sim.refreshSlots();
        }
        assertEquals(2, sim.slots.size());
        assertEquals("the list is open", 3, sim.screen);
        assertEquals(0.2f, sim.prefs().getFloat("orbit.rate.1", 0), 0);
        made.pause();
        File saves = new File(context.getFilesDir(), "saves");
        assertTrue(Files.readString(new File(saves, "Old one/world.txt").toPath()).contains("slot=Old one\\t1"));
        assertTrue(new File(saves, "Guest/world.txt").isFile());
        assertFalse(context.getSharedPreferences("solarsim", 0).contains("slot.1"));
    }
}

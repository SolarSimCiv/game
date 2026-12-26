package net.notaglitch.SolarSim;

import android.content.Context;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import net.notaglitch.SolarSim.mods.JvmModBackend;
import net.notaglitch.SolarSim.mods.ModContainer;
import net.notaglitch.SolarSim.mods.ModManager;
import net.notaglitch.solarsim.api.ModPlatform;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.*;

/** The parity mod gives the same lines here as in the console game (console/nettest/parity/check.sh). */
public class ParityTest {
    private static final Path HOME = Path.of("../console/nettest/parity");
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    @Test public void theSameAsInTheConsoleGame() throws Exception {
        Path mods = tmp.newFolder("mods").toPath(), mod = HOME.resolve("mod");
        try (var zip = new ZipOutputStream(Files.newOutputStream(mods.resolve("parity.ssmod"))); var files = Files.walk(mod)) {
            for (Path p : files.filter(Files::isRegularFile).sorted().toList()) {
                zip.putNextEntry(new ZipEntry(mod.relativize(p).toString().replace('\\', '/')));
                zip.write(Files.readString(p).replace("\r\n", "\n").getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        ModManager old = ModManager.get();
        PrintStream out = System.out, err = System.err;
        var said = new ByteArrayOutputStream();
        try {
            ModManager mm = new ModManager(new JvmModBackend(ModPlatform.SERVER, mods.toFile(), tmp.newFolder("cache"), List.of(), null, null));
            ModManager.install(mm);
            for (ModContainer c : mm.scanInstalledMods()) assertTrue(c.statusMessage, mm.activateMod(c, 7));
            System.setOut(new PrintStream(said, true, StandardCharsets.UTF_8));
            System.setErr(System.out);
            ParityRun.run(new SimView(new Context()));
        } finally {
            System.setOut(out);
            System.setErr(err);
            ModManager.install(old);
        }
        String got = said.toString(StandardCharsets.UTF_8).lines().filter(l -> l.startsWith("[Mod:parity]") || l.startsWith("[parity]")).collect(Collectors.joining("\n")) + "\n";
        Files.writeString(Files.createDirectories(Path.of("build")).resolve("parity.txt"), got);
        assertEquals(Files.readString(HOME.resolve("expected.txt")).replace("\r\n", "\n"), got);
    }
}

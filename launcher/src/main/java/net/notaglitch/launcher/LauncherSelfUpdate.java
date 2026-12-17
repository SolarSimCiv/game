package net.notaglitch.launcher;

import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import javax.swing.*;

final class LauncherSelfUpdate {
    private static final URI BASE = URI.create("https://solarsim.fun/cdn/");
    private static final HttpClient HTTP = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER).build();

    record Release(String version, String exeHash, String jarHash, String installerHash) {
        static Release parse(String raw) throws IOException {
            String[] p = raw.strip().split("\\s+");
            if (p.length != 4 || !p[0].matches("[0-9]+\\.[0-9]+\\.[0-9]+c[0-9]+(?:\\.[0-9]+)?"))
                throw new IOException("Invalid launcher manifest");
            for (int i=1;i<4;i++) if (!p[i].matches("[a-f0-9]{64}")) throw new IOException("Invalid hash");
            return new Release(p[0],p[1],p[2],p[3]);
        }
        boolean matches(String exe, String jar) { return exeHash.equals(exe) && jarHash.equals(jar); }
    }

    static String hash(Path file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = Files.newInputStream(file)) {
            byte[] buffer = new byte[65536];
            for (int n; (n=in.read(buffer)) != -1;) digest.update(buffer,0,n);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static final AtomicBoolean CHECKING = new AtomicBoolean();

    /**
     * Offers a newer launcher, if there is one. Both callbacks run on the UI thread: {@code ready} says whether
     * now is a good time to ask, and {@code updating} hears true when the download starts and false if it fails.
     */
    static void check(JFrame frame, BooleanSupplier ready, Consumer<Boolean> updating) {
        if (!CHECKING.compareAndSet(false, true)) return;
        Thread.ofVirtual().start(() -> {
            Path download = null;
            try {
                Path exe = Path.of(ProcessHandle.current().info().command().orElseThrow());
                Path root = exe.getParent();
                if (!exe.getFileName().toString().equalsIgnoreCase("SolarSimCivLauncher.exe")
                    || !Files.isRegularFile(root.resolve("unins000.exe"))) return;
                Path jar = root.resolve("app/solarsim-launcher.jar");
                if (!Files.isRegularFile(jar)) return;
                var response = HTTP.send(HttpRequest.newBuilder(BASE.resolve("launcher/latest/MANIFEST"))
                    .header("Cache-Control","no-cache").timeout(Duration.ofSeconds(15)).build(),
                    HttpResponse.BodyHandlers.ofString());
                if (response.statusCode()!=200 || response.body().length()>1024) return;
                Release release = Release.parse(response.body());
                if (release.matches(hash(exe),hash(jar))) return;
                boolean[] accepted = {false};
                SwingUtilities.invokeAndWait(() -> {
                    accepted[0] = ready.getAsBoolean() && LauncherUpdateDialog.confirm(frame, release.version());
                    if (accepted[0]) updating.accept(true);
                });
                if (!accepted[0]) return;
                download = Files.createTempFile("SolarSimLauncher-update-", ".exe");
                URI url = BASE.resolve("releases/"+release.version()+"/SolarSimCiv-Launcher-Setup-x64-"+release.version()+".exe");
                var result = HTTP.send(HttpRequest.newBuilder(url).timeout(Duration.ofMinutes(5)).build(),
                    HttpResponse.BodyHandlers.ofFile(download));
                if (result.statusCode()!=200 || !hash(download).equals(release.installerHash()))
                    throw new IOException("Launcher installer checksum mismatch");
                // Inno Setup waits for the launcher to close; never overwrite running binaries ourselves.
                new ProcessBuilder(download.toString(), "/DIR="+root, "/NORESTART",
                    "/SILENT", "/SP-", "/SOLARSIMUPDATE=1", "/LOG="+root.resolve("launcher-update.log")).start();
                SwingUtilities.invokeLater(() -> System.exit(0));
                download = null;
            } catch (Exception e) {
                System.err.println("Launcher update: "+e);
                if (download != null) {
                    try { Files.deleteIfExists(download); } catch (IOException ignored) {}
                    SwingUtilities.invokeLater(() -> {
                        updating.accept(false);
                        LauncherUpdateDialog.failed(frame);
                    });
                }
            } finally {
                CHECKING.set(false);
            }
        });
    }
}

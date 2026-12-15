package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/**
 * Generates the standalone Windows launcher asset with the game's actual
 * procedural planet renderer. Re-run this when the planet renderer changes.
 * It shares seed, palette, surface, cloud and atmospheric physics with Android.
 */
public final class LauncherPlanetAsset {
    private LauncherPlanetAsset() {}

    public static void main(String[] args) throws Exception {
        if (args.length != 1) {
            throw new IllegalArgumentException("Usage: LauncherPlanetAsset <output.png>");
        }
        Body planet = new Body("Launcher Bio World", 0, 0, 0, 0, 1,
                0xFF6546A1, false).type(Body.P_BIO);
        planet.seed = 42L;
        planet.rings = false;
        int pixels = 300;
        BufferedImage out = new BufferedImage(pixels, pixels, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = out.createGraphics();
        try {
            Canvas canvas = new Canvas(graphics);
            BodyRenderer renderer = new BodyRenderer(1f);
            renderer.drawPlanet(canvas, planet, pixels / 2f, pixels / 2f,
                    120f, -0.6f, -0.8f, 0);
        } finally {
            graphics.dispose();
        }
        Path target = Path.of(args[0]);
        Files.createDirectories(target.toAbsolutePath().getParent());
        if (!ImageIO.write(out, "png", target.toFile()))
            throw new IllegalStateException("No PNG writer available");
        System.out.println("Game-generated Bio World image: " + target);
    }
}

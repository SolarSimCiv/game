package net.notaglitch.launcher;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import javax.imageio.ImageIO;

/** Displays the real BodyRenderer-generated Bio World, baked from the game at build time. */
final class LauncherBioWorld {
    private static final BufferedImage PLANET = load();

    private LauncherBioWorld() {}

    private static BufferedImage load() {
        try (InputStream in = LauncherBioWorld.class.getResourceAsStream("/launcher-bio-world.png")) {
            if (in == null) return null;
            return ImageIO.read(in);
        } catch (Exception e) {
            System.err.println("Unable to load generated Bio World: " + e.getMessage());
            return null;
        }
    }

    static void draw(Graphics2D graphics, float centerX, float centerY, float radius) {
        float size = radius * 2.5f;
        int x = Math.round(centerX - size / 2f), y = Math.round(centerY - size / 2f);
        if (PLANET != null) {
            graphics.drawImage(PLANET, x, y, Math.round(size), Math.round(size), null);
        } else {
            graphics.setColor(new Color(54, 122, 75));
            graphics.fillOval(Math.round(centerX-radius), Math.round(centerY-radius),
                    Math.round(radius*2), Math.round(radius*2));
        }
    }
}

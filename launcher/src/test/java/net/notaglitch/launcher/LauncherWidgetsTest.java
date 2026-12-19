package net.notaglitch.launcher;

import java.awt.*;
import java.awt.image.BufferedImage;
import javax.swing.*;
import javax.swing.plaf.basic.BasicComboPopup;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class LauncherWidgetsTest {
    /** at 125% or 150% display scaling, rows leave hairline gaps that show whatever is behind them */
    @Test public void theOpenListIsDarkBehindItsRows() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            String[] rows = new String[12];
            java.util.Arrays.setAll(rows, i -> "");
            JComboBox<String> box = LauncherWidgets.combo(new DefaultComboBoxModel<>(rows));
            BasicComboPopup popup = (BasicComboPopup) box.getUI().getAccessibleChild(box, 0);
            assertEquals(LauncherWidgets.FIELD, popup.getBackground());
            assertEquals(LauncherWidgets.FIELD, popup.getList().getBackground());
            assertEquals(LauncherWidgets.FIELD, ((JScrollPane) popup.getComponent(0)).getViewport().getBackground());
            for (double scale : new double[]{1, 1.25, 1.5, 1.75}) {
                popup.setSize(300, 250);
                for (Component c : popup.getComponents()) {
                    c.setPreferredSize(new Dimension(298, 248));
                    c.setMaximumSize(new Dimension(298, 248));
                }
                layout(popup);
                BufferedImage im = new BufferedImage((int) (300 * scale), (int) (250 * scale), BufferedImage.TYPE_INT_RGB);
                Graphics2D g = im.createGraphics();
                g.scale(scale, scale);
                popup.printAll(g);
                g.dispose();
                int bright = 0;
                for (int y = 0; y < im.getHeight(); y++)
                    for (int x = 0; x < im.getWidth(); x++)
                        if ((im.getRGB(x, y) & 255) > 220) bright++;
                assertEquals("bright pixels at " + scale, 0, bright);
            }
        });
    }

    @Test public void theLineUnderTheBarFollowsTheWork() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            java.nio.file.Path none = java.nio.file.Path.of("missing", "launcher.properties");
            LauncherView v = new LauncherView(new LauncherSettings(none, none.resolveSibling("game")));
            assertEquals("nothing is claimed before any work starts", " ", v.stateLabel.getText());
            v.showProgress("Checking for updates", -1);
            assertEquals("Checking for updates", v.stateLabel.getText());
            assertEquals(" ", v.percentLabel.getText());
            assertEquals(true, v.progress.isIndeterminate());
            v.showProgress(LauncherMain.progressText("Downloading: app/desktop.jar", 5 << 20, 20 << 20), .25);
            assertEquals("Downloaded 5.0 MB of 20.0 MB", v.stateLabel.getText().replace(',', '.'));
            assertEquals("25%", v.percentLabel.getText());
            assertEquals(250, v.progress.getValue());
            v.showProgress(LauncherMain.progressText("Applying: SolarSimCiv.exe", 204, 204), 1);
            assertEquals("Installing file 204 of 204", v.stateLabel.getText());
            v.showProgress("Installed", 1);
            assertEquals("Installed", v.stateLabel.getText());
            assertEquals("100%", v.percentLabel.getText());
            assertEquals(false, v.progress.isIndeterminate());
        });
    }

    private static void layout(Container c) {
        c.doLayout();
        for (Component k : c.getComponents()) if (k instanceof Container x) layout(x);
    }
}

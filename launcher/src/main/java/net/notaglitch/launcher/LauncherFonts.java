package net.notaglitch.launcher;

import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.util.Locale;
import java.util.Set;
import net.notaglitch.SolarSim.DesktopPlatform;

final class LauncherFonts {
    private static final String UI_FAMILY = resolveUiFamily();
    private static final String SYMBOL_FAMILY = resolveSymbolFamily();

    private LauncherFonts() {}

    private static String resolveUiFamily() {
        DesktopPlatform.Os os = DesktopPlatform.current().os();
        if (os == DesktopPlatform.Os.WINDOWS) {
            return "Segoe UI";
        }
        Set<String> available = Set.of(GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getAvailableFontFamilyNames(Locale.ROOT));
        String[] preferred = os == DesktopPlatform.Os.MACOS
                ? new String[]{"SF Pro Text", "Helvetica Neue", ".AppleSystemUIFont", "Helvetica"}
                : new String[]{"Inter", "Noto Sans", "Ubuntu", "Cantarell", "DejaVu Sans", "Liberation Sans"};
        for (String name : preferred) {
            if (available.contains(name)) return name;
        }
        return Font.SANS_SERIF;
    }

    private static String resolveSymbolFamily() {
        if (DesktopPlatform.current().os() == DesktopPlatform.Os.WINDOWS) {
            return "Segoe UI Symbol";
        }
        return UI_FAMILY;
    }

    static Font ui(int style, int size) {
        return new Font(UI_FAMILY, style, size);
    }

    static Font symbol(int style, int size) {
        return new Font(SYMBOL_FAMILY, style, size);
    }
}

package net.notaglitch.SolarSim;

import java.awt.Window;
import java.lang.reflect.Proxy;

/**
 * macOS's own full screen, the one the green window button uses: it hides the menu bar and the Dock, which stay on top
 * of a borderless window. Java only offers it through com.apple.eawt, so it is called by name; the packaged game opens
 * that package with --add-exports. Without it, available() is false and the game falls back to a borderless window.
 */
final class MacFullscreen {
    interface Listener {
        /** on the event thread; the window may already have its full screen size */
        void entering();
        void entered();
        void exited();
    }

    private static Boolean available;

    private MacFullscreen() {}

    static synchronized boolean available() {
        if (available == null) {
            available = false;
            if (DesktopPlatform.current().os() == DesktopPlatform.Os.MACOS) {
                try {
                    application();
                    available = true;
                } catch (Throwable t) {
                    System.err.println("macOS full screen isn't available: " + t);
                }
            }
        }
        return available;
    }

    private static Object application() throws ReflectiveOperationException {
        return Class.forName("com.apple.eawt.Application").getMethod("getApplication").invoke(null);
    }

    /** enters or leaves full screen; the listener hears about it once macOS has done it */
    static boolean toggle(Window window) {
        try {
            Object app = application();
            app.getClass().getMethod("requestToggleFullScreen", Window.class).invoke(app, window);
            return true;
        } catch (Throwable t) {
            System.err.println("macOS full screen failed: " + t);
            return false;
        }
    }

    static void listen(Window window, Listener listener) {
        try {
            Class<?> type = Class.forName("com.apple.eawt.FullScreenListener");
            Object proxy = Proxy.newProxyInstance(MacFullscreen.class.getClassLoader(), new Class<?>[]{type}, (self, method, args) -> {
                switch (method.getName()) {
                    case "windowEnteringFullScreen" -> listener.entering();
                    case "windowEnteredFullScreen" -> listener.entered();
                    case "windowExitedFullScreen" -> listener.exited();
                    case "equals" -> { return self == args[0]; }
                    case "hashCode" -> { return System.identityHashCode(self); }
                    case "toString" -> { return "MacFullscreen listener"; }
                    default -> { }
                }
                return null;
            });
            Class.forName("com.apple.eawt.FullScreenUtilities").getMethod("addFullScreenListenerTo", Window.class, type)
                    .invoke(null, window, proxy);
        } catch (Throwable t) {
            System.err.println("macOS full screen events aren't available: " + t);
        }
    }
}

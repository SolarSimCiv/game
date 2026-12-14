package net.notaglitch.SolarSim;

import org.teavm.jso.JSBody;

/** Browser entry point: uses the SAME Galaxy.java as the Android and JVM game. */
public final class WebMain {
    @JSBody(script = "return window.solarsimWebConfig || '';")
    private static native String config();
    @JSBody(params = {"json"}, script = "window.solarsimGalaxyReady(json);")
    private static native void show(String json);
    @JSBody(params = {"message"}, script = "window.solarsimGalaxyError(message);")
    private static native void error(String message);

    public static void main(String[] args) {
        try {
            if (config().equals("RANDTEST")) { show(RandomDiagnostics.sample()); return; }
            String[] parts = config().split("\\|", 4);
            if (parts.length != 4) throw new IllegalArgumentException("Missing game configuration");
            int shape = Integer.parseInt(parts[0]);
            long seed = Long.parseLong(parts[1]);
            String name = parts[2];
            int stars = Integer.parseInt(parts[3]);
            show(GalaxySnapshot.generate(name, seed, shape, stars));
        } catch (RuntimeException e) {
            error(e.toString());
        }
    }

    private WebMain() {}
}

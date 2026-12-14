package net.notaglitch.SolarSim;

import org.teavm.jso.JSBody;

/**
 * Stateless JS calls into a shared, long-lived Java Civ and Galaxy instance.
 * All core gameplay mutations go through the original Civ model.
 */
public final class WebMain {
    @JSBody(script="return window.solarsimWebConfig || '';")
    private static native String config();
    @JSBody(script="return window.solarsimWebCivImport || '';")
    private static native String importedSave();
    @JSBody(script="return Number(window.solarsimWebSpecies || 1);")
    private static native int species();
    @JSBody(params={"json"},script="window.solarsimGalaxyReady(json);")
    private static native void showGalaxy(String json);
    @JSBody(params={"json"},script="if (window.solarsimCivReady) window.solarsimCivReady(json);")
    private static native void showCiv(String json);
    @JSBody(params={"text"},script="if (window.solarsimCivExport) window.solarsimCivExport(text);")
    private static native void exported(String text);
    @JSBody(params={"text"},script="if (window.solarsimPhysExport) window.solarsimPhysExport(text);")
    private static native void exportedPhysics(String text);
    @JSBody(script="return window.solarsimWebPhysImport || '';")
    private static native String importedPhysics();
    @JSBody(params={"ok"},script="if (window.solarsimPhysImportResult) window.solarsimPhysImportResult(ok);")
    private static native void importedPhysicsResult(boolean ok);
    @JSBody(params={"json"},script="if (window.solarsimNativeReady) window.solarsimNativeReady(json);")
    private static native void showNative(String json);
    @JSBody(params={"action"},script="if (window.solarsimNativeEvent) window.solarsimNativeEvent(action);")
    private static native void nativeEvent(String action);
    @JSBody(params={"message"},script="window.solarsimGalaxyError(message);")
    private static native void error(String message);

    public static void main(String[] args) {
        try {
            String command=config();
            if(command.equals("RANDTEST")) { showGalaxy(RandomDiagnostics.sample()); return; }
            if(command.startsWith("NATIVE|")) {
                String[] p=command.split("\\|",3);
                String arg=p.length>2?p[2]:"";
                switch(p.length>1?p[1]:"") {
                    case "FRAME": {
                        String[] wh=arg.split(",",2);
                        showNative(WebNativeScreen.frame(Integer.parseInt(wh[0]),Integer.parseInt(wh[1])));
                        break;
                    }
                    case "TAP": {
                        String[] xy=arg.split(",",2);
                        nativeEvent(WebNativeScreen.tap(Float.parseFloat(xy[0]),Float.parseFloat(xy[1])));
                        break;
                    }
                    case "PAN": {
                        String[] xy=arg.split(",",2);
                        WebNativeScreen.pan(Float.parseFloat(xy[0]),Float.parseFloat(xy[1]));
                        break;
                    }
                    case "PHYS_EXPORT":exportedPhysics(WebNativeScreen.exportPhysics());break;
                    case "PHYS_IMPORT":importedPhysicsResult(WebNativeScreen.importPhysics(importedPhysics()));break;
                    case "ZOOM":WebNativeScreen.zoom(Float.parseFloat(arg));break;
                    case "TICK":WebNativeScreen.simulate(Float.parseFloat(arg));break;
                    case "NAME":WebNativeScreen.name(arg);break;
                    case "BACK":WebNativeScreen.back();break;
                    default:throw new IllegalArgumentException("Unknown native screen command");
                }
                return;
            }
            if(command.startsWith("GAME|")) {
                String[] p=command.split("\\|",3);
                if(p.length<2) throw new IllegalArgumentException("Missing command");
                if(p[1].equals("EXPORT")) {
                    exported(WebCivGame.save());
                    return;
                }
                if(p[1].equals("LOAD")) {
                    if(!WebCivGame.load(importedSave()))
                        throw new IllegalArgumentException("Saved Civ game was rejected or incompatible.");
                    WebNativeScreen.loaded();
                    showGalaxy(GalaxySnapshot.snapshot(WebCivGame.galaxy));
                    showCiv(WebCivGame.status());
                    return;
                }
                WebCivGame.command(p[1],p.length>2?p[2]:"");
                showCiv(WebCivGame.status());
                return;
            }
            String[] parts=command.split("\\|",4);
            if(parts.length!=4) throw new IllegalArgumentException("Missing galaxy configuration");
            int shape=Integer.parseInt(parts[0]);
            long seed=Long.parseLong(parts[1]);
            String name=parts[2];
            int stars=Integer.parseInt(parts[3]);
            WebCivGame.newGame(name,seed,shape,stars,species());
            showGalaxy(GalaxySnapshot.snapshot(WebCivGame.galaxy));
            showCiv(WebCivGame.status());
        } catch(RuntimeException ex) {
            error(ex.toString());
        }
    }
    private WebMain() {}
}

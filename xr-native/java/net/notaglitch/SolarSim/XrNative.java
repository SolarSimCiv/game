package net.notaglitch.SolarSim;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * The Java side of libsolarsim_xr (xr-native/). Every layout constant here mirrors xr-native/include/solarsim_xr.h:
 * change both together.
 *
 * Threading: create/start/stop/destroy from the UI thread; submitWorld/uploadBodyTexture/updateHud/pollInput from the
 * game thread. The native render thread runs the OpenXR frame loop by itself.
 */
public final class XrNative {
    private XrNative() {}

    private static boolean loaded;
    private static Throwable loadError;

    /** loads the library (and the OpenXR loader beside it); false if this build or device can't run XR */
    public static synchronized boolean load() {
        if (loaded) return true;
        if (loadError != null) return false;
        try {
            System.loadLibrary("solarsim_xr");
            loaded = true;
        } catch (Throwable t) {
            loadError = t;
        }
        return loaded;
    }

    /**
     * Desktop: loads the library from a folder (the OpenXR loader first, so the library finds it whatever the PATH
     * says). A null or missing folder falls back to java.library.path.
     */
    public static synchronized boolean load(java.io.File dir) {
        if (loaded) return true;
        java.io.File lib = dir == null ? null : new java.io.File(dir, System.mapLibraryName("solarsim_xr"));
        if (lib == null || !lib.isFile()) return load();
        try {
            java.io.File loader = new java.io.File(dir, System.mapLibraryName("openxr_loader"));
            if (loader.isFile()) System.load(loader.getAbsolutePath());
            System.load(lib.getAbsolutePath());
            loaded = true;
            loadError = null;
        } catch (Throwable t) {
            loadError = t;
        }
        return loaded;
    }

    public static Throwable loadError() { return loadError; }

    // ---- snapshot layout ----
    public static final int SNAPSHOT_MAGIC = 0x57585353;
    public static final int SNAPSHOT_VERSION = 1;
    public static final int HEADER_BYTES = 64, BODY_BYTES = 64, PATH_BYTES = 16, EVENT_BYTES = 32;

    public static final int FRAME_SYSTEM = 0, FRAME_SCREEN = 1, FRAME_GALAXY = 2;
    public static final int SNAP_PAUSED = 1, SNAP_AIMING = 2;

    public static final int BODY_PLANET = 0, BODY_MOON = 1, BODY_STAR = 2, BODY_BLACK_HOLE = 3, BODY_CRAFT = 4,
            BODY_DEBRIS = 5, BODY_SHUTTLE = 6, BODY_WORMHOLE = 7, BODY_GALAXY_STAR = 8;
    public static final int BODY_RINGS = 1, BODY_ATMOSPHERE = 2, BODY_SELECTED = 4, BODY_AIMED = 8, BODY_COLONY = 16,
            BODY_RIVAL = 32;
    public static final int PATH_TRAIL = 0, PATH_PREDICTION = 1, PATH_ORBIT = 2, PATH_HYPERLANE = 3, PATH_ROUTE = 4,
            PATH_CAPTURE_RING = 5;

    // ---- input events ----
    public static final int EVENT_WORLD_POINTER = 1, EVENT_HUD_POINTER = 2, EVENT_BUTTON = 3, EVENT_SESSION = 4;
    public static final int ACTION_DOWN = 0, ACTION_UP = 1, ACTION_MOVE = 2, ACTION_CANCEL = 3, ACTION_HOVER = 7;
    public static final int BUTTON_MENU = 1, BUTTON_SNAP_TABLE = 2, BUTTON_TOGGLE_AR = 3, BUTTON_BACK = 4, BUTTON_PAUSE = 5;
    public static final int SESSION_READY = 1, SESSION_FOCUSED = 2, SESSION_VISIBLE = 3, SESSION_STOPPING = 4,
            SESSION_EXIT = 5, SESSION_LOST = 6;

    // ---- modes, flags, states ----
    public static final int MODE_VR_OBSERVATORY = 0, MODE_AR_TABLETOP = 1, MODE_AR_FREE_SCALE = 2;
    public static final int CREATE_PREFER_PASSTHROUGH = 1, CREATE_LOW_QUALITY = 2, CREATE_DEBUG = 4;
    public static final int STATE_IDLE = 0, STATE_STARTING = 1, STATE_RUNNING = 2, STATE_FOCUSED = 3, STATE_STOPPED = 4,
            STATE_FAILED = -1;

    /** a little-endian direct buffer, as the natives need */
    public static ByteBuffer allocate(int bytes) {
        return ByteBuffer.allocateDirect(bytes).order(ByteOrder.LITTLE_ENDIAN);
    }

    /** writes the 64-byte header at the buffer's position */
    public static void putHeader(ByteBuffer b, int frameKind, int bodies, int paths, int points, int flags, int mainStarId,
                                 double cx, double cy, double extent, double simTime) {
        b.putInt(SNAPSHOT_MAGIC).putInt(SNAPSHOT_VERSION).putInt(frameKind).putInt(bodies).putInt(paths).putInt(points)
                .putInt(flags).putInt(mainStarId).putDouble(cx).putDouble(cy).putDouble(extent).putDouble(simTime);
    }

    /** writes one 64-byte body */
    public static void putBody(ByteBuffer b, int id, int kind, int argb, int flags, double x, double y, float radius,
                               float spin, float tilt, int atmosphere, int ringArgb, int textureVersion, float height,
                               float glow) {
        b.putInt(id).putInt(kind).putInt(argb).putInt(flags).putDouble(x).putDouble(y).putFloat(radius).putFloat(spin)
                .putFloat(tilt).putInt(atmosphere).putInt(ringArgb).putInt(textureVersion).putFloat(height).putFloat(glow);
    }

    /** writes a path's 16-byte header; follow it with pointCount putFloat(x).putFloat(y) pairs, relative to the centre */
    public static void putPath(ByteBuffer b, int argb, int pointCount, int style, float width) {
        b.putInt(argb).putInt(pointCount).putInt(style).putFloat(width);
    }

    // ---- natives ----
    public static native long nativeCreate(Object activity, int flags, String tableModelPath);
    public static native boolean nativeStart(long handle);
    public static native void nativeStop(long handle);
    public static native void nativeDestroy(long handle, Object unused);
    public static native boolean nativeSubmitWorld(long handle, ByteBuffer snapshot, int length);
    public static native void nativeUploadBodyTexture(long handle, int bodyId, int version, int[] albedo, int[] emissive,
                                                      int width, int height);
    public static native void nativeUpdateHud(long handle, int panel, ByteBuffer rgba, int width, int height, float widthMetres);
    /** pose: x, y, z, qx, qy, qz, qw in the room (floor at y = 0); null hides the panel */
    public static native void nativeSetHudPose(long handle, int panel, float[] pose);
    public static native int nativePollInput(long handle, ByteBuffer events, int capacity);
    public static native void nativeSetMode(long handle, int mode);
    public static native void nativeSnapToTable(long handle);
    /** out[16]: head x, y, z, qx, qy, qz, qw; system x, y, z, qx, qy, qz, qw; system size (m); world extent. False until tracked */
    public static native boolean nativeGetPoses(long handle, float[] out);
    public static native int nativeGetState(long handle);
    public static native String nativeInfo(long handle);
}

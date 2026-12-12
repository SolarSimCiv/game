package net.notaglitch.SolarSim;

/**
 * Places the game's sound effects in the room: they come from what's happening on the table (the selected body, the
 * craft being aimed, else the system's middle), panned by where it is relative to the player's head and quieter
 * with distance. Drives Sfx's stereo gains; the music stays as it is.
 */
final class XrSpatialAudio {
    private final float[] poses = new float[16];
    private float left = 1, right = 1;

    void update(long handle, SimView sim) {
        if (!XrNative.nativeGetPoses(handle, poses)) return;
        // the sound's spot on the table, in game units relative to its centre
        double gx = 0, gy = 0;
        Body focus = sim.aimBody != null ? sim.aimBody : sim.selected;
        if (focus != null && sim.frameKind == SimView.FRAME_SYSTEM) {
            gx = focus.x - sim.camX;
            gy = focus.y - sim.camY;
        }
        float extent = poses[15], size = poses[14];
        float k = extent > 0 ? size / extent : 0;
        // game plane -> room: the system's pose turns (gx, 0, gy) * k
        float[] p = rotate(poses[10], poses[11], poses[12], poses[13], (float) (gx * k), 0, (float) (gy * k));
        float sx = poses[7] + p[0], sy = poses[8] + p[1], sz = poses[9] + p[2];
        // into the head's frame: +x right, -z ahead
        float[] rel = rotate(-poses[3], -poses[4], -poses[5], poses[6], sx - poses[0], sy - poses[1], sz - poses[2]);
        float dist = (float) Math.sqrt(rel[0] * rel[0] + rel[1] * rel[1] + rel[2] * rel[2]);
        float pan = dist > 1e-3f ? Math.max(-1, Math.min(1, rel[0] / dist)) : 0;
        // equal-power pan, and an inverse-distance falloff that never drops below a quarter
        double a = (pan + 1) * Math.PI / 4;
        float fall = (float) Math.max(0.25, Math.min(1.0, 0.8 / Math.max(0.2, dist)));
        float l = (float) (Math.cos(a) * Math.sqrt(2)) * fall, r = (float) (Math.sin(a) * Math.sqrt(2)) * fall;
        // ease toward the new gains so a quick head turn doesn't click
        left += (Math.min(1, l) - left) * 0.25f;
        right += (Math.min(1, r) - right) * 0.25f;
        Sfx.setStereoGain(left, right);
    }

    void reset() {
        left = right = 1;
        Sfx.setStereoGain(1, 1);
    }

    /** v rotated by the unit quaternion (qx, qy, qz, qw) */
    private static float[] rotate(float qx, float qy, float qz, float qw, float vx, float vy, float vz) {
        float tx = 2 * (qy * vz - qz * vy), ty = 2 * (qz * vx - qx * vz), tz = 2 * (qx * vy - qy * vx);
        return new float[] {vx + qw * tx + (qy * tz - qz * ty), vy + qw * ty + (qz * tx - qx * tz), vz + qw * tz + (qx * ty - qy * tx)};
    }
}

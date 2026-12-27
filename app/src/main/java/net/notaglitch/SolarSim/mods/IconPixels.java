package net.notaglitch.SolarSim.mods;

/**
 * Reads a small PNG into colours, for pictures the game changes before it draws them. The platforms can only decode one
 * straight to a picture, not give its colours back. It reads every PNG but the interlaced ones.
 */
final class IconPixels {
    /** unpacks raw deflated data of a known size; null when it can't */
    interface Inflate { byte[] inflate(byte[] from, int offset, int length, int size); }

    final int w, h;
    final int[] argb;

    IconPixels(int w, int h, int[] argb) { this.w = w; this.h = h; this.argb = argb; }

    /** null when the picture is damaged or of a kind this doesn't read */
    static IconPixels read(byte[] a, Inflate unpack) {
        try { return decode(a, unpack); } catch (RuntimeException e) { return null; }
    }

    private static IconPixels decode(byte[] a, Inflate unpack) {
        int w = int32(a, 16), h = int32(a, 20), bits = a[24], type = a[25];
        int channels = type == 2 ? 3 : type == 4 ? 2 : type == 6 ? 4 : 1;
        if (w < 1 || h < 1 || a[28] != 0) return null;
        int palette = -1, colors = 0, clear = -1, clears = 0, size = 0;
        byte[] data = new byte[a.length];
        for (int at = 8; at + 12 <= a.length; ) {
            int n = int32(a, at), kind = int32(a, at + 4), from = at + 8;
            if (n < 0 || n > a.length - from) return null;
            if (kind == 0x504C5445) { palette = from; colors = n / 3; } // PLTE
            else if (kind == 0x74524E53) { clear = from; clears = n; } // tRNS
            else if (kind == 0x49444154) { System.arraycopy(a, from, data, size, n); size += n; } // IDAT
            else if (kind == 0x49454E44) break; // IEND
            at = from + n + 4;
        }
        int step = Math.max(1, channels * bits / 8), row = (w * channels * bits + 7) / 8;
        if (size < 7 || type == 3 && palette < 0) return null;
        byte[] raw = unpack.inflate(data, 2, size - 6, h * (row + 1)); // between zlib's own two bytes and its checksum
        if (raw == null || raw.length < h * (row + 1)) return null;
        int[] out = new int[w * h];
        byte[] line = new byte[row], above = new byte[row];
        for (int y = 0, at = 0; y < h; y++) {
            int filter = raw[at++];
            for (int x = 0; x < row; x++) {
                int left = x < step ? 0 : line[x - step] & 255, up = above[x] & 255, corner = x < step ? 0 : above[x - step] & 255, add;
                if (filter == 0) add = 0;
                else if (filter == 1) add = left;
                else if (filter == 2) add = up;
                else if (filter == 3) add = (left + up) / 2;
                else {
                    int p = left + up - corner, dl = Math.abs(p - left), du = Math.abs(p - up), dc = Math.abs(p - corner);
                    add = dl <= du && dl <= dc ? left : du <= dc ? up : corner;
                }
                line[x] = (byte) (raw[at++] + add);
            }
            for (int x = 0; x < w; x++) {
                int alpha = 255, r, g, b;
                if (type == 3) {
                    int i = sample(line, x, bits);
                    if (i >= colors) return null;
                    r = a[palette + 3 * i] & 255; g = a[palette + 3 * i + 1] & 255; b = a[palette + 3 * i + 2] & 255;
                    if (i < clears) alpha = a[clear + i] & 255;
                } else if (type == 0 && bits < 8) {
                    int v = sample(line, x, bits);
                    if (clears >= 2 && v == (a[clear + 1] & 255)) alpha = 0;
                    r = g = b = v * 255 / ((1 << bits) - 1);
                } else {
                    int part = bits / 8, i = x * step, colored = type == 2 || type == 6 ? 3 : 1;
                    r = line[i] & 255;
                    g = colored == 3 ? line[i + part] & 255 : r;
                    b = colored == 3 ? line[i + 2 * part] & 255 : r;
                    if (type >= 4) alpha = line[i + colored * part] & 255;
                    else if (clears >= 2 * colored) {
                        boolean same = true;
                        for (int k = 0; k < colored; k++) same &= line[i + k * part + part - 1] == a[clear + 2 * k + 1] && (part == 1 || line[i + k * part] == a[clear + 2 * k]);
                        if (same) alpha = 0;
                    }
                }
                out[y * w + x] = alpha << 24 | r << 16 | g << 8 | b;
            }
            byte[] swap = above; above = line; line = swap;
        }
        return new IconPixels(w, h, out);
    }

    private static int sample(byte[] line, int x, int bits) {
        int at = x * bits;
        return line[at / 8] >> 8 - bits - at % 8 & (1 << bits) - 1;
    }

    private static int int32(byte[] a, int i) { return (a[i] & 255) << 24 | (a[i + 1] & 255) << 16 | (a[i + 2] & 255) << 8 | a[i + 3] & 255; }

    /** in shades of grey */
    IconPixels grey() {
        int[] out = new int[argb.length];
        for (int i = 0; i < out.length; i++) {
            int c = argb[i], v = ((c >> 16 & 255) * 77 + (c >> 8 & 255) * 151 + (c & 255) * 28) >> 8;
            out[i] = c & 0xFF000000 | v << 16 | v << 8 | v;
        }
        return new IconPixels(w, h, out);
    }

    /** the largest circle in the middle of the picture, with a smooth edge, in colour or in shades of grey */
    IconPixels round(boolean grey) {
        int side = Math.min(w, h), dx = (w - side) / 2, dy = (h - side) / 2;
        int[] out = new int[side * side];
        double middle = side / 2.0;
        for (int y = 0; y < side; y++) for (int x = 0; x < side; x++) {
            int c = argb[(y + dy) * w + x + dx];
            double in = Math.max(0, Math.min(1, middle - Math.hypot(x + 0.5 - middle, y + 0.5 - middle) + 0.5));
            if (grey) {
                int v = ((c >> 16 & 255) * 77 + (c >> 8 & 255) * 151 + (c & 255) * 28) >> 8;
                c = c & 0xFF000000 | v << 16 | v << 8 | v;
            }
            out[y * side + x] = (int) Math.round((c >>> 24) * in) << 24 | c & 0xFFFFFF;
        }
        return new IconPixels(side, side, out);
    }
}

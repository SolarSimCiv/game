package android.graphics;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import net.notaglitch.SolarSim.ConsoleNative;

public final class BitmapFactory {
    private BitmapFactory() {}

    public static Bitmap decodeStream(InputStream in) {
        if (in == null) return null;
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            byte[] bytes = bo.toByteArray();
            return decodeByteArray(bytes, 0, bytes.length);
        } catch (Throwable t) {
            return null;
        }
    }

    public static Bitmap decodeByteArray(byte[] data, int offset, int length) {
        if (data == null || length <= 0) return null;
        byte[] src = (offset == 0 && length == data.length) ? data : java.util.Arrays.copyOfRange(data, offset, offset + length);
        int[] wh = new int[2];
        int handle = ConsoleNative.texDecodePng(src, src.length, wh);
        if (handle == 0 || wh[0] <= 0 || wh[1] <= 0) return null;
        return new Bitmap(handle, wh[0], wh[1]);
    }
}

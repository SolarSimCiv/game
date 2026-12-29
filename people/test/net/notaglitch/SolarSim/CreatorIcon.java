package net.notaglitch.SolarSim;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import java.io.File;

/** Draws the app's icon, Violet saying hello: CreatorIcon <file> <size> <head's part of it> */
final class CreatorIcon {
    public static void main(String[] a) throws Exception {
        int s = Integer.parseInt(a[1]);
        Bitmap b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        PeopleArt.Look k = PeopleArt.violet(8);
        k.face = 1;
        k.item = 0;
        float px = s * Float.parseFloat(a[2]) * 2.1f;
        PeopleArt.person(new Canvas(b), new Paint(Paint.ANTI_ALIAS_FLAG), k, s * 0.47f, s * 0.54f + px * 0.87f, px, false, 0, 1, 0, 1);
        javax.imageio.ImageIO.write(b.getImage(), "png", new File(a[0]));
    }
}

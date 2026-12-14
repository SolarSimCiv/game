package android.graphics;
public final class Color {
    private Color() {}
    public static int HSVToColor(float[] hsv) {
        float h=((hsv[0]%360f)+360f)%360f/60f;
        float s=Math.max(0f,Math.min(1f,hsv[1]));
        float v=Math.max(0f,Math.min(1f,hsv[2]));
        float f=h-(int)h;
        float p=v*(1-s),q=v*(1-s*f),t=v*(1-s*(1-f));
        float r,g,b;
        switch ((int)h) {
          case 0: r=v;g=t;b=p;break;
          case 1: r=q;g=v;b=p;break;
          case 2: r=p;g=v;b=t;break;
          case 3: r=p;g=q;b=v;break;
          case 4: r=t;g=p;b=v;break;
          default:r=v;g=p;b=q;break;
        }
        return 0xff000000 | ((int)(r*255f+0.5f)<<16)
               | ((int)(g*255f+0.5f)<<8) | (int)(b*255f+0.5f);
    }
}

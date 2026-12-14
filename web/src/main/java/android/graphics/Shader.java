package android.graphics;
public abstract class Shader {
    public enum TileMode {CLAMP, REPEAT, MIRROR}
    public abstract String json();
    static String colors(int[] colors,float[] stops) {
        StringBuilder s=new StringBuilder("[");
        for(int i=0;i<colors.length;i++) {
            if(i>0)s.append(',');
            s.append('[').append(stops!=null?stops[i]:(colors.length==1?0f:(float)i/(colors.length-1))).append(',').append(colors[i]).append(']');
        }
        return s.append(']').toString();
    }
}
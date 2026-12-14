package android.graphics;
public final class RadialGradient extends Shader {
    private final float x,y,r;
    private final int[] colors;
    private final float[] stops;
    public RadialGradient(float x,float y,float radius,int[] colors,float[] stops,TileMode tile){
        this.x=x;this.y=y;this.r=radius;this.colors=colors;this.stops=stops;
    }
    @Override public String json() {
        return "[\"rad\","+x+","+y+","+r+","+colors(colors,stops)+"]";
    }
}
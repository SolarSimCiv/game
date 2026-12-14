package android.graphics;
public final class LinearGradient extends Shader {
    private final float x1,y1,x2,y2;
    private final int[] colors;
    private final float[] stops;
    public LinearGradient(float x1,float y1,float x2,float y2,int[] colors,float[] stops,TileMode tile){
        this.x1=x1;this.y1=y1;this.x2=x2;this.y2=y2;this.colors=colors;this.stops=stops;
    }
    public LinearGradient(float x1,float y1,float x2,float y2,int c1,int c2,TileMode tile){
        this(x1,y1,x2,y2,new int[]{c1,c2},null,tile);
    }
    @Override public String json() {
        return "[\"lin\","+x1+","+y1+","+x2+","+y2+","+colors(colors,stops)+"]";
    }
}
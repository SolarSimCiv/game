package android.graphics;
public class Paint {
    public enum Style {FILL,STROKE,FILL_AND_STROKE}
    public enum Cap {BUTT,ROUND,SQUARE}
    public enum Align {LEFT,CENTER,RIGHT}
    private int color=0xffffffff;
    private Style style=Style.FILL;
    private float strokeWidth=1f;
    private Cap strokeCap=Cap.BUTT;
    private Align align=Align.LEFT;
    private float textSize=14f;
    private boolean bold;
    private Shader shader;
    public Paint() {}
    public Paint(int flags){}
    public void setStyle(Style style){this.style=style;}
    public Style getStyle(){return style;}
    public void setColor(int color){this.color=color;}
    public int getColor(){return color;}
    public void setAlpha(int alpha){color=(color&0x00ffffff)|((alpha&255)<<24);}
    public void setStrokeWidth(float width){strokeWidth=width;}
    public float getStrokeWidth(){return strokeWidth;}
    public void setStrokeCap(Cap value){strokeCap=value;}
    public Cap getStrokeCap(){return strokeCap;}
    public void setTextSize(float px){textSize=px;}
    public float getTextSize(){return textSize;}
    public void setTextAlign(Align value){align=value;}
    public Align getTextAlign(){return align;}
    public void setFakeBoldText(boolean value){bold=value;}
    public boolean isFakeBoldText(){return bold;}
    public float measureText(String value){return value==null?0:value.length()*textSize*(bold?.63f:.58f);}
    public void setShader(Shader s){shader=s;}
    public Shader getShader(){return shader;}
}
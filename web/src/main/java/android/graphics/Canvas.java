package android.graphics;
import java.util.ArrayList;
/** Records native Android Canvas drawing instructions for browser Canvas2D.
 * This is a platform adapter; the original Java TitleGalaxy issues the draws.
 */
public final class Canvas {
    private final StringBuilder commands=new StringBuilder(512*1024);
    private boolean first=true;
    private int draws=0;
    private void add(String value){if(!first)commands.append(',');first=false;commands.append(value);draws++;}
    private static String f(float n){return Float.isFinite(n)?Float.toString(n):"0";}
    public void clear(){commands.setLength(0);first=true;draws=0;}
    public int drawCount(){return draws;}
    public String json(){return "["+commands+"]";}
    public static String quote(String text){
        StringBuilder s=new StringBuilder("\"");
        if(text!=null)for(int i=0;i<text.length();i++) {
            char ch=text.charAt(i);
            if(ch=='\\'||ch=='\"')s.append('\\').append(ch);
            else if(ch=='\n')s.append("\\n");
            else if(ch<' ')s.append(' ');
            else s.append(ch);
        }
        return s.append('\"').toString();
    }
    private static String style(Paint p){return ","+p.getColor()+","+(p.getStyle()==Paint.Style.FILL?0:p.getStyle()==Paint.Style.STROKE?1:2)+","+f(p.getStrokeWidth())+","+p.getStrokeCap().ordinal()+","+(p.getShader()==null?"null":p.getShader().json());}
    public void drawColor(int color){add("[\"clear\","+color+"]");}
    public void drawCircle(float x,float y,float radius,Paint p){if(radius>0&&Float.isFinite(radius))add("[\"circle\","+f(x)+","+f(y)+","+f(radius)+style(p)+"]");}
    public void drawLine(float x1,float y1,float x2,float y2,Paint p){add("[\"line\","+f(x1)+","+f(y1)+","+f(x2)+","+f(y2)+style(p)+"]");}
    public void drawRect(float l,float t,float r,float b,Paint p){add("[\"rect\","+f(l)+","+f(t)+","+f(r)+","+f(b)+style(p)+"]");}
    public void drawRoundRect(float l,float t,float r,float b,float rx,float ry,Paint p){add("[\"round\","+f(l)+","+f(t)+","+f(r)+","+f(b)+","+f(rx)+","+f(ry)+style(p)+"]");}
    public void drawPath(Path path,Paint p){add("[\"path\","+path.json()+style(p)+"]");}
    public void drawText(String text,float x,float y,Paint p){
        add("[\"text\","+quote(text)+","+f(x)+","+f(y)+","+p.getColor()+","+f(p.getTextSize())+","+p.getTextAlign().ordinal()+","+(p.isFakeBoldText()?"1":"0")+"]");
    }
    public void save(){add("[\"save\"]");}
    public void restore(){add("[\"restore\"]");}
    public void translate(float x,float y){add("[\"translate\","+f(x)+","+f(y)+"]");}
    public void rotate(float deg){add("[\"rotate\","+f(deg)+"]");}
    public void scale(float x,float y){add("[\"scale\","+f(x)+","+f(y)+"]");}
    public void clipRect(float l,float t,float r,float b){add("[\"clip\","+f(l)+","+f(t)+","+f(r)+","+f(b)+"]");}
}
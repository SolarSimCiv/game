package android.graphics;
public final class Path {
    private final StringBuilder commands=new StringBuilder("[");
    private boolean first=true;
    public void reset(){commands.setLength(1);first=true;}
    private void push(String command){if(!first)commands.append(',');first=false;commands.append(command);}
    public void moveTo(float x,float y){push("[\"m\","+x+","+y+"]");}
    public void lineTo(float x,float y){push("[\"l\","+x+","+y+"]");}
    public void quadTo(float x1,float y1,float x2,float y2){push("[\"q\","+x1+","+y1+","+x2+","+y2+"]");}
    public void close(){push("[\"z\"]");}
    public String json(){return commands.toString()+"]";}
}
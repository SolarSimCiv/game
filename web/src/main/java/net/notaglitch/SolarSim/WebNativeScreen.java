package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import java.util.ArrayList;
import java.util.Locale;

/**
 * First direct Java-to-Canvas2D adapter for the ORIGINAL SolarSim title artwork
 * and native-menu layout. This intentionally replaces the HTML dashboard as
 * the primary UI, but is NOT yet the complete SimView/CivView input/render port.
 *
 * The title galaxy comes from unmodified TitleGalaxy.java, which uses the
 * original star/hyperlane generation and native Android Canvas drawing calls.
 * The browser-specific Canvas records those calls instead of redrawing a mock.
 */
final class WebNativeScreen {
    private static final int TITLE=1,CHOICE=2,CREATE=3,GAME=4,OPTIONS=5,SAVES=6;
    private static final int BG=0xff04050f, NAVY=0xff0a0c28, CARD=0xb8121642;
    private static final int BORDER=0x735a6eaa, TEXT=0xffffffff, MUTED=0xff8f9bc7;
    private static final int SOLAR=0xffff9817, BLUE=0xff468cff;
    private static final Canvas canvas=new Canvas();
    private static final Paint ink=new Paint(1);
    private static final Paint text=new Paint(1);
    private static final SimView nativeShim=new SimView();
    private static final TitleGalaxy title=new TitleGalaxy();
    private static final ArrayList<Hit> hits=new ArrayList<>();
    private static int screen=TITLE, width=1280, height=720, species=Civ.SP_TERRESTRIAL, shape=0, selected=-1;
    private static long seed=123456789L;
    private static String galaxyName="SolarSim Galaxy",notice="";
    private static float unit=1f, zoom=1f, panX=0,panY=0;
    private static int frameCount=0;
    private static final String[] SHAPES={"Spiral","Barred spiral","Elliptical","Ring","Irregular"};
    private static final String[] SPECIES={"Aquatic","Terrestrial","Robotic"};
    static final class Hit {
        final String action;
        final float x,y,w,h;
        Hit(String a,float x,float y,float w,float h){action=a;this.x=x;this.y=y;this.w=w;this.h=h;}
        boolean has(float px,float py){return px>=x&&px<=x+w&&py>=y&&py<=y+h;}
    }
    private static float u(float x){return x*unit;}
    private static void fill(int color,float x,float y,float w,float h){
        ink.setShader(null);ink.setStyle(Paint.Style.FILL);ink.setColor(color);
        canvas.drawRect(x,y,x+w,y+h,ink);
    }
    private static void label(String s,float x,float y,float size,int color,boolean bold,Paint.Align align){
        text.setShader(null);text.setStyle(Paint.Style.FILL);text.setTextSize(u(size));
        text.setTextAlign(align);text.setFakeBoldText(bold);text.setColor(color);
        canvas.drawText(s,x,y,text);
    }
    private static void button(String action,String title,String sub,float x,float y,float w,float h,boolean primary,boolean enabled){
        ink.setStyle(Paint.Style.FILL);ink.setStrokeWidth(u(1));
        ink.setColor(CARD);ink.setShader(primary?new LinearGradient(x,y,x+w,y+h,SOLAR,0xffc76a00,Shader.TileMode.CLAMP):null);
        canvas.drawRoundRect(x,y,x+w,y+h,u(14),u(14),ink);
        ink.setShader(null);
        ink.setStyle(Paint.Style.STROKE);ink.setColor(enabled?primary?0xffffe678:BORDER:0x335a6eaa);
        canvas.drawRoundRect(x,y,x+w,y+h,u(14),u(14),ink);
        ink.setStyle(Paint.Style.FILL);
        int c=enabled?primary?NAVY:TEXT:MUTED;
        label(title,x+u(18),y+(sub==null?h*.61f:h*.46f),Math.min(16,h/unit*.31f),c,true,Paint.Align.LEFT);
        if(sub!=null)label(sub,x+u(18),y+h-u(13),10,primary?NAVY:MUTED,false,Paint.Align.LEFT);
        if(enabled)hits.add(new Hit(action,x,y,w,h));
    }
    private static void titleBackground(){
        canvas.drawColor(BG);
        if(TitleGalaxy.seed==0)TitleGalaxy.reroll();
        nativeShim.dp=unit;
        nativeShim.frame=frameCount;
        boolean landscape=width>height*1.15f;
        float center=landscape?width*.26f:width*.5f;
        float titleY=landscape?height*.2f:Math.max(u(64),height*.12f);
        float top=titleY+u(40),bottom=landscape?height-u(24):height*.45f;
        float half=Math.min(landscape?width*.45f:width*.9f,(bottom-top)*1.05f)*.5f;
        if(half>0)title.draw(nativeShim,canvas,center,(top+bottom)*.5f,half,(float)TitleGalaxy.turn(System.nanoTime()));
        label("SOLARSIM",center,titleY,44,TEXT,true,Paint.Align.CENTER);
        label("Build worlds. Break stars. Explore the galaxy.",center,titleY+u(26),13,MUTED,false,Paint.Align.CENTER);
        label("SolarSim Alpha 0.8.8c3  ·  "+TitleGalaxy.name+"  ·  browser port in progress",width*.5f,height-u(12),10,MUTED,false,Paint.Align.CENTER);
    }
    private static void heading(String h,String desc){
        canvas.drawColor(BG);
        fill(0x990a0c28,0,0,width,u(65));
        label("‹  "+h,u(25),u(44),22,TEXT,true,Paint.Align.LEFT);
        if(desc!=null)label(desc,width*.5f,u(105),13,MUTED,false,Paint.Align.CENTER);
    }
    private static void drawTitle(){
        titleBackground();
        float gap=u(10),big=u(64),row=u(54);
        boolean existing=WebCivGame.civ!=null;
        float total=big+gap+(existing?row+gap:0)+2*row+gap;
        float columnW=Math.min(width*.45f,u(360));
        float x=width>height*1.15f?width*.76f-columnW*.5f:(width-columnW)*.5f;
        float y=width>height*1.15f?(height-total)*.5f:height-u(30)-total;
        button(existing?"CONTINUE":"NEW",existing?"Continue":"New Galaxy",
               existing?"Your current civilization":"Found a spacefaring civilisation",x,y,columnW,big,true,true);
        y+=big+gap;
        if(existing) {
            button("NEW","New Galaxy","Starts a new game",x,y,columnW,row,false,true);
            y+=row+gap;
        }
        float half=(columnW-gap)*.5f;
        button("SAVES","Saved Games","One NAG world",x,y,half,row,false,true);
        button("SANDBOX","Sandbox","Creative play",x+half+gap,y,half,row,false,false);
        y+=row+gap;
        button("OPTIONS","Options","Sound, display",x,y,half,row,false,true);
        button("QUIT","Quit","Back to site",x+half+gap,y,half,row,false,true);
    }
    private static void drawChoice() {
        heading("New Galaxy","Choose a mode");
        float col=Math.min(width-u(48),u(420)),x=(width-col)*.5f,y=height*.33f;
        button("SINGLE","Single-player","Found your own spacefaring civilisation",x,y,col,u(65),true,true);
        button("MULTI","Multi-player","Native networking not yet ported",x,y+u(80),col,u(65),false,false);
        button("BACK","Back",null,x,y+u(160),col,u(55),false,true);
    }
    private static void drawCreate() {
        heading("Create Galaxy","Native default world size · all five galaxy shapes");
        float col=Math.min(width-u(45),u(520)),x=(width-col)*.5f,y=Math.max(u(125),height*.18f);
        button("NAME","Galaxy: "+galaxyName,"Tap to change the galaxy name",x,y,col,u(63),false,true);
        y+=u(70);
        button("SHAPE","Shape: "+SHAPES[shape],"Tap to cycle all five original shapes",x,y,col,u(63),false,true);
        y+=u(70);
        button("SPECIES","Species: "+SPECIES[species],"Tap to choose your civilization species",x,y,col,u(63),false,true);
        y+=u(70);
        button("SEED","Seed: "+seed,"Tap to roll a new seed",x,y,col,u(63),false,true);
        y+=u(70);
        button("START","Create Galaxy","330 base stars · native Java Civ generator",x,y,col,u(63),true,true);
        y+=u(72);
        button("BACK","Back",null,x,y,col,u(52),false,true);
    }
    private static void drawOptions() {
        heading("Options","Full native settings are being ported from SimView");
        label("This screen is not the finished native Options menu.",width*.5f,height*.44f,15,MUTED,false,Paint.Align.CENTER);
        button("BACK","Back",null,(width-u(260))*.5f,height*.54f,u(260),u(55),false,true);
    }
    private static void drawSaves() {
        heading("Saved Games","Not a Glitch account · one saved world");
        label("Save/load uses your protected server-side native Civ format.",width*.5f,height*.35f,14,MUTED,false,Paint.Align.CENTER);
        float w=Math.min(width-u(40),u(390)),x=(width-w)*.5f;
        button("LOAD","Load saved world","Only your one NAG world",x,height*.43f,w,u(60),true,true);
        if(WebCivGame.civ!=null)button("SAVE","Save civilization","Native civ23 world format",x,height*.43f+u(72),w,u(60),false,true);
        button("BACK","Back",null,x,height*.43f+u(145),w,u(55),false,true);
    }
    private static void drawGame(){
        canvas.drawColor(0xff080f1d);
        if(WebCivGame.galaxy==null){screen=TITLE;return;}
        Galaxy g=WebCivGame.galaxy;
        float middleX=width*.5f+panX,middleY=height*.5f+panY;
        float scale=(Math.min(width,height)*.42f)/(1000f*(float)g.scale)*zoom;
        ink.setStyle(Paint.Style.FILL);
        ink.setShader(new android.graphics.RadialGradient(middleX,middleY,Math.max(1,scale*1000f),
            new int[]{0x70435e8c,0x24172845,0x00000000},null,Shader.TileMode.CLAMP));
        canvas.drawCircle(middleX,middleY,Math.max(1,scale*1000f),ink);
        ink.setShader(null);
        ink.setStyle(Paint.Style.STROKE);
        ink.setColor(0x397caeff);
        ink.setStrokeWidth(Math.max(.7f,u(.9f)));
        for(int k=0;k<g.laneCount;k++) {
            Galaxy.StarSys a=g.systems.get(g.laneA[k]),b=g.systems.get(g.laneB[k]);
            canvas.drawLine(middleX+(float)a.x*scale,middleY+(float)a.y*scale,
                            middleX+(float)b.x*scale,middleY+(float)b.y*scale,ink);
        }
        ink.setStyle(Paint.Style.FILL);
        for(Galaxy.StarSys s:g.systems) {
            if(s.merged)continue;
            float x=middleX+(float)s.x*scale,y=middleY+(float)s.y*scale;
            if(x<-u(35)||y<-u(35)||x>width+u(35)||y>height+u(35))continue;
            float r=(s.kind>=7?4f:s.kind==3?3.6f:2.8f)*unit;
            ink.setColor((s.color&0x00ffffff)|0x45000000);
            canvas.drawCircle(x,y,r*2.4f,ink);
            ink.setColor(s.color|0xff000000);
            canvas.drawCircle(x,y,r,ink);
            if(s.index==selected){
                ink.setStyle(Paint.Style.STROKE);
                ink.setStrokeWidth(u(2));
                ink.setColor(SOLAR);
                canvas.drawCircle(x,y,u(13),ink);
                ink.setStyle(Paint.Style.FILL);
                label(s.name,x,y-u(20),12,TEXT,true,Paint.Align.CENTER);
            }
        }
        fill(0xd90a0c28,0,0,width,u(66));
        label(g.name,u(20),u(27),20,TEXT,true,Paint.Align.LEFT);
        if(WebCivGame.civ!=null)
            label("Day "+Math.round(WebCivGame.civ.day)+" · "+SPECIES[WebCivGame.civ.species]+" civilization",u(20),u(49),11,MUTED,false,Paint.Align.LEFT);
        float bh=u(45),gap=u(8);
        button("MENU","Menu",null,width-u(95),u(9),u(82),bh,false,true);
        button("DAY","Advance 1 day",null,u(12),height-u(59),u(158),bh,false,true);
        button("WEEK","+7 days",null,u(179),height-u(59),u(116),bh,false,true);
        button("SAVE","Save",null,width-u(204),height-u(59),u(90),bh,false,true);
        button("GALAXY","Reset map",null,width-u(105),height-u(59),u(94),bh,false,true);
        if(selected>=0&&selected<g.systems.size()){
            Galaxy.StarSys s=g.systems.get(selected);
            label("Selected: "+s.name+" · "+s.planets.size()+" planets",width*.5f,height-u(74),12,TEXT,false,Paint.Align.CENTER);
        }
    }
    static String frame(int w,int h) {
        width=Math.max(320,Math.min(w,2560));
        height=Math.max(240,Math.min(h,1600));
        unit=Math.max(.66f,Math.min(1.45f,height/720f));
        canvas.clear();hits.clear();frameCount++;
        switch(screen) {
            case TITLE:drawTitle();break;
            case CHOICE:drawChoice();break;
            case CREATE:drawCreate();break;
            case GAME:drawGame();break;
            case OPTIONS:drawOptions();break;
            case SAVES:drawSaves();break;
            default:screen=TITLE;drawTitle();
        }
        if(!notice.isEmpty()) {
            fill(0xe10a0c28,u(12),height-u(106),Math.min(width-u(24),u(430)),u(36));
            label(notice,u(24),height-u(82),11,TEXT,false,Paint.Align.LEFT);
        }
        StringBuilder json=new StringBuilder(64);
        json.append("{\"screen\":").append(screen).append(",\"drawCount\":").append(canvas.drawCount())
            .append(",\"commands\":").append(canvas.json()).append(",\"world\":");
        if(WebCivGame.galaxy==null)json.append("null");
        else {
            Galaxy g=WebCivGame.galaxy;
            json.append("{\"name\":").append(Canvas.quote(g.name)).append(",\"seed\":")
                .append(Canvas.quote(Long.toString(g.seed))).append(",\"shape\":").append(g.type)
                .append(",\"stars\":330}");
        }
        return json.append('}').toString();
    }
    static String tap(float x,float y){
        for(int i=hits.size()-1;i>=0;i--)if(hits.get(i).has(x,y)){
            String id=hits.get(i).action;
            notice="";
            switch(id) {
                case "NEW":
                    if(TitleGalaxy.seed!=0){seed=TitleGalaxy.seed;shape=TitleGalaxy.type;galaxyName=TitleGalaxy.name;}
                    screen=CHOICE;break;
                case "SINGLE":screen=CREATE;break;
                case "CONTINUE":screen=GAME;break;
                case "BACK":screen=TITLE;break;
                case "SAVES":screen=SAVES;break;
                case "OPTIONS":screen=OPTIONS;break;
                case "QUIT":return "EXIT";
                case "LOAD":return "LOAD";
                case "SAVE":return "SAVE";
                case "NAME":return "NAME";
                case "SHAPE":shape=(shape+1)%5;break;
                case "SPECIES":species=(species+1)%Civ.NSPECIES;break;
                case "SEED":seed=(seed*1103515245L+12345L)&0x7fffffffffffffffL;break;
                case "START":
                    WebCivGame.newGame(galaxyName,seed,shape,GalaxySnapshot.DEFAULT_STARS,species);
                    selected=WebCivGame.civ.homeSys;screen=GAME;zoom=1f;panX=panY=0;
                    notice="Native Java Civ founded: "+WebCivGame.civ.homeBody;
                    break;
                case "MENU":screen=TITLE;break;
                case "DAY":WebCivGame.command("advance","1");break;
                case "WEEK":WebCivGame.command("advance","7");break;
                case "GALAXY":panX=panY=0;zoom=1f;break;
                default:notice="Action is not yet available.";
            }
            return id;
        }
        if(screen==GAME&&WebCivGame.galaxy!=null) {
            Galaxy g=WebCivGame.galaxy;
            float scale=(Math.min(width,height)*.42f)/(1000f*(float)g.scale)*zoom;
            float cx=width*.5f+panX,cy=height*.5f+panY;
            float best=u(22)*u(22);selected=-1;
            for(Galaxy.StarSys s:g.systems){
                float dx=cx+(float)s.x*scale-x,dy=cy+(float)s.y*scale-y,dist=dx*dx+dy*dy;
                if(dist<best){best=dist;selected=s.index;}
            }
            return "SELECT";
        }
        return "";
    }
    static void pan(float x,float y){if(screen==GAME){panX+=x;panY+=y;}}
    static void zoom(float change){if(screen==GAME)zoom=(float)Math.max(.4,Math.min(15,zoom*change));}
    static void name(String value){
        if(value!=null&&!value.trim().isEmpty()&&value.length()<=60&&value.indexOf('|')<0)
            galaxyName=value.trim();
    }
    static void loaded(){screen=GAME;selected=WebCivGame.civ==null?-1:WebCivGame.civ.homeSys;zoom=1f;panX=panY=0;}
    static void back(){screen=TITLE;}
    private WebNativeScreen(){}
}

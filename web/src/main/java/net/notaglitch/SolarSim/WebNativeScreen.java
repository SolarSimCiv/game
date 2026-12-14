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
    private static boolean soundEnabled=true;
    private static boolean showStarLabels=true;
    private static int displayDensity=1;
    // The underlying Civ and diplomacy state remain the actual Java game models.
    // These are transitional Canvas HUD panels until original CivView is ported.
    private static int panel=0, researchPage=0, rivalPage=0, rivalId=-1;
    private static float panelX=0,panelY=0,panelW=0,panelH=0;
    private static boolean galaxyMap=false,paused=false;
    private static int focusedPlanet=-1;
    // Native SimView camera is world-units/pixel rather than a relative
    // multiplier. Preserve focus while zooming like the Android client.
    private static double systemZoom=1.0;
    private static double camX=0,camY=0;
    private static boolean trackingSelected=false;
    private static double simDays=0;
    private static double pendingCivDays=0;
    // Exact SimView.CIV_SPEEDS and default, shared with the original game.
    private static final double[] CIV_SPEEDS={.25,.5,.75,1,1.5,2,4};
    private static int speedIdx=3;
    private static double currentSpeed(){return CIV_SPEEDS[speedIdx];}
    private static WebOrbitalPhysics physics;
    private static void initPhysics(){
        Galaxy.StarSys s=currentSystem();
        physics=s==null?null:WebOrbitalPhysics.create(s);
        if(s!=null){
            // SimView.populateSystem() sets this exact initial camera ratio.
            systemZoom=Math.max(.02,Math.min(300,
                .44*Math.min(width,height)/Math.max(60,s.outerOrbit())));
            camX=0;camY=0;trackingSelected=false;
        }
    }
    private static void advancePhysics(double days){
        if(physics!=null&&days>0)physics.advance(days);
    }
    private static void advancePhysicsFrame(double elapsedSeconds){
        // SimView advances physical trajectories independently of the Civ
        // calendar; even on a slow time-warp setting bodies should move.
        if(physics!=null&&elapsedSeconds>0)
            physics.advanceFrame(elapsedSeconds);
    }
    // SimView's 60 Hz advance: eco=speed()*0.16 per frame;
    // CivView.tick divides by SimView.DAY=9.6, producing speed() days/s.
    // Physics uses the separate native physMul() factor (.02).
    private static final String[] SHAPES={"Spiral","Barred spiral","Elliptical","Ring","Irregular"};
    private static final String[] SPECIES={"Aquatic","Terrestrial","Robotic"};
    static final class Hit {
        final String action;
        final float x,y,w,h;
        Hit(String a,float x,float y,float w,float h){action=a;this.x=x;this.y=y;this.w=w;this.h=h;}
        boolean has(float px,float py){return px>=x&&px<=x+w&&py>=y&&py<=y+h;}
    }
    private static float u(float x){return x*unit;}
    // Android's Canvas-based layout scales with viewport height. The browser
    // needs an additional bounded width scale for narrow phone viewports.
    private static boolean portrait(){return width<height*0.90f;}
    private static float textWidth(String s,float size,boolean bold){
        return s.length()*u(size)*(bold?.63f:.58f);
    }
    private static String fit(String value,float size,boolean bold,float maxWidth){
        if(value==null)return null;
        if(maxWidth<=u(5))return "";
        if(textWidth(value,size,bold)<=maxWidth)return value;
        String ellipsis="…";
        int limit=value.length();
        while(limit>0&&textWidth(value.substring(0,limit)+ellipsis,size,bold)>maxWidth)limit--;
        return limit>0?value.substring(0,limit)+ellipsis:ellipsis;
    }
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
        float inset=Math.min(u(18),w*.12f),available=w-inset-u(10);
        float titleSize=Math.min(16,h/unit*.31f);
        // Prevent neighboring buttons' captions from spilling into one another.
        // Browser font metrics can differ from the Java estimate.
        canvas.save();
        canvas.clipRect(x+u(3),y+u(3),x+w-u(3),y+h-u(3));
        label(fit(title,titleSize,true,available),x+inset,y+(sub==null?h*.61f:h*.46f),titleSize,c,true,Paint.Align.LEFT);
        if(sub!=null)label(fit(sub,10,false,available),x+inset,y+h-u(13),10,primary?NAVY:MUTED,false,Paint.Align.LEFT);
        canvas.restore();
        if(enabled)hits.add(new Hit(action,x,y,w,h));
    }
    private static void titleBackground(){
        canvas.drawColor(BG);
        if(TitleGalaxy.seed==0)TitleGalaxy.reroll();
        nativeShim.dp=unit;
        nativeShim.frame=frameCount;
        boolean landscape=width>height*1.15f;
        float center=landscape?width*.26f:width*.5f;
        float titleY=landscape?Math.max(u(78),height*.21f):Math.max(u(88),height*.15f);
        float top=titleY+u(39),bottom=landscape?height-u(35):height*.50f;
        float half=Math.min(landscape?width*.46f:width*.91f,(bottom-top)*1.5f)*.5f;
        if(half>0)title.draw(nativeShim,canvas,center,(top+bottom)*.5f,half,(float)TitleGalaxy.turn(System.nanoTime()));
        float titleSize=Math.min(44,(width-u(32))/(u(8)*.63f));
        label("SOLARSIM",center,titleY,titleSize,TEXT,true,Paint.Align.CENTER);
        label(fit("Build worlds. Break stars. Explore the galaxy.",13,false,
            landscape?width*.49f:width-u(30)),center,titleY+u(26),13,MUTED,false,Paint.Align.CENTER);
        // Keep the title's version caption away from mobile browser chrome
        // and the game menu; browser chrome already shows preview status.
        if(landscape&&height>u(500))label(fit("SolarSim Alpha 0.8.8c3 · "+TitleGalaxy.name,
            10,false,width*.46f),center,height-u(18),10,MUTED,false,Paint.Align.CENTER);
    }
    private static void heading(String h,String desc){
        canvas.drawColor(BG);
        fill(0x990a0c28,0,0,width,u(65));
        float left=u(20), right=width-u(20);
        label(fit("‹  "+h,22,true,right-left),left,u(44),22,TEXT,true,Paint.Align.LEFT);
        if(desc!=null){
            float usable=width-u(40);
            label(fit(desc,12,false,usable),width*.5f,u(103),12,MUTED,false,Paint.Align.CENTER);
        }
    }
    private static void drawTitle(){
        titleBackground();
        float gap=u(10),big=u(64),row=u(54);
        boolean existing=WebCivGame.civ!=null;
        boolean landscape=width>height*1.15f;
        float total=big+gap+(existing?row+gap:0)+2*row+gap;
        float columnW=landscape?Math.min(width*.43f,u(360)):
            Math.min(width-u(42),u(390));
        float x=landscape?width*.76f-columnW*.5f:(width-columnW)*.5f;
        float y=landscape?(height-total)*.5f:height-u(38)-total;
        // Very short screens cannot fit a large title and this menu separately.
        if(landscape) y=Math.max(u(80),y);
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
        float col=Math.min(width-u(45),u(520)),x=(width-col)*.5f,y=Math.max(u(112),height*.15f);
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
    private static float centeredMenuWidth(){return Math.min(width-u(40),u(440));}
    private static void centeredLine(String value,float y,float size,int color){
        label(fit(value,size,false,width-u(40)),width*.5f,y,size,color,false,Paint.Align.CENTER);
    }
    private static void drawOptions() {
        heading("Options","Browser preview settings");
        float w=centeredMenuWidth(),x=(width-w)*.5f;
        float space=Math.min(u(76),(height-u(195))/4.6f);
        float y=Math.max(u(125),height*.20f);
        button("OPT_SOUND","Sound: "+(soundEnabled?"On":"Off"),
            "Used by the upcoming native audio adapter",x,y,w,Math.min(u(62),space-u(6)),false,true);
        y+=space;
        button("OPT_LABELS","Star labels: "+(showStarLabels?"On":"Off"),
            "Toggle labels on selected star systems",x,y,w,Math.min(u(62),space-u(6)),false,true);
        y+=space;
        button("OPT_DENSITY","Star detail: "+(displayDensity==0?"Low":displayDensity==1?"Normal":"High"),
            "Changes galaxy star display detail",x,y,w,Math.min(u(62),space-u(6)),false,true);
        y+=space;
        centeredLine("More native game settings are being ported.",y+u(18),11,MUTED);
        y+=Math.max(u(34),space*.55f);
        button("BACK","Back",null,x,y,w,Math.min(u(56),space),false,true);
    }
    private static void drawSaves() {
        heading("Saved Games","Not a Glitch account: one world");
        float w=centeredMenuWidth(),x=(width-w)*.5f;
        float y=Math.max(u(128),height*.26f),gap=u(70);
        centeredLine("World progress is stored in your private account slot.",y,12,MUTED);
        y+=u(33);
        button("LOAD","Load saved world","Your NAG account's single world",x,y,w,u(61),true,true);
        y+=gap;
        if(WebCivGame.civ!=null){
            button("SAVE","Save civilization","Native Civ save format",x,y,w,u(61),false,true);
            y+=gap;
        }
        button("BACK","Back",null,x,y,w,u(53),false,true);
    }
    private static String number(double value) {
        if (!Double.isFinite(value)) return "--";
        double abs=Math.abs(value);
        if(abs>=1000000) return String.format(Locale.US,"%.1fM",value/1000000);
        if(abs>=1000) return String.format(Locale.US,"%.1fK",value/1000);
        return String.format(Locale.US,abs<10?"%.1f":"%.0f",value);
    }
    private static String shortText(String value,int max) {
        return value.length()<=max?value:value.substring(0,Math.max(1,max-1))+"...";
    }
    private static void panelText(String value,float x,float y,float size,int color,boolean bold) {
        label(fit(value,size,bold,Math.max(u(25),panelX+panelW-x-u(15))),
            x,y,size,color,bold,Paint.Align.LEFT);
    }
    private static void panelButton(String action,String name,float y,boolean active) {
        button(action,shortText(name,30),null,panelX+u(18),y,panelW-u(36),u(48),false,active);
    }
    private static void drawEconomyPanel(Civ civ,float y) {
        panelText(civ.homeBody+" - home civilization",panelX+u(17),y,13,MUTED,false);
        y+=u(29);
        for(int i=0;i<Civ.NRES;i++){
            panelText(civ.resNames()[i],panelX+u(19),y,12,civ.resColor(i),true);
            label(number(civ.res[i]),panelX+panelW-u(17),y,13,TEXT,true,Paint.Align.RIGHT);
            panelText((civ.rate[i]>=0?"+":"")+number(civ.rate[i])+"/day",panelX+u(19),y+u(15),10,MUTED,false);
            y+=u(42);
        }
        Civ.Colony home=civ.colony(civ.homeSys,civ.homeBody);
        if(home!=null) {
            panelText("Population "+number(home.pop)+"M  ·  Farm "+home.farm+"  ·  Mine "+home.mine,
                panelX+u(17),y,11,MUTED,false);
            y+=u(17);
        }
        float half=(panelW-u(48))/2;
        boolean canFarm=home!=null&&home.farm<civ.maxFarm(home);
        boolean canMine=home!=null&&home.mine>0&&home.mine<civ.maxMine(home);
        button("FARM","Build farm",null,panelX+u(18),y,half,u(45),false,canFarm);
        button("MINE","Upgrade mine",null,panelX+u(30)+half,y,half,u(45),false,canMine);
        y+=u(61);
        panelText("Native Civ economy · costs and production are simulated in Java.",
            panelX+u(16),y,10,MUTED,false);
    }
    private static void drawResearchPanel(Civ civ,float y) {
        int known=0,available=0;
        java.util.ArrayList<Civ.Tech> choices=new java.util.ArrayList<>();
        for(Civ.Tech t:Civ.TECHS) {
            if(!civ.forMe(t))continue;
            if(civ.tech[t.id]) {known++;continue;}
            if(civ.techShown(t)) { choices.add(t); if(civ.canResearch(t))available++; }
        }
        panelText("Known "+known+" · "+available+" available · "+civ.researchSlots()+" slots",
            panelX+u(16),y,12,MUTED,false);
        y+=u(35);
        int pageSize=5;
        int pages=Math.max(1,(choices.size()+pageSize-1)/pageSize);
        researchPage=Math.max(0,Math.min(researchPage,pages-1));
        int start=researchPage*pageSize;
        for(int i=start;i<Math.min(start+pageSize,choices.size());i++) {
            Civ.Tech t=choices.get(i);
            boolean ok=civ.canResearch(t);
            button("RESEARCH:"+t.id,shortText(civ.techName(t),26),
                "Tier "+t.tier+" · "+number(civ.techSci(t))+" science"+(ok?"":" · locked"),
                panelX+u(18),y,panelW-u(36),u(57),false,ok);
            y+=u(63);
        }
        if(choices.isEmpty()) panelText("All visible technologies researched.",
                panelX+u(18),y,12,TEXT,false);
        if(pages>1) {
            float half=(panelW-u(48))/2;
            button("TECH_PREV","Previous",null,panelX+u(18),y,half,u(44),false,researchPage>0);
            button("TECH_NEXT","Next",null,panelX+u(30)+half,y,half,u(44),false,researchPage<pages-1);
            panelText("Page "+(researchPage+1)+" / "+pages,panelX+u(18),y+u(60),11,MUTED,false);
        }
    }
    private static void drawDiplomacyPanel(Civ civ,float y) {
        java.util.ArrayList<Civ.Rival> known=new java.util.ArrayList<>();
        for(Civ.Rival r:civ.rivals)if(r.met&&!r.gone)known.add(r);
        if(known.isEmpty()) {
            panelText("No rival civilizations contacted.",panelX+u(18),y,13,TEXT,false);
            panelText("Explore and advance the simulation to make first contact.",
                panelX+u(18),y+u(36),11,MUTED,false);
            return;
        }
        Civ.Rival selectedRival=civ.rival(rivalId);
        if(selectedRival==null||!selectedRival.met||selectedRival.gone)rivalId=-1;
        if(rivalId<0) {
            panelText(known.size()+" contacted civilizations",panelX+u(18),y,12,MUTED,false);
            y+=u(40);
            int pages=Math.max(1,(known.size()+4)/5);
            rivalPage=Math.max(0,Math.min(rivalPage,pages-1));
            for(int i=rivalPage*5;i<Math.min(known.size(),rivalPage*5+5);i++) {
                Civ.Rival r=known.get(i);
                button("RIVAL:"+r.id,shortText(r.full(),25),
                    r.war?"At war":r.trade?"Trade agreement":Civ.moodName(r.mood),
                    panelX+u(18),y,panelW-u(36),u(58),false,true);
                y+=u(64);
            }
            if(pages>1) {
                float half=(panelW-u(48))/2;
                button("RIVAL_PREV","Previous",null,panelX+u(18),y,half,u(43),false,rivalPage>0);
                button("RIVAL_NEXT","Next",null,panelX+u(30)+half,y,half,u(43),false,rivalPage<pages-1);
            }
            return;
        }
        Civ.Rival r=civ.rival(rivalId);
        panelText(shortText(r.full(),31),panelX+u(18),y,15,TEXT,true);
        y+=u(25);
        panelText(Civ.moodName(r.mood)+" · "+(r.war?"At war":"Peace")+" · "+civ.rivalWorlds(r.id)+" worlds",
            panelX+u(18),y,11,MUTED,false);
        y+=u(28);
        int items=0;
        String[] labels={"Trade agreement","Cohabitation treaty","Share star charts","Right of passage","Send gift","Joint research","Welcome migrants","Return to contacts"};
        String[] actions={"trade","cohab","charts","passage","gift","institute","migrants","back"};
        for(int i=0;i<actions.length;i++) {
            String act=actions[i],blocked=null;
            if(act.equals("trade"))blocked=r.trade?null:Diplomacy.tradeBlock(civ,r);
            else if(act.equals("cohab"))blocked=r.cohab?null:Diplomacy.cohabBlock(civ,r);
            else if(act.equals("charts"))blocked=Diplomacy.chartsBlock(civ,r);
            else if(act.equals("passage"))blocked=Diplomacy.passageBlock(civ,r);
            else if(act.equals("gift"))blocked=Diplomacy.giftBlock(civ,r);
            else if(act.equals("institute"))blocked=Diplomacy.instituteBlock(civ,r);
            else if(act.equals("migrants"))blocked=Diplomacy.welcomeBlock(civ,r);
            String name=labels[i];
            if(i==0&&r.trade){name="End trade agreement";act="endTrade";}
            if(i==1&&r.cohab){name="End cohabitation treaty";act="endCohab";}
            if(i==2&&r.charts)name="Star charts shared";
            if(i==3&&r.passage)name="Right of passage signed";
            if(i==5&&r.institute)name="Joint research established";
            boolean already=(i==2&&r.charts)||(i==3&&r.passage)||(i==5&&r.institute);
            button("DIP:"+act,shortText(name,30),null,panelX+u(18),y,
                panelW-u(36),u(39),false,!already&&blocked==null);
            y+=u(43);
            items++;
        }
    }
    private static void drawFleetPanel(Civ civ,float y) {
        panelText("Strategic warships: "+civ.fleet,panelX+u(18),y,18,TEXT,true);
        panelText("Diplomatic reputation: "+number(civ.reputation)+"/100",
            panelX+u(18),y+u(37),13,MUTED,false);
        y+=u(88);
        String blocked=War.buildBlock(civ);
        panelButton("FLEET_BUILD","Build native warship",y,blocked==null);
        if(blocked!=null)panelText(shortText(blocked,35),panelX+u(18),y+u(65),10,MUTED,false);
        y+=u(92);
        panelButton("FLEET_SCRAP","Scrap warship",y,civ.fleet>0);
        y+=u(77);
        panelText("This is the native strategic War fleet model, not the",
            panelX+u(18),y,10,MUTED,false);
        panelText("orbital spacecraft flight system (still being ported).",
            panelX+u(18),y+u(17),10,MUTED,false);
    }
    private static void drawCivilizationPanel() {
        Civ civ=WebCivGame.civ;
        if(panel==0||civ==null)return;
        panelW=Math.min(width-u(24),u(448));
        panelY=width<u(720)?u(132):u(82);
        panelH=height-panelY-u(71);
        panelX=width<u(720)?(width-panelW)*.5f:width-panelW-u(15);
        if(panelH<u(140))return;
        ink.setStyle(Paint.Style.FILL);
        ink.setShader(null);ink.setColor(0xf00a0c28);
        canvas.drawRoundRect(panelX,panelY,panelX+panelW,panelY+panelH,u(16),u(16),ink);
        ink.setStyle(Paint.Style.STROKE);ink.setStrokeWidth(u(1));
        ink.setColor(BORDER);
        canvas.drawRoundRect(panelX,panelY,panelX+panelW,panelY+panelH,u(16),u(16),ink);
        ink.setStyle(Paint.Style.FILL);
        label(new String[]{"","ECONOMY","RESEARCH","DIPLOMACY","FLEET"}[panel],
            panelX+u(18),panelY+u(32),17,TEXT,true,Paint.Align.LEFT);
        button("PANEL_CLOSE","Close",null,panelX+panelW-u(96),panelY+u(8),u(80),u(43),false,true);
        canvas.save();
        canvas.clipRect(panelX+u(7),panelY+u(53),panelX+panelW-u(7),panelY+panelH-u(7));
        float contentY=panelY+u(74);
        switch(panel) {
            case 1:drawEconomyPanel(civ,contentY);break;
            case 2:drawResearchPanel(civ,contentY);break;
            case 3:drawDiplomacyPanel(civ,contentY);break;
            case 4:drawFleetPanel(civ,contentY);break;
        }
        canvas.restore();
    }
    /**
     * The native SimView runs the star system as its normal world; the galaxy
     * map is a secondary overlay. This adapter uses the original Galaxy's
     * deterministic planet/moon orbital data, pending the full Body integrator.
     */
    private static void focusHomeWorld(){
        focusedPlanet=-1;
        Galaxy.StarSys s=currentSystem();
        if(s==null||WebCivGame.civ==null)return;
        for(int i=0;i<s.planets.size();i++){
            if(s.planets.get(i).name.equals(WebCivGame.civ.homeBody)){
                focusedPlanet=i;break;
            }
        }
    }
    private static Galaxy.StarSys currentSystem(){
        Galaxy g=WebCivGame.galaxy;
        if(g==null)return null;
        if(selected<0||selected>=g.systems.size())
            selected=WebCivGame.civ==null?0:WebCivGame.civ.homeSys;
        if(selected<0||selected>=g.systems.size())selected=0;
        return g.systems.get(selected);
    }
    private static double orbitAngle(long key,double days,double distance,double mass){
        double period=Math.max(5,Math.sqrt(Math.max(1,distance*distance*distance)/
            Math.max(1,mass))*36);
        double initial=((key&65535L)/65535.0)*Math.PI*2;
        return initial+(days*Math.PI*2/period);
    }
    private static int shade(int base,int overlay,float weight){
        float inv=1-weight;
        int r=(int)(((base>>16)&255)*inv+((overlay>>16)&255)*weight);
        int g=(int)(((base>>8)&255)*inv+((overlay>>8)&255)*weight);
        int b=(int)((base&255)*inv+(overlay&255)*weight);
        return 0xff000000|(r<<16)|(g<<8)|b;
    }
    private static void drawSystem(){
        Galaxy.StarSys s=currentSystem();
        if(s==null)return;
        if(trackingSelected&&physics!=null){
            boolean found=false;
            for(WebOrbitalPhysics.Body b:physics.bodies){
                if(b.planet==focusedPlanet&&b.moon<0){camX=b.x;camY=b.y;found=true;break;}
            }
            if(!found){trackingSelected=false;focusedPlanet=-1;}
        }
        float cx=(float)(width*.5-camX*systemZoom),cy=(float)(height*.5-camY*systemZoom);
        float scale=(float)systemZoom;
        int starColor=s.color|0xff000000;
        ink.setStyle(Paint.Style.FILL);
        ink.setShader(new android.graphics.RadialGradient(cx,cy,Math.max(25,u(150)),
            new int[]{0x705873b7,0x18182855,0},null,Shader.TileMode.CLAMP));
        canvas.drawCircle(cx,cy,Math.max(25,u(150)),ink);
        ink.setShader(null);
        // Initial orbit guides are reference paths, not artificial paths
        // driving the physical bodies. Hide them after a collision changes
        // the orbital geometry, and at deep zoom where they become enormous.
        if(physics!=null&&physics.collisions==0){
            for(Galaxy.Planet p:s.planets){
                float radius=(float)p.a*scale;
                if(!Float.isFinite(radius)||radius<=0||radius>Math.max(width,height)*3)continue;
                ink.setStyle(Paint.Style.STROKE);ink.setColor(0x365b78a5);
                ink.setStrokeWidth(Math.max(.7f,u(.8f)));
                canvas.drawCircle(cx,cy,radius,ink);
            }
        }
        ink.setShader(null);ink.setStyle(Paint.Style.FILL);
        // Positions are updated by SimView's G=1 softened gravitational
        // force and velocity-Verlet substeps in WebOrbitalPhysics.
        if(physics!=null&&physics.systemIndex==s.index){
            for(WebOrbitalPhysics.Body b:physics.bodies){
                float x=cx+(float)b.x*scale,y=cy+(float)b.y*scale;
                // Like SimView.screenRadius, actual world radius scales with
                // camera zoom. The previous 12px cap prevented close-ups.
                float size=Math.max(b.moon>=0?u(1):u(2),
                    Math.min(4f*Math.max(width,height),(float)(b.radius*scale)));
                if(x+size<-u(10)||x-size>width+u(10)||
                   y+size<-u(10)||y-size>height+u(10))continue;
                int base=b.color|0xff000000;
                ink.setStyle(Paint.Style.FILL);ink.setShader(null);
                if(b.star){
                    ink.setColor((b.color&0xffffff)|0x31000000);
                    canvas.drawCircle(x,y,size*1.45f,ink);
                }else if(b.type==7||b.type==8){
                    ink.setColor((b.color&0xffffff)|0x22000000);
                    canvas.drawCircle(x,y,size*1.12f,ink);
                }
                // Native-style illuminated hemisphere with a dark terminator.
                // Detailed native Materials texture layers are not ported yet.
                if(size>=u(3)){
                    ink.setShader(new android.graphics.RadialGradient(
                        x-size*.3f,y-size*.3f,Math.max(u(3),size*1.35f),
                        new int[]{shade(base,0xffffffff,b.star?.6f:.45f),
                                  base,shade(base,0xff02040d,b.star?.4f:.83f)},
                        null,Shader.TileMode.CLAMP));
                }else ink.setColor(base);
                canvas.drawCircle(x,y,size,ink);
                ink.setShader(null);
                if(b.planet>=0&&b.moon<0&&b.planet==focusedPlanet){
                    ink.setStyle(Paint.Style.STROKE);ink.setStrokeWidth(u(1.5f));
                    ink.setColor(SOLAR);canvas.drawCircle(x,y,size+u(7),ink);
                    ink.setStyle(Paint.Style.FILL);
                    label(fit(b.name,12,true,Math.min(width-u(30),u(200))),x,y-u(18),12,TEXT,true,Paint.Align.CENTER);
                }
            }
        }
        if(showStarLabels) {
            label(fit(s.name,17,true,width-u(32)),width*.5f,u(170),17,TEXT,true,Paint.Align.CENTER);
            label(fit(Galaxy.kindLabel(s)+" · "+s.planets.size()+" planets",11,false,width-u(35)),
                width*.5f,u(188),11,MUTED,false,Paint.Align.CENTER);
        }
        if(physics!=null&&physics.collisions>0){
            label(fit("Last merger: "+physics.lastCollision,10,false,width-u(30)),
                width*.5f,u(208),10,SOLAR,false,Paint.Align.CENTER);
        }
    }
    private static void drawGalaxyMap(){
        Galaxy g=WebCivGame.galaxy;
        float middleX=width*.5f+panX,middleY=height*.5f+panY;
        float scale=(Math.min(width,height)*.42f)/(1000f*(float)g.scale)*zoom;
        ink.setStyle(Paint.Style.FILL);
        ink.setShader(new android.graphics.RadialGradient(middleX,middleY,Math.max(1,scale*1000f),
            new int[]{0x70435e8c,0x24172845,0x00000000},null,Shader.TileMode.CLAMP));
        canvas.drawCircle(middleX,middleY,Math.max(1,scale*1000f),ink);
        ink.setShader(null);
        ink.setStyle(Paint.Style.STROKE);
        ink.setColor(0x397caeff);ink.setStrokeWidth(Math.max(.7f,u(.9f)));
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
            float r=(s.kind>=7?4f:s.kind==3?3.6f:2.8f)*unit*
                (displayDensity==0?.72f:displayDensity==2?1.35f:1f);
            ink.setColor((s.color&0x00ffffff)|0x45000000);canvas.drawCircle(x,y,r*2.4f,ink);
            ink.setColor(s.color|0xff000000);canvas.drawCircle(x,y,r,ink);
            if(s.index==selected) {
                ink.setStyle(Paint.Style.STROKE);ink.setStrokeWidth(u(2));
                ink.setColor(SOLAR);canvas.drawCircle(x,y,u(13),ink);
                ink.setStyle(Paint.Style.FILL);
                if(showStarLabels)label(fit(s.name,12,true,width-u(25)),x,y-u(20),12,TEXT,true,Paint.Align.CENTER);
            }
        }
    }
    private static void drawGame(){
        canvas.drawColor(0xff080f1d);
        if(WebCivGame.galaxy==null){screen=TITLE;return;}
        Galaxy g=WebCivGame.galaxy;
        if(galaxyMap)drawGalaxyMap();else drawSystem();
        fill(0xd90a0c28,0,0,width,u(66));
        label(fit(g.name,20,true,width-u(120)),u(20),u(27),20,TEXT,true,Paint.Align.LEFT);
        if(WebCivGame.civ!=null){
            long day=(long)WebCivGame.civ.day;
            String date="Year "+(day/360+1)+", Month "+((day%360)/30+1)+", Day "+(day%30+1);
            String pace=paused?"Paused":Double.toString(CIV_SPEEDS[speedIdx])+" days/s";
            label(fit("Day "+day+" · "+date+" · "+pace,11,false,width-u(120)),
                u(20),u(49),11,MUTED,false,Paint.Align.LEFT);
        }
        drawCivilizationPanel();
        button("MENU","Menu",null,width-u(95),u(9),u(82),u(45),false,true);
        boolean compact=width<u(760);
        float gap=u(6),left=u(10),navWidth=(width-u(20)-gap*3)/4;
        float navY=compact?u(75):height-u(57);
        float navButtonW=compact?navWidth:Math.min(u(135),navWidth);
        for(int i=1;i<=4;i++) {
            String title=compact?new String[]{"","Eco","Tech","Talk","Fleet"}[i]:
                new String[]{"","Economy","Research","Diplomacy","Fleet"}[i];
            button("PANEL:"+i,title,null,left+(i-1)*(navButtonW+gap),
                navY,navButtonW,u(43),panel==i,true);
        }
        float controlsLeft=compact?left:width-u(538);
        float controlsW=compact?(width-u(20)-gap*4)/5:u(98);
        float controlsY=height-u(57);
        String[] actions={"SPEED_DOWN","SPEED_UP","PAUSE","SAVE","GALAXY"};
        String[] titles={"−", "+",paused?"Play":"Pause","Save",galaxyMap?"System":"Galaxy"};
        for(int i=0;i<actions.length;i++){
            button(actions[i],titles[i],null,controlsLeft+i*(controlsW+gap),
                controlsY,controlsW,u(43),false,true);
        }
        // Always expose the selected native clock speed on portrait phones.
        if(!galaxyMap&&focusedPlanet>=0){
            // Selected body description occupies the same position; native
            // clock readout remains visible above the touch controls.
            label(fit((paused?"Paused · ":"Time · ")+currentSpeed()+" days/s",10,false,width-u(30)),
                width*.5f,height-u(90),10,MUTED,false,Paint.Align.CENTER);
        }else{
            label(fit((paused?"Paused · ":"Time · ")+currentSpeed()+" days/s",10,false,width-u(30)),
                width*.5f,height-u(71),10,MUTED,false,Paint.Align.CENTER);
        }
        // Explicit zoom controls complement iOS pinch events and accessibility.
        if(panel==0){
            float zx=width-u(59),zy=height*.42f;
            button("ZOOM_IN","+",null,zx,zy,u(43),u(43),false,true);
            button("ZOOM_OUT","-",null,zx,zy+u(52),u(43),u(43),false,true);
            if(!galaxyMap&&focusedPlanet>=0)
                button("TRACK",trackingSelected?"Free":"Track",null,
                    width-u(94),zy+u(104),u(78),u(43),false,true);
        }
        if(galaxyMap&&selected>=0&&selected<g.systems.size()){
            Galaxy.StarSys s=g.systems.get(selected);
            label(fit("Tap a star to select · "+s.name,width<u(760)?10:12,false,width-u(30)),width*.5f,height-u(74),width<u(760)?10:12,MUTED,false,Paint.Align.CENTER);
        }else if(!galaxyMap&&focusedPlanet>=0){
            Galaxy.StarSys s=currentSystem();
            if(s!=null&&focusedPlanet<s.planets.size()){
                Galaxy.Planet p=s.planets.get(focusedPlanet);
                String desc=p.name+" · "+p.moons.size()+" moons · "+Math.round(p.a)+" orbital units";
                label(fit(desc,width<u(760)?10:12,false,width-u(28)),width*.5f,height-u(74),width<u(760)?10:12,MUTED,false,Paint.Align.CENTER);
            }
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
            float x=u(12),boxW=Math.min(width-u(24),u(430));
            float y=height-u(111),boxH=u(39);
            fill(0xe10a0c28,x,y,boxW,boxH);
            label(fit(notice,11,false,boxW-u(22)),x+u(11),y+u(25),11,TEXT,false,Paint.Align.LEFT);
        }
        StringBuilder json=new StringBuilder(64);
        json.append("{\"screen\":").append(screen).append(",\"view\":").append(galaxyMap?"\"galaxy\"":"\"system\"")
            .append(",\"zoom\":").append(galaxyMap?zoom:systemZoom)
            .append(",\"physicsTime\":").append(physics==null?0:physics.time)
            .append(",\"bodyCount\":").append(physics==null?0:physics.bodies.size())
            .append(",\"collisionCount\":").append(physics==null?0:physics.collisions)
            .append(",\"cameraX\":").append(camX)
            .append(",\"cameraY\":").append(camY)
            .append(",\"paused\":").append(paused)
            .append(",\"day\":").append(WebCivGame.civ==null?0:WebCivGame.civ.day)
            .append(",\"drawCount\":").append(canvas.drawCount())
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
                case "OPT_SOUND":soundEnabled=!soundEnabled;return "SOUND:"+(soundEnabled?"ON":"OFF");
                case "OPT_LABELS":showStarLabels=!showStarLabels;break;
                case "OPT_DENSITY":displayDensity=(displayDensity+1)%3;break;
                case "QUIT":return "EXIT";
                case "LOAD":return "LOAD";
                case "SAVE":return "SAVE";
                case "NAME":return "NAME";
                case "SHAPE":shape=(shape+1)%5;break;
                case "SPECIES":species=(species+1)%Civ.NSPECIES;break;
                case "SEED":seed=(seed*1103515245L+12345L)&0x7fffffffffffffffL;break;
                case "START":
                    WebCivGame.newGame(galaxyName,seed,shape,GalaxySnapshot.DEFAULT_STARS,species);
                    selected=WebCivGame.civ.homeSys;screen=GAME;galaxyMap=false;
                    zoom=1f;panX=panY=0;focusedPlanet=-1;paused=false;speedIdx=3;
                    simDays=WebCivGame.civ.day;pendingCivDays=0;focusHomeWorld();initPhysics();
                    panel=0;researchPage=rivalPage=0;rivalId=-1;
                    notice="Native Java Civ founded: "+WebCivGame.civ.homeBody;
                    break;
                case "MENU":screen=TITLE;panel=0;break;
                case "PANEL_CLOSE":panel=0;break;
                case "DAY":notice=WebCivGame.command("advance","1");simDays+=1;advancePhysics(1);break;
                case "SPEED_DOWN":speedIdx=Math.max(0,speedIdx-1);notice="Time speed: "+CIV_SPEEDS[speedIdx]+" days/s";break;
                case "SPEED_UP":speedIdx=Math.min(CIV_SPEEDS.length-1,speedIdx+1);notice="Time speed: "+CIV_SPEEDS[speedIdx]+" days/s";break;
                case "WEEK":notice=WebCivGame.command("advance","7");simDays+=7;advancePhysics(7);break;
                case "PAUSE":paused=!paused;notice=paused?"Simulation paused":"Simulation running";break;
                case "ZOOM_IN":zoom(1.25f);break;
                case "ZOOM_OUT":zoom(.8f);break;
                case "FARM":notice=WebCivGame.command("farm","");break;
                case "MINE":notice=WebCivGame.command("mine","");break;
                case "TECH_PREV":researchPage=Math.max(0,researchPage-1);break;
                case "TECH_NEXT":researchPage++;break;
                case "RIVAL_PREV":rivalPage=Math.max(0,rivalPage-1);break;
                case "RIVAL_NEXT":rivalPage++;break;
                case "FLEET_BUILD":notice=WebCivGame.command("fleet","build");break;
                case "FLEET_SCRAP":notice=WebCivGame.command("fleet","scrap");break;
                case "GALAXY":
                    galaxyMap=!galaxyMap;panX=panY=0;zoom=1f;
                    if(!galaxyMap&&physics!=null&&physics.systemIndex!=selected)initPhysics();
                    break;
                case "TRACK":trackingSelected=!trackingSelected;break;
                default:
                    if(id.startsWith("PANEL:")) {
                        int chosen=Integer.parseInt(id.substring(6));
                        panel=panel==chosen?0:chosen;
                    } else if(id.startsWith("RESEARCH:")) {
                        notice=WebCivGame.command("research",id.substring(9));
                    } else if(id.startsWith("RIVAL:")) {
                        rivalId=Integer.parseInt(id.substring(6));
                    } else if(id.equals("DIP:back")) {
                        rivalId=-1;
                    } else if(id.startsWith("DIP:")) {
                        notice=WebCivGame.command("diplomacy",rivalId+","+id.substring(4));
                    } else notice="Action is not yet available.";
            }
            return id;
        }
        if(panel!=0&&screen==GAME&&x>=panelX&&x<=panelX+panelW&&
            y>=panelY&&y<=panelY+panelH)return "PANEL_BACKGROUND";
        if(screen==GAME&&WebCivGame.galaxy!=null&&!galaxyMap){
            Galaxy.StarSys s=currentSystem();
            if(s!=null){
                float cx=(float)(width*.5-camX*systemZoom),cy=(float)(height*.5-camY*systemZoom);
                float scale=(float)systemZoom;
                float best=u(34)*u(34);int closest=-1;
                if(physics!=null&&physics.systemIndex==s.index){
                    for(WebOrbitalPhysics.Body p:physics.bodies){
                        if(p.planet<0||p.moon>=0)continue;
                        float dx=cx+(float)p.x*scale-x;
                        float dy=cy+(float)p.y*scale-y;
                        float distance=dx*dx+dy*dy;
                        if(distance<best){best=distance;closest=p.planet;}
                    }
                }
                if(closest>=0){
                    if(closest==focusedPlanet)trackingSelected=!trackingSelected;
                    else{focusedPlanet=closest;trackingSelected=true;}
                }else trackingSelected=false;
                return "PLANET";
            }
        }
        if(screen==GAME&&WebCivGame.galaxy!=null&&galaxyMap) {
            Galaxy g=WebCivGame.galaxy;
            float scale=(Math.min(width,height)*.42f)/(1000f*(float)g.scale)*zoom;
            float cx=width*.5f+panX,cy=height*.5f+panY;
            float best=u(22)*u(22);selected=-1;
            for(Galaxy.StarSys s:g.systems){
                float dx=cx+(float)s.x*scale-x,dy=cy+(float)s.y*scale-y,dist=dx*dx+dy*dy;
                if(dist<best){best=dist;selected=s.index;}
            }
            focusedPlanet=-1;
            trackingSelected=false;
            return "SELECT";
        }
        return "";
    }
    static void pan(float x,float y){if(screen==GAME){
        if(galaxyMap){panX+=x;panY+=y;}
        else{camX-=x/systemZoom;camY-=y/systemZoom;trackingSelected=false;}
    }}
    static void zoom(float change){if(screen==GAME&&Float.isFinite(change)&&change>0){
        if(galaxyMap)zoom=(float)Math.max(.4,Math.min(15,zoom*change));
        else systemZoom=Math.max(.02,Math.min(300,systemZoom*change));
    }}
    static void simulate(float seconds){
        if(screen!=GAME||WebCivGame.civ==null||paused)return;
        if(!Float.isFinite(seconds)||seconds<=0)return;
        // Native SimView: eco = speed()*0.16 per 60 Hz frame, then
        // CivView.tick: days=eco/SimView.DAY (9.6). This gives precisely
        // CIV_SPEEDS[speedIdx] civilization days per real second.
        double days=Math.min(.3,seconds)*CIV_SPEEDS[speedIdx];
        simDays+=days;
        advancePhysicsFrame(Math.min(.3,seconds));
        pendingCivDays+=days;
        // Native CivView accumulates 0.02 days for economy updates and
        // runs Rivals/Logistics exactly at crossed day boundaries.
        if(pendingCivDays>=.02){
            WebCivGame.command("advance",Double.toString(pendingCivDays));
            pendingCivDays=0;
        }
    }
    static void name(String value){
        if(value!=null&&!value.trim().isEmpty()&&value.length()<=60&&value.indexOf('|')<0)
            galaxyName=value.trim();
    }
    static String exportPhysics(){
        if(physics==null||WebCivGame.civ==null||currentSystem()==null)
            throw new IllegalStateException("Start a physical star system before saving.");
        return physics.save(currentSystem(),WebCivGame.civ.day);
    }
    static boolean importPhysics(String save){
        if(WebCivGame.civ==null||currentSystem()==null)return false;
        WebOrbitalPhysics restored=WebOrbitalPhysics.restore(
            currentSystem(),WebCivGame.civ.day,save);
        if(restored==null)return false;
        physics=restored;
        simDays=WebCivGame.civ.day;
        pendingCivDays=0;
        return true;
    }
    static void loaded(){screen=GAME;selected=WebCivGame.civ==null?-1:WebCivGame.civ.homeSys;zoom=1f;panX=panY=0;panel=0;galaxyMap=false;focusedPlanet=-1;paused=false;speedIdx=3;simDays=WebCivGame.civ==null?0:WebCivGame.civ.day;pendingCivDays=0;focusHomeWorld();initPhysics();}
    static void back(){if(screen==GAME&&panel!=0)panel=0;else if(screen==GAME&&galaxyMap){galaxyMap=false;panX=panY=0;}else {screen=TITLE;panel=0;}}
    private WebNativeScreen(){}
}

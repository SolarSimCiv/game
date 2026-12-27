package net.notaglitch.SolarSim;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import java.util.Locale;

/**
 * Dedicated research atlas. This is a view on the existing Civ.Tech graph:
 * it never changes technology IDs, prerequisites, costs or serialized saves.
 * Six technology families radiate from Planetary Age along forked galaxy-like research routes.
 */
final class TechTreeMap {
    static final int NODE = 52000, ATLAS = 51008, CENTER = 51000, RECOMMENDED = 51001,
            DOCTRINES = 51002, RESET = 51003, ZOOM_IN = 51004, ZOOM_OUT = 51005,
            RESEARCH = 51006, CLOSE = 51007;
    static final int MOD_NODE=60000, MOD_RESEARCH=51009, MOD_FOCUS=51010;
    private java.util.List<net.notaglitch.solarsim.api.registry.TechDef> modNodes=java.util.List.of();
    private float[] modX=new float[0],modY=new float[0];
    private net.notaglitch.solarsim.api.ModId selectedMod;
    private float ringExtent;
    /** how far the atlas reaches from its middle, sideways and up: a dwarf galaxy may stick out on one side only */
    private float extentX,extentY;
    private boolean laidOutTall;
    private java.util.List<Dwarf> dwarfs=java.util.List.of();
    /** the dwarf galaxy each mod technology is in, or null for those that circle the game's galaxy */
    private Dwarf[] dwarfOf=new Dwarf[0];
    private float[] modLit=new float[0];

    /** A mod's own small galaxy beside the game's: the same light, stars and lanes, with fewer arms. */
    private static final class Dwarf {
        static final int STARS=420;
        final net.notaglitch.solarsim.api.registry.ResearchGalaxyDef def;
        float x,y,reach;
        int arms;
        /** the one technology everything here starts from, which sits in the middle, or -1 */
        int heart=-1;
        final float[] starX=new float[STARS],starY=new float[STARS],starSize=new float[STARS];
        final int[] starColor=new int[STARS],starNode=new int[STARS];
        final boolean[] starClear=new boolean[STARS];
        Bitmap glow;
        Dwarf(net.notaglitch.solarsim.api.registry.ResearchGalaxyDef def){this.def=def;}
        /** a dwarf winds up nearer its middle than the big galaxy does */
        static double wind(double r){return 0.9*Math.log1p(r/260);}
        double arm(int k,double r){return k*Math.PI*2/arms+twist(r/SPREAD)+wind(r);}
    }
    /** in a dwarf galaxy: how far out its arms begin, how far apart their rows are, and the technologies in a row */
    private static final float ARM_START=250,ARM_STEP=205,ARM_GAP=190;
    /** the technology each one in a dwarf galaxy hangs on, or -1 */
    int[] modParent=new int[0];
    boolean isModNode(int id){if(ages.open())return ages.isNode(id);return id>=MOD_NODE&&id<MOD_NODE+modNodes.size();}
    private int modIndex(net.notaglitch.solarsim.api.ModId id){
        if(id==null)return -1;
        for(int i=0;i<modNodes.size();i++)if(id.equals(modNodes.get(i).id()))return i;
        return -1;
    }
    private net.notaglitch.solarsim.api.registry.TechDef modSelected(){
        int i=modIndex(selectedMod);return i>=0?modNodes.get(i):null;
    }
    private void layoutMods(){
        var defs=ModGameplay.techs(view.civ);
        defs.removeIf(t->AgeTree.atlas(t.id().namespace())!=null); // these have a tree of their own
        boolean tall=height-headerH>width;
        boolean same=defs.equals(modNodes)&&modX.length==defs.size()&&ringExtent>=farthestTechnologyRadius&&(tall==laidOutTall||dwarfs.isEmpty());
        for(int i=0;same&&i<defs.size();i++)same=java.util.Objects.equals(dwarfOf[i]==null?null:dwarfOf[i].def,ModGameplay.researchGalaxy(defs.get(i).id().namespace()));
        if(same)return;
        laidOutTall=tall;
        modNodes=defs;modX=new float[defs.size()];modY=new float[defs.size()];ringExtent=farthestTechnologyRadius;
        dwarfOf=new Dwarf[defs.size()];modParent=new int[defs.size()];java.util.Arrays.fill(modParent,-1);modLit=new float[defs.size()];java.util.Arrays.fill(modLit,-1f);
        var galaxies=new java.util.LinkedHashMap<Dwarf,java.util.List<Integer>>();
        var circling=new java.util.ArrayList<Integer>();
        Dwarf last=null;
        for(int i=0;i<defs.size();i++){ // sorted by id, so each mod's are together
            var def=ModGameplay.researchGalaxy(defs.get(i).id().namespace());
            if(def==null){circling.add(i);continue;}
            if(last==null||!last.def.equals(def))galaxies.put(last=new Dwarf(def),new java.util.ArrayList<>());
            dwarfOf[i]=last;galaxies.get(last).add(i);
        }
        float base=farthestTechnologyRadius+170;
        int perRing=Math.max(8,(int)(2*Math.PI*base/150));
        for(int n=0;n<circling.size();n++){
            int i=circling.get(n),ring=n/perRing,j=n%perRing,count=Math.min(perRing,circling.size()-ring*perRing);
            double angle=-Math.PI/2+2*Math.PI*j/count+ring*.24;
            float r=base+ring*150;
            modX[i]=(float)(r*Math.cos(angle));modY[i]=(float)(r*Math.sin(angle));
            ringExtent=Math.max(ringExtent,r+NODE_RADIUS);
        }
        extentX=extentY=ringExtent;
        var placed=new java.util.ArrayList<Dwarf>();
        for(var e:galaxies.entrySet()){
            Dwarf d=e.getKey();
            arrange(d,e.getValue());
            settle(d,placed,tall);
            for(int i:e.getValue()){modX[i]+=d.x;modY[i]+=d.y;}
            placed.add(d);
            extentX=Math.max(extentX,Math.abs(d.x)+d.reach);extentY=Math.max(extentY,Math.abs(d.y)+d.reach);
        }
        dwarfs=placed;
        if(modIndex(selectedMod)<0)selectedMod=null;
    }
    /** Places a mod's technologies in its galaxy, each branch of them out along an arm, and scatters its stars. */
    private void arrange(Dwarf d,java.util.List<Integer> in){
        int all=modNodes.size();
        int[] depth=new int[all],children=new int[all],parent=modParent;
        for(int pass=0;pass<in.size();pass++){ // ends early, and also when technologies need each other
            boolean moved=false;
            for(int i:in)for(var req:modNodes.get(i).prerequisites()){
                int p=modIndex(req);
                if(p<0||p==i||dwarfOf[p]!=d||depth[p]+1<=depth[i]||depth[p]>=in.size())continue;
                depth[i]=depth[p]+1;moved=true;
            }
            if(!moved)break;
        }
        var order=new java.util.ArrayList<>(in);
        order.sort((a,b)->depth[a]!=depth[b]?Integer.compare(depth[a],depth[b]):Integer.compare(a,b));
        var heads=new java.util.ArrayList<Integer>();
        for(int i:order){ // it hangs on the last thing it needs, and of several on the one with the least on it
            for(var req:modNodes.get(i).prerequisites()){
                int p=modIndex(req),q=parent[i];
                if(p<0||dwarfOf[p]!=d||depth[p]>=depth[i])continue;
                if(q<0||depth[p]>depth[q]||depth[p]==depth[q]&&children[p]<children[q])parent[i]=p;
            }
            if(parent[i]<0)heads.add(i);else children[parent[i]]++;
        }
        d.heart=heads.size()==1?heads.get(0):-1;
        if(d.heart>=0){
            heads.clear();
            for(int i:order)if(parent[i]==d.heart)heads.add(i);
        }
        boolean[] head=new boolean[all];
        for(int i:heads)head[i]=true;
        int[] size=new int[all];
        while(true){ // a branch much bigger than the rest is shared out over more arms
            for(int n=order.size()-1;n>=0;n--){
                int i=order.get(n);size[i]=1;
                for(int k:order)if(parent[k]==i&&!head[k])size[i]+=size[k];
            }
            heads.sort((a,b)->size[a]!=size[b]?Integer.compare(size[b],size[a]):Integer.compare(a,b));
            if(heads.isEmpty()||heads.size()>=6)break;
            int cut=-1,at=heads.get(0);
            if(size[at]>Math.max(4,in.size()/(heads.size()+1)))while(at>=0&&cut<0){
                int first=-1;
                for(int k:order)if(parent[k]==at&&!head[k]){
                    if(first<0||size[k]>size[first]){cut=first;first=k;}
                    else if(cut<0||size[k]>size[cut])cut=k;
                }
                at=first;
            }
            if(cut<0||size[cut]<2)break;
            head[cut]=true;heads.add(cut);
        }
        d.arms=Math.max(2,Math.min(6,heads.size()));
        var beside=new java.util.ArrayList<Integer>(); // around the galaxy
        var laid=new java.util.ArrayList<Integer>(); // each after the branch it left
        for(int i:heads)if(parent[i]<0||parent[i]==d.heart){beside.add(i);laid.add(i);}
        for(int n=0;n<laid.size();n++){ // a branch that left another goes on an arm beside it, on either side in turn, the one that left farthest out nearest
            var left=new java.util.ArrayList<Integer>();
            for(int i:heads)if(!laid.contains(i)){
                int up=parent[i];
                while(!head[up])up=parent[up];
                if(up==laid.get(n))left.add(i);
            }
            left.sort((a,b)->depth[a]!=depth[b]?Integer.compare(depth[a],depth[b]):Integer.compare(b,a));
            for(int k=0;k<left.size();k++)beside.add(beside.indexOf(laid.get(n))+((left.size()-k)%2),left.get(k));
            laid.addAll(left);
        }
        heads=beside;
        int[] armOf=new int[all],load=new int[d.arms],place=new int[all];
        for(int i:heads){
            int arm=0;
            for(int k=1;k<d.arms;k++)if(load[k]<load[arm])arm=k;
            armOf[i]=arm;load[arm]+=size[i];
        }
        for(int i:order)if(i!=d.heart&&!head[i])armOf[i]=armOf[parent[i]];
        double[] aside=new double[all];
        float far=NODE_RADIUS;
        for(int turn=0;turn<d.arms;turn++){
            int arm=heads.size()<=6&&turn<laid.size()?heads.indexOf(laid.get(turn)):turn;
            var left=new java.util.ArrayList<Integer>();
            for(int i:order)if(i!=d.heart&&armOf[i]==arm)left.add(i);
            int start=0;
            if(heads.size()<=6&&arm<heads.size()&&parent[heads.get(arm)]>=0&&parent[heads.get(arm)]!=d.heart)start=place[parent[heads.get(arm)]]/4+1;
            for(int row=start;!left.isEmpty();row++){ // what comes from the same technology stays side by side
                left.sort((a,b)->{
                    if(depth[a]!=depth[b])return Integer.compare(depth[a],depth[b]);
                    int pa=parent[a]<0?-1:place[parent[a]],pb=parent[b]<0?-1:place[parent[b]];
                    return pa!=pb?Integer.compare(pa,pb):Integer.compare(a,b);
                });
                double r=ARM_START+row*ARM_STEP;
                int room=(int)Math.max(1,Math.min(3,2*Math.PI*r/d.arms/(ARM_GAP*1.2))),n=1;
                while(n<room&&n<left.size()&&depth[left.get(n)]==depth[left.get(0)])n++;
                for(int k=0;k<n;k++){
                    int i=left.remove(0);
                    double side=(k-(n-1)/2.0)*ARM_GAP;
                    if(n==1)side=parent[i]>=0&&armOf[parent[i]]==arm&&Math.abs(aside[parent[i]])>30?aside[parent[i]]:row%2==0?-28:28;
                    double a=d.arm(arm,r)+side/r;
                    aside[i]=side;
                    place[i]=row*4+k;
                    modX[i]=(float)(Math.cos(a)*r);modY[i]=(float)(Math.sin(a)*r);
                }
                far=Math.max(far,(float)r+NODE_RADIUS);
            }
        }
        d.reach=Math.max(900,far*1.2f+40); // a galaxy even with a technology or two
        java.util.Random stars=new java.util.Random(d.def.id().toString().hashCode());
        for(int s=0;s<Dwarf.STARS;s++){
            double sr=25+(d.reach-25)*Math.min(1,-Math.log(1-stars.nextDouble()*.985)*.32);
            boolean inArm=stars.nextDouble()<.72;
            double a=inArm?d.arm(s%d.arms,sr)+stars.nextGaussian()*(26+.16*sr)/Math.max(sr,40):stars.nextDouble()*Math.PI*2;
            float x=(float)(Math.cos(a)*sr),y=(float)(Math.sin(a)*sr);
            d.starX[s]=x;d.starY[s]=y;
            d.starColor[s]=sr<d.reach*.18?0xFFFFE0B0:inArm?(stars.nextDouble()<.25?0xFFFFFFFF:mix(0xFFB8D0FF,d.def.color(),.35f)):0xFFD8CCE8;
            d.starSize[s]=.5f+(float)Math.pow(stars.nextFloat(),3)*1.6f;
            int near=-1;double best=300;boolean clear=sr>=90;
            for(int i:in){
                double away=Math.hypot(x-modX[i],y-modY[i]);
                if(away<best){best=away;near=i;}
                if(away<NODE_RADIUS+40)clear=false;
                float px=parent[i]<0?0:modX[parent[i]],py=parent[i]<0?0:modY[parent[i]],dx=modX[i]-px,dy=modY[i]-py,len=dx*dx+dy*dy;
                float t=len<1?0:Math.max(0,Math.min(1,((x-px)*dx+(y-py)*dy)/len));
                if(Math.hypot(x-px-t*dx,y-py-t*dy)<24)clear=false;
            }
            d.starNode[s]=near;d.starClear[s]=clear;
        }
    }
    /** Finds a place for a dwarf galaxy outside the game's, beside it on a wide screen and above or below it on a tall one. */
    private void settle(Dwarf d,java.util.List<Dwarf> placed,boolean tall){
        for(float away=ringExtent+110+d.reach;;away+=300)for(int k=0;k<12;k++){
            int step=k/2;
            double a=(tall?-Math.PI/2+.3:-.42)+(k%2)*Math.PI+(step+1)/2*.5*(step%2==0?1:-1);
            d.x=(float)(Math.cos(a)*away);d.y=(float)(Math.sin(a)*away);
            boolean free=true;
            for(Dwarf o:placed)if(Math.hypot(d.x-o.x,d.y-o.y)<d.reach+o.reach+60)free=false;
            if(free)return;
        }
    }
    private float dx(Dwarf d){return width/2+panX+d.x*zoom*density;}
    private float dy(Dwarf d){return height/2+panY+d.y*zoom*density;}

    /** the light and stars of the mods' galaxies, by the same rules as the game's */
    private void drawDwarfSky(Canvas c){
        for(int i=0;i<modNodes.size();i++){
            float to=ModGameplay.unlocked(view.civ,modNodes.get(i).id())?1:0;
            modLit[i]=modLit[i]<0?to:modLit[i]+(to-modLit[i])*.025f;
        }
        Paint p=view.v.paint;
        for(Dwarf d:dwarfs){
            float scale=zoom*density,x=dx(d),y=dy(d),half=d.reach*1.05f*scale;
            float edge=.15f*Math.max(width,height); // a TV shows some of the sky outside the menu's own edges
            if(x+half<-edge||x-half>width+edge||y+half<-edge||y-half>height+edge)continue;
            if(d.glow==null)d.glow=dwarfGlow(d);
            tmpGlow.set(x-half,y-half,x+half,y+half);
            glowPaint.setAlpha((int)(255*Math.max(.3f,Math.min(1f,1.35f-zoom*1.2f))));
            c.drawBitmap(d.glow,null,tmpGlow,glowPaint);
            p.setShader(null);p.setStyle(Paint.Style.FILL);
            for(int s=0;s<Dwarf.STARS;s++){
                float sx=x+d.starX[s]*scale,sy=y+d.starY[s]*scale;
                if(sx<-edge||sx>width+edge||sy<-edge||sy>height+edge)continue;
                float L=d.starNode[s]<0?0:modLit[d.starNode[s]];
                if(zoom>=.3f&&!d.starClear[s]&&L<=.1f)continue;
                int opacity=zoom<.3f?(s%7==0?0xC0:0x70):(s%9==0?0x55:0x30),color=d.starColor[s];
                if(d.starNode[s]>=0){
                    color=mix(grey(color,.7f),color,L);
                    opacity=Math.min(255,(int)(opacity*(.2f+(zoom<.3f?1.6f:3.5f)*L)));
                }
                p.setColor((opacity<<24)|(color&0x00FFFFFF));
                c.drawCircle(sx,sy,d.starSize[s]*density*Math.max(.4f,Math.min(1f,zoom*4f))*(1+.5f*L),p);
            }
        }
    }
    private static Bitmap dwarfGlow(Dwarf d){
        int size=256;
        Bitmap out=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);
        Canvas g=new Canvas(out);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        float o=size/2f,u=o/(d.reach*1.05f);
        int disc=mix(0xFF8C9CFF,d.def.color(),.5f)&0xFFFFFF,gas=mix(0xFF9FB6FF,d.def.color(),.5f)&0xFFFFFF;
        p.setShader(new RadialGradient(o,o,o,new int[]{0x2A000000|disc,0x12000000|disc,0},new float[]{0f,.55f,1f},Shader.TileMode.CLAMP));
        g.drawCircle(o,o,o,p);
        for(int k=0;k<d.arms;k++)for(float r=60;r<d.reach*.95f;r+=20+r*.05f){
            double a=d.arm(k,r);
            float x=o+(float)Math.cos(a)*r*u,y=o+(float)Math.sin(a)*r*u,gr=(45+.16f*r)*u;
            int al=(int)(0x24*(1-r/d.reach)+0x06);
            p.setShader(new RadialGradient(x,y,gr,new int[]{al<<24|gas,al/3<<24|gas,0},new float[]{0f,.5f,1f},Shader.TileMode.CLAMP));
            g.drawCircle(x,y,gr,p);
        }
        float bulge=d.reach*.24f*u;
        p.setShader(new RadialGradient(o,o,bulge,new int[]{0xC0FFF1D2,0x70FFD9A0,0x20FFB870,0},new float[]{0f,.25f,.6f,1f},Shader.TileMode.CLAMP));
        g.drawCircle(o,o,bulge,p);
        return out;
    }
    /** the lane to a technology in a mod's own galaxy: from what it hangs on there, or from the middle */
    private void dwarfLanes(Canvas c,int i){
        Paint p=view.v.paint;
        var t=modNodes.get(i);Dwarf d=dwarfOf[i];
        boolean done=ModGameplay.unlocked(view.civ,t.id());
        int from=modParent[i];
        if(i!=d.heart){
            float ax=from<0?dx(d):mx(from),ay=from<0?dy(d):my(from),angle=laneAngle(ax,ay,mx(i),my(i));
            if(done){
                p.setColor(d.def.color()&0x00FFFFFF|0x30000000);curvedLink(c,ax,ay,mx(i),my(i),angle+.1f,angle-.1f,6);
                p.setColor(d.def.color()&0x00FFFFFF|0xC0000000);curvedLink(c,ax,ay,mx(i),my(i),angle+.1f,angle-.1f,2.2f);
            }else{p.setColor(UNLIT_LANE);curvedLink(c,ax,ay,mx(i),my(i),angle+.1f,angle-.1f,1.6f);}
        }
        if(!t.id().equals(selectedMod))return;
        for(var req:t.prerequisites()){ // what else it needs shows while it is selected, as in the game's galaxy
            int custom=modIndex(req),vanilla=custom<0?vanillaIndex(req.toString()):-1;
            if(custom>=0?custom==from:vanilla<0||!positioned[vanilla])continue;
            float ax=custom>=0?mx(custom):Civ.isAge(vanilla)?width/2+panX:sx(vanilla),ay=custom>=0?my(custom):Civ.isAge(vanilla)?height/2+panY:sy(vanilla),angle=laneAngle(ax,ay,mx(i),my(i));
            p.setColor(done?0x99E3D0FF:0x70B8B0D8);
            if(!done)p.setPathEffect(new android.graphics.DashPathEffect(new float[]{7f*density,6f*density},0f));
            curvedLink(c,ax,ay,mx(i),my(i),angle+.1f,angle-.1f,1.5f);
            p.setPathEffect(null);
        }
    }
    private void dwarfCore(Canvas c,Dwarf d){
        Paint p=view.v.paint;
        float x=dx(d),y=dy(d),r=NODE_RADIUS*zoom*density*.8f;
        if(d.heart<0){
            paint(c,mix(0xFF11182D,d.def.color(),.45f));c.drawCircle(x,y,r,p);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2.5f*Math.max(.6f,zoom)*density);p.setColor(d.def.color());
            c.drawCircle(x,y,r,p);p.setStyle(Paint.Style.FILL);
            if(zoom>.16f)view.v.icons.draw(c,Icons.GALAXY,x,y,r*.75f,0xFFFFF1D2);
        }
        // far out the name goes under the whole galaxy, where nothing is in its way
        if(zoom>=.5f)label(c,d.def.name(),x,d.heart<0?y+r+15*density:y-r*1.25f-9*density,11,0xFFE4E9F9,true);
        else label(c,d.def.name(),x,y+d.reach*zoom*density*.92f+12*density,11,0xFFE4E9F9,true);
    }
    private float mx(int i){return width/2+panX+modX[i]*zoom*density;}
    private float my(int i){return height/2+panY+modY[i]*zoom*density;}
    private int vanillaIndex(String id){
        for(Civ.Tech t:Civ.TECHS)if(ModWatch.techId(t.id).equals(id))return t.id;
        return -1;
    }
    private void drawModNodes(Canvas c,float top,float bottom){
        Paint p=view.v.paint;
        for(int i=0;i<modNodes.size();i++){
            if(dwarfOf[i]!=null){dwarfLanes(c,i);continue;}
            var t=modNodes.get(i);float x=mx(i),y=my(i);boolean connected=false;
            for(var req:t.prerequisites()){
                int custom=modIndex(req),vanilla=custom<0?vanillaIndex(req.toString()):-1;
                if(custom<0&&(vanilla<0||(!positioned[vanilla]&&!Civ.isAge(vanilla))))continue;
                float px=custom>=0?mx(custom):Civ.isAge(vanilla)?width/2+panX:sx(vanilla),
                      py=custom>=0?my(custom):Civ.isAge(vanilla)?height/2+panY:sy(vanilla);
                p.setColor(ModGameplay.unlocked(view.civ,req)?0x99B79CFF:0x55777B9C);
                float angle=laneAngle(px,py,x,y);curvedLink(c,px,py,x,y,angle,angle,2);connected=true;
            }
            if(!connected){
                float px=width/2+panX,py=height/2+panY;
                if(i>0&&modNodes.get(i-1).id().namespace().equals(t.id().namespace())){px=mx(i-1);py=my(i-1);}
                p.setColor(0x55777B9C);float angle=laneAngle(px,py,x,y);curvedLink(c,px,py,x,y,angle,angle,1);
            }
        }
        for(Dwarf d:dwarfs)dwarfCore(c,d);
        float r=NODE_RADIUS*zoom*density;
        for(int i=0;i<modNodes.size();i++){
            var t=modNodes.get(i);float x=mx(i),y=my(i);
            if(x+r<0||x-r>width||y+r<top||y-r>bottom)continue;
            boolean done=ModGameplay.unlocked(view.civ,t.id()),ready=ModGameplay.researchBlock(view.civ,t)==null;
            Dwarf d=dwarfOf[i];
            if(d!=null){
                if(modLit[i]>.02f)techGlow(c,x,y,r*4.5f,d.def.color(),modLit[i]);
                fillCentreOut(c,x,y,r,grey(d.def.color(),ready||done?.62f:.40f),d.def.color(),modLit[i]);
            }else{paint(c,done?0xFF675095:0xFF252D48);c.drawCircle(x,y,r,p);}
            // its own picture fills the bubble, grey until it is unlocked; then the colours spread from the middle
            float lit=modLit[i]<0?0:modLit[i];
            Bitmap plain=lit<.995f?view.techIcon(t.id(),t.iconPath(),false,2*r):null,colored=lit>.005f?view.techIcon(t.id(),t.iconPath(),true,2*r):null;
            RectF bubble=new RectF(x-r,y-r,x+r,y+r);
            drawBubble(c,plain,colored,bubble,lit,null);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth((t.id().equals(selectedMod)?3:2)*Math.max(.6f,zoom)*density);
            p.setColor(done?0xFF6FE1A4:ready?0xFFB8BDC8:d!=null?0x99A0A4AE:0xFF777B9C);c.drawCircle(x,y,r,p);p.setStyle(Paint.Style.FILL);
            if(plain==null&&colored==null)view.v.icons.draw(c,Icons.FLASK,x,y,r*.7f,d==null?0xFFB79CFF:done?0xFF11182D:UNLIT_ICON);
            if(zoom>=.35f){
                view.v.text.setTextSize(11*density);label(c,ellipsize(t.name(),Math.max((d==null?95:140)*density,r*3)),x,y+r+13*density,10,0xFFE4E9F9,true);
                if(d==null&&(i==0||!modNodes.get(i-1).id().namespace().equals(t.id().namespace())))
                    label(c,t.id().namespace().replace('_',' '),x,y-r-8*density,10,0xFFB79CFF,true);
            }
            view.v.btn(MOD_NODE+i,11,0,t.name(),false,x-r,y-r,x+r,y+r);
            shownCount++;
        }
    }
    /** an icon that fills its bubble: the colours spread over the grey one from the middle as lit goes from 0 to 1 */
    private void drawBubble(Canvas c,Bitmap plain,Bitmap colored,RectF bubble,float lit,Paint how){
        if(plain!=null)c.drawBitmap(plain,null,bubble,how);
        if(colored==null)return;
        if(plain!=null){curve.reset();curve.addCircle(bubble.centerX(),bubble.centerY(),bubble.width()/2*(float)Math.sqrt(lit),Path.Direction.CW);c.save();c.clipPath(curve);}
        c.drawBitmap(colored,null,bubble,null);
        if(plain!=null)c.restore();
    }
    private static final int GOLD=0xFFFFD45A;
    /** the technologies the Recommended tab names; looked up again twice a second, as it takes a while */
    private int[] recommended={};
    private int recommendedAt=-1000;
    private boolean isRecommended(int id){
        if(Math.abs(view.v.frame-recommendedAt)>=30){
            recommendedAt=(int)view.v.frame;
            Civ civ=view.civ;
            if(civ.tech[Civ.T_GATE])recommended=new int[0];
            else{
                int path=civ.recommendPath();
                int[] buffs=civ.recommendBuffs(civ.buffsWanted(),path);
                recommended=java.util.Arrays.copyOf(buffs,buffs.length+(path>=0?1:0));
                if(path>=0)recommended[buffs.length]=path;
            }
        }
        for(int r:recommended)if(sameNode(r,id))return true;
        return false;
    }
    private void drawModSelection(Canvas c,float w,float h){
        var t=modSelected();if(t==null)return;
        float m=10*density,left=28*density,top=h-cardH-m,usable=w-56*density;
        tmp.set(m,top,w-m,h-m);paint(c,0xF3131B34);c.drawRoundRect(tmp,14*density,14*density,view.v.paint);
        view.v.text.setTextSize(16*density);labelLeft(c,ellipsize(t.name(),usable),left,top+24*density,16,0xFFFFFFFF,true);
        view.v.text.setTextSize(11*density);String block=ModGameplay.researchBlock(view.civ,t);
        labelLeft(c,ellipsize(t.description(),usable),left,top+43*density,11,0xFFBDCCEB,false);
        labelLeft(c,ellipsize(block==null?Civ.fmt(t.scienceCost())+" science":block,usable),left,top+60*density,11,block==null?0xFF8BE1AF:0xFFFFCB81,true);
        if(!t.prerequisites().isEmpty())labelLeft(c,ellipsize("Requires: "+t.prerequisites().stream().map(ModGameplay::techName).collect(java.util.stream.Collectors.joining(", ")),usable),left,top+77*density,10,0xFFBDCCEB,false);
        if(!t.unlocksCraft().isEmpty())labelLeft(c,ellipsize("Unlocks: "+t.unlocksCraft(),usable),left,top+94*density,10,0xFFBDCCEB,false);
        if(view.canResearchMod(t))button(c,MOD_RESEARCH,"Research",w-170*density,h-53*density,146*density,36*density);
    }
    static final int[] COLORS = {0xFF9F8CFF, 0xFF71CDE9, 0xFFFFC574,
            0xFFFF9269, 0xFF7CDDA2, 0xFFDE9AEF};
    private final CivView view;
    /** what is shown instead of the galaxy before space travel, and for mods with a tree of their own */
    final AgeTree ages;
    private final float[] nx = new float[Civ.TECHS.length];
    private final float[] ny = new float[Civ.TECHS.length];
    private final boolean[] positioned = new boolean[Civ.TECHS.length];
    /** Stable order of visible technology locations along this branch's forks. */
    private final int[] sequence = new int[Civ.TECHS.length];
    private final int[] predecessor = new int[Civ.TECHS.length];
    private final int[] branchCount = new int[Civ.NBRANCH];
    private final Path curve = new Path();
    private final RectF tmp = new RectF();
    private float zoom = 0.85f, panX, panY, lastX, lastY, lastSpan;
    private boolean dragging, pinch;
    private int selected = -1, pressed = -1;
    private float width, height, density;
    /** Height of the fixed header (one row on wide screens, two on phones) and of the open detail card. */
    private float headerH = 55f, cardH = 176f;
    /** Below this width (dp) the header uses two rows so nothing overlaps. */
    static final float ONE_ROW_DP = 760f;
    /** Legend fits beside the title and the buttons only from this width (dp). */
    static final float LEGEND_DP = 1160f;
    /** the Empire / Fleet / Supply / Research / Diplomacy strip under the header's own rows */
    static final float STRIP_H = 42f;
    private int shownCount;
    private int laidOutSpecies = -1;
    private float farthestTechnologyRadius = 172f;
    private float minimumZoom = 0.16f;
    private static final int STARS_PER_SEXTANT = 700;
    private final float[][] starRadius = new float[Civ.NBRANCH][STARS_PER_SEXTANT];
    private final float[][] starAngle = new float[Civ.NBRANCH][STARS_PER_SEXTANT];
    private final float[][] starSize = new float[Civ.NBRANCH][STARS_PER_SEXTANT];
    private final int[][] starColor = new int[Civ.NBRANCH][STARS_PER_SEXTANT];
    /** Stars well away from every node and lane; only these show once zoomed in. */
    private final boolean[][] starClear = new boolean[Civ.NBRANCH][STARS_PER_SEXTANT];
    /** The galaxy's light (disc, arm gas, bulge), drawn once per layout and scaled. */
    private Bitmap glow;
    private float glowExtent;
    private final Paint glowPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    /** How hard the families wind into spiral arms, and how far apart the techs sit. */
    static final double TWIST = 1.2;
    static final float SPREAD = 1.8f;
    /** A tech's upgrades orbit it like moons: upgrade I's orbit, then each next one further out (in node radii). */
    static final float MOON_IN = 1.42f, MOON_STEP = 0.46f, MOON_SIZE = 0.2f;
    /** One circular art slot per branch; art team can supply individual PNGs later. */
    private static final String[] ART_FILES = {
        "tech/spacecraft.png", "tech/stations.png", "tech/orbiters.png",
        "tech/industry.png", "tech/biology.png", "tech/research.png"
    };
    private static final float NODE_RADIUS = 43f;
    TechTreeMap(CivView view) {
        // CivView creates the atlas before assigning its civilization. Species-
        // specific nodes must only be positioned once a Civ actually exists.
        this.view = view;
        ages = new AgeTree(view);
    }

    /**
     * Six research families radiate from Planetary Age as forked hyperlanes,
     * each wound into one arm of a spiral galaxy. Each main trunk sprouts two side branches, with
     * alternating second-level offshoots. These are visual progression lanes;
     * actual prerequisites still appear in the selected technology panel.
     */
    /** c7.1-safe atlas tabs: use the current CivView IDs and standard buttons. */
    private void drawC71TabStrip(Canvas c, float w, float top) {
        int[] shown = CivView.tabsShown();
        java.util.List<ModScreen.Entry> mods = CivView.modTabs();
        int n = shown.length+mods.size();
        if (n==0) return;
        float gap = 5*density, bx = 8*density, tile = (w-16*density-(n-1)*gap)/n;
        for (int i : shown) {
            int id = CivView.C_UTAB+i;
            button(c,id,CivView.TAB_NAME[i],bx,top,tile,34*density);
            bx += tile+gap;
        }
        for (int i=0; i<mods.size(); i++) {
            button(c,SimView.U_MOD_MENU+i,mods.get(i).label(),bx,top,tile,34*density);
            bx += tile+gap;
        }
    }
    /** as much of a text as fits, in bold letters of this size */
    String fitted(String s, float maxWidth, float size) {
        Paint p=view.v.text;
        p.setFakeBoldText(true);p.setTextSize(size*density);
        String out=ellipsize(s,maxWidth);
        p.setFakeBoldText(false);
        return out;
    }
    java.util.List<String> wrapped(String s, float maxWidth, float size, int most) {
        Paint p=view.v.text;
        p.setTextSize(size*density);
        var out=new java.util.ArrayList<String>();
        String line="";
        for (String word : s.split(" ")) {
            String longer=line.isEmpty()?word:line+" "+word;
            if (line.isEmpty()||p.measureText(longer)<=maxWidth||out.size()==most-1) line=longer;
            else { out.add(line); line=word; }
        }
        if(!line.isEmpty())out.add(ellipsize(line,maxWidth));
        return out;
    }
    private String ellipsize(String s,float maxWidth) {
        if (s==null) return "";
        Paint p=view.v.text;
        if(p.measureText(s)<=maxWidth) return s;
        String dots="…";
        while(!s.isEmpty() && p.measureText(s+dots)>maxWidth) s=s.substring(0,s.length()-1);
        return s+dots;
    }
    private void layout() {
        java.util.Arrays.fill(positioned, false);
        java.util.Arrays.fill(predecessor, -1);
        java.util.Arrays.fill(branchCount, 0);
        farthestTechnologyRadius = 172f;
        for (int tier = 0; tier <= Civ.MAX_TIER; tier++) {
            for (Civ.Tech t : Civ.TECHS) {
                if (Civ.isAge(t.id) || t.tier != tier ||
                        t.branch < 0 || t.branch >= Civ.NBRANCH ||
                        t.only >= 0) continue;
                int family = Civ.FAM_OF[t.id];
                if (family >= 0 && Civ.FAM_RANKS[family][0] != t.id) continue;
                place(t, branchCount[t.branch]++);
            }
        }
        // Species technologies follow their family's outer forks, but only
        // for the civilization's species. A species change recalculates the atlas.
        for (int tier = 0; tier <= Civ.MAX_TIER; tier++) {
            for (Civ.Tech t : Civ.TECHS) {
                if (t.only != view.civ.species || t.tier != tier ||
                        t.branch < 0 || t.branch >= Civ.NBRANCH) continue;
                place(t, branchCount[t.branch]++);
            }
        }
        // A deterministic starfield shaped like a disc galaxy: stars thin out
        // exponentially from the core; most ride the arms (wider further out),
        // the rest fill the disc between them. World-space coordinates preserve
        // placement while panning/zooming.
        java.util.Random stars = new java.util.Random(0x51A7BEEF + view.civ.species);
        float farR = farthestTechnologyRadius;
        for(int branch=0;branch<Civ.NBRANCH;branch++) {
            for(int i=0;i<STARS_PER_SEXTANT;i++) {
                double sr = 60f + farR * Math.min(1.12, -Math.log(1 - stars.nextDouble() * 0.985) * 0.30);
                starRadius[branch][i] = (float)sr;
                boolean inArm = stars.nextDouble() < 0.72;
                double off = stars.nextGaussian() * (50 + 0.11 * sr) / Math.max(sr, 60);
                starAngle[branch][i] = (float)(inArm ? branch*Math.PI/3.0 + twist(sr/SPREAD) + off
                        : stars.nextDouble() * Math.PI * 2);
                starColor[branch][i] = sr / farR < 0.18 ? 0xFFFFE0B0 // old yellow stars in the bulge
                        : inArm ? (stars.nextDouble() < 0.25 ? 0xFFFFFFFF : 0xFFB8D0FF) // young blue arms
                        : 0xFFD8CCE8;
                starSize[branch][i] = 0.5f + (float)Math.pow(stars.nextFloat(), 3)*1.6f;
                starTech[branch][i] = nearestTech((float)(Math.cos(starAngle[branch][i]) * sr), (float)(Math.sin(starAngle[branch][i]) * sr));
                starClear[branch][i] = starClearOfNodes(
                        (float)(Math.cos(starAngle[branch][i]) * sr), (float)(Math.sin(starAngle[branch][i]) * sr));
            }
        }
        glow = null; // the galaxy's size may have changed
        for (int age = 1; age <= Civ.MAX_TIER; age++) {
            int id = Civ.AGE_TECH[age];
            nx[id] = ny[id] = 0;
            positioned[id] = true;
        }
    }

    /**
     * Whether a star sits clear of every node (with its moons and label) and
     * every lane. Positions never change after layout, so this runs once per
     * layout instead of for every star on every frame.
     */
    private boolean starClearOfNodes(float worldX, float worldY) {
        if (Math.hypot(worldX, worldY) < 110f) return false;
        float reach = NODE_RADIUS * (MOON_IN + MOON_STEP * 2 + MOON_SIZE) + 40f;
        for (Civ.Tech tech : Civ.TECHS) {
            if (Civ.isAge(tech.id) || !positioned[tech.id]) continue;
            int family = Civ.FAM_OF[tech.id];
            if (family >= 0 && Civ.FAM_RANKS[family][0] != tech.id) continue;
            if (Math.hypot(worldX - nx[tech.id], worldY - ny[tech.id]) < reach) return false;
            int parent = predecessor[tech.id];
            float x1 = parent < 0 ? 0 : nx[parent], y1 = parent < 0 ? 0 : ny[parent];
            float dx = nx[tech.id] - x1, dy = ny[tech.id] - y1;
            float length2 = dx*dx + dy*dy;
            if (length2 > 1) {
                float t = Math.max(0f, Math.min(1f, ((worldX-x1)*dx + (worldY-y1)*dy) / length2));
                if (Math.hypot(worldX - (x1 + t*dx), worldY - (y1 + t*dy)) < 24f) return false;
            }
        }
        return true;
    }

    /** How far a tech's outermost moon reaches, in node radii (1 when it has no levels). */
    static float moonReach(int techId) {
        int family = Civ.FAM_OF[techId];
        if (family < 0 || Civ.FAM_RANKS[family].length < 2) return 1f;
        int moons = Civ.FAM_RANKS[family].length - 1; // level 1 is the planet itself; the upgrades are its moons
        return MOON_IN + MOON_STEP * (moons - 1) + MOON_SIZE;
    }

    /** Spiral winding at a given radius: none inside the first ring, logarithmic beyond. */
    static double twist(double r) { return r <= 172 ? 0 : TWIST * Math.log(r / 172.0); }

    /** Earlier index of this branch's visual parent, or -1 for START. */
    static int parentStep(int index) {
        if (index <= 0) return -1;
        int slot = index % 4, group = index / 4;
        if (slot == 0) return index - 4;
        if (slot == 1 || slot == 2) return index - slot;
        return (group & 1) == 0 ? index - 2 : index - 1;
    }

    /** Deterministic node positions within one 60-degree family sector. */
    static float[] branchPoint(int branch, int index) {
        int group = index / 4, slot = index % 4;
        float forward = 172f + group * 310f;
        float wave = (float)Math.sin((group + 1) * 0.78 +
                branch * 0.83) * 16f;
        float radial = forward + (slot == 0 ? 0f : slot == 3 ? 275f : 150f);
        float lateral;
        switch (slot) {
            case 1: lateral = 118f + wave * 0.6f; break;
            case 2: lateral = -118f + wave * 0.6f; break;
            case 3: lateral = ((group & 1) == 0 ? 157f : -157f)
                    + wave * 0.7f; break;
            default: lateral = wave; break;
        }
        double bearing = branch * (Math.PI * 2.0 / Civ.NBRANCH);
        float ca = (float)Math.cos(bearing), sa = (float)Math.sin(bearing);
        float x = radial * ca - lateral * sa, y = radial * sa + lateral * ca;
        // Wind the family into a galaxy arm (a logarithmic spiral), and spread
        // the techs apart so their orbiting levels have room.
        double tw = twist(Math.hypot(x, y));
        float ct = (float)Math.cos(tw), st = (float)Math.sin(tw);
        return new float[]{(x * ct - y * st) * SPREAD, (x * st + y * ct) * SPREAD};
    }

    private void place(Civ.Tech t, int index) {
        int branch = t.branch;
        int parentIndex = parentStep(index);
        int previous = -1;
        if (parentIndex >= 0) {
            for (Civ.Tech other : Civ.TECHS) {
                if (other.branch == branch && positioned[other.id] &&
                        !Civ.isAge(other.id) &&
                        sequence[other.id] == parentIndex) {
                    previous = other.id;
                    break;
                }
            }
        }
        float[] xy = branchPoint(branch, index);
        float x = xy[0], y = xy[1];
        farthestTechnologyRadius = Math.max(farthestTechnologyRadius,
                (float)Math.hypot(x,y) + NODE_RADIUS);
        int family = Civ.FAM_OF[t.id];
        if (family >= 0) {
            for (int id : Civ.FAM_RANKS[family]) {
                nx[id] = x;
                ny[id] = y;
                positioned[id] = true;
                predecessor[id] = previous;
                sequence[id] = index;
            }
        } else {
            nx[t.id] = x;
            ny[t.id] = y;
            positioned[t.id] = true;
            predecessor[t.id] = previous;
            sequence[t.id] = index;
        }
    }

    private void curvedLink(Canvas c, float ax, float ay, float bx, float by,
                            float angleA, float angleB, float thickness) {
        float distance = (float)Math.hypot(bx-ax, by-ay);
        float handle = Math.min(distance * 0.38f, 130.0f * density * zoom);
        float x1 = ax + (float)Math.cos(angleA)*handle;
        float y1 = ay + (float)Math.sin(angleA)*handle;
        float x2 = bx - (float)Math.cos(angleB)*handle;
        float y2 = by - (float)Math.sin(angleB)*handle;
        curve.reset();
        curve.moveTo(ax,ay);
        curve.cubicTo(x1,y1,x2,y2,bx,by);
        Paint p=view.v.paint;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1.1f*density, thickness*zoom*density));
        c.drawPath(curve,p);
        p.setStyle(Paint.Style.FILL);
    }

    private float laneAngle(float ax, float ay, float bx, float by) {
        return (float)Math.atan2(by-ay, bx-ax);
    }

    /** Fit the farthest nodes inside the available canvas, with ~12% border. */
    private float calculateMinZoom(float w,float h,float dp) {
        float least = Math.max(172f, farthestTechnologyRadius);
        float fit = Math.min(w/2f / Math.max(least, extentX), (h-headerH-2f*dp)/2f / Math.max(least, extentY));
        return Math.max(0.015f, Math.min(0.85f, fit / (dp*1.12f)));
    }
    void pan(float dx, float dy) {
        if (ages.open()) { ages.pan(dx, dy); return; }
        panX += dx;
        panY += dy;
    }

    /** brings a technology in from the edges, clear of the header and the card below */
    void show(int id) {
        if (ages.open()) { ages.show(id); return; }
        if (id != CENTER && !isModNode(id) && (id < NODE || id >= NODE + Civ.TECHS.length)) return; // a button of the header or the card
        float x = isModNode(id)?mx(id-MOD_NODE):id == CENTER ? width / 2 + panX : sx(id - NODE), y = isModNode(id)?my(id-MOD_NODE):id == CENTER ? height / 2 + panY : sy(id - NODE);
        float low = height * 0.62f, high = headerH + height * 0.12f;
        if (selected >= 0 || selectedMod!=null) low = Math.min(low, height - cardH - 14 * density - NODE_RADIUS * zoom * density);
        if (low < high) low = high = Math.max(headerH + 2 * density, (headerH + height - cardH - 12 * density) / 2); // a small screen: the middle of what the card leaves
        panX += Math.max(0, width * 0.2f - x) - Math.max(0, x - width * 0.8f);
        panY += Math.max(0, high - y) - Math.max(0, y - low);
    }

    // ---- for controllers: the first press on a technology opens its card, the next one starts it ----
    private boolean reveal;

    /** whether the open card is the one this node opens */
    boolean cardOf(int id) {
        if (ages.open()) return ages.cardOf(id);
        return isModNode(id)?modNodes.get(id-MOD_NODE).id().equals(selectedMod):selected >= 0 && (id == CENTER ? Civ.isAge(selected) : id == NODE + selected);
    }

    boolean cardOpen() {
        if (ages.open()) return ages.cardOpen();
        return selected >= 0||selectedMod!=null;
    }

    void closeCard() {
        if (ages.open()) { ages.closeCard(); return; }
        selected = -1;selectedMod=null;
    }

    /** keeps the chosen technology in sight above its card, once the card's height is known */
    void revealSelected() {
        if (ages.open()) { ages.revealSelected(); return; }
        reveal = true;
    }

    boolean canStart() {
        if (ages.open()) return ages.canStart();
        return modSelected()!=null?view.canResearchMod(modSelected()):selected >= 0 && view.civ.canResearch(Civ.TECHS[selected]);
    }

    /** starts the chosen technology, or says what it still needs. Never cancels research under way */
    void start() {
        if (ages.open()) { ages.start(); return; }
        if(modSelected()!=null){if(view.canResearchMod(modSelected()))view.researchMod(modSelected());return;}
        if (selected < 0 || view.civ.tech[selected] || view.civ.slotOf(selected) >= 0) return;
        view.onUi(CivView.C_TECH + selected);
    }

    /** every technology on the atlas, also those off the screen: where the highlight can go */
    void nodes(PadInput pad, java.util.ArrayList<PadInput.Spot> out) {
        if (ages.open()) { ages.nodes(pad, out); return; }
        float r = NODE_RADIUS * zoom * density;
        for (Civ.Tech t : Civ.TECHS) {
            if (Civ.isAge(t.id) || !nodeRepresentative(t)) continue;
            pad.addNode(out, NODE + t.id, sx(t.id), sy(t.id), r);
        }
        for(int i=0;i<modNodes.size();i++)pad.addNode(out,MOD_NODE+i,mx(i),my(i),r);
        pad.addNode(out, CENTER, width / 2 + panX, height / 2 + panY, r);
    }

    void reset() { panX = panY = 0; zoom = 0.85f; selected = -1;selectedMod=null; }
    void zoomAt(float factor, float x, float y) {
        if (ages.open()) { ages.zoomAt(factor, x, y); return; }
        float old = zoom;
        zoom = Math.max(minimumZoom, Math.min(2.3f, old * factor));
        float factorApplied = zoom / old;
        panX = x - width / 2 - (x - width / 2 - panX) * factorApplied;
        panY = y - height / 2 - (y - height / 2 - panY) * factorApplied;
    }
    /** benchmark camera: the whole atlas at 0, close up on one arm at 1 */
    void fly(float k) {
        zoom = (float)(minimumZoom * Math.pow(1.1f / minimumZoom, k));
        double r = farthestTechnologyRadius * 0.5 * k, a = twist(r / SPREAD);
        panX = -(float)(Math.cos(a) * r) * zoom * density;
        panY = -(float)(Math.sin(a) * r) * zoom * density;
    }
    boolean wheel(MotionEvent e) {
        if (e.getActionMasked() != MotionEvent.ACTION_SCROLL) return false;
        zoomAt((float)Math.pow(1.16, e.getAxisValue(MotionEvent.AXIS_VSCROLL)),
                e.getX(), e.getY());
        return true;
    }
    private float sx(int id) { return width / 2 + panX + nx[id] * zoom * density; }
    private float sy(int id) { return height / 2 + panY + ny[id] * zoom * density; }
    // Research lights the atlas up: a tech is grey until researched, its colour spreading from the centre
    // out as the research runs, and the stars nearest it brighten with it. Each star belongs to its nearest tech.
    private final int[][] starTech = new int[Civ.NBRANCH][STARS_PER_SEXTANT];
    private final float[] lit = new float[Civ.TECHS.length];
    private final float[] starLit = new float[Civ.TECHS.length];
    private float starBoost = 1f;
    { java.util.Arrays.fill(lit, -1f); }
    private int nearestTech(float wx, float wy) {
        int best = -1; double bd = 300;
        for (Civ.Tech t : Civ.TECHS) {
            if (Civ.isAge(t.id) || !positioned[t.id]) continue;
            int f = Civ.FAM_OF[t.id];
            if (f >= 0 && Civ.FAM_RANKS[f][0] != t.id) continue;
            double d = Math.hypot(wx - nx[t.id], wy - ny[t.id]);
            if (d < bd) { bd = d; best = t.id; }
        }
        return best;
    }
    /** how far one tech (one level) is researched, 0..1, counting research under way */
    private float progressOf(int id) {
        Civ cv = view.civ;
        if (cv.tech[id]) return 1f;
        int sl = cv.slotOf(id);
        if (sl < 0) return 0f;
        return (float) Math.max(0, Math.min(1, 1 - cv.slotLeft[sl] / Math.max(0.01, cv.myResearchDays(Civ.TECHS[id]))));
    }
    /** eases a tech's light toward its progress, so it fills and its stars brighten over about two seconds */
    private float litOf(int id) {
        float target = progressOf(id);
        if (lit[id] < 0) lit[id] = target;
        else lit[id] += (target - lit[id]) * 0.025f;
        return lit[id];
    }
    static final String[] ROMAN = Civ.ROMAN;
    /** grey disc with the colour spreading from the centre out as L goes 0..1 */
    private void fillCentreOut(Canvas c, float x, float y, float r, int base, int color, float L) {
        Paint p = view.v.paint;
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        if (L >= 0.995f) { p.setColor(color); c.drawCircle(x, y, r, p); return; }
        p.setColor(base); c.drawCircle(x, y, r, p);
        if (L <= 0.005f) return;
        float rr = r * (float) Math.sqrt(L) * 1.12f; // area grows with progress; the soft edge takes the extra 12%
        int solid = color & 0xFFFFFF;
        p.setShader(new android.graphics.RadialGradient(x, y, rr, new int[]{0xFF000000|solid, 0xFF000000|solid, solid}, new float[]{0f, 0.86f, 1f}, android.graphics.Shader.TileMode.CLAMP));
        c.drawCircle(x, y, Math.min(r, rr), p);
        p.setShader(null);
    }
    private final java.util.HashMap<Integer, android.graphics.Shader> glowShader = new java.util.HashMap<>();
    /** the soft glow in a tech's colour behind it, once researched: one unit-size gradient per colour, scaled */
    private void techGlow(Canvas c, float x, float y, float r, int color, float L) {
        android.graphics.Shader sh = glowShader.get(color);
        if (sh == null) {
            int rgb = color & 0xFFFFFF;
            sh = new android.graphics.RadialGradient(0, 0, 1, new int[]{0x70000000|rgb, 0x25000000|rgb, rgb}, new float[]{0f, 0.45f, 1f}, android.graphics.Shader.TileMode.CLAMP);
            glowShader.put(color, sh);
        }
        Paint p = view.v.paint;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF000000);
        p.setAlpha((int)(255 * L));
        p.setShader(sh);
        c.save(); c.translate(x, y); c.scale(r, r);
        c.drawCircle(0, 0, 1, p);
        c.restore();
        p.setShader(null);
        p.setAlpha(255);
    }
    static int grey(int c, float k) {
        int l = (int)((((c>>16)&255)*0.3f + ((c>>8)&255)*0.59f + (c&255)*0.11f) * k);
        l = Math.max(0, Math.min(255, l));
        return (c & 0xFF000000) | (l<<16) | (l<<8) | l;
    }
    private void paint(Canvas canvas, int color) {
        view.v.paint.setShader(null);
        view.v.paint.setStyle(Paint.Style.FILL);
        view.v.paint.setColor(color);
    }
    /** the grey a technology wears until it is researched */
    static final int UNLIT_ICON = 0xFF1A1E28, UNLIT_LANE = 0x38808898;

    /** researched, for the atlas: a family counts once any of its levels is done */
    private boolean lit(Civ.Tech t) {
        int family = Civ.FAM_OF[t.id];
        if (family >= 0) for (int rank : Civ.FAM_RANKS[family]) if (view.civ.tech[rank]) return true;
        return view.civ.tech[t.id];
    }

    static int mix(int a, int b, float f) {
        f = Math.max(0f, Math.min(1f, f));
        int r = 0;
        for (int sh = 0; sh < 32; sh += 8) {
            int ca = (a >>> sh) & 0xFF, cb = (b >>> sh) & 0xFF;
            r |= (Math.round(ca + (cb - ca) * f) & 0xFF) << sh;
        }
        return r;
    }


    private void label(Canvas c, String text, float x, float y, float size, int color, boolean bold) {
        Paint p = view.v.text;
        p.setShader(null);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(size * density);
        p.setFakeBoldText(bold);
        p.setColor(color);
        c.drawText(text, x, y, p);
        p.setFakeBoldText(false);
    }
    /** bottom of the atlas header: toasts start below it, clear of the tech details card */
    float headerH() { return headerH; }
    void button(Canvas c, int id, String title, float x, float y, float w, float h) {
        view.v.btn(id, 11, 0, title, false, x, y, x + w, y + h);
        // Draw compact text buttons directly; the generic style-11 button is
        // icon-only and made +/-/Close illegible on the research atlas.
        tmp.set(x, y, x + w, y + h);
        paint(c, 0xFF202B47);
        c.drawRoundRect(tmp, 8*density, 8*density, view.v.paint);
        view.v.paint.setStyle(Paint.Style.STROKE);
        view.v.paint.setStrokeWidth(1*density);
        view.v.paint.setColor(0xFF52648F);
        c.drawRoundRect(tmp, 8*density, 8*density, view.v.paint);
        view.v.paint.setStyle(Paint.Style.FILL);
        // +/- read large; words share one size, shrunk only if the button is too narrow
        float size=12;
        if(title.length()<=1) size=17;
        else {
            Paint tp=view.v.text; tp.setFakeBoldText(true); tp.setTextSize(12*density);
            float tw=tp.measureText(title); tp.setFakeBoldText(false);
            if(tw>w-12*density) size=Math.max(8,12*(w-12*density)/tw);
        }
        label(c, title, x+w/2, y+h/2+size*0.35f*density, size, 0xFFE5EBFF, true);
    }
    /** A family has one node, representing its next unfinished visible tier. */
    private boolean nodeRepresentative(Civ.Tech tech) {
        if (!positioned[tech.id] || !view.civ.techShown(tech)) return false;
        int family=Civ.FAM_OF[tech.id];
        if (family < 0) return true;
        int representative=-1;
        for (int rank : Civ.FAM_RANKS[family]) {
            Civ.Tech candidate=Civ.TECHS[rank];
            if (!view.civ.techShown(candidate)) continue;
            representative=rank;
            if (!view.civ.tech[rank]) break;
        }
        return tech.id==representative;
    }

    /** a tech or the same upgrade family (the Atlas shows a family as one node) */
    private static boolean sameNode(int a,int b) {
        return a==b || (Civ.FAM_OF[a]>=0 && Civ.FAM_OF[a]==Civ.FAM_OF[b]);
    }

    /** whether a tech's node is one step from the selected one: what it needs, or what needs it */
    private boolean linkedToSelected(int id) {
        if (selected<0 || selected>=Civ.TECHS.length || sameNode(id,selected)) return false;
        if (predecessor[selected]>=0 && sameNode(predecessor[selected],id)) return true;
        if (predecessor[id]>=0 && sameNode(predecessor[id],selected)) return true;
        for (int r : view.civ.reqOf(Civ.TECHS[selected])) if (r>=0 && sameNode(r,id)) return true;
        for (int r : view.civ.reqOf(Civ.TECHS[id])) if (r>=0 && sameNode(r,selected)) return true;
        return false;
    }

    /**
     * Names are independent of icon geometry. Hide labels at wide zoom (except the
     * selected tech and its neighbours) and
     * reject placements that overlap another circle or accepted label.
     * Full names remain in the selection panel at any zoom.
     */
    private void drawNodeLabels(Canvas c,float top,float bottom) {
        if (zoom < 0.66f && selected < 0) return;
        java.util.ArrayList<RectF> accepted=new java.util.ArrayList<>();
        // Placement order is priority: the selected tech first, then the techs its
        // highlighted links lead to, then the rest. Zoomed out, only those first two
        // are named, so the selection's links say where they go.
        int[] order=new int[Civ.TECHS.length];
        int n=0;
        boolean[] queued=new boolean[Civ.TECHS.length];
        if (selected>=0 && selected<Civ.TECHS.length) { order[n++]=selected; queued[selected]=true; }
        int named=n;
        if (selected>=0 && selected<Civ.TECHS.length) {
            for (Civ.Tech other : Civ.TECHS)
                if (!queued[other.id] && linkedToSelected(other.id)) { order[n++]=other.id; queued[other.id]=true; }
            named=n;
        }
        for (Civ.Tech other : Civ.TECHS) if (!queued[other.id]) order[n++]=other.id;
        for (int k=0;k<n;k++) {
            Civ.Tech tech=Civ.TECHS[order[k]];
            if (Civ.isAge(tech.id) || !nodeRepresentative(tech)) continue;
            if (zoom < 0.66f && k >= named) continue;
            float x=sx(tech.id),y=sy(tech.id);
            float radius=NODE_RADIUS*zoom*density;
            if(x+radius<0 || x-radius>width || y+radius<top || y-radius>bottom) continue;
            Paint labelPaint=view.v.text;
            float size=Math.max(7.6f,10.8f*zoom)*density;
            labelPaint.setTextSize(size);
            labelPaint.setFakeBoldText(true);
            String raw=view.civ.techLabel(tech);
            if (Civ.FAM_OF[tech.id] >= 0) raw = Civ.FAM_NAME[Civ.FAM_OF[tech.id]]; // the moons show the upgrades
            if(raw==null || raw.isEmpty()) continue;
            float maxW=Math.min(146f*zoom*density,170f*density);
            String text=raw;
            while(text.length()>3 && labelPaint.measureText(text)>maxW)
                text=text.substring(0,text.length()-2)+"…";
            float tw=labelPaint.measureText(text);
            labelPaint.setFakeBoldText(false);
            float pad=3f*density;
            float textHeight=size*1.35f;
            // Clear of this tech's own orbiting levels.
            float outer=radius*moonReach(tech.id)+3f*density;
            float[] baselines={y+outer+textHeight,
                               y-outer-pad};
            for(float baseline:baselines) {
                RectF bounds=new RectF(x-tw/2-pad,baseline-textHeight,
                        x+tw/2+pad,baseline+pad);
                if(bounds.left<3*density || bounds.right>width-3*density ||
                        bounds.top<top+2*density || bounds.bottom>bottom-2*density)
                    continue;
                boolean collision=false;
                for(RectF placed:accepted) {
                    if(bounds.left<placed.right && bounds.right>placed.left &&
                            bounds.top<placed.bottom && bounds.bottom>placed.top) {
                        collision=true;break;
                    }
                }
                if(collision) continue;
                for(Civ.Tech other:Civ.TECHS) {
                    // its own circle is already cleared by the placement (outer); testing it
                    // again put the name exactly on the edge, so rounding dropped some names
                    if(other.id==tech.id || Civ.isAge(other.id)|| !nodeRepresentative(other))continue;
                    float ox=sx(other.id),oy=sy(other.id);
                    float nearestX=Math.max(bounds.left,Math.min(ox,bounds.right));
                    float nearestY=Math.max(bounds.top,Math.min(oy,bounds.bottom));
                    float clearance=(NODE_RADIUS*zoom*moonReach(other.id)+3f)*density;
                    if(Math.hypot(ox-nearestX,oy-nearestY)<clearance) {
                        collision=true;break;
                    }
                }
                float cx=width/2+panX, cy=height/2+panY;
                float nearCenterX=Math.max(bounds.left,Math.min(cx,bounds.right));
                float nearCenterY=Math.max(bounds.top,Math.min(cy,bounds.bottom));
                if(Math.hypot(cx-nearCenterX,cy-nearCenterY)<(52f*zoom+5f)*density)
                    collision=true;
                if(collision)continue;
                label(c,text,x,baseline,size/density,
                        lit(tech)?0xFFE8F2FF:0xFF8C92A2,true);
                accepted.add(bounds);
                break;
            }
        }
    }

    void draw(Canvas c, float w, float h) {
        width=w; height=h; density=view.v.dp;
        if (ages.open()) {
            ages.draw(c,w,h,this);
            headerH=ages.headerH(); // messages start below it
            cardH=ages.cardH();
            return;
        }
        // one row (title + controls) or two on phones, then the panel tab strip
        headerH=(w>=ONE_ROW_DP*density?55:100)*density+STRIP_H*density;
        if(selected<0) cardH=0;
        if (view.civ == null) {
            c.drawColor(0xFF060A1A);
            return;
        }
        if (laidOutSpecies != view.civ.species) {
            layout();
            laidOutSpecies = view.civ.species;
        }
        layoutMods();
        if(selectedMod!=null)cardH=Math.min(150*density,h-headerH-16*density);
        minimumZoom = calculateMinZoom(w,h,density);
        if (zoom < minimumZoom) zoom = minimumZoom;
        if (reveal) {
            reveal = false;
            if(selectedMod!=null)show(MOD_NODE+modIndex(selectedMod));
            else if (selected >= 0) {
                measureCard(w, h);
                show(Civ.isAge(selected) ? CENTER : NODE + selected);
            }
        }
        Paint p=view.v.paint;
        paint(c,0xFF060A1A); c.drawColor(0xFF060A1A);
        // Render the decorative sky in physical pixels, then return to the
        // safe viewport for atlas nodes, headers and other controls.
        for (Civ.Tech t : Civ.TECHS) if (!Civ.isAge(t.id)) starLit[t.id] = litOf(t.id);
        c.save();
        view.v.consoleUndoHudTransform(c);
        drawDecorativeSky(c,w,h);
        c.restore();
        c.save();
        // Research is spatial content, not fixed HUD chrome. Let nodes and
        // lanes scroll under the screen edges; header and detail cards paint over it.
        float scale=view.v.consoleHudScale();
        float left=-view.v.consoleHudOffsetX()/scale;
        float right=(view.v.getWidth()-view.v.consoleHudOffsetX())/scale;
        float top=-view.v.consoleHudOffsetY()/scale;
        float bottom=(view.v.getHeight()-view.v.consoleHudOffsetY())/scale;
        c.clipRect(left,top,right,bottom);
        for (Civ.Tech t : Civ.TECHS) if (!Civ.isAge(t.id)) starLit[t.id] = litOf(t.id); // every level, moons included
        drawDwarfSky(c);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1*density);
        p.setColor(0x132F7AFF);
        float cx=w/2+panX, cy=h/2+panY;
        for(int rad=220;rad<=1200;rad+=220)
            c.drawCircle(cx,cy,rad*zoom*density,p);
        p.setStyle(Paint.Style.FILL);
        // Branch titles are persistent legend labels rather than objects at
        // the center of the atlas; that avoids collisions with START and the
        // first forked nodes at every zoom level.
        for(int branch=0;branch<Civ.NBRANCH;branch++) {
            p.setColor(COLORS[branch]);
            float markerRadius=Math.max(2.5f,3.5f*zoom)*density;
            float startAngle=(float)(branch*Math.PI*2/Civ.NBRANCH);
            float bx=cx+(float)Math.cos(startAngle)*112*zoom*density;
            float by=cy+(float)Math.sin(startAngle)*112*zoom*density;
            c.drawCircle(bx,by,markerRadius,p);
        }
        // Draw one hyperlane-like route per visible technology. The real
        // prerequisites are highlighted separately when a node is selected.
        for (Civ.Tech t : Civ.TECHS) {
            if (!positioned[t.id] || Civ.isAge(t.id) ||
                    !view.civ.techShown(t)) continue;
            int family=Civ.FAM_OF[t.id];
            if (family >= 0) {
                boolean firstVisible=true;
                for (int rank : Civ.FAM_RANKS[family]) {
                    if (rank == t.id) break;
                    if (view.civ.techShown(Civ.TECHS[rank])) {
                        firstVisible=false; break;
                    }
                }
                if (!firstVisible) continue;
            }
            int parent=predecessor[t.id];
            float ax=parent>=0?sx(parent):cx;
            float ay=parent>=0?sy(parent):cy;
            float bx=sx(t.id),by=sy(t.id);
            if (Math.max(ax,bx)<left || Math.min(ax,bx)>right ||
                    Math.max(ay,by)<top || Math.min(ay,by)>bottom) continue;
            float angle=laneAngle(ax,ay,bx,by);
            if (lit(t)) { // a researched lane glows in its branch's colour
                p.setColor((COLORS[t.branch]&0x00FFFFFF)|0x30000000);
                curvedLink(c,ax,ay,bx,by,angle+0.10f,angle-0.10f,6.0f);
                p.setColor((COLORS[t.branch]&0x00FFFFFF)|0xC0000000);
                curvedLink(c,ax,ay,bx,by,angle+0.10f,angle-0.10f,2.2f);
            } else {
                p.setColor(UNLIT_LANE);
                curvedLink(c,ax,ay,bx,by,angle+0.10f,angle-0.10f,1.6f);
            }
        }
        // A selected technology can have additional real prerequisites in
        // other arms. Don't draw the whole graph by default.
        if (selected>=0 && selected<Civ.TECHS.length &&
                positioned[selected] && view.civ.techShown(Civ.TECHS[selected])) {
            Civ.Tech t=Civ.TECHS[selected];
            for (int req:view.civ.reqOf(t)) {
                if (req<0 || req>=positioned.length ||
                        !positioned[req] || !view.civ.techShown(Civ.TECHS[req]))
                    continue;
                if (req==predecessor[selected]) continue;
                int family=Civ.FAM_OF[req];
                int parent=req;
                if (family>=0) {
                    for (int rank:Civ.FAM_RANKS[family])
                        if (view.civ.techShown(Civ.TECHS[rank])) {parent=rank;break;}
                }
                if (parent==selected)continue;
                float angle=laneAngle(sx(parent),sy(parent),sx(selected),sy(selected));
                // Lit only once the selected tech is researched, like the lanes: until then
                // it is a dim dashed "still needed" line, not light running into an unlit tech.
                boolean done=lit(t);
                p.setColor(done ? 0x99E3D0FF : 0x70B8B0D8);
                if (!done) p.setPathEffect(new android.graphics.DashPathEffect(
                        new float[]{7f*density, 6f*density}, 0f));
                curvedLink(c,sx(parent),sy(parent),sx(selected),sy(selected),
                        angle+0.10f,angle-0.10f,done ? 1.5f : 1.2f);
                p.setPathEffect(null);
            }
        }
        p.setStyle(Paint.Style.FILL);
        shownCount=0;
        // Nodes use circular hit targets and a distinct inset round art slot.
        // Text is deliberately BELOW the circle, never over future artist assets.
        for (Civ.Tech t : Civ.TECHS) {
            if (Civ.isAge(t.id) || !nodeRepresentative(t)) continue;
            float x = sx(t.id), y = sy(t.id);
            float radius = NODE_RADIUS * zoom * density;
            float hitRadius = radius;
            if (x+radius<left || x-radius>right || y+radius<top || y-radius>bottom) {
                // The tech is off screen, but its outer moons may still show.
                float reach = radius * moonReach(t.id);
                if (!(x+reach<left || x-reach>right || y+reach<top || y-reach>bottom))
                    drawMoons(c, t, x, y, radius, t.only>=0 ? 0xFFFFD47B : COLORS[t.branch]);
                continue;
            }
            boolean done = lit(t);
            boolean busy = view.civ.slotOf(t.id)>=0;
            boolean ready = view.civ.techAvailable(t);
            boolean active = selected==t.id;
            int color = t.only>=0 ? 0xFFFFD47B : COLORS[t.branch];

            // Grey until researched; the colour spreads from the centre out as the research
            // runs, and the tech's patch of sky glows in its colour once it is lit.
            // A family's node stands for its next level, but the planet is level 1: its upgrades are the moons.
            int base = Civ.FAM_OF[t.id] >= 0 ? Civ.FAM_RANKS[Civ.FAM_OF[t.id]][0] : t.id;
            float L = starLit[base];
            if (L > 0.02f) techGlow(c, x, y, radius * 4.5f, color, L);
            // Its own icon fills the bubble. From far away it is only a dot of its branch's colour.
            boolean near = zoom>0.16f;
            Bitmap plain = near && L<0.995f ? view.techIcon(base,false,2*radius) : null;
            Bitmap colored = near && L>0.005f ? view.techIcon(base,true,2*radius) : null;
            boolean pictured = near ? plain!=null || colored!=null : view.hasTechIcon(base);
            if (near && pictured) {
                p.setShader(null);
                p.setColor(0xFF0B0E22);
                float wide = active ? radius*1.14f : radius; // the selected one stands out by its size
                c.drawCircle(x,y,wide*0.97f,p);
                p.setColor(ready || busy || done || L > 0 ? 0xFFFFFFFF : 0xA0FFFFFF); // dim until it can be started
                drawBubble(c,plain,colored,new RectF(x-wide,y-wide,x+wide,y+wide),L,p);
            } else fillCentreOut(c, x, y, radius, grey(color, ready || done || L > 0 ? 0.62f : 0.40f), color, L);
            // The icon has its own ring, so the rim is only for technologies without one, and for what is recommended.
            // rim: green once researched, blue while under way, light grey when it can be started
            boolean gold = !done && !busy && isRecommended(t.id);
            if (gold || !pictured) {
                float line = (active || gold ? 3f : 2f)*Math.max(0.6f,zoom)*density;
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(line);
                p.setColor(gold ? GOLD : done ? 0xFF6FE1A4 : busy ? 0xFF75C9F8 : ready ? 0xFFB8BDC8 : 0x99A0A4AE);
                c.drawCircle(x,y,gold && near ? (active && pictured ? radius*1.14f : radius)+line : radius,p);
                p.setStyle(Paint.Style.FILL);
            }

            if (near) {
                if (!pictured) drawBranchPlaceholder(c,t.branch,x,y,radius*0.81f,done ? 0xFF11182D : UNLIT_ICON);
                // Keep the separate corner progress light for active research.
                if (busy && !done) {
                    p.setColor(0xFF75C9F8);
                    c.drawCircle(x+radius*0.73f,y-radius*0.73f,
                            Math.max(2.5f,5f*zoom)*density,p);
                }
            }
            drawMoons(c, t, x, y, radius, color);
            // The generic UI system uses rectangular bounds, but touch() verifies
            // the true circular radius before accepting a node selection.
            view.v.btn(NODE+t.id,11,0,nameOf(t),false,
                    x-hitRadius,y-hitRadius,x+hitRadius,y+hitRadius);
            shownCount++;
        }
        // Planetary Age uses the same full-art circular design as every
        // technology. Its outline follows the same unlocked/completed rule.
        float centerX=cx,centerY=cy;
        float rootRadius=NODE_RADIUS*zoom*density;
        Bitmap planet = view.ownIcon("planetary_age",true,2*rootRadius);
        if (planet!=null) c.drawBitmap(planet,null,new RectF(centerX-rootRadius,centerY-rootRadius,centerX+rootRadius,centerY+rootRadius),null);
        else {
        paint(c,0xFF9475CE); // Planetary research branch surface color.
        c.drawCircle(centerX,centerY,rootRadius,p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2.5f*Math.max(0.6f,zoom)*density);
        // Planetary Age is the starting, completed milestone.
        p.setColor(0xFF6FE1A4);
        c.drawCircle(centerX,centerY,rootRadius,p);
        p.setStyle(Paint.Style.FILL);
        drawPlanetPlaceholder(c,centerX,centerY,rootRadius*0.81f);
        }
        if (zoom >= 0.66f) label(c,Civ.ERA_NAMES[0],centerX,centerY+rootRadius+
                17f*zoom*density,Math.max(7.8f,10.8f*zoom),
                0xFFE4E9F9,true);
        view.v.btn(CENTER,11,0,"Research eras",false,
                centerX-rootRadius,centerY-rootRadius,
                centerX+rootRadius,centerY+rootRadius);
        drawNodeLabels(c,top,bottom);
        drawModNodes(c,top,bottom);
        c.restore();
        paint(c,0xF0101527);
        view.v.drawFullWidthHeader(c,headerH,p);
        boolean oneRow=w>=ONE_ROW_DP*density;
        // Title and hint are left-aligned and get their own space: on phones the
        // header takes two rows (title + Close, then the controls) so no button
        // ever sits on the title, and Recommended / Doctrines stay reachable.
        labelLeft(c,"TECHNOLOGY ATLAS",16*density,25*density,18,0xFFFFFFFF,true);
        labelLeft(c,"Drag to pan / Pinch or scroll to zoom",16*density,44*density,10,0xFF9EABD0,false);
        button(c,CLOSE,"Close",w-84*density,7*density,76*density,39*density);
        if(oneRow) {
            button(c,RESET,"Center",w-169*density,7*density,79*density,39*density);
            button(c,ZOOM_IN,"+",w-227*density,7*density,52*density,39*density);
            button(c,ZOOM_OUT,"-",w-285*density,7*density,52*density,39*density);
            button(c,DOCTRINES,"Doctrines",w-383*density,7*density,90*density,39*density);
            button(c,RECOMMENDED,"Recommended",w-510*density,7*density,120*density,39*density);
        } else {
            // second row: widths in proportion 44:44:64:96:72, spread over the screen
            float gap=6*density, x=8*density, y=53*density, bh=39*density;
            float unit=(w-16*density-4*gap)/320f;
            button(c,ZOOM_OUT,"-",x,y,44*unit,bh); x+=44*unit+gap;
            button(c,ZOOM_IN,"+",x,y,44*unit,bh); x+=44*unit+gap;
            button(c,RESET,"Center",x,y,64*unit,bh); x+=64*unit+gap;
            button(c,RECOMMENDED,"Recommended",x,y,96*unit,bh); x+=96*unit+gap;
            button(c,DOCTRINES,"Doctrines",x,y,72*unit,bh);
        }
        // Two-row family legend beside the title, only where it has room.
        float legendW=112*density, rowH=20*density;
        float legendLeft=400*density,legendTop=20*density;
        // the panel tab strip, as on every other panel: Research is lit
        drawC71TabStrip(c,w,headerH-STRIP_H*density+2*density);
        if(w>=Math.max(LEGEND_DP,1300f)*density) for(int branch=0;branch<Civ.NBRANCH;branch++) {
            int row=branch/3,col=branch%3;
            float lx=legendLeft+col*legendW,ly=legendTop+row*rowH;
            p.setColor(COLORS[branch]);
            c.drawCircle(lx,ly-3*density,4*density,p);
            Paint legendPaint=view.v.text;
            legendPaint.setTextAlign(Paint.Align.LEFT);
            legendPaint.setTextSize(10*density);
            legendPaint.setColor(0xFFE0E6FA);
            legendPaint.setFakeBoldText(false);
            c.drawText(Civ.BRANCH_NAMES[branch],lx+11*density,ly,legendPaint);
        }
        if(!modNodes.isEmpty())button(c,MOD_FOCUS,"Mod technologies",10*density,headerH+6*density,126*density,28*density);
        {
            float bx=modNodes.isEmpty()?10*density:142*density; int n=0;
            for(String m:AgeTree.beside(view.civ)) {
                String name=AgeTree.atlas(m).name();
                view.v.text.setTextSize(12*density);
                float bw=Math.min(190*density,view.v.text.measureText(name)*1.12f+24*density);
                if(bx+bw>w-8*density) break;
                button(c,AgeTree.OPEN+n++,name,bx,headerH+6*density,bw,28*density);
                bx+=bw+6*density;
            }
        }
        if(selectedMod!=null)drawModSelection(c,w,h);
        else if(selected>=0) drawSelection(c,w,h);
    }

    /**
     * A tech is the planet and its upgrades (levels 2, 3...) orbit it as moons,
     * numbered I, II... from the innermost. Like the tech, a moon is grey until
     * researched, its colour spreading from the centre out while the research
     * runs, with a blue rim while under way and a green one when done. Inner moons
     * go round faster, like real orbits; they move with play time, so they
     * stop while the game is paused.
     */
    private void drawMoons(Canvas c, Civ.Tech t, float x, float y, float radius, int color) {
        int fam = Civ.FAM_OF[t.id];
        if (fam < 0 || Civ.FAM_RANKS[fam].length < 2 || zoom <= 0.10f) return;
        Paint p = view.v.paint;
        int[] ranks = Civ.FAM_RANKS[fam];
        float moon = Math.max(2.2f*density, radius * MOON_SIZE);
        double phase = (t.id * 2.399) % (Math.PI * 2); // each tech's moons start somewhere different
        for (int k = 1; k < ranks.length; k++) { // level 1 is the planet itself; its upgrades are the moons
            int o = k - 1; // orbit number, and the upgrade's numeral
            float orbit = radius * (MOON_IN + MOON_STEP * o);
            boolean done = view.civ.tech[ranks[k]], busy = view.civ.slotOf(ranks[k]) >= 0;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(0.7f, 1.2f*zoom)*density);
            p.setColor(done ? (color & 0x00FFFFFF) | 0x70000000 : UNLIT_LANE); // grey until that level is researched
            c.drawCircle(x, y, orbit, p);
            // Golden-angle starts, so the moons never line up.
            double a = phase + o * 2.39996
                    + view.v.frame * 0.035 * Math.pow(MOON_IN / (MOON_IN + MOON_STEP * o), 1.5);
            float mx = x + (float)Math.cos(a) * orbit, my = y + (float)Math.sin(a) * orbit;
            float ml = starLit[ranks[k]];
            boolean ready = view.civ.techAvailable(Civ.TECHS[ranks[k]]);
            fillCentreOut(c, mx, my, moon, grey(color, ready || done ? 0.55f : 0.32f), color, ml);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(0.8f, 1.4f*zoom)*density);
            p.setColor(done ? 0xFF6FE1A4 : busy ? 0xFF75C9F8 : 0xFF8B91A3);
            c.drawCircle(mx, my, moon, p);
            p.setStyle(Paint.Style.FILL);
            if (zoom > 0.55f) { // the level number on the moon
                Paint tp = view.v.text;
                tp.setTextAlign(Paint.Align.CENTER);
                tp.setTextSize(moon * 1.05f);
                tp.setFakeBoldText(true);
                tp.setColor(ml > 0.5f ? 0xFF11182D : 0xFFE4E8F2);
                tp.setTextSize(moon * (o >= 2 ? 0.9f : 1.05f));
                c.drawText(ROMAN[Math.min(o, ROMAN.length-1)], mx, my + moon * 0.38f, tp);
                tp.setFakeBoldText(false);
            }
        }
    }

    /**
     * The galaxy's light: a soft disc, gas glowing along each arm, and a bright
     * bulge. It is painted once into a bitmap after each layout and then only
     * scaled, since the dozens of gradients behind it are too slow per frame.
     */
    /** The atlas galaxy extends under unsafe screen corners; its controls do not. */
    private void drawDecorativeSky(Canvas c, float w, float h) {
        float scale=view.v.consoleHudScale();
        float cx=view.v.consoleHudOffsetX()+(w/2+panX)*scale;
        float cy=view.v.consoleHudOffsetY()+(h/2+panY)*scale;
        c.save();
        c.translate(cx,cy);
        c.scale(scale,scale);
        drawGalaxyGlow(c,0,0);
        c.restore();
        Paint p=view.v.paint;
        p.setStyle(Paint.Style.FILL);
        for(int branch=0;branch<Civ.NBRANCH;branch++) {
            for(int i=0;i<STARS_PER_SEXTANT;i++) {
                float angle=starAngle[branch][i];
                float r=starRadius[branch][i]*zoom*density;
                float x=cx+(float)Math.cos(angle)*r*scale;
                float y=cy+(float)Math.sin(angle)*r*scale;
                if(x<0||x>view.v.getWidth()||y<0||y>view.v.getHeight()) continue;
                boolean litNear=starTech[branch][i]>=0&&starLit[starTech[branch][i]]>0.1f;
                if(zoom>=0.3f&&!starClear[branch][i]&&!litNear) continue;
                int opacity=zoom<0.3f?(i%7==0?0xC0:0x70):(i%9==0?0x55:0x30);
                int sc=starColor[branch][i];
                if(starTech[branch][i]>=0) {
                    float L=starLit[starTech[branch][i]];
                    sc=mix(grey(sc,0.7f),sc,L);
                    opacity=Math.min(255,(int)(opacity*(0.2f+(zoom<0.3f?1.6f:3.5f)*L)));
                }
                p.setColor((opacity<<24)|(sc&0x00FFFFFF));
                float size=starSize[branch][i]*density*Math.max(0.4f,Math.min(1f,zoom*4f));
                c.drawCircle(x,y,size*scale,p);
            }
        }
    }

    private void drawGalaxyGlow(Canvas c, float cx, float cy) {
        float farR = farthestTechnologyRadius;
        if (glow == null) {
            int size = 512;
            glowExtent = farR * 1.05f;
            glow = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas g = new Canvas(glow);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            float u = size / (2f * glowExtent), o = size / 2f;
            p.setShader(new RadialGradient(o, o, glowExtent * u,
                    new int[]{0x2A8C9CFF, 0x128C7CE0, 0x00000000}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            g.drawCircle(o, o, glowExtent * u, p);
            for (int b = 0; b < Civ.NBRANCH; b++) {
                for (float r = 150; r < farR * 0.98f; r += 28 + r * 0.035f) {
                    double a = b * Math.PI / 3.0 + twist(r / SPREAD);
                    float gx = o + (float)Math.cos(a) * r * u, gy = o + (float)Math.sin(a) * r * u;
                    float gr = (70 + 0.16f * r) * u;
                    int al = (int)(0x22 * (1f - r / farR) + 0x06); // arms fade toward the rim
                    p.setShader(new RadialGradient(gx, gy, gr,
                            new int[]{(al << 24) | 0x9FB6FF, (al / 3 << 24) | 0xB89CFF, 0}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
                    g.drawCircle(gx, gy, gr, p);
                }
            }
            float bulge = farR * 0.20f * u;
            p.setShader(new RadialGradient(o, o, bulge,
                    new int[]{0xC0FFF1D2, 0x70FFD9A0, 0x20FFB870, 0x00000000}, new float[]{0f, 0.25f, 0.6f, 1f}, Shader.TileMode.CLAMP));
            g.drawCircle(o, o, bulge, p);
        }
        float half = glowExtent * zoom * density;
        tmpGlow.set(cx - half, cy - half, cx + half, cy + half);
        // The glow is for seeing the galaxy from afar: it fades as you zoom in,
        // so the close views (the atlas opens on the core) stay a clear dark sky.
        glowPaint.setAlpha((int)(255 * Math.max(0.3f, Math.min(1f, 1.35f - zoom * 1.2f))));
        c.drawBitmap(glow, null, tmpGlow, glowPaint);
    }
    private final RectF tmpGlow = new RectF();

    /**
     * Temporary vector artwork fills each research circle. Future round
     * branch art can be swapped in without changing the interaction geometry.
     */
    private void drawBranchPlaceholder(Canvas c,int branch,float x,float y,float r,int color) {
        Paint p=view.v.paint;
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1.5f*density, r*0.11f));
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(color);
        c.save();
        c.translate(x,y);
        float s=r;
        switch(branch) {
            case 0: { // Spacecraft: rocket with exhaust and fins
                Path hull=new Path();
                hull.moveTo(0,-s);hull.cubicTo(-s*.57f,-s*.46f,-s*.37f,s*.33f,0,s*.42f);
                hull.cubicTo(s*.37f,s*.33f,s*.57f,-s*.46f,0,-s);
                c.drawPath(hull,p);
                c.drawCircle(0,-s*.25f,s*.13f,p);
                c.drawLine(-s*.27f,s*.25f,-s*.6f,s*.58f,p);
                c.drawLine(s*.27f,s*.25f,s*.6f,s*.58f,p);
                c.drawLine(0,s*.52f,0,s*.93f,p);
                break;
            }
            case 1: { // Stations: core plus docking modules and solar panels
                c.drawCircle(0,0,s*.32f,p);
                c.drawLine(-s*.94f,0,-s*.33f,0,p);
                c.drawLine(s*.33f,0,s*.94f,0,p);
                c.drawRect(-s*.87f,-s*.28f,-s*.58f,s*.28f,p);
                c.drawRect(s*.58f,-s*.28f,s*.87f,s*.28f,p);
                c.drawLine(0,-s*.32f,0,-s*.75f,p);
                c.drawCircle(0,-s*.78f,s*.12f,p);
                break;
            }
            case 2: { // Orbiters: satellite dish with wing-like arrays
                c.drawCircle(0,0,s*.25f,p);
                c.drawLine(-s*.26f,0,-s*.85f,0,p);
                c.drawLine(s*.26f,0,s*.85f,0,p);
                c.drawRect(-s*.94f,-s*.26f,-s*.56f,s*.26f,p);
                c.drawRect(s*.56f,-s*.26f,s*.94f,s*.26f,p);
                c.drawLine(0,-s*.25f,0,-s*.68f,p);
                c.drawLine(-s*.29f,-s*.69f,s*.29f,-s*.69f,p);
                break;
            }
            case 3: { // Industry: gear with central bore and eight teeth
                c.drawCircle(0,0,s*.48f,p);
                c.drawCircle(0,0,s*.17f,p);
                for(int i=0;i<8;i++) {
                    double a=i*Math.PI/4;
                    c.drawLine((float)Math.cos(a)*s*.52f,(float)Math.sin(a)*s*.52f,
                            (float)Math.cos(a)*s*.85f,(float)Math.sin(a)*s*.85f,p);
                }
                break;
            }
            case 4: { // Biology: helix and paired genetic rungs
                Path helixA=new Path(),helixB=new Path();
                for(int i=0;i<=24;i++) {
                    float yy=-s+i*s/12f, xx=(float)Math.sin(i*Math.PI/8)*s*.40f;
                    if(i==0){helixA.moveTo(xx,yy);helixB.moveTo(-xx,yy);}
                    else{helixA.lineTo(xx,yy);helixB.lineTo(-xx,yy);}
                    if(i%4==0)c.drawLine(xx,yy,-xx,yy,p);
                }
                c.drawPath(helixA,p);c.drawPath(helixB,p);
                break;
            }
            case 5: { // Research: atom and central nucleus
                c.drawCircle(0,0,s*.13f,p);
                for(int i=0;i<3;i++){
                    c.save();c.rotate(i*60f);
                    tmp.set(-s*.88f,-s*.33f,s*.88f,s*.33f);
                    c.drawOval(tmp,p);
                    c.restore();
                }
                break;
            }
        }
        c.restore();
        p.setStrokeCap(Paint.Cap.BUTT);
        p.setStyle(Paint.Style.FILL);
    }

    /**
     * Clean placeholder globe for Planetary Age. Two filled, rounded continent
     * silhouettes and a single circular coastline are recognizable even when
     * the atlas is zoomed out; no intersecting/cracked-looking contour lines.
     */
    private void drawPlanetPlaceholder(Canvas c,float x,float y,float r) {
        Paint p=view.v.paint;
        p.setShader(null);
        c.save();
        c.translate(x,y);
        // Single solid dark ocean silhouette, separate from the outer green
        // research-completion rim.
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF242448);
        c.drawCircle(0,0,r*0.94f,p);
        // North-west landmass with smoothly rounded edges.
        p.setColor(0xFFE7D8FF);
        Path west=new Path();
        west.moveTo(-r*.74f,-r*.28f);
        west.cubicTo(-r*.78f,-r*.64f,-r*.32f,-r*.80f,-r*.05f,-r*.64f);
        west.cubicTo(r*.21f,-r*.52f,r*.09f,-r*.24f,-r*.13f,-r*.16f);
        west.cubicTo(-r*.32f,-r*.09f,-r*.19f,r*.12f,-r*.32f,r*.29f);
        west.cubicTo(-r*.48f,r*.36f,-r*.66f,r*.04f,-r*.74f,-r*.28f);
        west.close();
        c.drawPath(west,p);
        // South-east continent, visually separate from the first landmass.
        Path east=new Path();
        east.moveTo(r*.42f,-r*.38f);
        east.cubicTo(r*.70f,-r*.30f,r*.77f,-r*.04f,r*.59f,r*.12f);
        east.cubicTo(r*.47f,r*.28f,r*.55f,r*.57f,r*.28f,r*.72f);
        east.cubicTo(r*.02f,r*.76f,-r*.07f,r*.53f,r*.08f,r*.30f);
        east.cubicTo(r*.22f,r*.10f,r*.11f,-r*.27f,r*.42f,-r*.38f);
        east.close();
        c.drawPath(east,p);
        // One smooth border makes it a globe, not a fractured rock.
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1.2f*density,r*.065f));
        p.setColor(0xFFE7D8FF);
        c.drawCircle(0,0,r*.94f,p);
        p.setStyle(Paint.Style.FILL);
        c.restore();
    }

    private String nameOf(Civ.Tech t){return view.civ.techLabel(t);}
    /** User-visible, game-authoritative progress on every research requirement. */
    private static final class Requirement {
        final boolean met;
        final String description;
        Requirement(boolean met,String description) {
            this.met=met;
            this.description=description;
        }
    }

    private java.util.ArrayList<Requirement> requirements(Civ.Tech tech) {
        Civ civ=view.civ;
        java.util.ArrayList<Requirement> all=new java.util.ArrayList<>();
        if(Civ.isAge(tech.id)) {
            int age=tech.tier;
            if(age>0 && age<Civ.AGE_GOALS.length) {
                for(int goal:civ.ageGoals(age))
                    all.add(new Requirement(civ.goals[goal],Civ.GOALS[goal]));
                int count=civ.techsInTier(age-1);
                int needed=civ.ageTechs(age);
                if(needed>0)
                    all.add(new Requirement(count>=needed,
                            Civ.ERA_NAMES[age-1]+" technologies: "+count+" / "+needed));
            }
        } else {
            if(tech.tier>civ.age()) {
                all.add(new Requirement(false,
                        "Reach "+Civ.ERA_NAMES[tech.tier]));
            }
            if(tech.id==Civ.T_AUTOPILOT && VanillaContent.needsGoals(civ,tech.id)) {
                all.add(new Requirement(civ.goals[Civ.G_HOMESETUP],
                        Civ.GOALS[Civ.G_HOMESETUP]));
            }
        }
        for(int dep:civ.reqOf(tech)) {
            all.add(new Requirement(civ.tech[dep],
                    "Research "+view.civ.techLabel(Civ.TECHS[dep])));
        }
        if(!civ.forMe(tech))
            all.add(new Requirement(false,"Not available to your species"));
        if(!civ.tech[tech.id] && civ.slotOf(tech.id)<0) {
            all.add(new Requirement(civ.freeSlot()>=0,"Free research slot"));
            all.add(new Requirement(civ.res[Civ.SCI]>=civ.techSci(tech),
                    String.format(Locale.US,"Science: %s / %s",
                            Civ.fmt(civ.res[Civ.SCI]),Civ.fmt(civ.techSci(tech)))));
            if(VanillaContent.techExotics(civ,tech)>0)
                all.add(new Requirement(civ.res[Civ.EXO]>=VanillaContent.techExotics(civ,tech),
                        String.format(Locale.US,"Exotics: %s / %s",
                                Civ.fmt(civ.res[Civ.EXO]),Civ.fmt(VanillaContent.techExotics(civ,tech)))));
        }
        return all;
    }

    /** the description's lines on the selected technology's card, and from them how tall the card is (cardH) */
    private java.util.ArrayList<String> measureCard(float w,float h) {
        Civ.Tech t=Civ.TECHS[selected];
        // The description wraps onto as many lines as it needs (up to 5) inside
        // the card, rather than being cut at a fixed length or running off its edge.
        float descW=w-56*density;
        view.v.text.setFakeBoldText(false);
        view.v.text.setTextSize(11*density);
        java.util.ArrayList<String> descLines=view.v.wrap(view.civ.techDesc(t),descW);
        if(descLines.size()>5){
            while(descLines.size()>5)descLines.remove(descLines.size()-1);
            descLines.set(4,ellipsize(descLines.get(4)+" …",descW));
        }
        // Give every prerequisite its own checkable line. The card expands
        // upward instead of truncating the list or hiding goals in a toast.
        cardH=Math.min(h-headerH-16*density,
                Math.max(186*density,(126+requirements(t).size()*17)*density+descLines.size()*14*density));
        return descLines;
    }

    private void drawSelection(Canvas c,float w,float h){
        int id=selected;
        if(id<0||id>=Civ.TECHS.length)return;
        Civ.Tech t=Civ.TECHS[id];
        java.util.ArrayList<Requirement> needs=requirements(t);
        boolean done=view.civ.tech[id], active=view.civ.slotOf(id)>=0;
        float margin=10*density;
        float row=17*density;
        float descW=w-2*margin-36*density;
        java.util.ArrayList<String> descLines=measureCard(w,h);
        tmp.set(margin,h-cardH-margin,w-margin,h-margin);
        paint(c,0xF3131B34);
        c.drawRoundRect(tmp,14*density,14*density,view.v.paint);
        view.v.paint.setStyle(Paint.Style.STROKE);
        view.v.paint.setStrokeWidth(1*density);
        view.v.paint.setColor(0xFF5F5A9E);
        c.drawRoundRect(tmp,14*density,14*density,view.v.paint);
        view.v.paint.setStyle(Paint.Style.FILL);
        float left=tmp.left+18*density;
        view.v.text.setTextAlign(Paint.Align.LEFT);
        float titleW=Math.max(180*density,w-260*density);
        view.v.fitText(view.civ.techLabel(t),titleW,18*density);
        view.v.text.setColor(0xFFFFFFFF);
        c.drawText(ellipsize(view.civ.techLabel(t),titleW),left,tmp.top+25*density,view.v.text);
        view.v.text.setTextSize(11*density);
        view.v.text.setColor(0xFFBDCCEB);
        float dy=tmp.top+45*density;
        for(String line:descLines){c.drawText(line,left,dy,view.v.text);dy+=14*density;}

        float y=dy+6*density;
        if(done) {
            labelLeft(c,"Research complete",left,y,11,0xFF78E0AC,true);
            y+=row;
        } else if(active) {
            labelLeft(c,"Research in progress",left,y,11,0xFF78C9FF,true);
            y+=row;
        } else {
            labelLeft(c,"Requirements ("+countMet(needs)+" / "+needs.size()+" met)",
                    left,y,11,0xFFE6E8F8,true);
            y+=row;
        }
        for(Requirement requirement:needs) {
            // Keep a full line-height of breathing room above the action buttons.
            if(y>tmp.bottom-82*density) break;
            view.v.text.setTextSize(10*density);
            labelLeft(c,ellipsize((requirement.met?"[OK] ":"[ ] ")+requirement.description,descW-6*density),
                    left+6*density,y,10,
                    requirement.met?0xFF8BE1AF:0xFFFFCB81,false);
            y+=row;
        }
        String resources="Research slots: "+view.civ.researchSlots()+" / "+Civ.RESEARCH_SLOTS;
        float rightText=w-25*density;
        view.v.text.setTextAlign(Paint.Align.RIGHT);
        view.v.text.setTextSize(10*density);
        view.v.text.setFakeBoldText(false);
        view.v.text.setColor(0xFF9BACD0);
        c.drawText(resources,rightText,tmp.top+25*density,view.v.text);
        view.v.text.setTextAlign(Paint.Align.LEFT);
        float bw=Math.min(230*density,(w-46*density)/2);
        // button() reuses tmp, so take the row's height from the card first
        float by=tmp.bottom-53*density;
        // Disabled/locked research is explained on the card, not a misleading
        // "Check requirements" button that triggers another generic toast.
        if(done)
            button(c,RESEARCH,"Researched",w-24*density-bw,by,bw,42*density);
        else if(active)
            button(c,RESEARCH,"Cancel research",w-24*density-bw,by,bw,42*density);
        else if(view.civ.canResearch(t))
            button(c,RESEARCH,"Start research",w-24*density-bw,by,bw,42*density);
        button(c,RESET,"Center tree",left,by,
                Math.min(150*density,w-24*density-bw-left-8*density),42*density);
    }

    private int countMet(java.util.ArrayList<Requirement> needs) {
        int met=0;
        for(Requirement r:needs) if(r.met)met++;
        return met;
    }

    void labelLeft(Canvas c,String text,float x,float y,float size,
                           int color,boolean bold) {
        Paint p=view.v.text;
        p.setShader(null);
        p.setTextAlign(Paint.Align.LEFT);
        p.setTextSize(size*density);
        p.setFakeBoldText(bold);
        p.setColor(color);
        c.drawText(text,x,y,p);
        p.setFakeBoldText(false);
    }

    void onUi(int id) {
        if(ages.open()){ages.onUi(id);return;}
        if(id>=AgeTree.OPEN&&id<AgeTree.OPEN+AgeTree.MOST){
            var all=AgeTree.beside(view.civ);
            if(id-AgeTree.OPEN<all.size())ages.choose(all.get(id-AgeTree.OPEN));
            return;
        }
        if(isModNode(id)){selected=-1;selectedMod=modNodes.get(id-MOD_NODE).id();return;}
        if(id>=NODE&&id<NODE+Civ.TECHS.length){selectedMod=null;selected=id-NODE;return;}
        switch(id) {
            case MOD_RESEARCH: if(modSelected()!=null&&view.canResearchMod(modSelected()))view.researchMod(modSelected());break;
            case MOD_FOCUS: if(!modNodes.isEmpty()){selected=-1;selectedMod=modNodes.get(0).id();reveal=true;}break;
            case CENTER:
                selectedMod=null;if(view.civ.age()<Civ.MAX_TIER)selected=Civ.AGE_TECH[view.civ.age()+1];
                break;
            case RESET: reset();break;
            case ZOOM_IN: zoomAt(1.35f,width/2,height/2);break;
            case ZOOM_OUT: zoomAt(1/1.35f,width/2,height/2);break;
            case CLOSE: view.overlay=CivView.O_NONE;break;
            case RECOMMENDED:
                view.researchMap=false;view.researchTab=CivView.TAB_REC;view.scroll=0;break;
            case DOCTRINES:
                view.researchMap=false;view.researchTab=Civ.NBRANCH;view.scroll=0;break;
            case RESEARCH:
                if(selected>=0)view.onUi(CivView.C_TECH+selected);
                break;
            default:break;
        }
    }

    int hitCircle(SimView.Btn button,float x,float y) {
        if(button==null || button.id==0) return -1;
        int id=button.id;
        if(ages.open()) return ages.hit(id,x,y)?id:-1;
        // The HUD under the atlas still lists its buttons (Menu, Galaxy, Guide...):
        // the atlas covers them, so only the atlas's own controls take a tap.
        boolean strip=id>=CivView.C_UTAB && id<CivView.C_UTAB+CivView.TAB_C.length
                || id>=SimView.U_MOD_MENU && id<SimView.U_MOD_MENU+SimView.MAX_MOD_MENU;
        if(!strip && !isModNode(id) && (id<CENTER || id>=NODE+Civ.TECHS.length)) return -1;
        if(isModNode(id)&&Math.hypot(x-mx(id-MOD_NODE),y-my(id-MOD_NODE))>NODE_RADIUS*zoom*density)return -1;
        if(id>=NODE && id<NODE+Civ.TECHS.length) {
            int tech=id-NODE;
            float radius=NODE_RADIUS*zoom*density;
            if(Math.hypot(x-sx(tech),y-sy(tech))>radius) return -1;
        }
        if(id==CENTER && Math.hypot(x-(width/2+panX),y-(height/2+panY))>
                NODE_RADIUS*zoom*density) return -1;
        return id;
    }

    boolean touch(MotionEvent e) {
        float x=e.getX(),y=e.getY();
        switch(e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                lastX=x;lastY=y;view.v.downX=x;view.v.downY=y;dragging=false;pinch=false;
                SimView.Btn b=view.v.hitUi(x,y);
                pressed=hitCircle(b,x,y);
                view.v.activeButton=pressed;
                return true;
            }
            case MotionEvent.ACTION_POINTER_DOWN:
                if(e.getPointerCount()>=2) {
                    lastSpan=(float)Math.hypot(e.getX(0)-e.getX(1),e.getY(0)-e.getY(1));
                    pinch=true;dragging=true;pressed=-1;view.v.activeButton=-1;
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if(e.getPointerCount()>=2) {
                    float span=(float)Math.hypot(e.getX(0)-e.getX(1),e.getY(0)-e.getY(1));
                    if(lastSpan>4 && span>4)
                        zoomAt(span/lastSpan,(e.getX(0)+e.getX(1))/2,(e.getY(0)+e.getY(1))/2);
                    lastSpan=span;pinch=true;dragging=true;
                } else if(!pinch) {
                    if(Math.hypot(x-lastX,y-lastY)>1) {
                        if(pressed==-1 || Math.hypot(x-view.v.downX,y-view.v.downY)>8*density) {
                            pan(x-lastX,y-lastY);dragging=true;pressed=-1;
                        }
                    }
                }
                lastX=x;lastY=y;return true;
            case MotionEvent.ACTION_POINTER_UP:
                lastX=x;lastY=y;return true;
            case MotionEvent.ACTION_UP:
                if(!dragging && !pinch) {
                    SimView.Btn b=view.v.hitUi(x,y);
                    int touched=hitCircle(b,x,y);
                    if(touched!=-1 && touched==pressed) view.onUi(touched);
                    else if(touched==-1 && pressed==-1 && y>headerH &&
                            !(cardOpen() && x>=10*density && x<=width-10*density
                                    && y>=height-cardH-10*density && y<=height-10*density)) {
                        // Empty-space tap dismisses the research detail popup,
                        // without leaving the atlas or interfering with gestures.
                        closeCard();
                    }
                }
                pressed=-1;view.v.activeButton=-1;dragging=pinch=false;return true;
            case MotionEvent.ACTION_CANCEL:
                pressed=-1;view.v.activeButton=-1;dragging=pinch=false;return true;
            default:return true;
        }
    }
}

package net.notaglitch.SolarSim;
public class CollideRunner {
  static void run(CollideTest p) throws Exception {
    int oc=Integer.parseInt(System.getenv().getOrDefault("OC","0")); String sx=oc==0?"":oc==1?"_cap":"_miss";
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=true; CivView.collisionsOn=false;
    double np=CivView.NOVA_P, qp=CivView.QUAKE_P, kp=CivView.KILONOVA_P, tp=CivView.TDE_P; CivView.NOVA_P=0; CivView.QUAKE_P=0; CivView.KILONOVA_P=0; CivView.TDE_P=0;
    v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
    CivView c=v.civView; Civ civ=v.civ; Galaxy g=v.galaxy;
    TestKit.fillMats(civ, v.galaxy); // these builds aren't about recipes
    Galaxy.StarSys A=g.systems.get(civ.homeSys), B=null; double bd=1e18;
    java.util.HashSet<Integer> rh=new java.util.HashSet<>(); for (Civ.Rival r: civ.rivals) rh.add(r.homeSys);
    for (int i=0;i<g.base();i++){ Galaxy.StarSys s=g.systems.get(i); if (s==A || rh.contains(s.index) || s.kind>=7) continue; double d=Math.hypot(s.hx-A.hx,s.hy-A.hy); if (d<bd){bd=d;B=s;} }
    // a colony and a rival world in B, to see them go
    Civ.Colony bc=new Civ.Colony(); bc.sys=B.index; bc.body=B.planets.get(0).name; bc.ptype=0; bc.pop=50; civ.colonies.add(bc);
    double homePop=0; for (Civ.Colony col: civ.colonies) if (col.sys==A.index) homePop+=col.pop;
    int lanesBefore=g.laneCount; int kindA=A.kind; double mA=A.m1;
    p.log("OUTCOME "+oc+" kept="+CivView.keptWorlds(A,B)+" capDist="+CivView.captureDist(A)); p.log("A="+A.name+" kind="+Galaxy.KIND_NAMES[A.kind]+" m1="+A.m1+"  B="+B.name+" kind="+Galaxy.KIND_NAMES[B.kind]+" dist="+bd+" lanes="+lanesBefore);
    java.util.HashSet<String> kept0=CivView.keptWorlds(A,B);
    civ.collides.put(B.index, new double[]{A.index, 30, 150, oc}); c.newsQ.clear();
    v.paused=false; v.speedIdx=6; p.fast(3);
    String n0=c.newsQ.isEmpty()?"(none)":c.newsQ.get(0)[0]+": "+c.newsQ.get(0)[1]; p.log("warning news: "+n0); c.newsQ.clear();
    p.log("B drifted from ("+B.hx+","+B.hy+") to ("+B.x+","+B.y+") toward A ("+A.hx+","+A.hy+")");
    v.openGalaxy(); p.frames(2); v.gSel=null; v.gcx=(A.hx+B.hx)/2f; v.gcy=(A.hy+B.hy)/2f; v.gzoom=Math.min(1080,2340)*0.30/Math.max(30,bd); p.frames(3); p.shot("coll_warn_map"+sx); p.log("screen A=("+v.sX(A)+","+v.sY(A)+") B=("+v.sX(B)+","+v.sY(B)+") Bhome=("+v.gsx(v.rX(B.hx,B.hy))+","+v.gsy(v.rY(B.hx,B.hy))+")");
    v.galaxyOpen=false; p.frames(2);
    // run to the crash while watching the home system
    int stars0=0; for (Body b: v.bodies) if (b.star) stars0++;
    int f=0; double popPre=0; while (!c.collApplied.contains(B.index) && f<6000){ popPre=0; for (Civ.Colony col: civ.colonies) if (col.sys==A.index) popPre+=col.pop; p.fast(1); f+=1; }
    int stars1=0; for (Body b: v.bodies) if (b.star) stars1++;
    p.log("crash after "+(f/60.0)+"s: B merged="+B.merged+" into="+B.mergedInto+" lanes "+lanesBefore+"->"+g.laneCount+" A kind "+Galaxy.KIND_NAMES[kindA]+"->"+Galaxy.KIND_NAMES[A.kind]+" m1 "+mA+"->"+A.m1+" stars in view "+stars0+"->"+stars1+" toast="+v.toastText);
    double homePop2=0; for (Civ.Colony col: civ.colonies) if (col.sys==A.index) homePop2+=col.pop;
    boolean bcol=false; for (Civ.Colony col: civ.colonies) if (col.sys==B.index) bcol=true;
    p.log("home pop at start "+homePop+", just before "+popPre+" -> after "+homePop2+" colony in B still there="+bcol+" events="+civ.events);
    String n1=c.newsQ.isEmpty()?"(none)":c.newsQ.get(0)[0]+": "+c.newsQ.get(0)[1]; p.log("crash news: "+n1); c.newsQ.clear();
    v.zoom=Math.min(1080,2340)*0.45/Math.max(200,c.systemEdge()); v.follow=false; Body st=v.anchorBody(); v.camX=st.x; v.camY=st.y;
    for (Body b: v.bodies) if (b.star) p.log("star "+b.name+" alive="+b.alive+" m="+b.m+" r="+b.r+" d="+Math.hypot(b.x-st.x,b.y-st.y)+" plunger="+(b==c.plunger));
    p.log("plunger="+(c.plunger==null?"null":c.plunger.name)+" edge="+c.systemEdge());
    p.frames(1); p.shot(sx+"coll_in_1");
    int g2=0; int starsNow=stars1; while ((oc==0 ? starsNow>stars0 : c.plunger!=null) && g2<4000){ p.fast(10); g2+=10; starsNow=0; for (Body b: v.bodies) if (b.star && b.alive) starsNow++; if (g2==300) p.shot(sx+"coll_in_2"); if (g2%200==0 && c.plunger!=null) p.log("t="+g2+" plunger d="+Math.hypot(c.plunger.x-c.plungeAt.x,c.plunger.y-c.plungeAt.y)+" best="+c.plungeBest); }
    p.log("stars merged in the view after "+(g2/60.0)+"s more: stars="+starsNow+" home alive="+c.find(civ.homeBody).alive);
    p.frames(1); p.shot(sx+"coll_in_3");
    for (Body bd2: v.bodies) if (bd2.star || CivView.keptBody(kept0, bd2.name)) p.log("after: "+bd2.name+" star="+bd2.star+" d="+Math.hypot(bd2.x-st.x,bd2.y-st.y)+" alive="+bd2.alive);
    p.log("A label="+Galaxy.kindLabel(A)+" sStars="+A.sStars.size()+" planets="+A.planets.size()+" B.merged="+B.merged+" bcolony moved="+(civ.colonies.size()>0 && civ.colonies.get(civ.colonies.size()-1).sys==A.index)+" events="+civ.events);
    if (oc==1) { int h=0; while (h<3000){ p.fast(10); h+=10; } int alive=0; for (Body bd2: v.bodies) if (CivView.keptBody(kept0, bd2.name) && bd2.alive) alive++; Body cs=null; for (Body bd2: v.bodies) if (bd2.star && bd2.name.equals(B.name)) cs=bd2;
      for (Body bd2: v.bodies) if (CivView.keptBody(kept0, bd2.name)) p.log("kept "+bd2.name+" d from companion="+(cs==null?-1:Math.hypot(bd2.x-cs.x,bd2.y-cs.y))); p.log("50s later: companion d="+(cs==null?-1:Math.hypot(cs.x-st.x,cs.y-st.y))+" kept bodies alive="+alive+" home alive="+c.find(civ.homeBody).alive); p.frames(1); p.shot("cap_coll_in_4"); }
    if (oc==1 || oc==0) {
      StringBuilder rs=new StringBuilder(); for (SimView.Rogue rg: v.rogues) rs.append(rg.name).append(String.format(" v=%.2f/day; ", Math.hypot(rg.gvx,rg.gvy)*SimView.DAY*v.physMul())); p.log("rogues after encounter: "+v.rogues.size()+" "+rs);
      int ev0=civ.events.size(); c.newsQ.clear();
      int h=0; double gt0=v.galTime; while (h<9000){ p.fast(30); h+=30; if (h%1800==0) { StringBuilder ps=new StringBuilder(); for (SimView.Rogue rg: v.rogues) ps.append(rg.name).append(String.format(" (%.1f,%.1f) ",rg.gx,rg.gy)); p.log("t="+h/60+"s galTime+"+(v.galTime-gt0)+" days="+civ.day+" "+ps); } }
      StringBuilder es=new StringBuilder(); for (int i=ev0;i<civ.events.size();i++) if (civ.events.get(i).contains("ogue")) es.append(civ.events.get(i)).append(" | ");
      p.log("passed="+c.roguePassed+" after "+(h/60)+"s: rogues left="+v.rogues.size()+" rogue events: "+es);
      // aim one straight at home: what happens there
      for (int k=0;k<6;k++){ SimView.Rogue rg=new SimView.Rogue(); rg.name="Testrogue "+k; rg.color=0xFF8888AA; Body pb=new Body(rg.name,0,0,0,0,3,rg.color,false).type(Body.P_ROCKY); rg.line=SimView.bodyLine(pb);
        double ra=SimView.sysRadius(A)/SimView.SYS_SCALE*1.05; double an=k*1.05; rg.gx=A.x+ra*Math.cos(an); rg.gy=A.y+ra*Math.sin(an); rg.gvx=-Math.cos(an)*0.3/(SimView.DAY*v.physMul()); rg.gvy=-Math.sin(an)*0.3/(SimView.DAY*v.physMul()); v.rogues.add(rg); }
      c.newsQ.clear(); ev0=civ.events.size(); double pop0=0; for (Civ.Colony col: civ.colonies) if (col.sys==A.index) pop0+=col.pop;
      for (int t2=0;t2<12;t2++){ p.fast(10); StringBuilder tb=new StringBuilder(); for (Body bd2: v.bodies) if (bd2.name.startsWith("Testrogue")) tb.append(bd2.name).append(String.format(" d=%.0f v=%.2f; ",Math.hypot(bd2.x-st.x,bd2.y-st.y),Math.hypot(bd2.vx-st.vx,bd2.vy-st.vy))); StringBuilder rb=new StringBuilder(); for (SimView.Rogue rg: v.rogues) if (rg.name.startsWith("Test")) rb.append(rg.name).append(' '); p.log("tr"+t2+" parse="+(v.parseBodyLine(SimView.bodyLine(new Body("X",0,0,0,0,3,0xFF8888AA,false).type(Body.P_ROCKY)))!=null)+" arrivalsA="+A.arrivals.size()+" cur==A "+(v.currentSystem==A)+" view: "+tb+" rogues: "+rb+" edge="+SimView.sysRadius(A)); }
      StringBuilder es2=new StringBuilder(); for (int i=ev0;i<civ.events.size();i++) es2.append(civ.events.get(i)).append(" | ");
      double pop1=0; for (Civ.Colony col: civ.colonies) if (col.sys==A.index) pop1+=col.pop;
      int inView=0; for (Body bd2: v.bodies) if (bd2.name.startsWith("Testrogue")) inView++;
      StringBuilder nq=new StringBuilder(); for (String[] n: c.newsQ) nq.append(n[0]).append(": ").append(n[1]).append(" | "); p.log("six rogues into home: news="+nq+" pop "+pop0+" -> "+pop1+" in view="+inView+" rogues left="+v.rogues.size());
      p.frames(1); p.shot(sx+"rogue_home");
      v.openGalaxy(); p.frames(3); p.shot(sx+"rogue_map"); v.galaxyOpen=false; p.frames(2);
    }
    if (oc==2) { double[] q=civ.collides.get(B.index); int h=0; while (q[1]>-CivView.missDays(q)-1 && h<20000){ p.fast(10); h+=10; } p.log("miss done after "+(h/60.0)+"s: B at ("+B.x+","+B.y+") home ("+B.hx+","+B.hy+") dist to A="+Math.hypot(B.x-A.hx,B.y-A.hy)+" busy="+c.collBusy(B.index)+" merged="+B.merged); }
    // save line, and a reload of the galaxy applies it again
    String save=civ.save(); p.log("save has collide line="+save.contains("collide\t"+B.index+"\t"+A.index));
    v.openGalaxy(); p.frames(3); p.shot(sx+"coll_after_map");
    // how often, per galaxy type: expected collisions in 1000 days
    StringBuilder sb=new StringBuilder(); for (int t=0;t<5;t++) sb.append(Galaxy.TYPE_NAMES[t]).append(' ').append(String.format("%.2f",1000*CivView.COLLIDE_P[t])).append(", ");
    p.log("expected per 1000 days: "+sb);
    CivView.NOVA_P=np; CivView.QUAKE_P=qp; CivView.KILONOVA_P=kp; CivView.TDE_P=tp;
  }
}

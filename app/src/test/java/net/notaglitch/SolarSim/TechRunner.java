package net.notaglitch.SolarSim;
public class TechRunner {
  static int fails=0;
  static void check(TechTest p, boolean ok, String what){ p.log((ok?"OK   ":"FAIL ")+what); if(!ok) fails++; }
  /** header controls don't overlap each other, the title, or the HUD's own buttons */
  static void atlasHeaderClear(TechTest p, SimView v, String where) {
    int[] ids={TechTreeMap.CLOSE,TechTreeMap.RESET,TechTreeMap.ZOOM_IN,TechTreeMap.ZOOM_OUT,TechTreeMap.RECOMMENDED,TechTreeMap.DOCTRINES,
        CivView.C_UTAB,CivView.C_UTAB+1,CivView.C_UTAB+2,CivView.C_UTAB+3,CivView.C_UTAB+4};
    android.graphics.Paint tp=new android.graphics.Paint(); tp.setTextSize(18*v.dp); tp.setFakeBoldText(true);
    android.graphics.RectF title=new android.graphics.RectF(16*v.dp,8*v.dp,16*v.dp+tp.measureText("TECHNOLOGY ATLAS"),48*v.dp);
    StringBuilder bad=new StringBuilder();
    for (int i=0;i<ids.length;i++) { SimView.Btn a=p.find(ids[i],null); if (a==null) { bad.append("missing ").append(ids[i]).append(' '); continue; }
      if (android.graphics.RectF.intersects(a.r,title)) bad.append(a.label).append(" on title ");
      for (int j=i+1;j<ids.length;j++) { SimView.Btn b=p.find(ids[j],null); if (b!=null && android.graphics.RectF.intersects(a.r,b.r)) bad.append(a.label).append('/').append(b.label).append(' '); } }
    // HUD buttons hidden under the atlas must not take taps through it
    java.util.ArrayList<float[]> spots=new java.util.ArrayList<>();
    for (int i=0;i<v.uiN;i++) { SimView.Btn x=v.ui.get(i); if (x.id>=51000 || (x.id>=CivView.C_UTAB && x.id<CivView.C_UTAB+5) || x.r.width()<=0) continue;
      SimView.Btn top=v.hitUi(x.r.centerX(),x.r.centerY()); if (top==x) spots.add(new float[]{x.r.centerX(),x.r.centerY(),x.id}); }
    CivView c=v.civView;
    for (float[] s: spots) { p.ev(0,s[0],s[1]); p.ev(1,s[0],s[1]); p.frames(1);
      if (c.overlay!=CivView.O_RESEARCH || !c.researchMap || v.menuOpen || v.galaxyOpen || v.helpOpen) { bad.append("tap through to ").append((int)s[2]).append(' ');
        v.menuOpen=v.galaxyOpen=v.helpOpen=false; c.openOverlay(CivView.O_RESEARCH); p.frames(1); } }
    p.log("ATLAS hidden HUD spots tapped: "+spots.size());
    check(p, bad.length()==0, "Atlas header has nothing overlapping ("+where+") "+bad);
  }
  static void run(TechTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false;
    v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
    CivView c=v.civView; Civ civ=v.civ;
    Civ.Deposits dep=new Civ.Deposits(){ public double[] of(Civ.Colony cc){ return c.deposits(cc.sys,cc.body,cc.ptype);} };
    // ---- families
    p.log("FAMILIES "+Civ.FAM_RANKS.length);
    int inFam=0; for (int f: Civ.FAM_OF) if (f>=0) inFam++;
    check(p, Civ.FAM_RANKS.length>=80 && inFam>=240, "families found: "+Civ.FAM_RANKS.length+" with "+inFam+" ranks");
    int f0=Civ.FAM_OF[Civ.FAM_RANKS[0][0]];
    int shownBefore=0; for (Civ.Tech t: Civ.TECHS) if (civ.techShown(t)) shownBefore++;
    check(p, shownBefore < Civ.TECHS.length-150, "cards shown "+shownBefore+" of "+Civ.TECHS.length);
    int r0=Civ.FAM_RANKS[f0][0], r1=Civ.FAM_RANKS[f0][1];
    check(p, civ.famShown(f0)==r0 && civ.techShown(Civ.TECHS[r0]) && !civ.techShown(Civ.TECHS[r1]), "family "+Civ.FAM_NAME[f0]+" shows level 1 first");
    int tierBefore=civ.techsInTier(Civ.TECHS[r0].tier);
    civ.tech[r0]=true;
    check(p, civ.famShown(f0)==r1 && civ.famLevel(f0)==1, "after level 1 the card moves to level 2 ("+civ.techLabel(Civ.TECHS[r1])+")");
    check(p, civ.techsInTier(Civ.TECHS[r0].tier)==tierBefore+(Civ.isAge(r0)?0:1), "a level counts toward the age");
    civ.tech[r0]=false;
    // ---- impact lines never throw, and say something for most
    int n=0, bad=0, none=0;
    for (Civ.Tech t: Civ.TECHS) { String s=civ.techImpact(t); if (s==null) none++; else if (s.startsWith("!")) bad++; else n++; }
    p.log("IMPACT lines="+n+" noEffectNow="+bad+" none="+none);
    for (int id: new int[]{Civ.T_COMMERCE, Civ.T_HYDRO, Civ.T_AUTOMATION}) p.log("IMPACT "+Civ.TECHS[id].name+": "+civ.techImpact(Civ.TECHS[id]));
    for (Civ.Tech t: Civ.TECHS) if (t.eff==Civ.E_RSPEED) { p.log("IMPACT "+t.name+": "+civ.techImpact(t)); break; }
    for (Civ.Tech t: Civ.TECHS) if (t.eff==Civ.E_LAB) { p.log("IMPACT "+t.name+": "+civ.techImpact(t)); break; }
    check(p, n>100, "most techs give a 'for you now' line");
    // ---- species
    int sp0=civ.species;
    for (int sp=0; sp<Civ.NSPECIES; sp++) {
      civ.species=sp; int mine=0, other=0;
      for (int id: Civ.SPECIES_TECHS[sp]) if (civ.forMe(Civ.TECHS[id])) mine++;
      for (int s2=0;s2<Civ.NSPECIES;s2++) if (s2!=sp) for (int id: Civ.SPECIES_TECHS[s2]) if (civ.forMe(Civ.TECHS[id])) other++;
      check(p, mine==3 && other==0, Civ.SPECIES_NAMES[sp]+": own discoveries 3, others hidden");
      p.log("SPECIES "+Civ.SPECIES_NAMES[sp]+" Domes as '"+civ.techName(Civ.TECHS[Civ.T_DOMES])+"' bio cost x"+civ.branchCost(Civ.TECHS[Civ.T_HYDRO]));
    }
    civ.species=sp0;
    // ---- doctrines
    for (int i=0;i<30;i++) civ.tick(1, dep);
    double cr0=civ.prod[Civ.CR];
    check(p, Doctrine.open(civ, Doctrine.D_GROWTH) && !Doctrine.open(civ, Doctrine.D_DESTINY), "growth open at start, destiny locked");
    check(p, Doctrine.choose(civ, Doctrine.D_GROWTH, Doctrine.GREAT_WORLDS)==null, "first choice is free");
    double cap0=civ.homeColony().cap; civ.tick(1, dep);
    p.log("CAP before "+Civ.fmtPop(cap0)+" after "+Civ.fmtPop(civ.homeColony().cap));
    check(p, civ.homeColony().cap > cap0*1.1, "Great Worlds raises capacity");
    civ.res[Civ.CR]=10000;
    String rb=Doctrine.choose(civ, Doctrine.D_GROWTH, Doctrine.HARMONY);
    p.log("REFORM result "+rb);
    double rep=civ.reputation;
    check(p, rb==null && civ.reformIn>0 && civ.reputation<rep+1e-9 && civ.res[Civ.CR]<10000, "reform costs credits and time");
    check(p, Doctrine.choose(civ, Doctrine.D_GROWTH, Doctrine.MANY_WORLDS)!=null, "second reform waits");
    // economy doctrine (force the age for testing)
    civ.doctrine[Doctrine.D_ECONOMY]=Doctrine.FREE_MARKET; civ.tick(1, dep);
    p.log("CR prod before "+Civ.fmt(cr0)+" with Free Market "+Civ.fmt(civ.prod[Civ.CR]));
    civ.doctrine[Doctrine.D_FOREIGN]=Doctrine.ISOLATION;
    if (!civ.rivals.isEmpty()) { Civ.Rival r=civ.rivals.get(0); r.mood=80; check(p, Diplomacy.tradeBlock(civ, r)!=null, "isolation blocks trade: "+Diplomacy.tradeBlock(civ, r)); }
    civ.doctrine[Doctrine.D_FOREIGN]=-1;
    civ.doctrine[Doctrine.D_MILITARY]=Doctrine.PACIFISM; civ.tech[Civ.T_WARSHIP]=true;
    check(p, War.buildBlock(civ)!=null && War.buildBlock(civ).contains("Pacifism"), "pacifism: no warships");
    civ.doctrine[Doctrine.D_MILITARY]=Doctrine.MILITARISM;
    p.log("SHIP cost militarism "+War.shipCr(civ)+" vs "+War.SHIP_CR);
    // save round trip
    Civ re=Civ.load(civ.save());
    check(p, java.util.Arrays.equals(re.doctrine, civ.doctrine) && Math.abs(re.reformIn-civ.reformIn)<0.01, "doctrines survive a save");
    // ---- c7.1 UI: the former branch tab strip is now the Technology Atlas.
    civ.res[Civ.SCI]=3000;
    c.onUi(CivView.C_RESEARCH); p.frames(2); // Test the Atlas command independent of overlapping HUD hit targets.
    check(p, c.overlay==CivView.O_RESEARCH && c.researchMap,
            "Research opens the galaxy-style Technology Atlas");
    check(p, p.find(TechTreeMap.RECOMMENDED,null)!=null && p.find(TechTreeMap.DOCTRINES,null)!=null,
            "Recommended and Doctrines are reachable from the Atlas on a phone");
    atlasHeaderClear(p, v, "phone");
    p.tap(CivView.C_UTAB+1); p.frames(1);
    check(p, c.overlay==CivView.O_COLONIES, "the Atlas's tab strip moves to Fleet");
    p.tap(CivView.C_UTAB+3); p.frames(1);
    check(p, c.overlay==CivView.O_RESEARCH && c.researchMap, "and Research brings the Atlas back");
    p.shot("tech_atlas");
    // Selecting a technology reveals its research action without changing IDs or saves.
    c.onUi(TechTreeMap.NODE+Civ.T_HYDRO);
    p.frames(2);
    check(p, !civ.canResearch(Civ.TECHS[Civ.T_HYDRO]) &&
            p.find(TechTreeMap.RESEARCH,null)==null,
            "Locked Hydroponics explains prerequisites without a misleading research button");
    // Seed an affordable, unused slot so the positive button state is exercised too.
    java.util.Arrays.fill(civ.slotTech,-1);
    civ.res[Civ.SCI]=100000000; civ.res[Civ.EXO]=100000000;
    // Unlock this technology's normal prerequisites to test its positive action state.
    Civ.Tech hydroReady=Civ.TECHS[Civ.T_HYDRO];
    for(int prerequisite:hydroReady.req) civ.tech[prerequisite]=true;
    for(int age=1;age<=hydroReady.tier;age++) civ.tech[Civ.AGE_TECH[age]]=true;
    civ.tech[hydroReady.id]=false;
    check(p,civ.canResearch(hydroReady),"Hydroponics is researchable with prerequisites, age, resources and a free slot");
    c.onUi(TechTreeMap.NODE+hydroReady.id); p.frames(2);
    check(p,p.find(TechTreeMap.RESEARCH,null)!=null,
          "Researchable Hydroponics exposes a Start research button");    p.shot("tech_hydro_details");
    c.onUi(TechTreeMap.RESET); p.frames(1);
    c.onUi(TechTreeMap.ZOOM_IN); p.frames(1);
    c.onUi(TechTreeMap.ZOOM_OUT); p.frames(1);
    check(p, c.researchMap && c.overlay==CivView.O_RESEARCH,
            "Atlas zoom controls preserve research view");
    c.onUi(TechTreeMap.RECOMMENDED); p.frames(2);
    check(p, !c.researchMap && c.researchTab==CivView.TAB_REC,
            "Recommended opens the legacy recommendation cards");
    p.shot("tech_recommended");
    // Midgame recommendations continue to render after technology and goal progression.
    civ.tech[Civ.T_AGE1]=true; civ.tech[Civ.T_AGE2]=true;
    java.util.Arrays.fill(civ.goals,true);
    c.scroll=0; p.frames(2); p.shot("tech_recommended_mid");
    c.onUi(TechTreeMap.ATLAS); p.frames(2);
    check(p,c.researchMap,"Return to the Atlas from Recommended");
    c.onUi(TechTreeMap.DOCTRINES); p.frames(2);
    check(p,!c.researchMap && c.researchTab==Civ.NBRANCH,
            "Doctrines still open the full doctrine controls");
    p.shot("tech_doctrines");
    c.scroll=900*v.dp; p.frames(2); p.shot("tech_doctrines2");
    // Every vehicle technology still has its specific artwork.
    for (int k=1;k<Civ.KIND_TECH.length;k++)
        if (Civ.KIND_TECH[k]>=0)
            check(p, CivView.techIcon(Civ.TECHS[Civ.KIND_TECH[k]])==-(k+1),
                    Civ.KIND_NAMES[k]+" shows the craft");
    check(p, CivView.techIcon(Civ.TECHS[Civ.T_WARSHIP])==CivView.VEH_WARSHIP,
            "Warships show a warship");
    check(p, CivView.techIcon(Civ.TECHS[Civ.T_AUTOPILOT])==Icons.FOLLOW,
            "Transfer Autopilot shows a guidance crosshair");
    StringBuilder fall=new StringBuilder();
    int[] fb={Icons.ROCKET, Icons.STATION, Icons.ORBIT, Icons.GEAR, Icons.BIO, Icons.FLASK};
    for (Civ.Tech t: Civ.TECHS) {
      int ic=CivView.techIcon(t);
      if(ic>=0 && ic==fb[t.branch])fall.append(t.name).append(", ");
    }
    p.log("ICON fallback: "+fall);
    c.onUi(CivView.C_CLOSE);    p.log("TECHTEST fails="+fails);
    if(fails>0) throw new AssertionError("Technology regression assertions failed: "+fails);
  }
}

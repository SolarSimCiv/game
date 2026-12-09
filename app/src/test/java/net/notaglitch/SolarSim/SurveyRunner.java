package net.notaglitch.SolarSim;
public class SurveyRunner {
  static void run(SurveyTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false;
    v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
    CivView c=v.civView; Civ civ=v.civ; civ.tech[Civ.T_SURVEY]=true;
    Galaxy.StarSys home=v.currentSystem; int cur=home.index;
    StringBuilder sb=new StringBuilder(); for (Galaxy.Planet pl: home.planets) { sb.append(pl.name).append(civ.surveyed.contains(Civ.key(cur,pl.name))?"[S] ":" "); }
    p.log("SV home before: "+sb);
    // a survey satellite parked around the outermost planet (remote-style record, in the current system)
    Galaxy.Planet target=home.planets.get(home.planets.size()-1);
    for (Galaxy.Planet pl: home.planets) if (pl.moons.size()>0 && !pl.name.equals(civ.homeBody)) target=pl;
    Civ.CraftRec k=new Civ.CraftRec(); k.kind=Civ.K_SURVEY; k.sys=cur; k.name="Surveyor 1"; k.host=target.name; k.ref=target.name; k.orbit=true; k.rx=3; k.ry=0; k.rvx=0; k.rvy=Math.sqrt(target.m/3); k.dv=1; civ.crafts.add(k);
    c.surveyTick(0.5);
    sb.setLength(0); for (Galaxy.Planet pl: home.planets) { sb.append(pl.name).append(civ.surveyed.contains(Civ.key(cur,pl.name))?"[S] ":" "); for (Galaxy.Moon m: pl.moons) sb.append(m.name).append(civ.surveyed.contains(Civ.key(cur,m.name))?"[S] ":" "); }
    p.log("SV after reaching orbit around "+target.name+": "+sb+" progress="+c.systemSurveyProgress(cur));
    p.log("SV events: "+civ.events);
    civ.events.clear();
    // remote: another system
    Galaxy.StarSys far=null; for (Galaxy.StarSys s: v.galaxy.systems) if (s.index!=cur && s.planets.size()>=3) { far=s; break; }
    Civ.CraftRec k2=new Civ.CraftRec(); k2.kind=Civ.K_SURVEY; k2.sys=far.index; k2.name="Surveyor 2"; k2.host=far.planets.get(0).name; k2.ref=k2.host; k2.orbit=true; k2.rx=3; k2.ry=0; k2.rvx=0; k2.rvy=0.1; k2.dv=1; civ.crafts.add(k2);
    for (int i=0;i<12;i++) c.surveyTick(1.0);
    p.log("SV events after 12 days: "+civ.events);
    int un=0; for (Galaxy.Planet pl: far.planets) { if (!civ.surveyed.contains(Civ.key(far.index,pl.name))) un++; for (Galaxy.Moon m: pl.moons) if (!civ.surveyed.contains(Civ.key(far.index,m.name))) un++; }
    p.log("SV far unsurveyed left="+un+" homeSystemDone="+c.systemSurveyed(cur)+" farDone="+c.systemSurveyed(far.index));
    // card text
    v.selected=c.find(target.name); p.frames(3); p.shot("survey_card");
    // live: craft frame loop with normal play for a while (integration)
    v.paused=false; for (int i=0;i<200;i++) p.frames(1);
    p.log("SV live frames ok, crafts="+civ.crafts.size());
  }
}

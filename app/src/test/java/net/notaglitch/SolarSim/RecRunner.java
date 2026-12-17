package net.notaglitch.SolarSim;
public class RecRunner {
  static void run(RecTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false;
    v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
    CivView c=v.civView; Civ civ=v.civ;
    civ.res[Civ.SCI]=200; p.tap(CivView.C_RESEARCH); p.tap(TechTreeMap.RECOMMENDED); p.frames(2); p.shot("rec_start"); p.tap(CivView.C_CLOSE);
    StringBuilder seq=new StringBuilder();
    for (int step=0; step<500 && !civ.tech[Civ.T_GATE]; step++) {
      int r=civ.recommendPath();
      int[] b=civ.recommendBuffs(civ.buffsWanted(), r);
      StringBuilder bs=new StringBuilder(); for (int x: b) bs.append(Civ.TECHS[x].name).append("; ");
      if (r<0) {
        String why=civ.pathBlockText();
        p.log("REC blocked ("+Civ.ERA_NAMES[civ.age()]+"): "+why+" | buffs: "+bs);
        if (why==null) { p.log("REC stuck with no reason"); break; }
        // play the game: meet goals, else research the suggested buff
        int a=civ.age()+1; boolean goalMissing=false; for (int g: Civ.AGE_GOALS[a]) if (!civ.goals[g]) { civ.goals[g]=true; goalMissing=true; }
        if (!goalMissing) { if (b.length==0) { p.log("REC no buff to fill tech count"); break; } civ.tech[b[0]]=true; seq.append("+").append(Civ.TECHS[b[0]].name).append(", "); }
        continue;
      }
      if (step==8) { civ.res[Civ.SCI]=500; p.tap(CivView.C_RESEARCH); p.tap(TechTreeMap.RECOMMENDED); p.frames(2); p.shot("rec_mid"); p.tap(CivView.C_CLOSE); }
      p.log("REC next="+Civ.TECHS[r].name+" | buffs: "+bs);
      civ.tech[r]=true; seq.append(Civ.TECHS[r].name).append(", ");
      if (r==Civ.T_AUTOPILOT) {}
      if (step==0 && !civ.goals[Civ.G_HOMESETUP]) civ.goals[Civ.G_HOMESETUP]=true;
    }
    p.log("REC gate="+civ.tech[Civ.T_GATE]+" sequence: "+seq);
    civ.goals[Civ.G_HOMESETUP]=true;
  }
}

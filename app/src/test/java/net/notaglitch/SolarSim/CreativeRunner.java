package net.notaglitch.SolarSim;
public class CreativeRunner { static void run(CreativeTest p) throws Exception {
  SimView v=p.v;
  v.onBack(); p.frames(2); p.log("CR at title screen="+v.screen);
  p.tap(SimView.U_T_NEW); p.tap(SimView.U_T_SANDBOX); p.frames(2); p.log("CR sandbox: civ="+v.civ+" galaxy="+v.galaxy+" civActive="+v.civActive());
  p.tap(SimView.U_GALAXY); p.frames(2); p.log("CR galaxy button -> screen="+v.screen+" creative="+v.createCreative);
  p.shot("80_creative_create");
  v.cSeed=4242; v.cDirty=true; p.tap(519); p.frames(5);
  p.log("CR created: civ="+v.civ+" civActive="+v.civActive()+" galaxy="+(v.galaxy!=null)+" system="+(v.currentSystem==null?null:v.currentSystem.name)+" slot="+v.currentSlot);
  p.shot("81_creative_system");
  { Galaxy.StarSys hs=v.homeSystem(); StringBuilder q=new StringBuilder(); for (Galaxy.Planet pl: hs.planets) q.append(pl.name).append(" t=").append(pl.type).append(" a=").append(String.format("%.0f",pl.a)).append(" moons=").append(pl.moons.size()).append(" tag=").append(pl.tag).append("; ");
    p.log("CR home "+hs.name+" kind="+hs.kind+" sister="+(CivView.sisterOf(hs)!=null)+" :: "+q); p.log("CR gen="+v.galaxy.gen+" specials="+v.galaxy.specialCount); }
  StringBuilder sb=new StringBuilder(); for(int i=0;i<v.uiN;i++) if (v.ui.get(i).label!=null) sb.append(v.ui.get(i).label).append(" | "); p.log("CR buttons: "+sb);
  v.openGalaxy(); p.frames(3); p.shot("82_creative_galaxy"); v.galaxyOpen=false;
  int slot=v.currentSlot; v.saveGame(); v.refreshSlots();
  for (SimView.SlotInfo s: v.slots) p.log("CR slot "+s.id+" "+s.name+" creative="+s.creative);
  v.loadSlot(slot); p.frames(2); p.log("CR reload creative: civ="+v.civ);
  { android.content.SharedPreferences pr=v.prefs(); String[] f=pr.getString("slot."+slot,"").split("\t",-1); f[11]="1"; pr.edit().putString("slot."+slot, String.join("\t",f)).apply(); v.refreshSlots();
    p.log("CR faked old gen="+v.slotById(slot).gen); v.loadSlot(slot); p.frames(2); p.log("CR old save loads as gen="+v.galaxy.gen+" specials="+v.galaxy.specialCount+" homeSister="+(CivView.sisterOf(v.homeSystem())!=null)); v.saveGame(); v.refreshSlots(); p.log("CR saved gen now="+v.slotById(slot).gen); }
  v.screen=3; p.frames(2); p.shot("83_saves");
}}

package net.notaglitch.SolarSim;
public class MatRunner { static void run(MatTest p) throws Exception {
  SimView v=p.v; int fails=0;
  v.onBack(); p.frames(2); p.tap(SimView.U_T_NEW); p.tap(SimView.U_T_SANDBOX); p.frames(5);
  Body sun=null; for (Body b: v.bodies) if (b.star && !b.blackHole) { sun=b; break; }
  p.log("MAT sandbox bodies="+v.bodies.size()+" sun="+(sun==null?null:sun.name));
  // 1) real amounts: shares sum to 1 and tonnes scale with mass
  Body e=null; for (Body b: v.bodies) if ("Earth".equals(b.name)) e=b; if (e==null) for (Body b: v.bodies) if (!b.star) { e=b; break; }
  Materials.Comp ce=Materials.of(e); double s=0; for (double f: ce.frac) s+=f;
  StringBuilder sb=new StringBuilder(); for (Lore.Res r: Materials.chips(e,6)) sb.append(r.name).append(' ').append(r.level()).append("; ");
  p.log("MAT "+e.name+" m="+e.m+" sum="+s+" :: "+sb);
  if (Math.abs(s-1)>1e-9) { fails++; p.log("MATFAIL shares sum "+s); }
  double t0=Materials.tonnes(e,0); e.m*=2; double t1=Materials.tonnes(e,0); e.m/=2;
  if (Math.abs(t1-2*t0)>t0*1e-9) { fails++; p.log("MATFAIL tonnes don't scale with mass"); }
  // 2) a merge keeps every tonne of each material
  Body a=new Body("Ironball",3000,0,0,0,2.0,0xFF8D9DB4,false).type(Body.P_ROCKY); a.seed=11;
  Body b=new Body("Iceball",3010,0,0,0,1.0,0xFFDDEEFF,false).type(Body.P_ICE); b.seed=22;
  v.bodies.add(a); v.bodies.add(b);
  java.util.HashMap<String,Double> before=new java.util.HashMap<>();
  for (Body q: new Body[]{a,b}) { Materials.Comp c=Materials.of(q); for (int i=0;i<c.size();i++) before.merge(c.name.get(i), c.frac.get(i)*q.m*Materials.TONNES, Double::sum); }
  v.collide(a,b);
  Body m=a.alive?a:b; Materials.Comp cm=Materials.of(m); double worst=0;
  for (java.util.Map.Entry<String,Double> en: before.entrySet()) { int i=cm.indexOf(en.getKey()); double after=i<0?0:cm.frac.get(i)*m.m*Materials.TONNES; worst=Math.max(worst, Math.abs(after-en.getValue())/en.getValue()); }
  sb=new StringBuilder(); for (Lore.Res r: Materials.chips(m,8)) sb.append(r.name).append(' ').append(r.level()).append("; ");
  p.log("MAT merged "+m.name+" m="+m.m+" worst drift="+worst+" :: "+sb);
  if (worst>1e-6) { fails++; p.log("MATFAIL merge lost matter"); }
  // 3) blown apart: every fragment is made of the world
  Body lava=new Body("Pyreball",-4000,0,0,0,3.0,0xFFFF6A3C,false).type(Body.P_LAVA); lava.seed=33; v.bodies.add(lava);
  Materials.Comp cl=Materials.of(lava).copy(); int n0=v.bodies.size();
  v.detonate(lava);
  int frags=0; boolean same=true; for (Body q: v.bodies) if (q.debris && q.comp!=null && q.name.equals("Debris") && q.x<-3000) { frags++; if (!q.comp.name.equals(cl.name)) same=false; }
  p.log("MAT detonate: fragments="+frags+" same materials="+same);
  if (frags==0 || !same) { fails++; p.log("MATFAIL fragments lost the world's materials"); }
  // 4) saved and loaded with the scene line
  String line=SimView.bodyLine(m); Body back=SimView.parseBodyLine(line);
  boolean kept=back!=null && back.comp!=null && back.comp.name.equals(cm.name) && Math.abs(back.comp.frac.get(0)-cm.frac.get(0))<1e-9;
  p.log("MAT save/load kept="+kept);
  if (!kept) { fails++; p.log("MATFAIL composition not saved"); }
  // 5) a lava world far from any warmth reads as molten, not frozen
  Body far=new Body("Farpyre",9000,0,0,0,3.0,0xFFFF6A3C,false).type(Body.P_LAVA); far.seed=44; v.bodies.add(far);
  String[] st=v.bodyStats(far); String clim=""; for (String q: st) if (q.contains("Molten")||q.contains("Frozen")||q.contains("Climate")||q.contains("sunlight")) clim=q;
  p.log("MAT far lava: "+String.join(" | ",st));
  if (clim.contains("Frozen") || !clim.contains("Molten")) { fails++; p.log("MATFAIL lava world still frozen"); }
  v.selected=far; v.follow=true; p.frames(3); p.shot("mat_lava_card");
  v.selected=m; p.frames(3); p.shot("mat_merged_card");
  // the classes that replaced metals and fuel: average richness per world type, against the old table
  String[] tn={"rocky","desert","ocean","terran","ice","lava","toxic","gas","icegiant","comet","bio"};
  for (int t=0;t<11;t++){ double[] sum=new double[3]; int n=40;
    for (int k=0;k<n;k++){ double[] r=Materials.richness(Materials.ofWorld(1000+k*7919L, "W"+k, t>=7&&t<=8?20:1.5, t, false)); for(int q=0;q<3;q++) sum[q]+=r[q]/n; }
    p.log(String.format("MATRICH %-9s struct %.2f  volat %.2f  exo %.2f", tn[t], sum[0], sum[1], sum[2])); }
  { Body rock=new Body("Rocky",0,0,0,0,1.5,0,false).type(Body.P_ROCKY); rock.seed=5; Body gas=new Body("Gas",0,0,0,0,20,0,false).type(Body.P_GAS); gas.seed=6;
    double[] r1=Materials.richness(Materials.of(rock)), r2=Materials.richness(Materials.of(gas));
    if (r1[0]<0.8 || r1[1]>0.3 || r2[1]<1.5 || r2[0]>0.2) { fails++; p.log("MATFAIL richness off: rock "+r1[0]+"/"+r1[1]+" gas "+r2[0]+"/"+r2[1]); } }
  p.log("MAT class line: "+Materials.classLine(m));
  p.log("MATTEST fails="+fails);
  if (fails>0) throw new AssertionError("materials fails "+fails);
}}

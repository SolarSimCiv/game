package net.notaglitch.SolarSim;
public class MenuRunner {
  static void drag(MenuTest p, int id, float frac) { SimView v=p.v; p.frames(1); SimView.Btn b=p.find(id,null); float y=b.r.centerY(); float x0=b.r.left+12*v.dp, x1=b.r.right-12*v.dp; float x=x0+(x1-x0)*frac; p.ev(0, b.r.centerX(), y); p.ev(2, x, y); p.ev(1, x, y); p.frames(1); }
  static void run(MenuTest p) throws Exception {
    SimView v=p.v; p.frames(30); p.shot("menu_title");
    p.log("TITLE seed="+TitleGalaxy.seed+" name="+TitleGalaxy.name+" type="+TitleGalaxy.type);
    long[] seeds={4242L, 77001L, 315919L, 600123L, 912345L};
    for (int q=0;q<seeds.length;q++){ TitleGalaxy.roll(seeds[q]); p.frames(3); p.log("ROLL "+seeds[q]+" "+TitleGalaxy.name+" type="+TitleGalaxy.type+" stars="+v.titleArt.g.systems.size()); p.shot("title_seed_"+seeds[q]); }
    p.tap(SimView.U_T_NEW); p.tap(SimView.U_T_SINGLE); p.frames(3);
    p.log("CREATE seed="+v.cSeed+" name="+v.cName+" type="+v.cType+" match="+(v.cSeed==TitleGalaxy.seed && v.cName.equals(TitleGalaxy.name) && v.cType==TitleGalaxy.type)+" previewStars="+v.cPreview.systems.size()+" titleStars="+v.titleArt.g.systems.size());
    p.shot("title_create"); p.tap(SimView.U_S_BACK); p.frames(3);
    p.tap(SimView.U_T_OPTIONS); p.frames(5); p.shot("menu_options");
    p.log("VOL start master="+v.volMaster+" music="+v.volMusic+" sfx="+v.volSfx+" Sfx.level="+Sfx.level+" Music.level="+AmbientMusic.level);
    drag(p, SimView.U_O_VOL_MUSIC, 0.35f); drag(p, SimView.U_O_VOL_SFX, 0f); drag(p, SimView.U_O_VOL_MASTER, 0.6f);
    p.log("VOL after master="+v.volMaster+" music="+v.volMusic+" sfx="+v.volSfx+" Sfx.level="+Sfx.level+" Music.level="+AmbientMusic.level+" musicOn="+v.musicOn+" sfxOn="+v.sfxOn+" prefs="+v.prefs().getInt("opt.vol.music",-1)+"/"+v.prefs().getInt("opt.vol.sfx",-1));
    p.shot("menu_options_set");
    // scroll the options list
    float cx=v.getWidth()/2f; p.ev(0,cx,1800); for (int i=1;i<=10;i++) p.ev(2,cx,1800-i*60); p.ev(1,cx,1200); p.frames(2); p.log("SCROLL "+v.listScroll+" / "+v.listMax); p.shot("menu_options_scrolled");
    v.loadOptions(); p.log("RELOAD master="+v.volMaster+" music="+v.volMusic+" sfx="+v.volSfx);
    p.tap(SimView.U_S_BACK); p.frames(2);
    // with a saved game
    p.tap(SimView.U_T_NEW); p.tap(SimView.U_T_SINGLE); p.tap(519); p.frames(5); v.menuOpen=true; v.toastText.clear(); v.toastTime.clear(); p.frames(3); SimView.Btn sb0=p.find(SimView.U_MENU_SOUND,null); p.shot("menu_ingame");
    p.ev(0,sb0.r.centerX(),sb0.r.centerY()); p.ev(1,sb0.r.centerX(),sb0.r.centerY()); p.frames(2); p.log("MUTE master="+v.volMaster+" sfxOn="+v.sfxOn+" musicOn="+v.musicOn);
    sb0=p.find(SimView.U_MENU_SOUND,null); p.ev(0,sb0.r.centerX(),sb0.r.centerY()); p.ev(1,sb0.r.centerX(),sb0.r.centerY()); p.frames(2); p.log("UNMUTE master="+v.volMaster+" musicOn="+v.musicOn); v.menuOpen=false; p.frames(2); v.saveGame(); v.toTitle(); p.frames(10); p.shot("menu_title_saved");
    StringBuilder sb=new StringBuilder(); for (int i=0;i<v.uiN;i++) sb.append(v.ui.get(i).id).append(':').append(v.ui.get(i).label).append(", "); p.log("TITLE "+sb);
    // --- rotation ---
    v.toTitle(); p.frames(2);
    TitleGalaxy.roll(315919L); // a spiral
    TitleGalaxy.lastNanos=0; TitleGalaxy.angle=0; long ns=1_000_000_000L; TitleGalaxy.turn(ns);
    for (int k=0;k<60;k++){ ns+=16_666_667L; TitleGalaxy.turn(ns);} double a60=TitleGalaxy.angle;
    TitleGalaxy.lastNanos=0; TitleGalaxy.angle=0; ns=1_000_000_000L; TitleGalaxy.turn(ns);
    for (int k=0;k<120;k++){ ns+=8_333_333L; TitleGalaxy.turn(ns);} double a120=TitleGalaxy.angle;
    ns+=30_000_000_000L; double before=TitleGalaxy.angle; TitleGalaxy.turn(ns); double jump=TitleGalaxy.angle-before;
    StringBuilder sp=new StringBuilder();
    for (long sd: new long[]{315919L, 4242L, 77001L, 600123L}) { // spiral, barred, elliptical, ring
      TitleGalaxy.roll(sd); TitleGalaxy.lastNanos=0; TitleGalaxy.angle=0; long n2=1_000_000_000L; TitleGalaxy.turn(n2);
      for (int k=0;k<60;k++){ n2+=16_666_667L; TitleGalaxy.turn(n2);}
      double mapRate=SimView.GAL_SPIN[TitleGalaxy.type]*TitleGalaxy.TURN_RATE;
      sp.append(Galaxy.TYPE_NAMES[TitleGalaxy.type]).append(" title=").append(String.format("%.4f",TitleGalaxy.angle)).append(" map=").append(String.format("%.4f",mapRate)).append(Math.abs(TitleGalaxy.angle-mapRate)<1e-6?" ok":" MISMATCH").append("; ");
    }
    p.log("SPIN "+sp);
    TitleGalaxy.roll(315919L);
    p.log("ROT 1s@60fps="+a60+" 1s@120fps="+a120+" afterPause+="+jump);
    // winding: the generator puts arm stars at angle = twist*r + ..., twist > 0, so angle grows outward
    java.lang.reflect.Field tf=Galaxy.class.getDeclaredField("twist"); tf.setAccessible(true);
    p.frames(1); Galaxy g=v.titleArt.g; double twist=tf.getDouble(g);
    // the way stars move on screen: their screen angle (y down, as the galaxy's own frame) over time
    float W=v.getWidth(), H=v.getHeight(); android.graphics.Bitmap bb=android.graphics.Bitmap.createBitmap(10,10,android.graphics.Bitmap.Config.ARGB_8888);
    double dsum=0; int cnt=0;
    for (Galaxy.StarSys st: g.systems){ double r=Math.hypot(st.x,st.y); if (r<50) continue;
      double th0=Math.atan2(st.y,st.x); // at angle 0 the screen offset is the galaxy position
      float co=(float)Math.cos(-0.3), si=(float)Math.sin(-0.3); double th1=Math.atan2(st.x*si+st.y*co, st.x*co-st.y*si);
      double d=Math.atan2(Math.sin(th1-th0),Math.cos(th1-th0)); dsum+=d; cnt++; }
    p.log("WIND twist="+twist+" (angle grows outward="+(twist>0)+") stars turn by "+(dsum/cnt)+" rad per +0.3 → trailing="+(twist>0 && dsum<0));
    // a rebuilt view (turning the phone) carries on from the same angle
    double keep=TitleGalaxy.angle; v.titleArt=null; p.frames(2); p.log("REBUILD angle "+keep+" -> "+TitleGalaxy.angle);
    // turning shots, a few seconds of real time apart
    TitleGalaxy.angle=0; p.shot("rot_0"); TitleGalaxy.angle=0.6; TitleGalaxy.lastNanos=0; p.shot("rot_1");
    // landscape
    int LW=2340, LH=1080; v.measure(android.view.View.MeasureSpec.makeMeasureSpec(LW,1073741824), android.view.View.MeasureSpec.makeMeasureSpec(LH,1073741824)); v.layout(0,0,LW,LH);
    p.b=android.graphics.Bitmap.createBitmap(LW,LH,android.graphics.Bitmap.Config.ARGB_8888); v.toastText.clear(); v.toastTime.clear(); p.frames(3); p.shot("title_land");
    TitleGalaxy.roll(600123L); p.frames(2); p.shot("title_land_ring");
  }
}

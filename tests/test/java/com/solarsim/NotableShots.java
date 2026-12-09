package com.solarsim;
import org.junit.Test; import org.junit.runner.RunWith; import org.robolectric.Robolectric; import org.robolectric.RobolectricTestRunner; import org.robolectric.annotation.Config; import org.robolectric.annotation.GraphicsMode;
import java.util.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi") @GraphicsMode(GraphicsMode.Mode.NATIVE)
public class NotableShots { @Test public void run() throws Exception {
  MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
  SimView v = (SimView) ((android.view.ViewGroup)a.findViewById(android.R.id.content)).getChildAt(0);
  int W=1080,H=2340; v.measure(android.view.View.MeasureSpec.makeMeasureSpec(W,1073741824), android.view.View.MeasureSpec.makeMeasureSpec(H,1073741824)); v.layout(0,0,W,H);
  android.graphics.Bitmap bm=android.graphics.Bitmap.createBitmap(W,H,android.graphics.Bitmap.Config.ARGB_8888); for(int i=0;i<3;i++) v.draw(new android.graphics.Canvas(bm));
  Galaxy g=new Galaxy("T",99L,0,330,60,1); v.galaxy=g; v.civ=null;
  Galaxy.StarSys st=null; for (Galaxy.StarSys s: g.systems) if (s.special<0 && !s.habitable && s.index>0) { st=s; break; }
  int[] ks={24,25,26,27,28,30,31,32,13,5,1,40};
  for (int k: ks) {
    st.special=Galaxy.S_NOTABLE0+k; Notables.build(st,k,new Random(k*7L)); v.loadSystem(st); v.currentSystem=st;
    v.computeAccelerations(); for (int i=0;i<4000;i++) v.step(0.005);
    double R=0; String sel=null; Body pick=null;
    for (Body b: v.bodies) if (b.alive && !b.star && !b.debris) R=Math.max(R, Math.hypot(b.x,b.y));
    for (Body b: v.bodies) if (b.alive && !b.star && !b.debris && Galaxy.tagOf(st,b.name)>0) pick=b;
    v.screen=0; v.galaxyOpen=false; v.selected=pick; v.follow=false; v.toastText.clear(); v.zoom=Math.min(W,H)*0.46/(R*1.05); v.camX=0; v.camY=0;
    if (k==26||k==13||k==5) { for (Body b: v.bodies) if (b.alive && !b.star && !b.debris && b.m>20) { R=0; } }
    for(int i=0;i<3;i++) v.draw(new android.graphics.Canvas(bm));
    try (java.io.FileOutputStream f=new java.io.FileOutputStream("/tmp/claude-0/s/544326595135/scratchpad/shots/nb_"+k+".png")) { bm.compress(android.graphics.Bitmap.CompressFormat.PNG,100,f);}
  }
}}

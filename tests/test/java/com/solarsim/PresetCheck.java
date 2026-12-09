package com.solarsim;
import org.junit.Test; import org.junit.runner.RunWith; import org.robolectric.Robolectric; import org.robolectric.RobolectricTestRunner; import org.robolectric.annotation.Config; import org.robolectric.annotation.GraphicsMode;
@RunWith(RobolectricTestRunner.class) @Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi") @GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PresetCheck { @Test public void run() throws Exception {
  MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
  SimView v = (SimView) ((android.view.ViewGroup)a.findViewById(android.R.id.content)).getChildAt(0);
  int W=1080,H=2340; v.measure(android.view.View.MeasureSpec.makeMeasureSpec(W,1073741824), android.view.View.MeasureSpec.makeMeasureSpec(H,1073741824)); v.layout(0,0,W,H);
  android.graphics.Bitmap bm=android.graphics.Bitmap.createBitmap(W,H,android.graphics.Bitmap.Config.ARGB_8888); for(int i=0;i<3;i++) v.draw(new android.graphics.Canvas(bm));
  System.out.println("PR names: "+String.join(",", SimView.PRESETS));
  int[] ks={120,121,130,131,132};
  for (int k: ks) {
    v.civ=null; v.screen=0; v.galaxyOpen=false; v.preset=4; v.uniquePreset=k; v.loadPreset(4);
    int n0=0; for (Body b: v.bodies) if (b.alive) n0++;
    v.computeAccelerations(); for (int i=0;i<6000;i++) v.step(0.005);
    int n1=0, bio=0; for (Body b: v.bodies) if (b.alive) { n1++; if (b.ptype==10) bio++; }
    v.guideScan();
    for(int i=0;i<3;i++) v.draw(new android.graphics.Canvas(bm));
    System.out.println("PR "+k+" "+v.sceneName+" presetSys="+(v.presetSys!=null)+" bodies "+n0+"->"+n1+" bio="+bio+" guide="+v.guide.found.size());
    try (java.io.FileOutputStream f=new java.io.FileOutputStream("/tmp/claude-0/s/544326595135/scratchpad/shots/pr_"+k+".png")) { bm.compress(android.graphics.Bitmap.CompressFormat.PNG,100,f);}
  }
}}

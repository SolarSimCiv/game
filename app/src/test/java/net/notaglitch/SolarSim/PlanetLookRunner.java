package net.notaglitch.SolarSim;
import android.graphics.*;
public class PlanetLookRunner {
  static void run(PlanetLookTest p) throws Exception {
    SimView v=p.v;
    int[] types={Body.P_TERRAN,Body.P_TERRAN,Body.P_OCEAN,Body.P_BIO,Body.P_BIO,Body.P_BIO,Body.P_DESERT,Body.P_ROCKY,Body.P_ICE,Body.P_LAVA,Body.P_TOXIC,Body.P_GAS};
    int[] surf={0,0,0,0,1,2,0,0,0,0,0,0};
    String tag=System.getenv().getOrDefault("TAG","a");
    for (int sheet=0; sheet<2; sheet++) {
      Bitmap bm=Bitmap.createBitmap(1080,1440,Bitmap.Config.ARGB_8888); Canvas c=new Canvas(bm); c.drawColor(0xFF05060C);
      for (int i=0;i<12;i++){
        java.util.Random r=new java.util.Random(i*31+sheet*977);
        Body b=new Body("P"+i,0,0,0,0,1,Body.planetColor(types[i],r),false); b.seed=1234567L*(i+1)+sheet*99991L; b.surf=surf[i]; b.type(types[i]);
        float cx=180+(i%3)*360, cy=180+(i/3)*360;
        v.renderer.drawPlanet(c,b,cx,cy,150,-0.7f,-0.3f,0);
      }
      try (java.io.FileOutputStream f=new java.io.FileOutputStream(PlanetLookTest.D+"planets_"+tag+sheet+".png")){ bm.compress(Bitmap.CompressFormat.PNG,100,f);} 
    }
    // small sizes, as they appear in the system view
    Bitmap bm=Bitmap.createBitmap(1080,300,Bitmap.Config.ARGB_8888); Canvas c=new Canvas(bm); c.drawColor(0xFF05060C);
    float[] rs={8,14,22,34,50};
    for (int k=0;k<5;k++){ Body b=new Body("S",0,0,0,0,1,Body.planetColor(Body.P_TERRAN,new java.util.Random(5)),false); b.seed=777; b.type(Body.P_TERRAN); v.renderer.drawPlanet(c,b,100+k*210,150,rs[k]*v.dp/3*1f,-0.7f,-0.3f,0); }
    try (java.io.FileOutputStream f=new java.io.FileOutputStream(PlanetLookTest.D+"planets_"+tag+"small.png")){ bm.compress(Bitmap.CompressFormat.PNG,100,f);} 
    Bitmap hb=Bitmap.createBitmap(1080,400,Bitmap.Config.ARGB_8888); Canvas hc=new Canvas(hb); hc.drawColor(0xFF05060C);
    float[] hr={2.2f*v.dp,4.5f*v.dp,12*v.dp,30*v.dp}; for (int k=0;k<4;k++){ v.drawHole(hc, 120+k*260, 200, hr[k], k!=0); }
    try (java.io.FileOutputStream f=new java.io.FileOutputStream(PlanetLookTest.D+"holes_"+tag+".png")){ hb.compress(Bitmap.CompressFormat.PNG,100,f);}
    p.log("done");
  }
}

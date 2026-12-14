#!/usr/bin/env python3
"""Extract the minimum shared Java helpers needed to compile the original Galaxy.java.
Do NOT modify the upstream game sources. The original methods are copied verbatim.
Browser shims are distinct from the full Android Body and SimView classes.
"""
from pathlib import Path
import re

ROOT=Path(__file__).resolve().parents[2]
SOURCE=ROOT/"app/src/main/java/net/notaglitch/SolarSim"
OUT=ROOT/"web/src/main/java/net/notaglitch/SolarSim"
OUT.mkdir(parents=True,exist_ok=True)

def extract(code,name,params=None):
    regex=r"\b"+re.escape(name)+r"\s*\("
    candidates=[m.start() for m in re.finditer(regex,code)]
    for start in candidates:
        openp=code.find("(",start)
        depth=0
        endp=None
        for pos in range(openp,len(code)):
            if code[pos]=="(":depth+=1
            if code[pos]==")":
                depth-=1
                if not depth: endp=pos;break
        if endp is None: continue
        if params is not None and params not in code[openp:endp]:continue
        brace=code.find("{",endp)
        if brace<0 or ";" in code[endp:brace]:continue
        # Keep all source annotations out of result; copy just the signature onward.
        line=code.rfind("\n",0,start)+1
        if "new " in code[line:start] or "return " in code[line:start]:continue
        count=0
        for i in range(brace,len(code)):
            if code[i]=="{":count+=1
            elif code[i]=="}":
                count-=1
                if not count:return code[line:i+1]
    raise ValueError(f"Cannot extract method {name} {params or ''}")

body=(SOURCE/"Body.java").read_text(encoding="utf-8")
sim=(SOURCE/"SimView.java").read_text(encoding="utf-8")
hazard=(SOURCE/"Hazard.java").read_text(encoding="utf-8")
body_methods=[
    extract(body,"typeK","int ptype"),
    extract(body,"starColor","double d"),
    extract(body,"hsv","float f"),
    extract(body,"planetColor","int i"),
    extract(body,"worldSeed","long sysSeed")
]
# Keep this shim purely deterministic and independent of Android UI.
BODY='''package net.notaglitch.SolarSim;
import java.util.Random;
import android.graphics.Color;

// Browser-only subset. Algorithms are extracted verbatim from Body.java.
final class Body {
    static final int P_ROCKY=0, P_DESERT=1, P_OCEAN=2, P_TERRAN=3, P_ICE=4,
        P_LAVA=5, P_TOXIC=6, P_GAS=7, P_ICEGIANT=8, P_COMET=9, P_BIO=10;
    static final double STAR_K=1.5d, GAS_K=1.5d, ICE_K=1.2d, MOON_K=1.1d;
    private static final double[] SC_LOGM = {2.7d, 3.15d, 3.5d, 3.75d, 4.0d, 4.3d, 4.5d, 4.7d};
    private static final int[] SC_RGB = {0xB04A3C, 0xFF5A3A, 0xFF7840, 0xFFA04A, 0xFFCC6A, 0xFFF0C8, 0xF2F4FF, 0x9CBCFF};
    double m, r, k=0.5d;
    long seed;
    Materials.Comp comp;
    Object lore;
    boolean moon, debris, star, blackHole, magnetar, hybrid, rings;
    int ptype, stype, impactor;
    String typeName(){return star ? (blackHole ? "Black hole" : "Star") :
        (ptype==P_TERRAN ? "Terran" : ptype==P_BIO ? "Living world" : "Planet");}
    Body(String name,double x,double y,double vx,double vy,double mass,int color,boolean isStar){
        this.m=mass;this.star=isStar;updateRadius();
    }
    Body type(int type){this.ptype=type;updateRadius();return this;}
    double physR(){return moon && !debris && !star ? typeK(ptype,k)*Math.cbrt(m) : r;}
    void updateRadius(){r=star ? STAR_K*(m>=40000.0d?1.33d:1.0d)*Math.cbrt(m)
        : (moon&&!debris?Math.max(k,MOON_K):typeK(ptype,k))*Math.cbrt(m);}
'''+"\n\n".join(body_methods)+"\n}\n"
(OUT/"Body.java").write_text(BODY,encoding="utf-8",newline="\n")

SIM='''package net.notaglitch.SolarSim;
import java.util.ArrayList;

// Browser-only subset; moon placement is copied verbatim from SimView.java.
final class SimView {
'''
SIM+="\n\n".join([
  extract(sim,"moonNeed","Body p"),
  extract(sim,"moonStep","Body p"),
  extract(sim,"moonDists","Body p"),
  extract(sim,"sizeOf","Galaxy.Planet p"),
  extract(sim,"sizeOf","int type")
])+"\n}\n"
(OUT/"SimView.java").write_text(SIM,encoding="utf-8",newline="\n")

# android.graphics.Color.HSVToColor(float[]) uses the same HSV-to-RGB formula.
# No AWT graphics available in TeaVM.
color=ROOT/"web/src/main/java/android/graphics/Color.java"
color.parent.mkdir(parents=True,exist_ok=True)
color.write_text('''package android.graphics;
public final class Color {
    private Color() {}
    public static int HSVToColor(float[] hsv) {
        float h=((hsv[0]%360f)+360f)%360f/60f;
        float s=Math.max(0f,Math.min(1f,hsv[1]));
        float v=Math.max(0f,Math.min(1f,hsv[2]));
        float f=h-(int)h;
        float p=v*(1-s),q=v*(1-s*f),t=v*(1-s*(1-f));
        float r,g,b;
        switch ((int)h) {
          case 0: r=v;g=t;b=p;break;
          case 1: r=q;g=v;b=p;break;
          case 2: r=p;g=v;b=t;break;
          case 3: r=p;g=q;b=v;break;
          case 4: r=t;g=p;b=v;break;
          default:r=v;g=p;b=q;break;
        }
        return 0xff000000 | ((int)(r*255f+0.5f)<<16)
               | ((int)(g*255f+0.5f)<<8) | (int)(b*255f+0.5f);
    }
}
''',encoding="utf-8",newline="\n")
# Use the game's exact hazard definitions and its generator, not a recreation.
hazard_start=hazard.index('final class Hazard {')+len('final class Hazard {')
hazard_end=hazard.index('    static void drawMap(',hazard_start)
hazard_body='\n'.join(line.rstrip() for line in hazard[hazard_start:hazard_end].splitlines())+'\n'
hz='''package net.notaglitch.SolarSim;
import java.util.ArrayList;
import java.util.Random;
// Original hazard generation and Civ gameplay; only Android drawing is excluded.
final class Hazard {
'''+hazard_body+'\n}\n'
(OUT/'Hazard.java').write_text(re.sub(r'\bRandom\b', 'JavaRandom', hz).replace('import java.util.JavaRandom;', 'import net.notaglitch.SolarSim.JavaRandom;').replace('Sfx.play(Sfx.LAUNCH);', '// Browser sound is handled by browser UI.'),encoding='utf-8',newline='\n')
(OUT/'Body.java').write_text(re.sub(r'\bRandom\b', 'JavaRandom', (OUT/'Body.java').read_text(encoding='utf-8')).replace('import java.util.JavaRandom;', 'import net.notaglitch.SolarSim.JavaRandom;'),encoding='utf-8',newline='\n')
# TeaVM 0.17's RandomGenerator.nextInt(bound) uses a different mapping
# from java.util.Random.nextInt(bound) even though both are uniform. The
# browser galaxy MUST have the JVM's exact seed-to-world mapping.
# Keep the generator's source code unchanged: rewrite only imported Random
# in the temporary compiled copies to the equivalent JVM-compatible subclass.
generated=ROOT/"web/build/generated/original/java/net/notaglitch/SolarSim"
# The Gradle copy task runs after this script; transform via a separate task.
civview=(SOURCE/"CivView.java").read_text(encoding="utf-8")
home_methods=[
  extract(civview,"ensureHome","Galaxy.StarSys s"),
  extract(civview,"sisterOf","Galaxy.StarSys s"),
  extract(civview,"ensureSister","Galaxy.StarSys s"),
  extract(civview,"moonBand","double[] mm")
]
home='''package net.notaglitch.SolarSim;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Random;

// Original Android CivView's purely model-level home-system creation,
// extracted unchanged into an Android-independent browser class.
final class WebHome {
    static final double HOME_GAP=1.5, MOON_SPACING=6.0;
    static boolean sistersOn=true;
'''+ "\n\n".join(home_methods)+"\n}\n"
(OUT/'WebHome.java').write_text(
  re.sub(r'\bRandom\b','JavaRandom',home).replace('import java.util.JavaRandom;','import net.notaglitch.SolarSim.JavaRandom;'),
  encoding='utf-8',newline='\n')
print("Extracted real world-generation and home-system helpers:",OUT)

package net.notaglitch.SolarSim;

import android.content.Context;
import android.graphics.Canvas;
import android.util.DisplayMetrics;
import android.view.MotionEvent;
import org.junit.Test;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.util.List;

import static org.junit.Assert.*;

/** c7.1 regression for development 7a2b051 + 9be0959.
 * Systems containing the player's craft are stored rather than regenerated
 * with their original orbital phase when a player visits elsewhere.
 */
public class CraftSystemSnapshotTest {
    private static void frames(SimView v, int count) {
        BufferedImage image=new BufferedImage(1280,720,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=image.createGraphics();
        try {
            Canvas canvas=new Canvas(g);
            for(int i=0;i<count;i++)v.desktopDraw(canvas);
        }finally{g.dispose();}
    }
    private static void tap(SimView v,int id) {
        frames(v,1);
        SimView.Btn found=null;
        for(int i=0;i<v.uiN;i++) {
            SimView.Btn b=v.ui.get(i);
            if(b.id==id){found=b;break;}
        }
        assertNotNull("Missing UI action "+id,found);
        float x=found.r.centerX(),y=found.r.centerY();
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_DOWN,x,y));
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_UP,x,y));
        frames(v,1);
    }
    @Test public void craftKeepsSystemSnapshotWhenLeavingAndReturning() throws Exception {
        String old=System.getProperty("solarsim.data.dir");
        java.nio.file.Path tmp=Files.createTempDirectory("solarsim-craft-snapshot-");
        System.setProperty("solarsim.data.dir",tmp.toString());
        try {
            DisplayMetrics dm=new DisplayMetrics();
            dm.widthPixels=1280;dm.heightPixels=720;dm.density=1f;
            SimView v=new SimView(new Context(dm));
            v.desktopSetSize(1280,720);
            TitleGalaxy.reroll();
            frames(v,3);
            tap(v,SimView.U_T_NEW);
            tap(v,SimView.U_T_SINGLE);
            tap(v,SimView.U_C_CREATE);
            // Keep natural bodies at their starting epoch for the control assertion.
            v.paused=true;
            frames(v,5);
            assertNotNull(v.civ);
            assertNotNull(v.galaxy);
            Galaxy.StarSys home=v.currentSystem;
            assertNotNull(home);
            // About one random home in fifty has an asteroid belt. Those systems are always stored, craft or not,
            // so without its rocks this one shows what the craft alone does.
            v.bodies.removeIf(b->b.debris);
            assertTrue(v.matchesOriginal(home));
            Civ.CraftRec craft=new Civ.CraftRec();
            craft.sys=home.index;
            craft.kind=Civ.K_SURVEY;
            craft.name="Orbit regression craft";
            craft.orbit=false;
            craft.ref=v.anchorBody().name;
            craft.rx=8.0;craft.ry=4.0;
            craft.rvx=0.0;craft.rvy=0.1;
            v.civ.crafts.add(craft);
            v.civView.spawnLive(craft);
            assertTrue(v.craftHere(home));
            assertTrue("The craft must not change the original natural-body count",v.matchesOriginal(home));
            home.saved=null;
            v.sceneDirty=false;
            v.storeCurrentSystem();
            assertNotNull("Ship-carrying systems must store their orbital snapshot",home.saved);
            Galaxy.StarSys other=null;
            for(Galaxy.StarSys star:v.galaxy.systems)if(star!=home&&star.owner==v.galaxy){
                other=star;break;
            }
            assertNotNull("No alternate star system",other);
            v.enterSystem(other);
            v.enterSystem(home);
            assertNotNull("The stored system must survive re-entry",home.saved);
            assertTrue(v.craftHere(home));
        }finally{
            if(old==null)System.clearProperty("solarsim.data.dir");
            else System.setProperty("solarsim.data.dir",old);
        }
    }
}

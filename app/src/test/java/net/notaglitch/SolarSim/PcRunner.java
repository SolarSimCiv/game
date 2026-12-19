package net.notaglitch.SolarSim;
import android.view.KeyEvent; import android.view.MotionEvent;
public class PcRunner { 
static void key(MainActivity a,int k){ KeyEvent d=new KeyEvent(0,0,KeyEvent.ACTION_DOWN,k,0); a.onKeyDown(k,d); a.onKeyUp(k,new KeyEvent(0,0,KeyEvent.ACTION_UP,k,0)); }
static void wheel(SimView v,float x,float y,float d){ MotionEvent.PointerProperties[] pp={new MotionEvent.PointerProperties()}; pp[0].id=0; pp[0].toolType=MotionEvent.TOOL_TYPE_MOUSE;
  MotionEvent.PointerCoords[] pc={new MotionEvent.PointerCoords()}; pc[0].x=x; pc[0].y=y; pc[0].setAxisValue(MotionEvent.AXIS_VSCROLL,d);
  MotionEvent e=MotionEvent.obtain(0,0,MotionEvent.ACTION_SCROLL,1,pp,pc,0,0,1,1,0,0,android.view.InputDevice.SOURCE_MOUSE,0); v.dispatchGenericMotionEvent(e); e.recycle(); }
static void run(PcTest p, MainActivity a) throws Exception {
  SimView v = p.v; CivView.flaresOn=false; CivView.tradersOn=false; CivView.starEventsOn=false;
  v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
  CivView c=v.civView;
  double z0=v.zoom; wheel(v,300,900,1); p.log("PC wheel zoom "+String.format("%.3f -> %.3f",z0,v.zoom));
  boolean pa=v.paused; key(a,KeyEvent.KEYCODE_SPACE); p.log("PC space pause "+pa+" -> "+v.paused); key(a,KeyEvent.KEYCODE_SPACE);
  int s0=v.speedIdx; key(a,KeyEvent.KEYCODE_PERIOD); p.log("PC speed "+s0+" -> "+v.speedIdx); key(a,KeyEvent.KEYCODE_COMMA);
  key(a,KeyEvent.KEYCODE_R); p.log("PC R research overlay="+c.overlay); 
  c.maxScroll=500; wheel(v,500,1200,-2); p.log("PC wheel scrolls list: "+c.scroll);
  key(a,KeyEvent.KEYCODE_ESCAPE); p.log("PC Esc closes overlay="+c.overlay);
  double cx=v.camX; a.onKeyDown(KeyEvent.KEYCODE_D,new KeyEvent(0,0,0,KeyEvent.KEYCODE_D,0)); p.frames(10); a.onKeyUp(KeyEvent.KEYCODE_D,new KeyEvent(0,0,1,KeyEvent.KEYCODE_D,0)); p.log("PC D pans camX "+(v.camX>cx)+" follow="+v.follow);
  key(a,KeyEvent.KEYCODE_G); p.log("PC G galaxy="+v.galaxyOpen); double g0=v.gzoom; wheel(v,400,800,1); p.log("PC galaxy wheel "+(v.gzoom>g0)); key(a,KeyEvent.KEYCODE_ESCAPE); p.log("PC Esc galaxy="+v.galaxyOpen);
  key(a,KeyEvent.KEYCODE_L); p.log("PC L launch mode="+c.mode); key(a,KeyEvent.KEYCODE_ESCAPE); p.log("PC Esc mode="+c.mode);
  key(a,KeyEvent.KEYCODE_ESCAPE); p.log("PC Esc to title screen="+v.screen); key(a,KeyEvent.KEYCODE_ESCAPE); p.log("PC Esc on title stays, finishing="+a.isFinishing());
  v.screen=4; v.controls.use(Controls.KEYBOARD); p.frames(1); p.tap(SimView.U_O_KEYS); p.frames(2); p.shot("92_keys"); wheel(v,500,1200,-3); p.log("PC keys page listMax="+v.listMax+" scroll="+v.listScroll);
  v.screen=4; v.showKeys=false; v.listScroll=0; p.frames(1); p.shot("93_options");
}}

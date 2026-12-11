package net.notaglitch.SolarSim;
import org.junit.Test; import org.junit.runner.RunWith; import org.robolectric.Robolectric; import org.robolectric.RobolectricTestRunner; import org.robolectric.annotation.Config;
import android.view.*; import android.widget.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk = 35, manifest = Config.NONE)
public class CrashReportTest {
  static View find(View v, Class<?> c, String text) { if (c.isInstance(v) && (text==null || ((TextView)v).getText().toString().equals(text))) return v;
    if (v instanceof ViewGroup) for (int i=0;i<((ViewGroup)v).getChildCount();i++) { View r=find(((ViewGroup)v).getChildAt(i),c,text); if (r!=null) return r; } return null; }
  @Test public void play() {
    TestDefaults.reset();
    android.content.Context app=org.robolectric.RuntimeEnvironment.getApplication();
    app.getSharedPreferences("solarsim.crash",0).edit().putString("last","java.lang.RuntimeException: test crash\n\tat Somewhere").commit();
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    ViewGroup root=(ViewGroup)a.findViewById(android.R.id.content);
    View content=root.getChildAt(0);
    if (content instanceof SimView) throw new AssertionError("crash screen not shown");
    Button copy=(Button)find(content, Button.class, "Copy report"), go=(Button)find(content, Button.class, "Continue");
    if (copy==null || go==null) throw new AssertionError("buttons missing");
    copy.performClick();
    android.content.ClipboardManager cm=(android.content.ClipboardManager)a.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
    String clip=cm.getPrimaryClip().getItemAt(0).getText().toString();
    if (!clip.contains("test crash")) throw new AssertionError("clipboard: "+clip);
    go.performClick();
    if (!(root.getChildAt(0) instanceof SimView)) throw new AssertionError("game did not start after Continue");
    if (CrashReport.pending(a)!=null) throw new AssertionError("report not cleared");
    // a clean launch goes straight to the game
    MainActivity b = Robolectric.buildActivity(MainActivity.class).setup().get();
    if (!(((ViewGroup)b.findViewById(android.R.id.content)).getChildAt(0) instanceof SimView)) throw new AssertionError("clean launch not the game");
    // a real uncaught exception is recorded
    Thread.UncaughtExceptionHandler old=Thread.getDefaultUncaughtExceptionHandler();
    Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler(){ public void uncaughtException(Thread t, Throwable e){} });
    CrashReport.install(app);
    Thread.getDefaultUncaughtExceptionHandler().uncaughtException(Thread.currentThread(), new IllegalStateException("boom"));
    Thread.setDefaultUncaughtExceptionHandler(old);
    if (CrashReport.pending(app)==null || !CrashReport.pending(app).contains("boom")) throw new AssertionError("crash not recorded");
    app.getSharedPreferences("solarsim.crash",0).edit().clear().commit();
    System.out.println("CRASHTEST ok");
  }
}

package net.notaglitch.SolarSim;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Native Android pre-play launcher. All executable game code remains inside the APK. */
final class AndroidLauncherScreen {
    static final String VERSION=BuildConfig.VERSION_NAME.replace("Alpha ","");
    // Game builds change; the verified c6.2 audio pack is unchanged and reused.
    private static final String ASSET_VERSION="0.8.8c6.2";
    private static final String PACK_NAME="solarsim-android-audio-0.8.8c6.2.zip";
    private static final String PACK_URL="https://solarsim.fun/cdn/android/assets/0.8.8c6.2/"+PACK_NAME;
    private static final String PACK_SHA256="b7eb361518fdc691296511543f5c913ca8ed6a40bbdf1e73fd6b4ae6d445c98f";
    private static final int EXPECTED_FILES=20;
    private static final int BG=0xFF111124, SURFACE=0xFF202139, PURPLE=0xFF725AC7, PALE=0xFFB3A0F5;
    private static final Handler UI=new Handler(Looper.getMainLooper());
    private AndroidLauncherScreen() {}


    static boolean ready(Context context){
        File base=new File(new File(context.getFilesDir(),"launcher-content"),ASSET_VERSION);
        File marker=new File(base,".verified");
        if(!marker.isFile()) return false;
        try(BufferedReader r=new BufferedReader(new FileReader(marker))){
            if(!PACK_SHA256.equals(r.readLine()))return false;
            File[] files=base.listFiles();
            if(files==null || files.length!=EXPECTED_FILES+1)return false;
            int count=0;
            for(File f:files){
                if(f.getName().endsWith(".ogg")){
                    if(!f.isFile()||f.length()<1)return false;
                    count++;
                }
            }
            return count==EXPECTED_FILES;
        }catch(IOException e){return false;}
    }

    private static GradientDrawable rounded(int color,float px){
        GradientDrawable d=new GradientDrawable();
        d.setColor(color);d.setCornerRadius(px);return d;
    }
    private static int dp(Activity a,int units){return (int)(units*a.getResources().getDisplayMetrics().density+.5f);}
    private static TextView text(Activity a,String value,int size,int color,boolean bold){
        TextView t=new TextView(a);t.setText(value);t.setTextColor(color);t.setTextSize(size);
        if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        t.setGravity(Gravity.CENTER_VERTICAL);return t;
    }
    interface ProgressListener {void progress(long bytes,long total);}
    interface UpdateListener {void onUpdateStatus(String title,String detail,boolean updateAvailable);}

    /** One proportional 960x600 scene matches the Windows launcher rather than reflowing with DPI. */
    static void show(Activity activity,Runnable startGame){
        int width=activity.getResources().getDisplayMetrics().widthPixels;
        int height=activity.getResources().getDisplayMetrics().heightPixels;
        // Android landscape bounds are physical pixels, so draw everything in virtual coordinates.
        android.widget.FrameLayout host=new android.widget.FrameLayout(activity);
        host.setBackgroundColor(BG);
        LinearLayout root=new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setClipToOutline(true);
        android.widget.FrameLayout.LayoutParams rootParams=new android.widget.FrameLayout.LayoutParams(-1,-1);
        host.addView(root,rootParams);

        // Pixel-space aspect-ratio layout: banner 58%, lower controls 42%.
        LinearLayout bar=new LinearLayout(activity);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(activity,15),0,dp(activity,16),0);
        bar.setBackgroundColor(0xFF1D2030);
        android.widget.ImageView logo=new android.widget.ImageView(activity);
        logo.setImageResource(R.drawable.solarsim_launcher_orbit);
        logo.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams logoParam=new LinearLayout.LayoutParams(dp(activity,23),dp(activity,23));
        logoParam.rightMargin=dp(activity,8);
        bar.addView(logo,logoParam);
        TextView title=text(activity,"SolarSim Civ Launcher",13,Color.WHITE,true);
        bar.addView(title);
        root.addView(bar,new LinearLayout.LayoutParams(-1,dp(activity,41)));

        BannerScene banner=new BannerScene(activity);
        root.addView(banner,new LinearLayout.LayoutParams(-1,0,1.5f));

        LinearLayout lower=new LinearLayout(activity);
        lower.setOrientation(LinearLayout.VERTICAL);
        lower.setBackgroundColor(BG);
        lower.setPadding(dp(activity,28),dp(activity,12),dp(activity,28),dp(activity,6));
        root.addView(lower,new LinearLayout.LayoutParams(-1,0,1f));

        LinearLayout mainRow=new LinearLayout(activity);
        mainRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout labels=new LinearLayout(activity);
        labels.setOrientation(LinearLayout.VERTICAL);
        TextView version=text(activity,"Alpha "+VERSION+" - Android",16,Color.WHITE,true);
        TextView status=text(activity,"Checking game content...",12,0xFFE6E0F4,false);
        TextView detail=text(activity,"The game downloads its audio assets on first launch.",11,0xFFBBB6D0,false);
        labels.addView(version);
        labels.addView(status);
        labels.addView(detail);
        mainRow.addView(labels,new LinearLayout.LayoutParams(0,-2,1f));

        Button retry=new Button(activity);
        retry.setAllCaps(false);retry.setText("Retry");
        retry.setTextColor(Color.WHITE);
        retry.setTextSize(12);
        retry.setBackground(rounded(0xFF363450,dp(activity,9)));
        retry.setVisibility(View.GONE);
        mainRow.addView(retry,new LinearLayout.LayoutParams(dp(activity,88),dp(activity,49)));
        Button play=new Button(activity);
        play.setAllCaps(false);play.setText("Preparing...");
        play.setTextSize(17);play.setTextColor(Color.WHITE);
        play.setEnabled(false);play.setBackground(rounded(PURPLE,dp(activity,10)));
        LinearLayout.LayoutParams playParams=new LinearLayout.LayoutParams(dp(activity,145),dp(activity,76));
        playParams.leftMargin=dp(activity,12);
        mainRow.addView(play,playParams);
        lower.addView(mainRow,new LinearLayout.LayoutParams(-1,0,1f));

        ProgressBar progress=new ProgressBar(activity,null,android.R.attr.progressBarStyleHorizontal);
        progress.setMax(1000);progress.setProgress(0);
        progress.setProgressTintList(ColorStateList.valueOf(PALE));
        LinearLayout.LayoutParams progressParams=new LinearLayout.LayoutParams(-1,dp(activity,8));
        progressParams.bottomMargin=dp(activity,5);
        lower.addView(progress,progressParams);

        View line=new View(activity);
        line.setBackgroundColor(0xFF44415D);
        lower.addView(line,new LinearLayout.LayoutParams(-1,dp(activity,1)));
        LinearLayout navigation=new LinearLayout(activity);
        navigation.setGravity(Gravity.CENTER);
        TextView[] nav=new TextView[]{
            text(activity,"Check updates",12,0xFFE2DDEF,false),
            text(activity,"Verify files",12,0xFFE2DDEF,false)
        };
        for(TextView item:nav){
            item.setGravity(Gravity.CENTER);
            navigation.addView(item,new LinearLayout.LayoutParams(0,-1,1f));
        }
        lower.addView(navigation,new LinearLayout.LayoutParams(-1,dp(activity,46)));
        TextView info=text(activity,"ⓘ",17,0xFFE2DDEF,true);
        info.setGravity(Gravity.CENTER);
        info.setContentDescription("Build information and SHA-256 fingerprints");
        navigation.addView(info,new LinearLayout.LayoutParams(dp(activity,44),-1));
        info.setOnClickListener(v->showBuildInformation(activity));
        activity.setContentView(host);
        activity.getWindow().getDecorView().setSystemUiVisibility(5894);
        play.setOnClickListener(v->startGame.run());
        UpdateListener updateListener=(titleText,detailText,updateAvailable)->UI.post(()->{
            if(activity.isFinishing()||activity.isDestroyed())return;
            status.setText(titleText);
            detail.setText(detailText);
        });

        Runnable attempt=()->{
            retry.setVisibility(View.GONE);
            play.setEnabled(false);play.setText("Preparing...");
            status.setText("Checking game content...");
            new Thread(()->{
                try{
                    if(!ready(activity)){
                        downloadAndInstall(activity,(done,total)->UI.post(()->{
                            progress.setProgress((int)Math.min(1000,done*1000/Math.max(1,total)));
                            status.setText("Downloading game content");
                            detail.setText(String.format(Locale.US,"%.1f / %.1f MB",done/1048576.0,total/1048576.0));
                        }));
                    }
                    UI.post(()->{
                        progress.setProgress(1000);
                        status.setText("Ready to play");
                        detail.setText("All game content verified - "+VERSION);
                        play.setText("Play");play.setEnabled(true);
                        // Unlike the old audio-only check, this checks packaged game code
                        // AND launcher APK updates against the Android CDN release manifest.
                        PlatformServicesFactory.checkUpdates(activity,false,updateListener);
                    });
                }catch(Exception exception){
                    UI.post(()->{
                        status.setText("Game content unavailable");
                        String msg=exception.getMessage();
                        detail.setText(msg!=null?msg:"Check your internet connection and retry.");
                        play.setText("Unavailable");
                        retry.setVisibility(View.VISIBLE);
                    });
                }
            },"SolarSim-Content-Installer").start();
        };
        retry.setOnClickListener(v->attempt.run());
        nav[0].setOnClickListener(v->{
            if(ready(activity))PlatformServicesFactory.checkUpdates(activity,true,updateListener);
            else attempt.run();
        });
        nav[1].setOnClickListener(v->attempt.run());
        attempt.run();
    }

    /**
     * Fingerprint the actual installed APK, not the app version or Git SHA.
     * This runs off the UI thread because the file can be large.
     * The published hash is read only from the standalone CDN release manifest.
     */
    private static void showBuildInformation(Activity activity) {
        new Thread(()->{
            String installed="unavailable";
            try {
                String path=activity.getApplicationInfo().sourceDir;
                if(path!=null)installed=sha256(new File(path)).substring(0,4);
            } catch(Exception ignored) {}
            final String installedPrefix=installed;
            String latest="Not available (offline or store-managed)";
            try {
                String value=PlatformServicesFactory.latestBuildHash();
                if(value!=null && value.matches("[0-9a-f]{64}"))
                    latest="SHA-256: "+value.substring(0,4);
            } catch(Exception ignored) {}
            final String published=latest;
            UI.post(()->{
                if(activity.isFinishing()||activity.isDestroyed())return;
                // Custom SolarSim dialog, not Android's grey system button bar.
                LinearLayout content=new LinearLayout(activity);
                content.setOrientation(LinearLayout.VERTICAL);
                content.setPadding(dp(activity,26),dp(activity,18),
                        dp(activity,26),dp(activity,20));
                content.setBackground(rounded(0xFF191A32,dp(activity,18)));

                TextView heading=text(activity,"BUILD INFORMATION",18,Color.WHITE,true);
                content.addView(heading,new LinearLayout.LayoutParams(-1,dp(activity,43)));
                View divider=new View(activity);
                divider.setBackgroundColor(0xFF504575);
                LinearLayout.LayoutParams dividerParams=new LinearLayout.LayoutParams(-1,dp(activity,1));
                dividerParams.bottomMargin=dp(activity,15);
                content.addView(divider,dividerParams);

                TextView installedHeading=text(activity,"INSTALLED LAUNCHER + GAME",11,PALE,true);
                content.addView(installedHeading);
                TextView installedValue=text(activity,
                        "Alpha "+VERSION+" · SHA-256: "+installedPrefix,
                        15,0xFFF1EDFF,true);
                LinearLayout.LayoutParams installedParams=new LinearLayout.LayoutParams(-1,-2);
                installedParams.topMargin=dp(activity,5);
                installedParams.bottomMargin=dp(activity,18);
                content.addView(installedValue,installedParams);

                TextView publishedHeading=text(activity,"LATEST PUBLISHED ANDROID APK",
                        11,PALE,true);
                content.addView(publishedHeading);
                TextView publishedValue=text(activity,published,15,0xFFE7E0FA,false);
                LinearLayout.LayoutParams publishedParams=new LinearLayout.LayoutParams(-1,-2);
                publishedParams.topMargin=dp(activity,5);
                publishedParams.bottomMargin=dp(activity,19);
                content.addView(publishedValue,publishedParams);

                Button close=new Button(activity);
                close.setAllCaps(false);
                close.setText("Close");
                close.setTextSize(14);
                close.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
                close.setTextColor(Color.WHITE);
                close.setBackground(rounded(PURPLE,dp(activity,10)));
                content.addView(close,new LinearLayout.LayoutParams(-1,dp(activity,46)));

                // A plain Dialog avoids AlertDialog's rectangular inset panel and
                // its system-drawn border around our custom rounded content.
                android.app.Dialog dialog=new android.app.Dialog(activity);
                dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
                dialog.setContentView(content);
                dialog.setOnShowListener(ignored->{
                    if(dialog.getWindow()!=null) {
                        dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
                        int maxWidth=dp(activity,420);
                        int available=activity.getResources().getDisplayMetrics().widthPixels-dp(activity,32);
                        dialog.getWindow().setLayout(Math.min(maxWidth,available),-2);
                    }
                });
                close.setOnClickListener(ignored->dialog.dismiss());
                dialog.show();
            });
        },"SolarSim-Build-Fingerprint").start();
    }

    /** Same relative planet composition, gradient and small scattered stars as desktop design. */
    private static final class BannerScene extends View {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        final BodyRenderer renderer = new BodyRenderer(1f);
        final Body world = launcherWorld();
        BannerScene(Context ctx){super(ctx);}
        @Override protected void onDraw(Canvas original){
            super.onDraw(original);
            Canvas c=original;
            float w=getWidth(),h=getHeight();
            if(w<=0||h<=0)return;
            // Cover the complete banner with background stars (without stretching
            // them), but scale the planet and wordmark uniformly at their designed
            // 960x355 proportions. The halo is centered at the planet's actual
            // displayed position, including when the banner letterboxes.
            float scale=Math.min(w/960f,h/355f);
            float dx=(w-960f*scale)*0.5f,dy=(h-355f*scale)*0.5f;
            float planetX=dx+715f*scale,planetY=dy+164f*scale;
            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(planetX,planetY,
                    Math.max(w,h)*0.68f,
                    new int[]{0xFF49346F,0xFF211B40,0xFF101322},
                    null,Shader.TileMode.CLAMP));
            c.drawRect(0,0,w,h,p);p.setShader(null);
            java.util.Random rng=new java.util.Random(640221);
            p.setColor(0x88D8CBFE);
            for(int i=0;i<150;i++) {
                float x=rng.nextFloat()*w,y=rng.nextFloat()*h;
                c.drawCircle(x,y,(i%10==0?1.15f:.55f)*Math.max(0.8f,scale),p);
            }
            c.save();
            c.translate(dx,dy);
            c.scale(scale,scale);
            renderer.drawPlanet(c, world, 715, 164, 120, -0.6f, -0.8f, 0);
            p.setStyle(Paint.Style.FILL);p.setColor(Color.WHITE);p.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));
            p.setTextSize(47);c.drawText("SolarSim Civ",38,112,p);
            p.setColor(0xFFBDAEEB);p.setTextSize(12);
            c.drawText("B U I L D   Y O U R   C I V I L I Z A T I O N",40,144,p);
            p.setColor(0xFF574981);c.drawRoundRect(39,169,135,195,6,6,p);
            p.setColor(0xFFECE3FF);p.setTextSize(12);p.setTypeface(Typeface.DEFAULT);
            c.drawText("ALPHA",67,186,p);
            p.setColor(0xFFCEC7E0);p.setTextSize(15);
            c.drawText("Explore. Expand. Evolve.",40,221,p);
            c.restore();
        }
    }

    private static String sha256(File file)throws Exception{
        MessageDigest digest=MessageDigest.getInstance("SHA-256");
        try(InputStream in=new FileInputStream(file)){
            byte[] buffer=new byte[32768];int n;
            while((n=in.read(buffer))!=-1)digest.update(buffer,0,n);
        }
        StringBuilder result=new StringBuilder();
        for(byte b:digest.digest())result.append(String.format(Locale.US,"%02x",b&255));
        return result.toString();
    }

    private static void downloadAndInstall(Context ctx,ProgressListener listener)throws Exception{
        File root=new File(ctx.getFilesDir(),"launcher-content");
        if(!root.exists()&&!root.mkdirs())throw new IOException("Cannot create content folder");
        File partial=new File(root,PACK_NAME+".part");
        if(partial.exists()&&partial.length()>25L*1024*1024&&!partial.delete())
            throw new IOException("Cannot reset invalid download");
        if(!partial.isFile()||!PACK_SHA256.equals(sha256(partial))){
            long offset=partial.isFile()?partial.length():0;
            HttpURLConnection connection=(HttpURLConnection)new URL(PACK_URL).openConnection();
            connection.setConnectTimeout(12000);connection.setReadTimeout(24000);
            connection.setInstanceFollowRedirects(false);
            if(offset>0)connection.setRequestProperty("Range","bytes="+offset+"-");
            try{
                int code=connection.getResponseCode();
                if(code!=200&&code!=206)throw new IOException("CDN HTTP "+code);
                if(code==206){
                    String range=connection.getHeaderField("Content-Range");
                    if(range==null||!range.startsWith("bytes "+offset+"-"))
                        throw new IOException("Invalid resume range");
                }else offset=0;
                long remaining=connection.getContentLengthLong();
                long total=offset+remaining;
                if(remaining<0||total>25L*1024*1024)throw new IOException("Unexpected pack size");
                long done=offset;listener.progress(done,total);
                try(InputStream in=connection.getInputStream();
                    OutputStream out=new FileOutputStream(partial,code==206)){
                    byte[] data=new byte[32768];int n;
                    while((n=in.read(data))!=-1){
                        done+=n;if(done>total)throw new IOException("Content too large");
                        out.write(data,0,n);listener.progress(done,total);
                    }
                }
                if(done!=total)throw new IOException("Download interrupted");
            }finally{connection.disconnect();}
        }
        if(!PACK_SHA256.equals(sha256(partial))){
            partial.delete();throw new IOException("Download hash mismatch; retry");
        }
        File staging=new File(root,ASSET_VERSION+".staging");
        if(staging.exists())deleteTree(staging);
        if(!staging.mkdirs())throw new IOException("Cannot stage game assets");
        int count=0;
        try(ZipInputStream zip=new ZipInputStream(new FileInputStream(partial))){
            ZipEntry entry;
            while((entry=zip.getNextEntry())!=null){
                String name=entry.getName();
                if(entry.isDirectory()||!name.matches("[a-z_]+\\.ogg"))
                    throw new IOException("Invalid asset name");
                File dest=new File(staging,name);
                if(dest.exists())throw new IOException("Duplicate asset");
                long length=0;byte[] bytes=new byte[32768];int n;
                try(OutputStream out=new FileOutputStream(dest)){
                    while((n=zip.read(bytes))!=-1){
                        length+=n;
                        if(length>8*1024*1024)throw new IOException("Oversized asset");
                        out.write(bytes,0,n);
                    }
                }
                if(length==0)throw new IOException("Empty asset");
                count++;if(count>EXPECTED_FILES)throw new IOException("Unexpected extra assets");
                zip.closeEntry();
            }
        }
        if(count!=EXPECTED_FILES)throw new IOException("Missing game assets");
        File marker=new File(staging,".verified");
        try(FileWriter w=new FileWriter(marker)){w.write(PACK_SHA256+"\n");}
        File installed=new File(root,ASSET_VERSION);
        if(installed.exists())deleteTree(installed);
        if(!staging.renameTo(installed))throw new IOException("Cannot activate game content");
        partial.delete();
    }

    private static void deleteTree(File dir)throws IOException{
        File[] children=dir.listFiles();
        if(children!=null)for(File f:children){
            if(f.isDirectory())deleteTree(f);
            else if(!f.delete())throw new IOException("Cannot replace asset");
        }
        if(!dir.delete())throw new IOException("Cannot replace content folder");
    }

    private static Body launcherWorld() {
        Body world = new Body("Launcher Bio World", 0, 0, 0, 0, 1, 0xFF6546A1, false).type(Body.P_BIO);
        world.seed = 1L;
        world.rings = false;
        return world;
    }
    /** Shared game planet renderer. */
    static final class Orb extends View {
        final BodyRenderer renderer = new BodyRenderer(1f);
        final Body world = launcherWorld();
        Orb(Context context){super(context);}
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);
            float w=getWidth(),h=getHeight(),r=Math.min(w,h)*.33f;
            float cx=w*.49f,cy=h*.5f;
            renderer.drawPlanet(canvas, world, cx, cy, r, -0.6f, -0.8f, 0);

        }
    }
}

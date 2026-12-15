package net.notaglitch.SolarSim;

import android.app.Activity;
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
        TextView version=text(activity,"Alpha "+VERSION+" · Android",16,Color.WHITE,true);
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
            text(activity,"↻   Check updates",12,0xFFE2DDEF,false),
            text(activity,"✓   Verify files",12,0xFFE2DDEF,false)
        };
        for(TextView item:nav){
            item.setGravity(Gravity.CENTER);
            navigation.addView(item,new LinearLayout.LayoutParams(0,-1,1f));
        }
        lower.addView(navigation,new LinearLayout.LayoutParams(-1,dp(activity,46)));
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
                        detail.setText("All game content verified · "+VERSION);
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

    /** Same relative planet composition, gradient and small scattered stars as desktop design. */
    private static final class BannerScene extends View {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        BannerScene(Context ctx){super(ctx);}
        @Override protected void onDraw(Canvas original){
            super.onDraw(original);
            Canvas c=original;
            float w=getWidth(),h=getHeight();
            if(w<=0||h<=0)return;
            c.save();c.scale(w/960f,h/355f);
            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(660,145,650,
                new int[]{0xFF49346F,0xFF211B40,0xFF101322},null,Shader.TileMode.CLAMP));
            c.drawRect(0,0,960,355,p);p.setShader(null);
            java.util.Random rng=new java.util.Random(640221);
            p.setColor(0x88D8CBFE);
            for(int i=0;i<94;i++){
                float x=rng.nextFloat()*960,y=rng.nextFloat()*355;
                c.drawCircle(x,y,(i%10==0?1.15f:.55f),p);
            }
            // Back half-ring
            c.save();c.rotate(-26,710,170);
            p.setColor(0x668073BE);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(12);
            c.drawOval(542,116,878,224,p);
            c.restore();
            // Solid, opaque purple bio-world: violet seas, living lavender land,
            // atmosphere and soft cloud belts. Stars and back ring never bleed through.
            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(680,110,190,
                new int[]{0xFFB19BE8,0xFF6546A1,0xFF20153F},null,Shader.TileMode.CLAMP));
            c.drawCircle(715,164,104,p);p.setShader(null);
            c.save();
            android.graphics.Path globe=new android.graphics.Path();
            globe.addCircle(715,164,104,android.graphics.Path.Direction.CW);
            c.clipPath(globe);
            android.graphics.Path land=new android.graphics.Path();
            land.moveTo(610,120);land.cubicTo(642,96,655,120,675,103);
            land.cubicTo(695,88,703,111,692,131);
            land.cubicTo(670,146,674,158,646,169);
            land.cubicTo(622,179,634,206,611,202);land.close();
            p.setColor(0xFF9C79CE);c.drawPath(land,p);
            land.reset();land.moveTo(748,66);
            land.cubicTo(774,82,770,103,799,111);
            land.cubicTo(830,138,798,144,806,169);
            land.cubicTo(790,187,772,167,763,146);
            land.cubicTo(747,125,722,116,732,91);land.close();
            p.setColor(0xFFC2A7E8);c.drawPath(land,p);
            land.reset();land.moveTo(678,194);
            land.cubicTo(700,173,723,199,747,194);
            land.cubicTo(756,209,784,209,786,244);
            land.cubicTo(747,267,700,274,686,254);
            land.cubicTo(679,238,667,219,678,194);land.close();
            p.setColor(0xFF8060B2);c.drawPath(land,p);
            p.setColor(0x55F5DEFF);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(4);
            android.graphics.Path clouds=new android.graphics.Path();
            clouds.moveTo(603,157);clouds.cubicTo(659,139,697,157,753,140);
            clouds.cubicTo(790,128,817,147,833,148);c.drawPath(clouds,p);
            clouds.reset();clouds.moveTo(617,203);
            clouds.cubicTo(662,188,696,204,743,193);
            clouds.cubicTo(773,186,798,194,817,202);c.drawPath(clouds,p);
            p.setStyle(Paint.Style.FILL);
            p.setShader(new android.graphics.LinearGradient(645,70,815,265,
                new int[]{0x00E0D2FF,0x22352A6F,0xBB0F0B2C},null,Shader.TileMode.CLAMP));
            c.drawCircle(715,164,104,p);p.setShader(null);
            c.restore();
            p.setColor(0xD0AD9BE2);p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(8);p.setStrokeCap(Paint.Cap.ROUND);
            android.graphics.Path ring=new android.graphics.Path();
            ring.moveTo(528,252);ring.quadTo(714,273,917,91);
            c.drawPath(ring,p);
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

    /** Original ringed-planet rendering in the game's color palette. */
    static final class Orb extends View {
        final Paint paint=new Paint(3);
        Orb(Context context){super(context);}
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);
            float w=getWidth(),h=getHeight(),r=Math.min(w,h)*.33f;
            float cx=w*.49f,cy=h*.5f;
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new RadialGradient(cx-r*.3f,cy-r*.35f,r*1.7f,
                new int[]{0xFFB3A0F5,0xFF5B477F,0xFF31274E},null,Shader.TileMode.CLAMP));
            canvas.drawCircle(cx,cy,r,paint);paint.setShader(null);
            canvas.save();canvas.rotate(-28,cx,cy);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(4,r*.13f));
            paint.setColor(0xFF9782D3);
            canvas.drawOval(cx-r*1.49f,cy-r*.48f,cx+r*1.49f,cy+r*.48f,paint);
            canvas.restore();paint.setStyle(Paint.Style.FILL);
        }
    }
}

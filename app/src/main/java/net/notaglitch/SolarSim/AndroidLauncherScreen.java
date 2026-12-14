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
    static final String VERSION="0.8.8c6.2";
    private static final String PACK_NAME="solarsim-android-audio-0.8.8c6.2.zip";
    private static final String PACK_URL="https://solarsim.fun/cdn/android/assets/0.8.8c6.2/"+PACK_NAME;
    private static final String PACK_SHA256="b7eb361518fdc691296511543f5c913ca8ed6a40bbdf1e73fd6b4ae6d445c98f";
    private static final int EXPECTED_FILES=20;
    private static final int BG=0xFF111124, SURFACE=0xFF202139, PURPLE=0xFF725AC7, PALE=0xFFB3A0F5;
    private static final Handler UI=new Handler(Looper.getMainLooper());
    private AndroidLauncherScreen() {}

    static File asset(Context context,String name){
        return new File(new File(new File(context.getFilesDir(),"launcher-content"),VERSION),name);
    }

    static boolean ready(Context context){
        File base=new File(new File(context.getFilesDir(),"launcher-content"),VERSION);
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

    static void show(Activity activity,Runnable startGame){
        int pad=dp(activity,24);
        LinearLayout background=new LinearLayout(activity);
        background.setOrientation(LinearLayout.VERTICAL);
        background.setPadding(pad,dp(activity,13),pad,dp(activity,16));
        background.setBackgroundColor(BG);

        LinearLayout header=new LinearLayout(activity);header.setGravity(Gravity.CENTER_VERTICAL);
        android.widget.ImageView launcherLogo=new android.widget.ImageView(activity);
        launcherLogo.setImageResource(R.drawable.solarsim_launcher_orbit);
        launcherLogo.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams logoParams=new LinearLayout.LayoutParams(dp(activity,29),dp(activity,29));
        logoParams.rightMargin=dp(activity,7);
        header.addView(launcherLogo,logoParams);
        header.addView(text(activity,"SolarSim Civ Launcher",17,Color.WHITE,true));
        background.addView(header,new LinearLayout.LayoutParams(-1,dp(activity,40)));

        LinearLayout hero=new LinearLayout(activity);
        hero.setGravity(Gravity.CENTER_VERTICAL);
        hero.setBackground(rounded(SURFACE,dp(activity,18)));
        LinearLayout titles=new LinearLayout(activity);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dp(activity,24),0,0,0);
        TextView name=text(activity,"SolarSim Civ",36,Color.WHITE,true);
        titles.addView(name);
        TextView caption=text(activity,"B U I L D   Y O U R   C I V I L I Z A T I O N",11,PALE,true);
        titles.addView(caption);
        TextView alpha=text(activity,"ALPHA   ·   "+VERSION,12,0xFFCCBCEF,false);
        LinearLayout.LayoutParams alphaParams=new LinearLayout.LayoutParams(-1,-2);
        alphaParams.topMargin=dp(activity,12);
        titles.addView(alpha,alphaParams);
        hero.addView(titles,new LinearLayout.LayoutParams(0,-2,1));
        hero.addView(new Orb(activity),new LinearLayout.LayoutParams(dp(activity,165),dp(activity,150)));
        LinearLayout.LayoutParams heroParams=new LinearLayout.LayoutParams(-1,0,1);
        heroParams.topMargin=dp(activity,10);
        background.addView(hero,heroParams);

        LinearLayout footer=new LinearLayout(activity);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setPadding(dp(activity,8),dp(activity,13),dp(activity,8),0);
        TextView status=text(activity,"Checking game content...",17,Color.WHITE,true);
        footer.addView(status);
        TextView detail=text(activity,"The game downloads its audio assets on first launch.",12,0xFFB5B0CA,false);
        footer.addView(detail);
        ProgressBar progress=new ProgressBar(activity,null,android.R.attr.progressBarStyleHorizontal);
        progress.setMax(1000);progress.setProgress(0);
        progress.setProgressTintList(ColorStateList.valueOf(PALE));
        LinearLayout.LayoutParams progressParams=new LinearLayout.LayoutParams(-1,dp(activity,7));
        progressParams.topMargin=dp(activity,12);
        footer.addView(progress,progressParams);

        LinearLayout actions=new LinearLayout(activity);
        actions.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        Button retry=new Button(activity);
        retry.setAllCaps(false);retry.setText("Retry");retry.setTextColor(Color.WHITE);
        retry.setBackground(rounded(0xFF363450,dp(activity,12)));
        retry.setVisibility(View.GONE);
        actions.addView(retry,new LinearLayout.LayoutParams(dp(activity,124),dp(activity,54)));
        Button play=new Button(activity);
        play.setAllCaps(false);play.setText("Preparing...");play.setTextSize(17);
        play.setTextColor(Color.WHITE);play.setEnabled(false);
        play.setBackground(rounded(PURPLE,dp(activity,12)));
        LinearLayout.LayoutParams playParams=new LinearLayout.LayoutParams(dp(activity,160),dp(activity,54));
        playParams.leftMargin=dp(activity,12);
        actions.addView(play,playParams);
        LinearLayout.LayoutParams actionsParams=new LinearLayout.LayoutParams(-1,dp(activity,60));
        actionsParams.topMargin=dp(activity,5);
        footer.addView(actions,actionsParams);
        background.addView(footer,new LinearLayout.LayoutParams(-1,-2));
        activity.setContentView(background);
        activity.getWindow().getDecorView().setSystemUiVisibility(5894);
        play.setOnClickListener(v->startGame.run());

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
        attempt.run();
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
        File staging=new File(root,VERSION+".staging");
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
        File installed=new File(root,VERSION);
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

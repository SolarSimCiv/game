package net.notaglitch.SolarSim;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import androidx.core.content.FileProvider;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * CDN-only standalone installer. The launcher AND Java game code ship in the
 * same APK; the audio pack is the only separately downloadable game content.
 * Play Store flavors never compile or call this implementation.
 */
final class StandaloneUpdate {
    private static final String CDN="https://solarsim.fun/cdn/";
    private static final String MANIFEST=CDN+"android/latest/MANIFEST";
    private static final Pattern VERSION=Pattern.compile("^(\\d+)\\.(\\d+)\\.(\\d+)c(\\d+)(?:\\.(\\d+))?(?:-(\\d+))?$");
    private static final Pattern HASH=Pattern.compile("^[0-9a-f]{64}$");
    private static final Pattern APK=Pattern.compile("^SolarSimCiv-v[0-9A-Za-z.\\-]+-[0-9]+\\.apk$");
    private static final Handler UI=new Handler(Looper.getMainLooper());
    private static final long MAX_APK_BYTES=250L*1024*1024;
    private static final AtomicBoolean CHECKING=new AtomicBoolean(false);
    private static final AtomicBoolean INSTALLING=new AtomicBoolean(false);

    private StandaloneUpdate() {}

    private static final class Release {
        final String version, sha, filename;
        final int versionCode;
        Release(String version,int versionCode,String sha,String filename) {
            this.version=version;this.versionCode=versionCode;this.sha=sha;this.filename=filename;
        }
        String url(){return CDN+"releases/"+version+"/"+filename;}
    }

    static void check(Activity activity, boolean manual, AndroidLauncherScreen.UpdateListener listener) {
        if(INSTALLING.get() || !CHECKING.compareAndSet(false,true))return;
        listener.onUpdateStatus("Checking for updates", "Checking the SolarSim Android CDN...",false);
        new Thread(()->{
            try {
                Release latest=fetch();
                String current=BuildConfig.VERSION_NAME.replaceFirst("(?i)^Alpha\\s+", "").trim();
                if(compare(latest.version,current)>=0 && latest.versionCode>BuildConfig.VERSION_CODE){
                    UI.post(()->{
                        if(activity.isFinishing()||activity.isDestroyed())return;
                        listener.onUpdateStatus("Launcher + game update available",
                            "Alpha "+latest.version+" is available (APK update).",true);
                        new AlertDialog.Builder(activity)
                            .setTitle("SolarSim Civ Alpha "+latest.version)
                            .setMessage("Update the standalone launcher and game together from the SolarSim CDN? Android will ask you to approve the APK installation. Your existing game data will be kept.")
                            .setNegativeButton("Later",(d,w)->{})
                            .setPositiveButton("Download update",(d,w)->install(activity,latest,listener))
                            .show();
                    });
                } else if(compare(latest.version,current)<0 && latest.versionCode>BuildConfig.VERSION_CODE) {
                    throw new IOException("Android release metadata disagrees; update blocked");
                } else {
                    UI.post(()->{
                        if(activity.isFinishing()||activity.isDestroyed())return;
                        boolean ahead=compare(latest.version,current)<0;
                        listener.onUpdateStatus("Ready to play",
                            ahead?"Local test build Alpha "+current+" is newer than published Alpha "+latest.version:
                                "Launcher and packaged game are current: Alpha "+current,false);
                        if(manual)new AlertDialog.Builder(activity)
                            .setMessage(ahead?"Installed test build Alpha "+current+" is newer than the published Alpha "+latest.version+".":
                                "The standalone launcher and packaged game are up to date (Alpha "+current+").")
                            .setPositiveButton("OK",null).show();
                    });
                }
            } catch(Exception e) {
                String detail=e.getMessage()==null?e.getClass().getSimpleName():e.getMessage();
                UI.post(()->{
                    if(activity.isFinishing()||activity.isDestroyed())return;
                    listener.onUpdateStatus("Update check unavailable",
                        detail+" · Existing installed game remains playable.",false);
                    if(manual)new AlertDialog.Builder(activity)
                        .setTitle("Could not check for updates")
                        .setMessage(detail+"\n\nYour installed game files have not been changed.")
                        .setPositiveButton("OK",null).show();
                });
            } finally {
                CHECKING.set(false);
            }
        },"SolarSim-Android-Release-Check").start();
    }

    private static Release fetch() throws Exception {
        HttpURLConnection conn=(HttpURLConnection)new URL(MANIFEST).openConnection();
        conn.setConnectTimeout(12000);conn.setReadTimeout(16000);
        conn.setInstanceFollowRedirects(false);
        conn.setRequestProperty("Cache-Control","no-cache");
        try {
            if(conn.getResponseCode()!=200)throw new IOException("Android CDN manifest HTTP "+conn.getResponseCode());
            try(InputStream in=conn.getInputStream()) {
                ByteArrayOutputStream raw=new ByteArrayOutputStream();
                byte[] buf=new byte[512];int n;
                while((n=in.read(buf))!=-1){
                    raw.write(buf,0,n);
                    if(raw.size()>4096)throw new IOException("Android manifest is too large");
                }
                String[] parts=new String(raw.toByteArray(),StandardCharsets.UTF_8).trim().split("\\s+");
                if(parts.length!=4 || !VERSION.matcher(parts[0]).matches()
                    || !HASH.matcher(parts[2]).matches() || !APK.matcher(parts[3]).matches()
                    || !parts[3].startsWith("SolarSimCiv-v"+parts[0]+"-"))
                    throw new IOException("Invalid Android CDN release manifest");
                int versionCode=Integer.parseInt(parts[1]);
                if(versionCode<=0)throw new IOException("Invalid Android version code");
                return new Release(parts[0],versionCode,parts[2],parts[3]);
            }
        } finally {conn.disconnect();}
    }

    /** CDN artifact hash for the most recently published standalone APK.
     * Only used by the launcher info popup, never for bypassing validation.
     */
    static String latestBuildHash() {
        try {
            return fetch().sha;
        } catch(Exception ignored) {
            return null;
        }
    }

    static int compare(String a,String b) {
        String left = a == null ? "" : a.trim().replaceFirst("(?i)^Alpha\\s+", "");
        String right = b == null ? "" : b.trim().replaceFirst("(?i)^Alpha\\s+", "");
        Matcher x=VERSION.matcher(left),y=VERSION.matcher(right);
        if(!x.matches() || !y.matches())return 0;
        for(int i=1;i<=6;i++){
            long one=x.group(i)==null?0:Long.parseLong(x.group(i));
            long two=y.group(i)==null?0:Long.parseLong(y.group(i));
            if(one!=two)return Long.compare(one,two);
        }
        return 0;
    }

    private static void install(Activity activity,Release release,AndroidLauncherScreen.UpdateListener listener){
        if(!INSTALLING.compareAndSet(false,true))return;
        new Thread(()->{
            try{
                File dir=new File(activity.getCacheDir(),"updates");
                if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Cannot create update cache");
                File apk=new File(dir,"solarsim-verified-update.apk");
                if(!apk.isFile() || !release.sha.equals(sha256(apk))){
                    if(apk.exists()&&!apk.delete())throw new IOException("Cannot replace stale APK");
                    File partial=new File(dir,"solarsim-download.part");
                    if(partial.exists()&&!partial.delete())throw new IOException("Cannot restart incomplete download");
                    download(release.url(),partial,listener);
                    if(!release.sha.equals(sha256(partial))){
                        partial.delete();
                        throw new IOException("APK SHA-256 mismatch: installation blocked");
                    }
                    if(!partial.renameTo(apk))throw new IOException("Cannot finalize verified APK");
                }
                UI.post(()->{
                    if(activity.isFinishing()||activity.isDestroyed())return;
                    try{
                        if(Build.VERSION.SDK_INT>=26&&!activity.getPackageManager().canRequestPackageInstalls()){
                            listener.onUpdateStatus("Installation permission required",
                                "Allow updates from SolarSim, then press Check updates again.",true);
                            new AlertDialog.Builder(activity)
                                .setTitle("Allow standalone APK updates")
                                .setMessage("Android requires permission to install updates from this app. Enable 'Allow from this source', then return and press Check updates again. The verified download is saved.")
                                .setPositiveButton("Open settings",(d,w)->{
                                    Intent settings=new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                        Uri.parse("package:"+activity.getPackageName()));
                                    activity.startActivity(settings);
                                }).setNegativeButton("Later",null).show();
                            return;
                        }
                        Uri uri=FileProvider.getUriForFile(activity,
                            activity.getPackageName()+".updates",apk);
                        Intent intent=new Intent(Intent.ACTION_VIEW);
                        intent.setDataAndType(uri,"application/vnd.android.package-archive");
                        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        activity.startActivity(intent);
                        listener.onUpdateStatus("Approve update in Android",
                            "Verified Alpha "+release.version+" APK is ready to install.",true);
                    }catch(Exception error){
                        listener.onUpdateStatus("Could not open installer",error.toString(),true);
                    }
                });
            }catch(Exception e){
                String message=e.getMessage()==null?e.toString():e.getMessage();
                UI.post(()->{
                    if(activity.isFinishing()||activity.isDestroyed())return;
                    listener.onUpdateStatus("Update download failed",message+" · Retry with Check updates.",true);
                    new AlertDialog.Builder(activity).setTitle("SolarSim update failed")
                        .setMessage(message).setPositiveButton("OK",null).show();
                });
            } finally {
                INSTALLING.set(false);
            }
        },"SolarSim-Verified-APK-Downloader").start();
    }

    private static void download(String url,File target,AndroidLauncherScreen.UpdateListener listener)throws Exception{
        if(!url.startsWith(CDN+"releases/"))throw new IOException("Untrusted APK URL");
        HttpURLConnection conn=(HttpURLConnection)new URL(url).openConnection();
        conn.setConnectTimeout(12000);conn.setReadTimeout(25000);
        conn.setInstanceFollowRedirects(false);
        try{
            if(conn.getResponseCode()!=200)throw new IOException("APK download HTTP "+conn.getResponseCode());
            long total=conn.getContentLengthLong();
            if(total<=0||total>MAX_APK_BYTES)throw new IOException("Invalid APK size");
            long done=0,lastReported=0;
            try(InputStream in=conn.getInputStream();OutputStream out=new FileOutputStream(target)){
                byte[] buffer=new byte[65536];int n;
                while((n=in.read(buffer))!=-1){
                    done+=n;
                    if(done>total)throw new IOException("APK exceeds advertised length");
                    out.write(buffer,0,n);
                    if(done-lastReported>=512*1024||done==total){
                        long now=done;lastReported=now;
                        UI.post(()->listener.onUpdateStatus("Downloading launcher + game update",
                            String.format(Locale.US,"%.1f / %.1f MB",now/1048576.0,total/1048576.0),true));
                    }
                }
            }
            if(done!=total)throw new IOException("Incomplete APK download");
        }finally{conn.disconnect();}
    }

    private static String sha256(File file)throws Exception{
        MessageDigest digest=MessageDigest.getInstance("SHA-256");
        try(InputStream in=new FileInputStream(file)){
            byte[] buffer=new byte[65536];int n;
            while((n=in.read(buffer))!=-1)digest.update(buffer,0,n);
        }
        StringBuilder sb=new StringBuilder();
        for(byte b:digest.digest())sb.append(String.format(Locale.US,"%02x",b&255));
        return sb.toString();
    }
}

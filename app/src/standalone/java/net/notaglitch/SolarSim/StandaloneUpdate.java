package net.notaglitch.SolarSim;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Standalone/sideloaded APKs only. Play Store builds do not compile this class. */
final class StandaloneUpdate {
    private static final String ENDPOINT="https://solarsim.fun/api/updates/latest";
    private static final Pattern STRING=Pattern.compile("\\\"([^\\\"]+)\\\"\\s*:\\s*\\\"([^\\\"]*)\\\"");
    private static final Pattern VERSION=Pattern.compile("^(\\d+)\\.(\\d+)\\.(\\d+)(?:c(\\d+))?(?:\\.(\\d+))?(?:-(\\d+))?$");
    private StandaloneUpdate(){}
    static void check(Activity activity){
        new Thread(()->{
            HttpURLConnection conn=null;
            try{
                conn=(HttpURLConnection)new URL(ENDPOINT).openConnection();
                conn.setConnectTimeout(3500);conn.setReadTimeout(4500);
                conn.setRequestProperty("Accept","application/json");
                if(conn.getResponseCode()!=200)return;
                StringBuilder result=new StringBuilder();
                try(BufferedReader reader=new BufferedReader(new InputStreamReader(
                        conn.getInputStream(),java.nio.charset.StandardCharsets.UTF_8))){
                    String line;
                    while((line=reader.readLine())!=null){
                        result.append(line);
                        if(result.length()>16384)return;
                    }
                }
                java.util.Map<String,String> fields=new java.util.HashMap<>();
                Matcher m=STRING.matcher(result);
                while(m.find())fields.put(m.group(1),m.group(2));
                String current=BuildConfig.VERSION_NAME.replaceFirst("(?i)^Alpha\\s+", "").trim();
                String offered=fields.get("version"),url=fields.get("androidUrl");
                if(offered==null||url==null || !url.startsWith("https://github.com/SolarSimCiv/game/releases/"))return;
                if(compare(offered,current)<=0)return;
                new Handler(Looper.getMainLooper()).post(()->{
                    if(activity.isFinishing()||activity.isDestroyed())return;
                    new AlertDialog.Builder(activity)
                        .setTitle("SolarSim Civ "+offered+" available")
                        .setMessage("A newer standalone version is available. Download it from the official SolarSim release page?")
                        .setNegativeButton("Later",(dialog,which)->{})
                        .setPositiveButton("Open release",(dialog,which)->{
                            try{activity.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}
                            catch(RuntimeException ignored){}
                        }).show();
                });
            }catch(Exception ignored){}finally{if(conn!=null)conn.disconnect();}
        },"solarsim-standalone-update").start();
    }
    static int compare(String a,String b){
        String left=a==null?"":a.replaceFirst("(?i)^Alpha\\s+", "").trim();
        String right=b==null?"":b.replaceFirst("(?i)^Alpha\\s+", "").trim();
        Matcher one=VERSION.matcher(left),two=VERSION.matcher(right);
        if(!one.matches()||!two.matches())return 0;
        for(int i=1;i<=6;i++){
            int x=one.group(i)==null?0:Integer.parseInt(one.group(i));
            int y=two.group(i)==null?0:Integer.parseInt(two.group(i));
            if(x!=y)return Integer.compare(x,y);
        }
        return 0;
    }
}

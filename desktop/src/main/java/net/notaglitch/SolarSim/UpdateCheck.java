package net.notaglitch.SolarSim;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Read-only release discovery, served by SolarSim's web server.
 * No unsigned code execution, no silent installer, no deletion of player files.
 */
public final class UpdateCheck {
    public static final String ENDPOINT="https://solarsim.fun/api/updates/latest";
    private static final Pattern SEMVER=Pattern.compile("^(\\d+)\\.(\\d+)\\.(\\d+)(?:c(\\d+))?(?:\\.(\\d+))?$");
    private static final Pattern FIELD=Pattern.compile("\\\"([^\\\"]+)\\\"\\s*:\\s*\\\"([^\\\"]*)\\\"");
    private UpdateCheck(){}

    public static final class Release {
        public final String version,url,notes;
        public Release(String version,String url,String notes){
            this.version=version;this.url=url;this.notes=notes;
        }
    }
    public static int compare(String one,String two){
        Matcher a=SEMVER.matcher(one==null?"":one),b=SEMVER.matcher(two==null?"":two);
        if(!a.matches()||!b.matches())return 0;
        for(int i=1;i<=5;i++){
            int x=a.group(i)==null?0:Integer.parseInt(a.group(i));
            int y=b.group(i)==null?0:Integer.parseInt(b.group(i));
            if(x!=y)return Integer.compare(x,y);
        }
        return 0;
    }
    public static Release parse(String json){
        if(json==null||json.length()>16_384)return null;
        java.util.Map<String,String> values=new java.util.HashMap<>();
        Matcher m=FIELD.matcher(json);
        while(m.find())values.put(m.group(1),m.group(2));
        String version=values.get("version");
        String url=switch(DesktopPlatform.current().os()){
            case MACOS -> values.getOrDefault("macosUrl",values.get("windowsUrl"));
            case LINUX -> values.getOrDefault("linuxUrl",values.get("windowsUrl"));
            case WINDOWS -> values.get("windowsUrl");
        };
        if(version==null||!SEMVER.matcher(version).matches()||url==null)return null;
        // Only a trusted HTTPS release destination is opened.
        if(!url.startsWith("https://github.com/SolarSimCiv/game/releases/") &&
            !url.startsWith("https://solarsim.fun/downloads"))return null;
        return new Release(version,url,values.getOrDefault("notes",""));
    }
    public static Release latest()throws IOException, InterruptedException{
        HttpClient client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        HttpRequest request=HttpRequest.newBuilder(URI.create(ENDPOINT))
            .timeout(Duration.ofSeconds(5)).header("Accept","application/json").GET().build();
        HttpResponse<String> response=client.send(request,HttpResponse.BodyHandlers.ofString());
        if(response.statusCode()!=200)return null;
        return parse(response.body());
    }
}

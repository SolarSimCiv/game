import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import net.notaglitch.SolarSim.DedicatedHost;
import net.notaglitch.SolarSim.NagApi;
import net.notaglitch.SolarSim.NagSocial;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

/**
 * Independent, strictly read-only HTTP map on the relay's port - 1.
 * Guests may inspect galaxy topology; personal discovery/colonies/events
 * require a real Not a Glitch OAuth session, verified at Accounts.
 *
 * Deploy browser OAuth behind HTTPS with a registered redirect:
 * SOLARSIM_MAP_PUBLIC_URL=https://map.example.com
 * SOLARSIM_MAP_NAG_CLIENT_ID=<registered client>
 * SOLARSIM_MAP_NAG_CLIENT_SECRET=<registered secret>
 * callback: https://map.example.com/auth/callback
 * No bearer tokens or continuity tokens are accepted from map clients.
 */
final class GalaxyMapService implements AutoCloseable {
    private static final SecureRandom RANDOM=new SecureRandom();
    private static final String ACCOUNT_URL="https://accounts.notaglitch.net";
    private static final long FLOW_TTL=600_000L,SESSION_TTL=86_400_000L;
    private final HttpServer server;
    private final String publicUrl,clientId,clientSecret,redirect;
    private final boolean oauth;
    private final ConcurrentHashMap<String,Flow> flows=new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String,Session> sessions=new ConcurrentHashMap<>();
    private final HttpClient client=HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(8)).build();
    private volatile boolean running=true;

    static final class Flow {
        final String verifier;
        final long expires;
        Flow(String v){verifier=v;expires=System.currentTimeMillis()+FLOW_TTL;}
    }
    static final class Session {
        volatile String access,refresh,id,username;
        volatile long accessExpires,verifyAfter;
        final long expires=System.currentTimeMillis()+SESSION_TTL;
        Session(String a,String r,long ttl,NagSocial.Profile user) {
            access=a;refresh=r;accessExpires=System.currentTimeMillis()+ttl*1000L;
            id=user.id;username=user.username;verifyAfter=System.currentTimeMillis()+120_000L;
        }
    }

    GalaxyMapService(int relayPort) throws IOException {
        int port=relayPort-1;
        if(port<1024)throw new IllegalArgumentException("Map port must be >= 1024");
        publicUrl=env("SOLARSIM_MAP_PUBLIC_URL").replaceAll("/+$","");
        clientId=env("SOLARSIM_MAP_NAG_CLIENT_ID");
        clientSecret=env("SOLARSIM_MAP_NAG_CLIENT_SECRET");
        oauth=publicUrl.startsWith("https://")&&!clientId.isBlank()&&!clientSecret.isBlank();
        redirect=publicUrl+"/auth/callback";
        // Bind independently from relay (N) and loopback-only admin panel (N+1).
        server=HttpServer.create(new InetSocketAddress(port),32);
        server.createContext("/api/galaxy",this::galaxy);
        server.createContext("/api/me",this::me);
        server.createContext("/auth/start",this::startLogin);
        server.createContext("/auth/callback",this::callback);
        server.createContext("/auth/logout",this::logout);
        server.createContext("/map.js",x->resource(x,"/map.js","text/javascript; charset=utf-8"));
        server.createContext("/map.css",x->resource(x,"/map.css","text/css; charset=utf-8"));
        server.createContext("/health",x->{
            if(!method(x,"GET"))return;
            respond(x,200,"application/json","{\"ok\":true}",null);
        });
        server.createContext("/",x->{
            if(!method(x,"GET"))return;
            if(!x.getRequestURI().getPath().equals("/")){respond(x,404,"text/plain","Not found",null);return;}
            resource(x,"/map.html","text/html; charset=utf-8");
        });
        server.setExecutor(Executors.newFixedThreadPool(4,r->{
            Thread t=new Thread(r,"galaxy-map-http");t.setDaemon(true);return t;
        }));
        server.start();
        System.out.println("Read-only galaxy map: http://127.0.0.1:"+port+
            (oauth?" (NAG OAuth configured)":" (NAG OAuth not configured; guest mode only)"));
    }
    private String home(){return oauth?publicUrl+"/":"/";}
    private static String env(String key){return System.getenv().getOrDefault(key,"").trim();}
    private static String random(int bytes){
        byte[] b=new byte[bytes];RANDOM.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }
    private static String enc(String s){return URLEncoder.encode(s,StandardCharsets.UTF_8);}
    private static boolean method(HttpExchange x,String expected)throws IOException{
        if(!x.getRequestMethod().equals(expected)){
            x.getResponseHeaders().set("Allow",expected);
            respond(x,405,"text/plain","Method not allowed",null);return false;
        }
        return true;
    }
    private static void respond(HttpExchange x,int status,String type,String value,String cookie)throws IOException{
        byte[] bytes=value.getBytes(StandardCharsets.UTF_8);
        x.getResponseHeaders().set("Content-Type",type);
        x.getResponseHeaders().set("Cache-Control","no-store, max-age=0");
        x.getResponseHeaders().set("X-Content-Type-Options","nosniff");
        x.getResponseHeaders().set("Referrer-Policy","no-referrer");
        x.getResponseHeaders().set("X-Frame-Options","DENY");
        x.getResponseHeaders().set("Content-Security-Policy",
            "default-src 'none'; script-src 'self'; style-src 'self'; connect-src 'self'; img-src 'self'; base-uri 'none'; form-action 'self'; frame-ancestors 'none'");
        if(cookie!=null)x.getResponseHeaders().add("Set-Cookie",cookie);
        x.sendResponseHeaders(status,bytes.length);
        try(OutputStream out=x.getResponseBody()){out.write(bytes);}
    }
    private static void redirect(HttpExchange x,String url,String cookie)throws IOException{
        x.getResponseHeaders().set("Location",url);
        x.getResponseHeaders().set("Cache-Control","no-store");
        x.getResponseHeaders().set("Referrer-Policy","no-referrer");
        if(cookie!=null)x.getResponseHeaders().add("Set-Cookie",cookie);
        x.sendResponseHeaders(302,-1);x.close();
    }
    private String cookie(String name,String value,long age){
        // All credential-bearing cookies are secure: browsers only send them
        // over HTTPS (except the browser's special localhost behavior).
        return name+"="+value+"; Path=/; Max-Age="+age+
            "; HttpOnly; SameSite=Lax; Secure";
    }
    private static String readCookie(HttpExchange x,String name){
        String raw=x.getRequestHeaders().getFirst("Cookie");
        if(raw==null)return "";
        for(String part:raw.split(";")){
            String s=part.trim();
            if(s.startsWith(name+"="))return s.substring(name.length()+1);
        }
        return "";
    }
    private static String query(HttpExchange x,String name){
        String raw=x.getRequestURI().getRawQuery();
        if(raw==null||raw.length()>4096)return "";
        for(String pair:raw.split("&")){
            int i=pair.indexOf('=');
            if(i>0&&pair.substring(0,i).equals(name))
                return URLDecoder.decode(pair.substring(i+1),StandardCharsets.UTF_8);
        }
        return "";
    }
    private static String tokenBody(JSONObject json,String field){return json.optString(field,"");}
    private JSONObject tokenRequest(Map<String,String> form)throws IOException,InterruptedException{
        StringJoiner body=new StringJoiner("&");
        for(Map.Entry<String,String> item:form.entrySet())
            body.add(enc(item.getKey())+"="+enc(item.getValue()));
        String basic=Base64.getEncoder().encodeToString(
            (enc(clientId)+":"+enc(clientSecret)).getBytes(StandardCharsets.UTF_8));
        HttpRequest req=HttpRequest.newBuilder(URI.create(ACCOUNT_URL+"/oauth/token"))
            .timeout(Duration.ofSeconds(10))
            .header("Authorization","Basic "+basic)
            .header("Content-Type","application/x-www-form-urlencoded")
            .header("Accept","application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body.toString())).build();
        HttpResponse<String> res=client.send(req,HttpResponse.BodyHandlers.ofString());
        if(res.statusCode()!=200||res.body().length()>32_000)
            throw new IOException("NAG OAuth token request failed ("+res.statusCode()+")");
        return new JSONObject(res.body());
    }
    private Session verifiedSession(HttpExchange x){
        String key=readCookie(x,"ssmap_sid");
        Session s=sessions.get(key);
        if(s==null||s.expires<System.currentTimeMillis()){sessions.remove(key);return null;}
        synchronized(s){
            try {
                long now=System.currentTimeMillis();
                if(s.accessExpires<now+30_000L){
                    if(s.refresh==null||s.refresh.isEmpty())throw new IOException("No refresh token");
                    JSONObject t=tokenRequest(Map.of("grant_type","refresh_token",
                        "refresh_token",s.refresh));
                    s.access=t.getString("access_token");
                    s.refresh=t.optString("refresh_token",s.refresh);
                    s.accessExpires=now+Math.max(30,Math.min(900,t.optLong("expires_in",900)))*1000L;
                    s.verifyAfter=0;
                }
                if(s.verifyAfter<now){
                    NagSocial.Profile identity=NagApi.userInfo(s.access);
                    if(identity==null||!identity.signedIn()||!identity.id.equals(s.id))
                        throw new IOException("Invalid account session");
                    s.username=identity.username;s.verifyAfter=now+120_000L;
                }
                return s;
            }catch(Exception invalid){sessions.remove(key);return null;}
        }
    }
    private void startLogin(HttpExchange x)throws IOException{
        if(!method(x,"GET"))return;
        if(!oauth){respond(x,503,"text/plain",
            "Map login is unavailable until a NAG OAuth client and HTTPS public URL are configured.",null);return;}
        flows.entrySet().removeIf(e->e.getValue().expires<System.currentTimeMillis());
        if(flows.size()>1000){respond(x,429,"text/plain","Too many sign-in requests",null);return;}
        String state=random(24),verifier=random(32);
        flows.put(state,new Flow(verifier));
        String challenge;
        try{
            byte[] bytes=MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
            challenge=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        }catch(Exception e){throw new IOException("SHA-256 unavailable",e);}
        String url=ACCOUNT_URL+"/oauth/authorize?response_type=code&client_id="+enc(clientId)
            +"&redirect_uri="+enc(redirect)+"&state="+enc(state)
            +"&code_challenge="+enc(challenge)+"&code_challenge_method=S256";
        redirect(x,url,cookie("ssmap_flow",state,600));
    }
    private void callback(HttpExchange x)throws IOException{
        if(!method(x,"GET"))return;
        String state=query(x,"state"),bound=readCookie(x,"ssmap_flow");
        Flow flow=flows.remove(state);
        if(!oauth||flow==null||flow.expires<System.currentTimeMillis()||
            !state.equals(bound)||query(x,"error").length()>0){
            redirect(x,home()+"?signin=expired",cookie("ssmap_flow","",0));return;
        }
        String code=query(x,"code");
        if(code.isBlank()||code.length()>256){redirect(x,home()+"?signin=failed",null);return;}
        try{
            JSONObject token=tokenRequest(Map.of(
                "grant_type","authorization_code","code",code,
                "redirect_uri",redirect,"code_verifier",flow.verifier));
            String access=token.getString("access_token");
            NagSocial.Profile identity=NagApi.userInfo(access);
            if(identity==null||!identity.signedIn())throw new IOException("NAG profile unavailable");
            Session s=new Session(access,token.optString("refresh_token",""),
                Math.max(30,Math.min(900,token.optLong("expires_in",900))),identity);
            String id=random(32);
            sessions.put(id,s);
            redirect(x,home(),cookie("ssmap_sid",id,86400));
        }catch(Exception failed){
            redirect(x,home()+"?signin=failed",cookie("ssmap_flow","",0));
        }
    }
    private void logout(HttpExchange x)throws IOException{
        if(!method(x,"POST"))return;
        sessions.remove(readCookie(x,"ssmap_sid"));
        respond(x,200,"application/json","{\"ok\":true}",cookie("ssmap_sid","",0));
    }
    private void me(HttpExchange x)throws IOException{
        if(!method(x,"GET"))return;
        Session s=verifiedSession(x);
        JSONObject obj=new JSONObject();
        obj.put("loginAvailable",oauth);
        obj.put("user",s==null?JSONObject.NULL:
            new JSONObject().put("id",s.id).put("username",s.username));
        respond(x,200,"application/json",obj.toString(),null);
    }
    private void galaxy(HttpExchange x)throws IOException{
        if(!method(x,"GET"))return;
        if(!x.getRequestURI().getPath().equals("/api/galaxy")){
            respond(x,404,"text/plain","Not found",null);return;
        }
        Session s=verifiedSession(x);
        DedicatedHost host=SolarSimServer.game;
        String json=host==null?"{\"running\":false}":host.galaxyMapSnapshot(s==null?null:s.id);
        respond(x,200,"application/json",json,null);
    }
    private static void resource(HttpExchange x,String path,String type)throws IOException{
        if(!method(x,"GET"))return;
        try(InputStream stream=GalaxyMapService.class.getResourceAsStream(path)){
            if(stream==null){respond(x,404,"text/plain","Not found",null);return;}
            byte[] data=stream.readAllBytes();
            if(data.length>200_000){respond(x,500,"text/plain","Invalid resource",null);return;}
            respond(x,200,type,new String(data,StandardCharsets.UTF_8),null);
        }
    }
    @Override public void close(){running=false;server.stop(0);}
}

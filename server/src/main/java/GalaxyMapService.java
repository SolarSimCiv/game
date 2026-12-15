import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import net.notaglitch.SolarSim.DedicatedHost;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

/**
 * Read-only dedicated galaxy viewer. The SolarSim website owns Not a Glitch OAuth.
 * This server proves it is registered using its existing private server-panel token.
 * The website issues a single-use, per-server, read-only viewer grant after the
 * user's normal website login. Neither NAG tokens nor SolarSim website cookies
 * are sent to the game server.
 *
 * The viewer's own cookie is limited to this one host, 30 minutes, and read-only
 * map access; a verified website session is required while the grant is valid.
 * Use HTTPS reverse-proxying when exposing personal map data over the internet.
 */
final class GalaxyMapService implements AutoCloseable {
    private static final SecureRandom RANDOM=new SecureRandom();
    private static final long FLOW_TTL=300_000L, SESSION_TTL=1_800_000L;
    private static final String BROKER_URL="https://solarsim.fun/api/map-auth/";
    private final HttpServer server;
    private final String serverId,registrationToken,brokerUrl;
    private final boolean linked,secureCookie;
    private final ConcurrentHashMap<String,Flow> flows=new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String,Session> sessions=new ConcurrentHashMap<>();
    private final HttpClient client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();

    private static final class Flow {
        final String remoteFlow;
        final long expires=System.currentTimeMillis()+FLOW_TTL;
        volatile long lastPoll;
        Flow(String flow){remoteFlow=flow;}
    }
    private static final class Session {
        final String id,username,grant;
        final long expires=System.currentTimeMillis()+SESSION_TTL;
        volatile long verifyAfter=System.currentTimeMillis()+90_000L;
        Session(String id,String username,String grant){
            this.id=id;this.username=username;this.grant=grant;
        }
    }

    GalaxyMapService(int relayPort,Path dataDir)throws IOException {
        this(relayPort,dataDir,null);
    }

    // Package-private loopback injection for integration tests; production uses HTTPS.
    GalaxyMapService(int relayPort,Path dataDir,String localBroker)throws IOException {
        int port=relayPort-1;
        if(port<1024)throw new IllegalArgumentException("Map port must be >= 1024");
        Properties registered=new Properties();
        Path credentialPath=dataDir.resolve(".server-panel.properties");
        try {
            if(Files.isRegularFile(credentialPath))
                try(InputStream in=Files.newInputStream(credentialPath)){registered.load(in);}
        } catch(IOException e) {
            System.err.println("[galaxy-map] Server registration cannot be read: "+e.getMessage());
        }
        serverId=registered.getProperty("serverId","");
        registrationToken=registered.getProperty("token","");
        linked=serverId.matches("[a-f0-9-]{36}")&&registrationToken.matches("[A-Za-z0-9_-]{43}");
        secureCookie=System.getenv().getOrDefault("SOLARSIM_MAP_PUBLIC_URL","")
            .trim().startsWith("https://");
        String testBroker=localBroker==null?"":localBroker.trim();
        // Only loopback test brokers can override the production HTTPS website.
        brokerUrl=testBroker.matches("http://(?:localhost|127[.]0[.]0[.]1):[0-9]{2,5}/api/map-auth/")
            ?testBroker:BROKER_URL;
        server=HttpServer.create(new InetSocketAddress(port),32);
        server.createContext("/api/galaxy",this::galaxy);
        server.createContext("/api/me",this::me);
        server.createContext("/auth/start",this::startLogin);
        server.createContext("/auth/logout",this::logout);
        server.createContext("/map.js",x->resource(x,"/map.js","text/javascript; charset=utf-8"));
        server.createContext("/map.css",x->resource(x,"/map.css","text/css; charset=utf-8"));
        server.createContext("/health",x->{
            if(!method(x,"GET"))return;
            respond(x,200,"application/json","{\"ok\":true}",null);
        });
        server.createContext("/",x->{
            if(!method(x,"GET"))return;
            if(!x.getRequestURI().getPath().equals("/")){
                respond(x,404,"text/plain","Not found",null);return;
            }
            resource(x,"/map.html","text/html; charset=utf-8");
        });
        server.setExecutor(Executors.newFixedThreadPool(4,r->{
            Thread t=new Thread(r,"galaxy-map-http");t.setDaemon(true);return t;
        }));
        server.start();
        System.out.println("Read-only galaxy map: http://127.0.0.1:"+port+
            (linked?" (NAG account check via SolarSim website)":
                " (guest mode; link server at https://solarsim.fun/server-panel to enable NAG sign-in)"));
    }
    private static String random(int bytes){
        byte[] b=new byte[bytes];RANDOM.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }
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
        // In production use a HTTPS reverse proxy and SOLARSIM_MAP_PUBLIC_URL=https://...
        // Direct HTTP remains supported for LAN and localhost read-only viewers.
        return name+"="+value+"; Path=/; Max-Age="+age+
            "; HttpOnly; SameSite=Lax"+(secureCookie?"; Secure":"");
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
    private JSONObject broker(String action,JSONObject values)throws IOException {
        if(!linked)throw new IOException("Server is not linked to the SolarSim website.");
        JSONObject body=new JSONObject(values.toString()).put("serverId",serverId);
        HttpRequest request=HttpRequest.newBuilder(URI.create(brokerUrl+action))
            .timeout(Duration.ofSeconds(10))
            .header("Authorization","Bearer "+registrationToken)
            .header("Content-Type","application/json")
            .header("Accept","application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body.toString(),StandardCharsets.UTF_8))
            .build();
        try{
            HttpResponse<String> response=client.send(request,HttpResponse.BodyHandlers.ofString());
            if(response.body().length()>8192)
                throw new IOException("Invalid map auth reply");
            if(response.statusCode()<200||response.statusCode()>=300)
                throw new IOException("Map authorization rejected (HTTP "+response.statusCode()+")");
            return new JSONObject(response.body());
        }catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException("Map authorization interrupted",e);}
        catch(IllegalArgumentException e){throw new IOException("Invalid map authorization response",e);}
    }
    private Session verifiedSession(HttpExchange x){
        String key=readCookie(x,"ssmap_sid");
        if(key.isEmpty())return null;
        Session session=sessions.get(key);
        if(session==null)return null;
        if(session.expires<=System.currentTimeMillis()){
            sessions.remove(key);return null;
        }
        synchronized(session){
            long now=System.currentTimeMillis();
            if(now>=session.verifyAfter){
                try{
                    JSONObject verified=broker("verify",new JSONObject().put("grant",session.grant));
                    JSONObject user=verified.getJSONObject("user");
                    if(!session.id.equals(user.getString("id")))
                        throw new IOException("Map account identity changed");
                    session.verifyAfter=now+90_000L;
                }catch(Exception invalid){sessions.remove(key);return null;}
            }
            return session;
        }
    }
    private void startLogin(HttpExchange x)throws IOException{
        if(!method(x,"GET"))return;
        if(!linked){
            respond(x,503,"text/plain",
                "Link this dedicated server at https://solarsim.fun/server-panel to enable viewer sign-in.",null);
            return;
        }
        flows.entrySet().removeIf(e->e.getValue().expires<System.currentTimeMillis());
        if(flows.size()>=1000){
            respond(x,429,"text/plain","Too many sign-in requests",null);return;
        }
        try{
            JSONObject request=broker("create",new JSONObject());
            String remote=request.getString("flow"),url=request.getString("loginUrl");
            if(!remote.matches("[A-Za-z0-9_-]{43}")||
                !url.startsWith("https://solarsim.fun/map-connect?flow="+remote))
                throw new IOException("Invalid map sign-in destination");
            String state=random(32);
            flows.put(state,new Flow(remote));
            redirect(x,url,cookie("ssmap_pending",state,300));
        }catch(Exception e){
            respond(x,503,"text/plain","Map login is temporarily unavailable. Try again.",null);
        }
    }
    private Session pendingSession(HttpExchange x){
        String state=readCookie(x,"ssmap_pending");
        Flow flow=flows.get(state);
        if(flow==null)return null;
        long now=System.currentTimeMillis();
        if(now>=flow.expires){flows.remove(state);return null;}
        synchronized(flow){
            if(now-flow.lastPoll<1800)return null;
            flow.lastPoll=now;
            try{
                JSONObject answer=broker("claim",new JSONObject().put("flow",flow.remoteFlow));
                if(!"approved".equals(answer.optString("status")))return null;
                JSONObject user=answer.getJSONObject("user");
                String grant=answer.getString("grant");
                if(!grant.matches("[A-Za-z0-9_-]{43}"))return null;
                Session session=new Session(user.getString("id"),user.optString("username"),grant);
                String sessionKey=random(32);
                sessions.put(sessionKey,session);
                flows.remove(state);
                x.getResponseHeaders().add("Set-Cookie",cookie("ssmap_pending","",0));
                x.getResponseHeaders().add("Set-Cookie",cookie("ssmap_sid",sessionKey,1800));
                return session;
            }catch(Exception error){
                // Pending or expired requests remain guests; the website controls approval.
                return null;
            }
        }
    }
    private void me(HttpExchange x)throws IOException{
        if(!method(x,"GET"))return;
        Session session=verifiedSession(x);
        if(session==null)session=pendingSession(x);
        JSONObject result=new JSONObject()
            .put("loginAvailable",linked)
            .put("user",session==null?JSONObject.NULL:
                new JSONObject().put("id",session.id).put("username",session.username));
        respond(x,200,"application/json",result.toString(),null);
    }
    private void galaxy(HttpExchange x)throws IOException{
        if(!method(x,"GET"))return;
        if(!x.getRequestURI().getPath().equals("/api/galaxy")){
            respond(x,404,"text/plain","Not found",null);return;
        }
        Session session=verifiedSession(x);
        DedicatedHost host=SolarSimServer.game;
        String json=host==null?"{\"running\":false}":
            host.galaxyMapSnapshot(session==null?null:session.id);
        respond(x,200,"application/json",json,null);
    }
    private void logout(HttpExchange x)throws IOException{
        if(!method(x,"POST"))return;
        Session session=sessions.remove(readCookie(x,"ssmap_sid"));
        if(session!=null){
            try{broker("revoke",new JSONObject().put("grant",session.grant));}
            catch(Exception ignored){/* Session is already removed locally. */}
        }
        x.getResponseHeaders().add("Set-Cookie",cookie("ssmap_pending","",0));
        respond(x,200,"application/json","{\"ok\":true}",cookie("ssmap_sid","",0));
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
    @Override public void close(){server.stop(0);}
}

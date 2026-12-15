import com.sun.net.httpserver.HttpServer;
import org.json.JSONObject;
import org.junit.Test;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

public class GalaxyMapBrokerTest {
    @Test public void registeredViewerExchangesWebsiteApprovalForScopedLocalCookie() throws Exception {
        Path dir=Files.createTempDirectory("galaxy-broker-test");
        String id="1f7c2182-36a9-428d-9b16-a8cc6e9c2bbe";
        String token="a".repeat(43),flow="b".repeat(43),grant="c".repeat(43);
        Properties registration=new Properties();
        registration.setProperty("serverId",id);
        registration.setProperty("token",token);
        try(var output=Files.newOutputStream(dir.resolve(".server-panel.properties"))){
            registration.store(output,"test");
        }
        AtomicInteger claimed=new AtomicInteger(),revoked=new AtomicInteger();
        HttpServer mock=HttpServer.create(new InetSocketAddress("127.0.0.1",0),4);
        mock.createContext("/api/map-auth/",x->{
            String route=x.getRequestURI().getPath();
            String reply;
            int status=200;
            try{
                JSONObject request=new JSONObject(new String(x.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
                if(!("Bearer "+token).equals(x.getRequestHeaders().getFirst("Authorization"))||
                   !id.equals(request.optString("serverId")))throw new IllegalArgumentException("Invalid server");
                if(route.endsWith("/create")){
                    status=201;
                    reply=new JSONObject().put("flow",flow)
                        .put("loginUrl","https://solarsim.fun/map-connect?flow="+flow).toString();
                } else if(route.endsWith("/claim")){
                    claimed.incrementAndGet();
                    reply=new JSONObject().put("status","approved")
                        .put("grant",grant)
                        .put("user",new JSONObject().put("id","player-id").put("username","PlayerOne")).toString();
                } else if(route.endsWith("/verify")){
                    reply=new JSONObject().put("ok",true)
                        .put("user",new JSONObject().put("id","player-id").put("username","PlayerOne")).toString();
                } else if(route.endsWith("/revoke")){
                    revoked.incrementAndGet();
                    reply="{\"ok\":true}";
                } else throw new IllegalArgumentException("Unknown request");
            }catch(Exception e){
                status=400;
                reply=new JSONObject().put("error","test broker rejected request").toString();
            }
            byte[] bytes=reply.getBytes(StandardCharsets.UTF_8);
            x.getResponseHeaders().add("Content-Type","application/json");
            x.sendResponseHeaders(status,bytes.length);
            try(var out=x.getResponseBody()){out.write(bytes);}
        });
        mock.start();
        int mapPort;
        try(var socket=new java.net.ServerSocket(0)){mapPort=socket.getLocalPort();}
        if(mapPort<1025||mapPort>65533){mock.stop(0);return;}
        HttpClient client=HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(Duration.ofSeconds(3)).build();
        String base="http://127.0.0.1:"+mapPort;
        try(GalaxyMapService map=new GalaxyMapService(mapPort+1,dir,
                "http://127.0.0.1:"+mock.getAddress().getPort()+"/api/map-auth/")){
            JSONObject guest=new JSONObject(request(client,base+"/api/me","GET",null).body());
            assertTrue(guest.getBoolean("loginAvailable"));
            assertTrue(guest.isNull("user"));
            var login=request(client,base+"/auth/start","GET",null);
            assertEquals(302,login.statusCode());
            assertEquals("https://solarsim.fun/map-connect?flow="+flow,
                login.headers().firstValue("Location").orElse(""));
            String pending=login.headers().firstValue("Set-Cookie").orElse("").split(";",2)[0];
            assertTrue(pending.startsWith("ssmap_pending="));
            var accepted=request(client,base+"/api/me","GET",pending);
            JSONObject authorized=new JSONObject(accepted.body());
            assertEquals("player-id",authorized.getJSONObject("user").getString("id"));
            assertEquals(1,claimed.get());
            String sessionCookie=accepted.headers().allValues("Set-Cookie").stream()
                .filter(s->s.startsWith("ssmap_sid=")).findFirst().orElse("").split(";",2)[0];
            assertTrue("Viewer-only cookie must be issued",sessionCookie.startsWith("ssmap_sid="));
            var signed=request(client,base+"/api/me","GET",sessionCookie);
            assertEquals("player-id",new JSONObject(signed.body()).getJSONObject("user").getString("id"));
            // The account's real NAG token and website session never enter the map response.
            assertFalse(signed.body().contains("oauth"));
            assertFalse(signed.body().contains("access_token"));
            var logout=request(client,base+"/auth/logout","POST",sessionCookie);
            assertEquals(200,logout.statusCode());
            assertEquals(1,revoked.get());
            assertTrue(new JSONObject(request(client,base+"/api/me","GET",sessionCookie).body()).isNull("user"));
        } finally{
            mock.stop(0);
        }
    }

    private static HttpResponse<String> request(HttpClient client,String url,String method,String cookie)
            throws Exception {
        HttpRequest.Builder b=HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(8));
        if(cookie!=null)b.header("Cookie",cookie);
        if(method.equals("POST"))b.POST(HttpRequest.BodyPublishers.noBody());
        else b.GET();
        return client.send(b.build(),HttpResponse.BodyHandlers.ofString());
    }
}

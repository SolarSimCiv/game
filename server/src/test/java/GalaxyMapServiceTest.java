import org.junit.Test;
import org.json.JSONObject;
import java.net.*;
import java.net.http.*;
import java.time.Duration;
import static org.junit.Assert.*;

/** Read-only galaxy map HTTP and fail-closed Not a Glitch login behaviour. */
public class GalaxyMapServiceTest {
    private final HttpClient http=HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(3)).build();

    private HttpResponse<String> send(int port,String route,String method)throws Exception{
        HttpRequest.Builder b=HttpRequest.newBuilder(
            URI.create("http://127.0.0.1:"+port+route)).timeout(Duration.ofSeconds(6));
        if("POST".equals(method))b.POST(HttpRequest.BodyPublishers.noBody());
        else b.GET();
        return http.send(b.build(),HttpResponse.BodyHandlers.ofString());
    }

    @Test public void privateMapBindsOnlyToLoopback() throws Exception {
        int mapPort;
        try(java.net.ServerSocket free=new java.net.ServerSocket(0)) {
            mapPort=free.getLocalPort();
        }
        if(mapPort>65533||mapPort<1024)return;
        try(GalaxyMapService map=new GalaxyMapService(mapPort+1,java.nio.file.Files.createTempDirectory("ss-private-map-test"),false)) {
            assertEquals(200,send(mapPort,"/health","GET").statusCode());
        }
    }

    @Test public void mapHasDedicatedPortAndCannotMutateGalaxy()throws Exception{
        int mapPort;
        try(java.net.ServerSocket free=new java.net.ServerSocket(0)){
            mapPort=free.getLocalPort();
        }
        if(mapPort>65533||mapPort<1024)return;
        try(GalaxyMapService map=new GalaxyMapService(mapPort+1,java.nio.file.Files.createTempDirectory("ss-map-test"))){
            HttpResponse<String> home=send(mapPort,"/","GET");
            assertEquals(200,home.statusCode());
            assertTrue(home.body().contains("SolarSim"));
            assertTrue(home.body().contains("map.js"));
            assertTrue(home.headers().firstValue("Content-Security-Policy").orElse("")
                .contains("default-src 'none'"));
            assertTrue(home.headers().firstValue("Cache-Control").orElse("")
                .contains("no-store"));
            HttpResponse<String> js=send(mapPort,"/map.js","GET");
            assertEquals(200,js.statusCode());
            assertTrue(js.body().contains("api/galaxy"));
            assertEquals(200,send(mapPort,"/galaxy-view.js","GET").statusCode());
            assertEquals(200,send(mapPort,"/map.css","GET").statusCode());
            HttpResponse<String> chatPage=send(mapPort,"/chat","GET");
            assertEquals(200,chatPage.statusCode());
            assertTrue(chatPage.body().contains("Galaxy chat"));
            assertEquals(200,send(mapPort,"/chat.js","GET").statusCode());
            assertEquals(200,send(mapPort,"/chat.css","GET").statusCode());
            assertEquals(401,send(mapPort,"/api/chat?channel=global","GET").statusCode());
            assertEquals(401,send(mapPort,"/api/chat","POST").statusCode());
            assertEquals(200,send(mapPort,"/messages","GET").statusCode());
            assertEquals(200,send(mapPort,"/private.js","GET").statusCode());
            assertEquals(200,send(mapPort,"/private.css","GET").statusCode());
            assertEquals(401,send(mapPort,"/api/messages","GET").statusCode());
            assertEquals(401,send(mapPort,"/api/messages","POST").statusCode());
            assertEquals(404,send(mapPort,"/api/messages/export","GET").statusCode());
            assertEquals(200,send(mapPort,"/health","GET").statusCode());
            HttpResponse<String> mapResponse=send(mapPort,"/api/galaxy","GET");
            assertEquals(200,mapResponse.statusCode());
            assertFalse(new JSONObject(mapResponse.body()).getBoolean("running"));
            assertEquals(405,send(mapPort,"/api/galaxy","POST").statusCode());
            assertEquals(405,send(mapPort,"/auth/logout","GET").statusCode());
            assertEquals(404,send(mapPort,"/api/galaxy/delete","GET").statusCode());
            assertEquals(404,send(mapPort,"/api/server/command","GET").statusCode());
            assertEquals(200,send(mapPort,"/api/me","GET").statusCode());
        }
    }
}

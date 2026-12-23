import org.junit.*;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;

/** The galaxy map sent through the game port: only for the server's own game, and only while it is public. */
public class PublicGalaxyMapTest {
    private final boolean wasPublic=SolarSimRelay.publicRelay;
    private volatile String shown="ABCDEF";

    @Before public void shareMap(){
        SolarSimRelay.publicRelay=true;
        SolarSimRelay.mapJson=()->"{\"name\":\"Andromède\"}".getBytes(StandardCharsets.UTF_8);
        SolarSimRelay.mapCode=()->shown;
    }
    @After public void stopSharing()throws Exception{
        // the relay gives a room up only once it notices its host has gone; until then the next test can't have its code
        for(int i=0;i<500&&(SolarSimRelay.rooms.containsKey("ABCDEF")||SolarSimRelay.rooms.containsKey("BCDEFG"));i++)Thread.sleep(10);
        SolarSimRelay.publicRelay=wasPublic;
        SolarSimRelay.mapJson=null;SolarSimRelay.mapCode=null;SolarSimRelay.mapAsks.clear();SolarSimRelay.listAsks.clear();
    }
    /** what the relay answers to one request; keep: the socket stays open (a host) */
    private static Socket ask(String line)throws Exception{
        try(ServerSocket door=new ServerSocket(0)){
            Socket client=new Socket("127.0.0.1",door.getLocalPort()),server=door.accept();
            client.setSoTimeout(5000);
            Thread t=new Thread(()->{try{SolarSimRelay.handle(server);}catch(IOException ignored){}});
            t.setDaemon(true);t.start();
            client.getOutputStream().write((line+"\n").getBytes(StandardCharsets.UTF_8));
            return client;
        }
    }
    private static String all(String line)throws Exception{
        try(Socket s=ask(line)){return new String(s.getInputStream().readAllBytes(),StandardCharsets.UTF_8);}
    }
    @Test public void sendsTheMapOfItsOwnPublicGameOnly()throws Exception{
        String answer=all("SSCIVR1 MAP ABCDEF"),json=answer.substring(answer.indexOf('\n')+1);
        assertEquals("MAP "+json.getBytes(StandardCharsets.UTF_8).length,answer.substring(0,answer.indexOf('\n')));
        assertEquals("Andromède",new JSONObject(json).getString("name"));
        assertEquals("NOMAP\n",all("SSCIVR1 MAP ABCDEG"));
        assertEquals("NOMAP\n",all("SSCIVR1 MAP"));
        shown=""; // made private, or stopped
        assertEquals("NOMAP\n",all("SSCIVR1 MAP ABCDEF"));
        SolarSimRelay.mapCode=null; // a relay on its own
        assertEquals("NOMAP\n",all("SSCIVR1 MAP ABCDEF"));
    }
    @Test public void listSaysWhichGameHasAMap()throws Exception{
        try(Socket own=ask("SSCIVR1 HOST ABCDEF PUBLIC");Socket other=ask("SSCIVR1 HOST BCDEFG PUBLIC")){
            for(Socket s:new Socket[]{own,other}){
                assertTrue(new BufferedReader(new InputStreamReader(s.getInputStream())).readLine().startsWith("ROOM "));
                s.getOutputStream().write("INFO name=x\tdedicated=1\n".getBytes(StandardCharsets.UTF_8));
            }
            Thread.sleep(300);
            String list=all("SSCIVR1 LIST");
            assertTrue(list,list.matches("(?s).*GAME ABCDEF[^\n]*\\|DM\\|.*"));
            assertTrue(list,list.matches("(?s).*GAME BCDEFG[^\n]*\\|D\\|.*"));
        }
    }
    @Test public void externalRelayReturnsOnlyItsPublicHostsMap()throws Exception{
        SolarSimRelay.mapCode=null;
        SolarSimRelay.mapJson=null;
        try(Socket host=ask("SSCIVR1 HOST ABCDEF PUBLIC")){
            BufferedReader control=new BufferedReader(new InputStreamReader(host.getInputStream(),StandardCharsets.UTF_8));
            assertEquals("ROOM ABCDEF",control.readLine());
            host.getOutputStream().write("INFO name=External\tdedicated=1\tmap=1\n".getBytes(StandardCharsets.UTF_8));
            Thread.sleep(100);
            String advertised=all("SSCIVR1 LIST");
            assertTrue(advertised,advertised.matches("(?s).*GAME ABCDEF[^\n]*\\|DM\\|.*"));
            java.util.concurrent.CompletableFuture<String> query=
                java.util.concurrent.CompletableFuture.supplyAsync(()->{
                    try {return all("SSCIVR1 MAP ABCDEF");}
                    catch(Exception ex){throw new RuntimeException(ex);}
                });
            String request=control.readLine();
            assertTrue(request,request.matches("MAPREQ [0-9a-f]{32}"));
            String token=request.substring(7);
            byte[] json="{\"name\":\"External galaxy\"}".getBytes(StandardCharsets.UTF_8);
            try(Socket reply=ask("SSCIVR1 MAPDATA ABCDEF "+token)){
                reply.getOutputStream().write(("MAP "+json.length+"\n").getBytes(StandardCharsets.UTF_8));
                reply.getOutputStream().write(json);
                reply.getOutputStream().flush();
            }
            String result=query.get(12,java.util.concurrent.TimeUnit.SECONDS);
            assertEquals("MAP "+json.length+"\n"+new String(json,StandardCharsets.UTF_8),result);
            assertEquals("NOMAP\n",all("SSCIVR1 MAP ABCDEG"));
        }
    }

    @Test public void relayRejectsMapsFromPrivateOrUnadvertisedHosts()throws Exception{
        SolarSimRelay.mapCode=null;
        SolarSimRelay.mapJson=null;
        try(Socket privateRoom=ask("SSCIVR1 HOST ABCDEF")){
            assertEquals("ROOM ABCDEF",new BufferedReader(new InputStreamReader(
                privateRoom.getInputStream(),StandardCharsets.UTF_8)).readLine());
            privateRoom.getOutputStream().write("INFO dedicated=1\tmap=1\n".getBytes(StandardCharsets.UTF_8));
            Thread.sleep(100);
            assertEquals("NOMAP\n",all("SSCIVR1 MAP ABCDEF"));
        }
        try(Socket publicRoom=ask("SSCIVR1 HOST BCDEFG PUBLIC")){
            assertEquals("ROOM BCDEFG",new BufferedReader(new InputStreamReader(
                publicRoom.getInputStream(),StandardCharsets.UTF_8)).readLine());
            publicRoom.getOutputStream().write("INFO dedicated=1\tmap=0\n".getBytes(StandardCharsets.UTF_8));
            Thread.sleep(100);
            assertEquals("NOMAP\n",all("SSCIVR1 MAP BCDEFG"));
        }
    }

    @Test public void asksAreLimited()throws Exception{
        String last="";
        for(int i=0;i<=SolarSimRelay.LISTS_PER_MIN*2&&!last.equals("BUSY\n");i++)last=all("SSCIVR1 MAP ABCDEF");
        assertEquals("BUSY\n",last);
    }
}

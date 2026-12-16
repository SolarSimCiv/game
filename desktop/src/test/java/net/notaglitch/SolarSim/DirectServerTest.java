package net.notaglitch.SolarSim;

import org.junit.Test;
import java.net.ServerSocket;
import java.net.Socket;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;

public class DirectServerTest {
    static class MockGateway implements AutoCloseable {
        final ServerSocket server;
        final Thread thread;
        MockGateway(String reply) throws Exception {
            server = new ServerSocket(0);
            thread = new Thread(() -> {
                try(Socket client=server.accept()) {
                    client.setSoTimeout(2500);
                    InputStream in=client.getInputStream();
                    StringBuilder command=new StringBuilder();
                    for(int i=0;i<60;i++){
                        int ch=in.read();
                        if(ch<0||ch==10)break;
                        command.append((char)ch);
                    }
                    if(!"SSCIVR1 LIST".equals(command.toString()))return;
                    OutputStream out=client.getOutputStream();
                    out.write(reply.getBytes(StandardCharsets.UTF_8));
                    out.flush();
                }catch(Exception ignored){}
            },"mock-private-gateway");
            thread.setDaemon(true);
            thread.start();
        }
        String address(){return "127.0.0.1:"+server.getLocalPort();}
        public void close()throws Exception{server.close();thread.join(2000);}
    }

    @Test public void verifiesPrivateDedicatedWithoutPublicDirectory() throws Exception {
        try(MockGateway gateway=new MockGateway(
                "GAME ABCD23|Centauri Private|Centauri|2|32|69|vs|DO|NA-EAST\\nEND\\n")) {
            java.util.List<Net.Found> games=Net.listPrivateServer(gateway.address(),1000);
            assertEquals(1,games.size());
            Net.Found game=games.get(0);
            assertEquals(gateway.address(),game.relay);
            assertEquals("ABCD23",game.relayCode);
            assertEquals("Centauri Private",game.name);
            assertTrue(game.direct);
            assertTrue(game.dedicated);
            assertTrue(game.accountRequired);
            assertEquals(69,game.proto);
        }
    }

    @Test public void ignoresAnEmptyOrNonDedicatedGateway() throws Exception {
        try(MockGateway gateway=new MockGateway("END\\n")){
            assertTrue(Net.listPrivateServer(gateway.address(),1000).isEmpty());
        }
        try(MockGateway gateway=new MockGateway("GAME ABCD23|Coop|A|1|4|69|coop||\\nEND\\n")){
            assertTrue(Net.listPrivateServer(gateway.address(),1000).isEmpty());
        }
    }

    @Test public void rejectsUnreachablePort() throws Exception {
        int port;
        try(ServerSocket temp=new ServerSocket(0)){port=temp.getLocalPort();}
        assertFalse(Net.probePrivateServer("127.0.0.1:"+port,600));
    }
}

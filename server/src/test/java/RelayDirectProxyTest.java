import org.junit.Test;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;

public class RelayDirectProxyTest {
    private static String readLine(Socket socket) throws Exception {
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        for(int i=0;i<256;i++){
            int b=socket.getInputStream().read();
            if(b<0||b==10)break;
            bytes.write(b);
        }
        return bytes.toString(StandardCharsets.UTF_8);
    }
    private static String query(int port,String command) throws Exception {
        try(Socket client=new Socket("127.0.0.1",port)){
            client.setSoTimeout(3000);
            client.getOutputStream().write((command+"\n").getBytes(StandardCharsets.UTF_8));
            return readLine(client);
        }
    }
    @Test public void externalRelayLocalAddressRejectsHostingAndOnlyListsOwnGalaxy() throws Exception {
        int port;
        try(ServerSocket reserve=new ServerSocket(0)){port=reserve.getLocalPort();}
        RelayDirectProxy proxy=new RelayDirectProxy("remote.example.net:47620",port,0);
        Thread thread=new Thread(()->{
            try{proxy.serve();}catch(IOException ignored){}
        },"proxy-test");
        thread.setDaemon(true);thread.start();
        boolean listening=false;
        for(int i=0;i<30;i++){
            try(Socket socket=new Socket("127.0.0.1",port)){listening=true;break;}
            catch(IOException ignored){Thread.sleep(30);}
        }
        assertTrue(listening);
        // External relay's game will appear here only if the host has a live room.
        assertEquals("END",query(port,"SSCIVR1 LIST"));
        assertEquals("PRIVATE",query(port,"SSCIVR1 HOST ABCDEF PUBLIC"));
        assertEquals("NOROOM",query(port,"SSCIVR1 JOIN 234567"));
    }
}

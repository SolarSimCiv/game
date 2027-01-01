import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Semaphore;

/**
 * Local direct-connect gateway when a dedicated galaxy registers on an external
 * public relay. Only this host's game can be listed or joined here: no HOST,
 * ACCEPT or general relay operations are accepted. Connections to the galaxy
 * are transparently forwarded to the configured external relay.
 */
final class RelayDirectProxy {
    private final String relayHost;
    private final int relayPort;
    private final int localPort, panelPort;
    private final Semaphore clients=new Semaphore(280);
    /** panelPort 0 = no panel */
    RelayDirectProxy(String external,int port,int panelPort){
        this.localPort=port;
        this.panelPort=panelPort;
        String host=external;
        int target=47620;
        int at=external.lastIndexOf(':');
        if(at>0 && at<external.length()-1 && external.substring(at+1).matches("[0-9]{1,5}")){
            host=external.substring(0,at);
            target=Integer.parseInt(external.substring(at+1));
        }
        if(host.isBlank()||target<1||target>65535)throw new IllegalArgumentException("Invalid external relay");
        relayHost=host;relayPort=target;
    }
    void serve() throws IOException {
        try(ServerSocket listener=new ServerSocket()){
            listener.setReuseAddress(true);
            listener.bind(new InetSocketAddress(localPort));
            SolarSimRelay.port=localPort;
            SolarSimRelay.panelPort=panelPort;
            SolarSimRelay.startPanel(); // existing administration UI remains loopback-only
            System.out.println("Direct-connect-only gateway on "+localPort+"; dedicated galaxy hosted via "+relayHost+":"+relayPort);
            while(!Thread.currentThread().isInterrupted()){
                Socket socket=listener.accept();
                if(!clients.tryAcquire()){socket.close();continue;}
                Thread t=new Thread(()->{
                    try(socket){handle(socket);}
                    catch(IOException ignored){}
                    finally{clients.release();}
                },"direct-connect-peer");
                t.setDaemon(true);t.start();
            }
        }
    }
    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream b=new ByteArrayOutputStream();
        for(int i=0;i<120;i++){
            int x=in.read();
            if(x<0)throw new EOFException();
            if(x==10)return b.toString(StandardCharsets.UTF_8);
            if(x==13)continue;
            b.write(x);
        }
        throw new IOException("Line too long");
    }
    private static void send(Socket s,String line) throws IOException {
        s.getOutputStream().write((line+"\n").getBytes(StandardCharsets.UTF_8));
        s.getOutputStream().flush();
    }
    private void handle(Socket guest) throws IOException {
        guest.setTcpNoDelay(true);guest.setSoTimeout(20000);
        String line=readLine(guest.getInputStream());
        if(line.equals("SSCIVR1 LIST")){
            var g=SolarSimServer.game;
            String code=g==null?"":g.code();
            if(g!=null&&g.isHosted()&&code.matches("[23456789ABCDEFGHJKMNPQRSTUVWXYZ]{6}")){
                String flags="D"+(g.locked()?"L":"")+(SolarSimServer.opts.accountRequired?"O":"")+(SolarSimRelay.mapOf(code)?"M":"");
                String name=SolarSimRelay.cleanInfo(g.galaxyName());
                send(guest,"GAME "+code+"|"+name+"|"+name+"|"+g.players()+"|"+SolarSimServer.opts.maxPlayers
                    +"|"+g.protocol()+"|"+SolarSimServer.opts.gameMode+"|"+flags+"|");
            }
            send(guest,"END");
            return;
        }
        if(line.startsWith("SSCIVR1 MAP ")){
            if(SolarSimRelay.mapOf(line.substring("SSCIVR1 MAP ".length()).trim()))SolarSimRelay.sendMap(guest);
            else send(guest,"NOMAP");
            return;
        }
        if(!line.matches("SSCIVR1 JOIN [23456789ABCDEFGHJKMNPQRSTUVWXYZ]{6}")){
            send(guest,"PRIVATE"); // no third-party hosting or generic relay here
            return;
        }
        var g=SolarSimServer.game;
        String requested=line.substring("SSCIVR1 JOIN ".length());
        if(g==null||!g.isRunning()||!requested.equals(g.code())){
            send(guest,"NOROOM");return;
        }
        try(Socket upstream=new Socket()){
            upstream.connect(new InetSocketAddress(relayHost,relayPort),7000);
            upstream.setSoTimeout(20000);
            upstream.getOutputStream().write((line+"\n").getBytes(StandardCharsets.UTF_8));
            upstream.getOutputStream().flush();
            String answer=readLine(upstream.getInputStream());
            send(guest,answer);
            if(!"OK".equals(answer))return;
            guest.setSoTimeout(0);upstream.setSoTimeout(0);
            Thread downstream=new Thread(()->copy(upstream,guest),"direct-upstream-to-player");
            downstream.setDaemon(true);downstream.start();
            copy(guest,upstream);
            try{downstream.join(1000);}catch(InterruptedException e){Thread.currentThread().interrupt();}
        }
    }
    private static void copy(Socket in,Socket out){
        try{
            in.getInputStream().transferTo(out.getOutputStream());
        }catch(IOException ignored){}
        finally{
            try{in.close();}catch(IOException ignored){}
            try{out.close();}catch(IOException ignored){}
        }
    }
}

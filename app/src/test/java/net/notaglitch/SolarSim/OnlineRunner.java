package net.notaglitch.SolarSim;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
public class OnlineRunner {
  static String mapped="";
  static void run(OnlineTest p) throws Exception {
    SimView a=p.va, b=p.vb; CivView.starEventsOn=false;
    // codes
    java.net.InetAddress ip=java.net.InetAddress.getByName("203.0.113.7");
    String code=Online.encode(ip, Net.GAME_PORT+3);
    InetSocketAddress back=Online.decode(code), back2=Online.decode(code.toLowerCase().replace("-"," ")), typed=Online.decode("198.51.100.20:5000");
    p.log("code="+code+" -> "+back+" lower/space -> "+back2+" typed -> "+typed+" junk -> "+Online.decode("hello")+" 4dig -> "+Online.decode("1234"));
    // a pretend home router speaking UPnP
    HttpServer hs=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
    int rp=hs.getAddress().getPort();
    hs.createContext("/desc.xml", ex -> { byte[] x=("<?xml version=\"1.0\"?><root><device><deviceList><device><serviceList><service><serviceType>urn:schemas-upnp-org:service:WANIPConnection:1</serviceType><controlURL>/ctl/IPConn</controlURL></service></serviceList></device></deviceList></device></root>").getBytes(); ex.sendResponseHeaders(200,0); ex.getResponseBody().write(x); ex.close(); }); // length 0 = chunked
    hs.createContext("/ctl/IPConn", ex -> { String act=ex.getRequestHeaders().getFirst("SOAPAction"); String in=new String(ex.getRequestBody().readAllBytes());
        String out; if (act.contains("AddPortMapping")) { mapped=in.replaceAll("(?s).*<NewExternalPort>(\\d+)</NewExternalPort>.*<NewInternalClient>([^<]*)<.*","ext=$1 client=$2"); out="<u:AddPortMappingResponse/>"; }
        else if (act.contains("GetExternalIPAddress")) out="<u:GetExternalIPAddressResponse><NewExternalIPAddress>203.0.113.7</NewExternalIPAddress></u:GetExternalIPAddressResponse>";
        else { mapped+=" deleted"; out="<u:DeletePortMappingResponse/>"; }
        byte[] x=("<s:Envelope><s:Body>"+out+"</s:Body></s:Envelope>").getBytes(); ex.sendResponseHeaders(200,x.length); ex.getResponseBody().write(x); ex.close(); });
    hs.start();
    Online.testLocation="http://127.0.0.1:"+rp+"/desc.xml";
    // host
    p.tap(a, SimView.U_T_NEW); p.tap(a, SimView.U_T_MULTI); p.tap(a, SimView.U_T_HOST); p.tap(a, SimView.U_T_HOST_NEW);
    a.cSeed=7919*4; a.cDirty=true; p.tap(a, SimView.U_C_CREATE); p.frames(5); p.tap(a, CivView.C_TUT_SKIP); a.selected=null;
    long t0=System.currentTimeMillis(); while (!a.coop.net.onlineDone && System.currentTimeMillis()-t0<20000) p.pump(100);
    Online.Result r=a.coop.net.online;
    p.log("online after "+(System.currentTimeMillis()-t0)+"ms: code="+(r==null?null:r.code)+" forwarded="+(r!=null&&r.forwarded)+" router saw: "+mapped);
    p.log("hud: "+a.coop.hud());
    p.log("details: "+a.coop.details());
    p.frames(2); a.toastText.clear(); p.frames(1); p.shot(a,p.ba,"online_host");
    // joiner types an address in the join box (as with a hand-forwarded router)
    p.tap(b, SimView.U_T_NEW); p.tap(b, SimView.U_T_MULTI); p.tap(b, SimView.U_T_JOIN);
    android.app.AlertDialog d=(android.app.AlertDialog)org.robolectric.shadows.ShadowDialog.getLatestDialog();
    android.widget.EditText et=findEdit(d.getWindow().getDecorView());
    p.log("dialog title: "+org.robolectric.Shadows.shadowOf(d).getTitle());
    et.setText("127.0.0.1:"+a.coop.net.server.getLocalPort());
    d.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick();
    t0=System.currentTimeMillis(); while ((b.coop==null || !b.coop.started) && System.currentTimeMillis()-t0<20000) p.pump(100);
    p.log("joined by address="+(b.coop!=null && b.coop.started)+" hud="+(b.coop!=null?b.coop.hud():null));
    p.pump(1500);
    a.civ.res[Civ.FOOD]-=20; b.civ.res[Civ.FOOD]-=30; double f0=a.civ.res[Civ.FOOD]+50; p.pump(2500);
    p.log(String.format("food both spend: host=%.1f joiner=%.1f (start %.1f)", a.civ.res[Civ.FOOD], b.civ.res[Civ.FOOD], f0));
    b.toTitle(); a.toTitle(); p.pump(1500);
    p.log("router after stop: "+mapped);
    hs.stop(0); Online.testLocation=null;
  }
  static android.widget.EditText findEdit(android.view.View v){ if (v instanceof android.widget.EditText) return (android.widget.EditText)v; if (v instanceof android.view.ViewGroup){ android.view.ViewGroup g=(android.view.ViewGroup)v; for(int i=0;i<g.getChildCount();i++){ android.widget.EditText e=findEdit(g.getChildAt(i)); if(e!=null) return e;} } return null; }
}

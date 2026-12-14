import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Resolves the ROOM HOST's approximate location, never the web visitor's.
 * Only a coarse region code is sent in public GAME records; no host IP escapes.
 */
final class HostRegion {
    private HostRegion() {}
    private static final class Entry {
        final String code; final long expires;
        Entry(String c,long e){code=c;expires=e;}
    }
    private static final ConcurrentHashMap<String,Entry> cache=new ConcurrentHashMap<>();
    private static final Pattern CODE=Pattern.compile("country_code[^A-Z]*([A-Z]{2})");
    private static final Pattern CONTINENT=Pattern.compile("continent[^a-zA-Z]*([A-Za-z ]+)");
    private static final Pattern LONGITUDE=Pattern.compile("longitude[^0-9-]*(-?[0-9]+(?:[.][0-9]+)?)");

    static boolean publicAddress(String ip){
        try{
            InetAddress a=InetAddress.getByName(ip);
            if(!(a instanceof Inet4Address)||a.isAnyLocalAddress()||a.isLoopbackAddress()||
                a.isLinkLocalAddress()||a.isSiteLocalAddress()||a.isMulticastAddress())return false;
            byte[] b=a.getAddress();
            int first=b[0]&255,second=b[1]&255,third=b[2]&255;
            return first!=0 && first<224 && !(first==100&&second>=64&&second<=127) &&
                !(first==198&&(second==18||second==19)) &&
                !(first==192&&second==0&&(third==0||third==2)) &&
                !(first==198&&second==51&&third==100) &&
                !(first==203&&second==0&&third==113);
        }catch(Exception e){return false;}
    }
    static String classify(String code,String continent,double longitude){
        switch(code){
            case "AE":case "BH":case "CY":case "IL":case "IQ":case "IR":case "JO":case "KW":
            case "LB":case "OM":case "PS":case "QA":case "SA":case "SY":case "TR":case "YE":return "ME";
            case "AF":case "BD":case "BT":case "IN":case "LK":case "MV":case "NP":case "PK":return "SA-ASIA";
            case "BN":case "ID":case "KH":case "LA":case "MM":case "MY":case "PH":case "SG":
            case "TH":case "TL":case "VN":return "SEA";
            case "CN":case "HK":case "JP":case "KP":case "KR":case "MN":case "MO":case "TW":return "EA";
        }
        switch(continent.toLowerCase(java.util.Locale.ROOT)){
            case "south america":return "SA";
            case "africa":return "AF";
            case "europe":return "EU";
            case "oceania":return "OCE";
            case "asia":return longitude>=100?"EA":"ME";
            case "north america":
                if(!Double.isFinite(longitude))return "";
                return longitude<=-108?"NA-WEST":longitude<=-90?"NA-CENTRAL":"NA-EAST";
            default:return "";
        }
    }
    private static String get(Pattern p,String json){
        Matcher m=p.matcher(json);return m.find()?m.group(1):"";
    }
    static String region(String ip){
        if(!publicAddress(ip))return ""; // local dedicated hosts inherit relay region
        long now=System.currentTimeMillis();
        Entry old=cache.get(ip);
        if(old!=null&&now<old.expires)return old.code;
        String result="";
        HttpURLConnection connection=null;
        try{
            connection=(HttpURLConnection)new URL("https://ipwho.is/"+ip).openConnection();
            connection.setConnectTimeout(2500);connection.setReadTimeout(2500);
            if(connection.getResponseCode()==200){
                byte[] bytes;
                try(java.io.InputStream stream=connection.getInputStream()){
                    bytes=stream.readNBytes(4097);
                }
                if(bytes.length<=4096){
                    String json=new String(bytes,StandardCharsets.UTF_8);
                    if("true".equals(get(Pattern.compile("success[^a-zA-Z]*(true|false)"),json))){
                        String code=get(CODE,json),cont=get(CONTINENT,json);
                        double longitude=Double.parseDouble(get(LONGITUDE,json));
                        result=classify(code,cont,longitude);
                    }
                }
            }
        }catch(Exception ignored){}finally{if(connection!=null)connection.disconnect();}
        cache.put(ip,new Entry(result,now+(result.isEmpty()?300_000L:86_400_000L)));
        return result;
    }
    static void resolve(SolarSimRelay.Room room) {
        if(!room.listed)return;
        Thread thread=new Thread(()->room.hostRegion=region(room.hostIp),"solarsim-host-region");
        thread.setDaemon(true);thread.start();
    }
}

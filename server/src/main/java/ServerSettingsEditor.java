import org.json.JSONObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Strict owner-authorized settings.yml editing. The web UI cannot write arbitrary paths,
 * add unknown YAML keys, execute shell commands or read passwords.
 * Changes are validated by the real ServerConfig parser before replacing the file.
 */
final class ServerSettingsEditor {
    private static final Set<String> ENUM=Set.of("server.mode","server.game_mode","server.account_mode","server.visibility",
            "galaxy.shape","galaxy.hyperlanes");
    private static final Set<String> BOOL=Set.of("server.offline_registration","relay.public",
            "map.enabled","server.pause_when_empty","galaxy.reveal_map","galaxy.fog_of_war","galaxy.computer_civilizations","galaxy.native_peoples","relay.no_browser","relay.no_upnp");
    private static final Set<String> INTEGER=Set.of("server.port","server.max_players","server.speed_index",
            "server.autosave_seconds","server.log_retention_days","galaxy.stars","galaxy.habitable_percentage",
            "galaxy.hazard_percentage","relay.connections_per_ip");
    private static final Set<String> TEXT=Set.of("server.name","server.password",
            "server.relay_address","server.data_dir","galaxy.seed","galaxy.scenario","galaxy.worldgen");
    private static final Set<String> ALLOWED;
    static {
        Set<String> all=new HashSet<>();
        all.addAll(ENUM);all.addAll(BOOL);all.addAll(INTEGER);all.addAll(TEXT);
        ALLOWED=Collections.unmodifiableSet(all);
    }
    private ServerSettingsEditor(){}

    static boolean requiresServiceRestart(JSONObject changes) {
        for (String key : changes.keySet()) {
            if (Set.of("server.mode","server.port","server.data_dir","server.relay_address",
                    "map.enabled","relay.public","relay.connections_per_ip",
                    "relay.no_browser","relay.no_upnp","server.log_retention_days").contains(key))
                return true;
        }
        return false;
    }

    static JSONObject read(Path path) throws IOException {
        ServerConfig c=ServerConfig.load(path);
        JSONObject out=new JSONObject();
        out.put("server.mode",c.mode).put("server.game_mode",c.gameMode)
                .put("server.account_mode",c.accountMode).put("server.offline_registration",c.offlineRegistration)
                .put("server.visibility",c.listed?"public":"private")
                .put("server.relay_address",c.relayAddress).put("server.name",c.name)
                .put("server.password_set",!c.password.isBlank()).put("server.data_dir",c.dataDir)
                .put("server.port",c.port).put("server.max_players",c.maxPlayers)
                .put("server.speed_index",c.speedIndex).put("server.pause_when_empty",c.pauseWhenEmpty)
                .put("server.autosave_seconds",c.autosaveSeconds).put("server.log_retention_days",c.logRetentionDays)
                .put("galaxy.seed",c.galaxySeed==0?"random":Long.toString(c.galaxySeed))
                .put("galaxy.shape",new String[]{"spiral","barred_spiral","elliptical","ring","irregular"}[c.galaxyShape])
                .put("galaxy.stars",c.galaxyStars).put("galaxy.habitable_percentage",c.galaxyHabitable)
                .put("galaxy.hyperlanes",new String[]{"sparse","normal","dense","very_dense"}[c.galaxyHyperlanes])
                .put("galaxy.hazard_percentage",c.galaxyHazards).put("galaxy.reveal_map",c.galaxyReveal).put("galaxy.fog_of_war",c.fogOfWar).put("galaxy.computer_civilizations",c.galaxyRivals).put("galaxy.native_peoples",c.galaxyNatives).put("galaxy.scenario",c.galaxyScenario).put("galaxy.worldgen",c.galaxyWorldGen)
                .put("map.enabled",c.mapEnabled).put("relay.public",c.publicRelay)
                .put("relay.connections_per_ip",c.connectionsPerIp)
                .put("relay.no_browser",c.noBrowser).put("relay.no_upnp",c.noUpnp);
        return out;
    }

    static synchronized String apply(Path path,JSONObject changes) throws IOException {
        if(changes==null||changes.length()==0||changes.length()>ALLOWED.size())
            throw new IOException("Supply 1.."+ALLOWED.size()+" known settings");
        if(!Files.isRegularFile(path))throw new IOException("settings.yml not found; create it locally first");
        Map<String,String> replacements=new LinkedHashMap<>();
        for(String key:changes.keySet()){
            if(!ALLOWED.contains(key))throw new IOException("Unknown setting: "+key);
            Object value=changes.opt(key);
            String rendered;
            if(BOOL.contains(key)){
                if(!(value instanceof Boolean))throw new IOException(key+" requires true or false");
                rendered=value.toString();
            }else if(INTEGER.contains(key)){
                if(!(value instanceof Number n)||!n.toString().matches("-?[0-9]{1,10}"))
                    throw new IOException(key+" requires an integer");
                rendered=n.toString();
            }else{
                if(!(value instanceof String s)||s.length()>253||
                        s.contains("\r")||s.contains("\n")||s.contains("\"")||s.contains("'")||
                        s.contains("\\")||s.contains("\0"))
                    throw new IOException(key+" contains invalid characters");
                if(!key.equals("server.password")&&key.equals("server.name")&&s.isBlank())
                    throw new IOException("Server name cannot be empty");
                rendered="\""+s+"\"";
            }
            replacements.put(key,rendered);
        }
        // The simple, strict YAML subset has section keys and 2-space scalar properties.
        List<String> lines=new ArrayList<>(Files.readAllLines(path,StandardCharsets.UTF_8));
        String section="";
        Set<String> changed=new HashSet<>();
        for(int i=0;i<lines.size();i++){
            String line=lines.get(i),trim=line.trim();
            if(!line.startsWith(" ")&&trim.endsWith(":")&&!trim.startsWith("#")){
                section=trim.substring(0,trim.length()-1);continue;
            }
            if(line.startsWith("  ")&&!line.startsWith("    ")&&!trim.startsWith("#")){
                int colon=trim.indexOf(':');
                if(colon>0){
                    String key=section+"."+trim.substring(0,colon).trim();
                    if(replacements.containsKey(key)){
                        lines.set(i,"  "+key.substring(section.length()+1)+": "+replacements.get(key));
                        changed.add(key);
                    }
                }
            }
        }
        for(String key:replacements.keySet()){
            if(changed.contains(key))continue;
            String keySection=key.substring(0,key.indexOf('.'));
            String property=key.substring(key.indexOf('.')+1);
            int insert=lines.size();
            boolean found=false;
            for(int i=0;i<lines.size();i++){
                if(lines.get(i).trim().equals(keySection+":")&&!lines.get(i).startsWith(" ")){
                    found=true;
                    insert=i+1;
                    while(insert<lines.size()&&(lines.get(insert).startsWith(" ")||
                            lines.get(insert).trim().isEmpty()||lines.get(insert).trim().startsWith("#")))insert++;
                    break;
                }
            }
            if(!found){lines.add(keySection+":");insert=lines.size();}
            lines.add(insert,"  "+property+": "+replacements.get(key));
        }
        // The installer leaves a root-owned symlink to a private, service-owned
        // config directory. Never rename over the symlink itself.
        Path actual=path.toRealPath();
        Path parent=actual.getParent();
        Path temp=Files.createTempFile(parent,".solarsim-settings-",".tmp");
        try{
            Files.write(temp,lines,StandardCharsets.UTF_8,StandardOpenOption.TRUNCATE_EXISTING);
            ServerConfig.load(temp); // Full cross-field validation including port/map compatibility.
            Path backup=actual.resolveSibling(actual.getFileName()+".bak");
            Files.copy(actual,backup,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.COPY_ATTRIBUTES);
            try{Files.setPosixFilePermissions(backup,Files.getPosixFilePermissions(actual));}
            catch(UnsupportedOperationException ignored){}
            try{Files.setPosixFilePermissions(temp,Files.getPosixFilePermissions(actual));}
            catch(UnsupportedOperationException ignored){}
            try{Files.move(temp,actual,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException e){Files.move(temp,actual,StandardCopyOption.REPLACE_EXISTING);}
            return "Saved "+changes.length()+" setting(s). Restart the server to apply them; existing galaxies are preserved.";
        }finally{Files.deleteIfExists(temp);}
    }
}

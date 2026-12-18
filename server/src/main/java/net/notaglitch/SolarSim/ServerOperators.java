package net.notaglitch.SolarSim;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Dedicated server operator identities. Immutable NAG ids and password-authenticated
 * local accounts are separated by namespaces; usernames are only a lookup label.
 * Permissions are persisted independently from the galaxy and backed up with it.
 */
public final class ServerOperators {
    private final Path file;
    private final Map<String,String> trusted=new LinkedHashMap<>();

    public ServerOperators(Path data)throws IOException{
        file=data.toAbsolutePath().normalize().resolve("operators.txt");
        if(!Files.exists(file))return;
        for(String line:Files.readAllLines(file,StandardCharsets.UTF_8)){
            String[] fields=line.split("\t",2);
            if(fields.length==2&&fields[0].matches("(nag|offline):[A-Za-z0-9._-]{1,128}")
                    &&fields[1].matches("[A-Za-z0-9._-]{1,40}"))
                trusted.put(fields[0],fields[1]);
        }
    }
    public static String identity(Net.Peer peer){
        if(peer==null || !peer.alive)return null;
        if(peer.nagAuthenticated && peer.accountId!=null &&
                peer.accountId.matches("[A-Za-z0-9._-]{1,128}"))
            return "nag:"+peer.accountId;
        if(peer.offlineAuthenticated){
            String name=OfflineAccounts.normalize(peer.name);
            if(!name.isEmpty())return "offline:"+name;
        }
        return null;
    }
    public synchronized boolean isOperator(Net.Peer peer){
        String id=identity(peer);
        return id!=null&&trusted.containsKey(id);
    }
    /** Website map authorization: the account id must come from the verified NAG session.
     * Do not authorize with a username, VS continuity token or browser-provided flag. */
    public synchronized boolean isNagOperator(String accountId) {
        return accountId!=null &&
                accountId.matches("[A-Za-z0-9._-]{1,128}") &&
                trusted.containsKey("nag:"+accountId);
    }
    public synchronized String grant(Net.Peer peer)throws IOException{
        String id=identity(peer);
        if(id==null)return "error: player has not completed account authentication";
        if(trusted.containsKey(id))return peer.name+" is already an operator";
        trusted.put(id,peer.name);try{save();}catch(IOException e){trusted.remove(id);throw e;}
        return "Operator granted to "+peer.name;
    }
    public synchronized String revoke(Net.Peer peer)throws IOException{
        String id=identity(peer);
        if(id==null)return "error: player has not completed account authentication";
        String old=trusted.remove(id);
        if(old==null)return peer.name+" is not an operator";
        try{save();}catch(IOException e){trusted.put(id,old);throw e;}
        return "Operator removed from "+peer.name;
    }
    public synchronized boolean revokeName(String username)throws IOException{
        String id=null;
        for(Map.Entry<String,String> entry:trusted.entrySet())
            if(entry.getValue().equalsIgnoreCase(username)){
                if(id!=null)return false; // ambiguous, never revoke the wrong account
                id=entry.getKey();
            }
        if(id==null)return false;
        String old=trusted.remove(id);
        try{save();}catch(IOException e){trusted.put(id,old);throw e;}
        return true;
    }
    public synchronized List<String> names(){
        return new ArrayList<>(trusted.values());
    }
    private void save()throws IOException{
        Files.createDirectories(file.getParent());
        Path tmp=Files.createTempFile(file.getParent(),".operators-", ".tmp");
        try{
            try{Files.setPosixFilePermissions(tmp,
                java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));}
            catch(UnsupportedOperationException ignored){}
            ArrayList<String> entries=new ArrayList<>();
            for(Map.Entry<String,String> row:trusted.entrySet())
                entries.add(row.getKey()+"\t"+row.getValue());
            Collections.sort(entries);
            Files.write(tmp,entries,StandardCharsets.UTF_8);
            try{Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException ignored){
                Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(tmp);}
    }
}

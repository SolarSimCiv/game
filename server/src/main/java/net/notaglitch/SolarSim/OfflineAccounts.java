package net.notaglitch.SolarSim;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** AuthMe-style, per-dedicated-server OFFLINE accounts.
 * Accounts are distinct from Not a Glitch accounts. The password never goes to
 * civilization saves, chat, logs, or server settings. The server stores only
 * salted PBKDF2-HMAC-SHA256 hashes and never trusts a client-provided UUID.
 */
public final class OfflineAccounts implements Net.OfflineAuthenticator {
    private static final int ITERATIONS=210_000;
    private static final SecureRandom RNG=new SecureRandom();
    private final Path file;
    private final Map<String,String> credentials=new HashMap<>();
    private final Map<String,Integer> failures=new ConcurrentHashMap<>();
    private final Map<String,Long> lockedUntil=new ConcurrentHashMap<>();

    public OfflineAccounts(Path data) throws IOException {
        file=data.toAbsolutePath().normalize().resolve("offline-accounts.properties");
        if(!Files.exists(file))return;
        Properties p=new Properties();
        try(java.io.InputStream in=Files.newInputStream(file)){p.load(in);}
        for(String username:p.stringPropertyNames()){
            String normalized=normalize(username),value=p.getProperty(username,"");
            if(!normalized.isEmpty() && value.matches("pbkdf2\\$[A-Za-z0-9_-]{22}\\$[A-Za-z0-9_-]{43}"))
                credentials.put(normalized,value);
        }
    }
    public static String normalize(String input){
        if(input==null)return "";
        String username=input.trim().toLowerCase(Locale.ROOT);
        return username.matches("[a-z0-9_]{3,24}")?username:"";
    }
    @Override public synchronized boolean registered(String username) {
        String key=normalize(username);
        return !key.isEmpty() && credentials.containsKey(key);
    }
    private static String b64(byte[] bytes){
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
    private static byte[] hash(char[] password, byte[] salt)throws Exception{
        PBEKeySpec spec=new PBEKeySpec(password,salt,ITERATIONS,256);
        try{return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();}
        finally{spec.clearPassword();}
    }
    private void persist()throws IOException{
        Files.createDirectories(file.getParent());
        Properties contents=new Properties();
        contents.putAll(credentials);
        Path temp=Files.createTempFile(file.getParent(),".offline-accounts-", ".tmp");
        try{
            try {
                Files.setPosixFilePermissions(temp,java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));
            }catch(UnsupportedOperationException ignored){}
            try(java.io.OutputStream out=Files.newOutputStream(temp)){contents.store(out,"SolarSim local offline account password hashes; do not publish");}
            try{Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException ignored){
                Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING);
            }
        }finally{Files.deleteIfExists(temp);}
    }
    /** Under a single lock, registering can never replace an existing password. */
    @Override public synchronized boolean authenticate(String username,char[] password,boolean register){
        String key=normalize(username);
        if(key.isEmpty()||password==null||password.length<8||password.length>100)return false;
        if(System.currentTimeMillis()<lockedUntil.getOrDefault(key,0L))return false;
        boolean exists=credentials.containsKey(key);
        if(register==exists)return false; // registration cannot overwrite; login requires existing account
        try{
            if(register){
                byte[] salt=new byte[16];RNG.nextBytes(salt);
                String value="pbkdf2$"+b64(salt)+"$"+b64(hash(password,salt));
                credentials.put(key,value);
                try{persist();}
                catch(IOException e){credentials.remove(key);throw e;}
                failures.remove(key);return true;
            }
            String[] fields=credentials.get(key).split("\\$");
            byte[] expected=Base64.getUrlDecoder().decode(fields[2]);
            byte[] given=hash(password,Base64.getUrlDecoder().decode(fields[1]));
            boolean match=MessageDigest.isEqual(expected,given);
            if(match){failures.remove(key);lockedUntil.remove(key);return true;}
        }catch(Exception failed){return false;}
        int count=failures.merge(key,1,Integer::sum);
        if(count>=5){lockedUntil.put(key,System.currentTimeMillis()+15*60_000L);failures.remove(key);}
        return false;
    }
}

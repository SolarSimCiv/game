package net.notaglitch.SolarSim;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import javax.crypto.Cipher;

/**
 * Confidential transport of short-lived NAG access tokens during the existing multiplayer handshake.
 * Never transmit OAuth refresh tokens or passwords. Host authenticity still depends on the selected
 * host/relay; a hostile first-connection relay could substitute its key. Use trusted relays for online
 * authentication until Accounts exposes a signed server-bound admission assertion.
 */
final class MultiplayerAccountCrypto {
    private MultiplayerAccountCrypto() { }

    static KeyPair generate() throws IOException {
        try {
            KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
            gen.initialize(2048, new SecureRandom());
            return gen.generateKeyPair();
        } catch (Exception error) { throw new IOException("Unable to initialize encrypted account login", error); }
    }

    static String publicKey(KeyPair identity) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(identity.getPublic().getEncoded());
    }

    static String protect(String publicKey, String accessToken) throws IOException {
        if (accessToken == null || accessToken.length() < 43 || accessToken.length() > 300)
            throw new IOException("Sign in to your Not a Glitch account before joining this server");
        try {
            byte[] encoded = Base64.getUrlDecoder().decode(publicKey);
            if (encoded.length < 200 || encoded.length > 450)
                throw new IOException("Invalid server authentication key");
            PublicKey key = KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(encoded));
            Cipher cipher = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
            cipher.init(Cipher.ENCRYPT_MODE, key);
            return Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(cipher.doFinal(accessToken.getBytes(StandardCharsets.US_ASCII)));
        } catch (IOException e) { throw e; }
        catch (Exception e) { throw new IOException("Could not establish encrypted NAG authentication", e); }
    }

    static String protectSecret(String publicKey, char[] secret) throws IOException {
        if(secret==null||secret.length<8||secret.length>100)throw new IOException("Use an 8-100 character password");
        byte[] bytes=new String(secret).getBytes(StandardCharsets.UTF_8);
        if(bytes.length>170)throw new IOException("Password is too long");
        try{
            byte[] encoded=Base64.getUrlDecoder().decode(publicKey);
            PublicKey key=KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(encoded));
            Cipher cipher=Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
            cipher.init(Cipher.ENCRYPT_MODE,key);
            return Base64.getUrlEncoder().withoutPadding().encodeToString(cipher.doFinal(bytes));
        }catch(Exception failure){throw new IOException("Unable to encrypt local account password",failure);}
        finally{java.util.Arrays.fill(bytes,(byte)0);}
    }

    static char[] revealSecret(KeyPair identity,String encrypted) throws IOException {
        if(identity==null||encrypted==null||encrypted.length()<300||encrypted.length()>450)
            throw new IOException("Invalid encrypted password");
        try{
            Cipher cipher=Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
            cipher.init(Cipher.DECRYPT_MODE,identity.getPrivate());
            byte[] bytes=cipher.doFinal(Base64.getUrlDecoder().decode(encrypted));
            try{
                String secret=new String(bytes,StandardCharsets.UTF_8);
                if(secret.length()<8||secret.length()>100)throw new IOException("Invalid password length");
                return secret.toCharArray();
            }finally{java.util.Arrays.fill(bytes,(byte)0);}
        }catch(IOException e){throw e;}
        catch(Exception failed){throw new IOException("Invalid encrypted password",failed);}
    }

    static String reveal(KeyPair identity, String encrypted) throws IOException {
        if (identity == null || encrypted == null || encrypted.length() < 300 || encrypted.length() > 450)
            throw new IOException("Invalid authentication response");
        try {
            Cipher cipher = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
            cipher.init(Cipher.DECRYPT_MODE, identity.getPrivate());
            String token = new String(cipher.doFinal(Base64.getUrlDecoder().decode(encrypted)), StandardCharsets.US_ASCII);
            if (token.length() < 43 || token.length() > 300 || !token.matches("[A-Za-z0-9_-]+"))
                throw new IOException("Invalid account access token");
            return token;
        } catch (IOException e) { throw e; }
        catch (Exception e) { throw new IOException("Account authentication decryption failed", e); }
    }
}

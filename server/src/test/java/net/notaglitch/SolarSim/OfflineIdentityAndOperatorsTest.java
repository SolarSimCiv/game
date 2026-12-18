package net.notaglitch.SolarSim;

import org.junit.Test;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import static org.junit.Assert.*;

public class OfflineIdentityAndOperatorsTest {
    private static String secret="CorrectHorseBattery#2026";

    @Test public void offlinePasswordHasSaltedHashAndSurvivesRestart()throws Exception{
        Path data=Files.createTempDirectory("solarsim-offline-auth-test");
        OfflineAccounts accounts=new OfflineAccounts(data);
        assertFalse(accounts.registered("UniquePlayer"));
        assertFalse(accounts.authenticate("UniquePlayer","weak".toCharArray(),true));
        assertTrue(accounts.authenticate("UniquePlayer",secret.toCharArray(),true));
        assertTrue(accounts.registered("uniqueplayer"));
        assertFalse("Registration never overwrites existing account",
            accounts.authenticate("UNIQUEPLAYER","DifferentPassword2026".toCharArray(),true));
        assertFalse("Incorrect password cannot log in",
            accounts.authenticate("uniqueplayer","WrongPassword2026".toCharArray(),false));
        assertTrue(accounts.authenticate("UNIQUEPLAYER",secret.toCharArray(),false));
        String saved=Files.readString(data.resolve("offline-accounts.properties"));
        assertFalse(saved.contains(secret));
        assertTrue(saved.contains("pbkdf2"));
        OfflineAccounts reload=new OfflineAccounts(data);
        assertTrue(reload.registered("UniquePlayer"));
        assertTrue(reload.authenticate("uniqueplayer",secret.toCharArray(),false));
        assertFalse(reload.authenticate("randomperson",secret.toCharArray(),false));
        assertEquals("",OfflineAccounts.normalize("untrusted user"));
        assertEquals("uniqueplayer",OfflineAccounts.normalize("UniquePlayer"));
    }

    private static void send(java.io.DataOutputStream out,String type,String body)throws Exception{
        byte[] b=(type+"\n"+body).getBytes(StandardCharsets.UTF_8);
        out.writeInt(b.length);out.write(b);out.flush();
    }
    private static Net.Msg recv(java.io.DataInputStream in)throws Exception{
        int length=in.readInt();
        assertTrue(length>0&&length<4096);
        byte[] b=new byte[length];in.readFully(b);
        String frame=new String(b,StandardCharsets.UTF_8);
        int nl=frame.indexOf('\n');
        return new Net.Msg(null,frame.substring(0,nl),frame.substring(nl+1));
    }
    @Test public void dedicatedOfflineHandshakeRequiresRealRegistrationAndPassword()throws Exception{
        Path data=Files.createTempDirectory("solarsim-auth-socket-test");
        OfflineAccounts registry=new OfflineAccounts(data);
        Net.HostOptions opt=new Net.HostOptions();
        opt.dedicated=true;opt.lan=false;opt.accountRequired=false;
        opt.offlineAuthenticator=registry;
        String before=Net.relayAddr;
        Net.relayAddr="";
        Net host=Net.startHost("Server","Offline Test",opt);
        try {
            try(Socket socket=new Socket("127.0.0.1",host.server.getLocalPort())){
                socket.setSoTimeout(5000);
                java.io.DataOutputStream out=new java.io.DataOutputStream(socket.getOutputStream());
                java.io.DataInputStream in=new java.io.DataInputStream(socket.getInputStream());
                send(out,"HELLO","OfflineHero\t"+Net.PROTO+"\t\tignored\t0");
                Net.Msg ask=recv(in);
                assertEquals("OFFLINE_AUTHREQ",ask.type);
                assertTrue(ask.body.startsWith("register\t"));
                String key=ask.body.split("\t",2)[1];
                send(out,"OFFLINE_AUTH",MultiplayerAccountCrypto.protectSecret(key,secret.toCharArray()));
                long limit=System.currentTimeMillis()+5000;
                Net.Msg admission=null;
                while(System.currentTimeMillis()<limit){
                    Net.Msg received=host.inbox.poll();
                    if(received!=null&&received.type.equals("HELLO")){admission=received;break;}
                    Thread.sleep(20);
                }
                assertNotNull("Registered player must be admitted only after password",admission);
                assertTrue(admission.from.offlineAuthenticated);
                assertFalse(admission.from.nagAuthenticated);
                assertTrue(registry.registered("OfflineHero"));
            }
            try(Socket socket=new Socket("127.0.0.1",host.server.getLocalPort())){
                socket.setSoTimeout(5000);
                java.io.DataOutputStream out=new java.io.DataOutputStream(socket.getOutputStream());
                java.io.DataInputStream in=new java.io.DataInputStream(socket.getInputStream());
                send(out,"HELLO","OfflineHero\t"+Net.PROTO+"\t\tforged-id\t0");
                Net.Msg ask=recv(in);
                assertEquals("OFFLINE_AUTHREQ",ask.type);
                assertTrue(ask.body.startsWith("login\t"));
                send(out,"OFFLINE_AUTH",MultiplayerAccountCrypto.protectSecret(
                    ask.body.split("\t",2)[1],"WrongPassword#2026".toCharArray()));
                assertEquals("OFFLINE_BAD_PASSWORD",recv(in).type);
            }
        } finally {
            host.close();Net.relayAddr=before;
        }
    }

    @Test public void operatorPermissionsAreBoundToVerifiedIdentitiesNotNames()throws Exception{
        Path data=Files.createTempDirectory("solarsim-op-test");
        try(ServerSocket server=new ServerSocket(0);
            Socket client=new Socket("127.0.0.1",server.getLocalPort());
            Socket accepted=server.accept()){
            Net.Peer peer=new Net.Peer(accepted);
            peer.name="UniqueNAGUsername";
            ServerOperators operators=new ServerOperators(data);
            assertNull("Unverified peer has no operator identity",ServerOperators.identity(peer));
            assertFalse(operators.isOperator(peer));
            assertTrue(operators.grant(peer).startsWith("error:"));
            peer.nagAuthenticated=true;
            peer.accountId="nag-immutable-123";
            assertTrue(operators.grant(peer).contains("Operator granted"));
            assertTrue(operators.isOperator(peer));
            assertTrue(operators.isNagOperator("nag-immutable-123"));
            assertFalse("Operator status cannot come from username",
                operators.isNagOperator(peer.name));
            assertFalse("Malformed account id cannot grant operator territory",
                operators.isNagOperator("../nag-immutable-123"));
            assertTrue(new ServerOperators(data).isOperator(peer));
            assertTrue(new ServerOperators(data).isNagOperator("nag-immutable-123"));
            peer.accountId="different-account-id";
            assertFalse("Same public name must not inherit operator status",operators.isOperator(peer));
            assertFalse(operators.isNagOperator(peer.accountId));
            peer.nagAuthenticated=false;
            peer.offlineAuthenticated=true;
            assertFalse("Offline login cannot impersonate online NAG account",operators.isOperator(peer));
            assertTrue(operators.grant(peer).contains("Operator granted"));
            assertTrue(operators.isOperator(peer));
            peer.offlineAuthenticated=false;
            assertFalse("Offline account must authenticate first",operators.isOperator(peer));
            peer.nagAuthenticated=true;peer.accountId="nag-immutable-123";
            assertTrue(operators.revoke(peer).contains("Operator removed"));
            assertFalse(new ServerOperators(data).isOperator(peer));
            assertFalse("De-op must revoke website map access immediately",
                operators.isNagOperator("nag-immutable-123"));
            peer.close();
        }
    }
}

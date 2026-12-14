package net.notaglitch.SolarSim;

import android.content.Context;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import java.net.InetAddress;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import static org.junit.Assert.*;

/** Native online-mode protocol tests; no live NAG credentials or external network requests. */
public class AccountAdmissionTest {
    private Net host, joiner;
    private Net.AccountVerifier original;
    private String relay;
    private static final String TEST_TOKEN = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";

    @Before public void setup() {
        original = Net.accountVerifier;
        relay = Net.relayAddr;
        Net.relayAddr = "";
    }
    @After public void tearDown() {
        if (joiner != null) joiner.close();
        if (host != null) host.close();
        Net.accountVerifier = original;
        Net.relayAddr = relay;
    }

    private Net start(boolean online) throws Exception {
        Net.HostOptions opts = new Net.HostOptions();
        opts.lan = false;
        opts.accountRequired = online;
        opts.maxPlayers = 4;
        host = Net.startHost("Host", "Galaxy", opts);
        return host;
    }
    private Net connect(String access) throws Exception {
        Net.Found found = new Net.Found();
        found.addr = InetAddress.getLoopbackAddress();
        found.port = host.server.getLocalPort();
        found.name = "Galaxy";
        found.hostName = "Host";
        found.code = "1234";
        joiner = Net.join(found, "FakeUsername", "", Civ.SP_TERRESTRIAL, access);
        return joiner;
    }
    private static boolean await(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(6);
        while (System.nanoTime() < deadline) {
            if (condition.getAsBoolean()) return true;
            Thread.sleep(15);
        }
        return condition.getAsBoolean();
    }

    @Test public void dedicatedDefaultsOnlinePlayerHostedDefaultsOffline() {
        assertTrue(new DedicatedHost.Options().accountRequired);
        assertFalse(new Net.HostOptions().accountRequired);
    }

    @Test public void encryptedTokenRoundTripAndCorruptionRejection() throws Exception {
        var pair = MultiplayerAccountCrypto.generate();
        String ciphertext = MultiplayerAccountCrypto.protect(
                MultiplayerAccountCrypto.publicKey(pair), TEST_TOKEN);
        assertFalse(ciphertext.contains(TEST_TOKEN));
        assertEquals(TEST_TOKEN, MultiplayerAccountCrypto.reveal(pair, ciphertext));
        try {
            MultiplayerAccountCrypto.reveal(pair, "not-a-real-token");
            fail("Expected rejection of corrupted authentication message");
        } catch (java.io.IOException expected) { }
    }

    @Test public void onlineModeRefusesGuestAndNeverAssignsSeat() throws Exception {
        Net.accountVerifier = token -> { fail("Guest must not be verified"); return null; };
        start(true);
        Net client = connect(null);
        assertTrue("online server must reject missing account", await(() ->
                client.inbox.stream().anyMatch(m -> "NAG_REQUIRED".equals(m.type))));
        assertEquals("guest must not take a server seat", 0, host.players() - 1);
        assertTrue("host should have no pending guest", host.roster().size() <= 1);
    }

    @Test public void onlineModeUsesVerifiedNagUsernameNotSpoofedName() throws Exception {
        Net.accountVerifier = token -> {
            assertEquals(TEST_TOKEN, token);
            return new NagSocial.Profile("0123456789abcdef0123456789abcdef", "AuthenticatedCat", "");
        };
        start(true);
        Net client = connect(TEST_TOKEN);
        assertTrue("authenticated connection should get admission", await(() ->
                host.inbox.stream().anyMatch(m -> "HELLO".equals(m.type))));
        assertEquals(1, host.players() - 1);
        assertTrue("roster must use validated username", host.roster().stream()
                .anyMatch(row -> row.contains("AuthenticatedCat")));
        assertFalse("spoofed client label must be ignored", host.roster().stream()
                .anyMatch(row -> row.contains("FakeUsername")));
    }

    @Test public void offlineModeAllowsGuestsAndUsesProvidedDisplayName() throws Exception {
        Net.accountVerifier = token -> { fail("Offline mode should not call Accounts"); return null; };
        start(false);
        connect(null);
        assertTrue(await(() -> host.inbox.stream().anyMatch(m -> "HELLO".equals(m.type))));
        assertTrue(host.roster().stream().anyMatch(row -> row.contains("FakeUsername")));
    }

    @Test public void guestNeverWritesToLocalGalaxySlots() {
        SimView view = new SimView(new Context());
        view.currentSlot = 4747;
        view.multiplayerGuest = true;
        view.saveGame();
        assertFalse("no guest save in list", view.prefs().getString("slots", "").contains("4747"));
    }
}

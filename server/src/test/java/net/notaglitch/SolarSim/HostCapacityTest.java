package net.notaglitch.SolarSim;

import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** User-hosted games count the host as a player and allow a custom 2..32 capacity. */
public class HostCapacityTest {
    @Test public void customHostCapacityIsEnforced() throws Exception {
        String prior = Net.relayAddr;
        Net.relayAddr = ""; // keep this test entirely on localhost
        try {
            for (int capacity : new int[]{2, 4, 17, 32, 40}) {
                Net.HostOptions options = new Net.HostOptions();
                options.lan = false;
                options.mode = "coop";
                options.maxPlayers = capacity;
                Net n = Net.startHost("Tester", "Capacity test", options);
                try (ServerSocket loopback = new ServerSocket(0)) {
                    int limit = Math.max(2, Math.min(32, capacity));
                    assertEquals(limit, n.maxPlayers);
                    List<Socket> sockets = new ArrayList<>();
                    try {
                        for (int id = 1; id <= limit; id++) {
                            Socket out = new Socket("127.0.0.1", loopback.getLocalPort());
                            Socket in = loopback.accept();
                            sockets.add(out);
                            sockets.add(in);
                            Net.Peer peer = new Net.Peer(in);
                            int assigned = n.admit(peer);
                            assertEquals("seat " + id + " of " + limit,
                                    id < limit ? id : -1, assigned);
                        }
                        assertEquals(limit, n.players());
                    } finally {
                        for (Socket socket : sockets) socket.close();
                    }
                } finally {
                    n.close();
                }
            }
        } finally {
            Net.relayAddr = prior;
        }
    }

    @Test public void dedicatedCapacityUsesConfiguredValue() throws Exception {
        String prior = Net.relayAddr;
        Net.relayAddr = "";
        Net.HostOptions options = new Net.HostOptions();
        options.lan = false;
        options.dedicated = true;
        options.maxPlayers = 128;
        try {
            Net n = Net.startHost("Dedicated", "Galaxy", options);
            try { assertEquals(128, n.maxPlayers); assertEquals(0, n.players()); }
            finally { n.close(); }
        } finally { Net.relayAddr = prior; }
    }
}

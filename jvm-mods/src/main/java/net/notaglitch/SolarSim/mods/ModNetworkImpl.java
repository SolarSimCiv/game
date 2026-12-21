package net.notaglitch.SolarSim.mods;

import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.net.ModNetwork;
import net.notaglitch.solarsim.api.net.ModPacketHandler;
import net.notaglitch.solarsim.api.server.PlayerHandle;

import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Routes namespaced {@code MOD_PKT} custom packet frames over SolarSim's {@code Net} protocol. */
public final class ModNetworkImpl {
    public interface Sender {
        void sendToServer(String channel, String payloadB64);
        void sendToPlayer(int seatId, String channel, String payloadB64);
        void broadcast(String channel, String payloadB64);
    }

    private final CrashIsolator isolator;
    private final Map<ModId, RegisteredHandler> handlers = new ConcurrentHashMap<>();
    private volatile Sender sender;

    private record RegisteredHandler(String modId, ModPacketHandler handler) {}

    public ModNetworkImpl(CrashIsolator isolator) {
        this.isolator = isolator;
    }

    public void setSender(Sender sender) {
        this.sender = sender;
    }

    public ModNetwork forMod(String modId) {
        return new ModNetwork() {
            @Override
            public void registerChannel(ModId channel, ModPacketHandler handler) {
                if (channel == null || handler == null) return;
                handlers.put(channel, new RegisteredHandler(modId, handler));
            }

            @Override
            public void sendToServer(ModId channel, byte[] payload) {
                validate(payload);
                Sender s = sender;
                if (s != null) s.sendToServer(channel.toString(), encode(payload));
            }

            @Override
            public void sendToPlayer(PlayerHandle player, ModId channel, byte[] payload) {
                validate(payload);
                Sender s = sender;
                if (s != null && player != null) s.sendToPlayer(player.seatId(), channel.toString(), encode(payload));
            }

            @Override
            public void broadcastToAll(ModId channel, byte[] payload) {
                validate(payload);
                Sender s = sender;
                if (s != null) s.broadcast(channel.toString(), encode(payload));
            }
        };
    }

    public void dispatchIncoming(String channelStr, Optional<PlayerHandle> fromPlayer, String payloadB64) {
        if (!ModId.isValid(channelStr)) return;
        ModId id = ModId.of(channelStr);
        RegisteredHandler rh = handlers.get(id);
        if (rh == null) return;
        byte[] bytes;
        try {
            bytes = (payloadB64 == null || payloadB64.isEmpty()) ? new byte[0] : Base64.getDecoder().decode(payloadB64);
        } catch (IllegalArgumentException e) {
            return;
        }
        if (bytes.length > ModNetwork.MAX_PACKET_BYTES) return;
        isolator.runGuarded(rh.modId, "packet:" + id, () -> rh.handler.onPacket(id, fromPlayer, bytes));
    }

    public void removeMod(String modId) {
        handlers.entrySet().removeIf(e -> modId.equals(e.getValue().modId));
    }

    private static void validate(byte[] payload) {
        if (payload != null && payload.length > ModNetwork.MAX_PACKET_BYTES) {
            throw new IllegalArgumentException("Mod packet exceeds max size (" + ModNetwork.MAX_PACKET_BYTES + " bytes)");
        }
    }

    private static String encode(byte[] payload) {
        return Base64.getEncoder().encodeToString(payload == null ? new byte[0] : payload);
    }
}

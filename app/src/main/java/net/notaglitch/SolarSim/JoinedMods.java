package net.notaglitch.SolarSim;

import net.notaglitch.SolarSim.mods.ModManager;

/** The mods of the game this player joined: asked about first, then received, checked and started. */
final class JoinedMods {
    private final Coop coop;
    private Runnable yes;
    private boolean ready;
    /** all of them run */
    boolean isReady() { return ready; }

    JoinedMods(Coop coop) { this.coop = coop; }

    void offer(String json) {
        ModHooks.Provider mods = ModHooks.get();
        ready = mods == null; // nothing here could run them: the host does
        if (mods == null) return;
        yes = () -> {
            yes = null;
            try {
                String wanted = mods.agree();
                if (mods.setAside() != null) coop.v.toast(mods.setAside());
                if (wanted.isEmpty()) ready();
                else coop.net.send("MOD_ACCEPT", wanted);
            } catch (java.io.IOException e) {
                refuse(e.getMessage());
            }
        };
        String problem = mods.offer(coop.net.gameName.isEmpty() ? "This server" : coop.net.gameName, json, () -> accept(), coop.v::leaveForMods);
        if (problem != null) refuse(problem);
    }

    /** the player's yes; false while there is nothing to agree to */
    boolean accept() {
        if (yes == null) return false;
        yes.run();
        return true;
    }

    void chunk(String body) {
        ModHooks.Provider mods = ModHooks.get();
        if (mods == null) return;
        try {
            boolean done = mods.receiveChunk(body);
            coop.net.send("MOD_ACK", "1");
            if (done) ready();
        } catch (java.io.IOException e) {
            refuse(e.getMessage());
        }
    }

    private void ready() {
        ready = true;
        coop.v.serverModsReady();
        ModManager mm = ModManager.get();
        coop.net.send("MOD_READY", "1\t" + (mm == null ? "" : mm.codeless()));
    }

    private void refuse(String why) {
        yes = null;
        SolarSimLog.log("Mods", "ERROR", "Server mod rejected: " + why);
        coop.v.leaveForMods();
        coop.v.toast(why == null ? "The server's mods can't be used" : why);
    }

    void clear() {
        ready = false;
        yes = null;
        ModHooks.onDisconnectServer();
    }
}

package net.notaglitch.SolarSim;

import net.notaglitch.SolarSim.mods.ModManager;
import net.notaglitch.SolarSim.mods.ModPushSession;

/** The mods of the game this player joined: asked about first, then received, checked and started. */
final class JoinedMods {
    private final Coop coop;
    private final ModPushSession session = new ModPushSession();
    private Runnable yes;
    private boolean ready;
    /** all of them run */
    boolean isReady() { return ready; }

    JoinedMods(Coop coop) { this.coop = coop; }

    void offer(String json) {
        ModManager mm = ModManager.get();
        if (mm == null) return;
        yes = null;
        ready = false;
        String problem = session.offer(json, mm);
        if (problem != null) {
            refuse(problem);
            return;
        }
        Runnable start = () -> {
            yes = null;
            try {
                String wanted = session.accept(mm);
                if (session.setAside() != null) coop.v.toast(session.setAside());
                if (wanted.isEmpty()) ready();
                else coop.net.send("MOD_ACCEPT", wanted);
            } catch (Exception e) {
                refuse(e.getMessage());
            }
        };
        if (!session.needsConsent()) start.run();
        else {
            yes = start;
            coop.v.modsUi.openConsentDialog(coop.net.gameName.isEmpty() ? "Server" : coop.net.gameName, session.offers(), start, coop::end);
        }
    }

    /** the player's yes; false while there is nothing to agree to */
    boolean accept() {
        if (yes == null) return false;
        yes.run();
        return true;
    }

    void chunk(String body) {
        ModManager mm = ModManager.get();
        if (mm == null) return;
        try {
            boolean done = session.acceptChunk(body, mm);
            coop.net.send("MOD_ACK", "1");
            if (done) ready();
        } catch (Exception e) {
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
        SolarSimLog.log("Mods", "ERROR", "Server mod rejected: " + why);
        session.clear();
        coop.end();
        coop.v.toast(why == null ? "The server's mods can't be used" : why);
        coop.v.openTitleMenu();
    }

    void clear() {
        ready = false;
        yes = null;
        session.clear();
    }
}

package net.notaglitch.SolarSim;

/** The installed games' cloud screen, which stays shut here: a browser's cloud saves are in the list itself, see BrowserCloud */
final class CloudSaves {
    final boolean open = false;

    CloudSaves(SimView v) {}

    void poll() {}
    void build() {}
    boolean back() { return false; }
    boolean onUi(int id) { return false; }
}

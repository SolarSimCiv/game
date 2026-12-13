package net.notaglitch.SolarSim;

/** platform services that can hand the game an accepted invite (Meta Group Presence): "relay|room", once */
interface JoinIntents {
    String takeJoinIntent();
}

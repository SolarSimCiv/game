# SolarSim Civ — Linux relay and dedicated server deployment

Choose the appropriate guide for your Linux host:

- **[Update an existing Linux server](SolarSim-Linux-Update.md)** — safely fetch and verify the latest release, preserve your world and settings, back up the managed service, and restart.

- **[Fresh installation](SolarSim-Linux-Fresh-Install.md)** — new VPS or Linux machine without a SolarSim relay. Covers the Java relay, dedicated `SolarSimServer.jar`, systemd, network setup, and backups.
- **[Migrate an existing relay](SolarSim-Linux-Migration.md)** — replace an installed native `SolarSimRelay-Linux` service with `SolarSimServer.jar`, including backup, verification, and rollback steps.

Both guides use the [`solarsim-install.sh` helper](solarsim-install.sh) where appropriate. For a new system, use `install`; do **not** run `migrate` unless the old service is already installed.

The installer and instructions have not been tested on a live production host. Review any commands that require root access before using them.

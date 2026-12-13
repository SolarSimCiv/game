# SolarSim Civ — Linux relay and dedicated server deployment

Choose the appropriate guide for your Linux host:

- **[Fresh installation](SolarSim-Linux-Fresh-Install.md)** — new VPS or Linux machine without a SolarSim relay. Covers the original Linux executable, the Java relay, dedicated `SolarSimServer.jar`, systemd, network setup, and backups.
- **[Migrate an existing relay](SolarSim-Linux-Migration.md)** — replace an installed native `SolarSimRelay-Linux` service with `SolarSimServer.jar`, including backup, verification, and rollback steps.

Both guides use the [`solarsim-install.sh` helper](solarsim-install.sh) where appropriate. For a new system, use `install`; do **not** run `migrate` unless the old service is already installed.

The installer and instructions have not been tested on a live production host. Review any commands that require root access before using them.

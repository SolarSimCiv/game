# Server-only maintenance releases

The `v0.8.8c5-1` maintenance tag contains **server and relay binaries only**. It is
separate from the Windows and Android `0.8.8c5` clients, and retains
multiplayer protocol **63**. No new client is needed to join a 0.8.8c5-1
dedicated server.

## Hosting region in LIST

Public relay room listings append an **optional ninth** `|`-delimited field
containing one of `NA-WEST`, `NA-CENTRAL`, `NA-EAST`, `SA`, `EU`,
`ME`, `AF`, `SA-ASIA`, `SEA`, `EA`, or `OCE`. This field describes
the connection *hosting the room*, **not** the relay. Relays inspect the
actual public TCP peer address and look up a coarse region asynchronously.
No host address, precise location, or host personal data is published in
the LIST response. Older clients simply ignore the trailing field;
older relays still produce eight fields. Non-public/local peers produce
an empty region, and the website falls back to the relay's region.

An IP-geolocation provider can be wrong, and players routing through
a VPN or a reverse proxy may be classified by that exit point.

## Automatic dedicated-server/relay updates on Linux

**Separate channel:**
`https://solarsim.fun/cdn/server/latest/RELEASE`

The general client channel `/cdn/latest/` and the client update API
`/api/updates/latest` are **not changed** by server-only releases.

For installer-managed Linux services, the one-time maintenance update
installs a root-owned `auto-update-on-start.sh` and a systemd
`ExecStartPre` drop-in. It checks the dedicated server channel **before**
starting the Java server (or Java relay mode). The script:

1. Fetches the server-only version marker, release SHA256SUMS and JAR over HTTPS.
2. Checks the expected JAR SHA256 and entrypoint manifest.
3. If changed, backs up the previously installed JAR and atomically
   replaces it **while the service is stopped**.
4. Leaves all saves, account registries, operator permissions and
   `settings.yml` unchanged. Network failures never prevent boot.
5. On an unusually fast failed restart after updating, restores the
   prior JAR and rejects the failing digest to avoid a restart loop.

A server-only maintenance build is **not** a game-client update; the app
updater and Play Store never offer it. Unmanaged installations do not
silently acquire a privileged updater. A privileged administrator must
initially install the maintenance script via the verified installer.

Upgrade a managed system once with:

```bash
sudo bash update-linux.sh --version 0.8.8c5-1 --yes --kind dedicated
```

For relay-only mode use `--kind relay`. The installation requires a
maintenance release directory containing the checksummed JAR, installer
and `auto-update-on-start.sh`. The administrator can opt out of future
startup updates by removing
`/etc/systemd/system/solarsim-relay.service.d/auto-update.conf` then
running `sudo systemctl daemon-reload`.

The standalone Windows server and relay executables are included in the
maintenance release; this systemd startup auto-update mechanism applies
to **Linux installer-managed services only**.

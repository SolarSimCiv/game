# SolarSim Civ dedicated server: configuration

The Java server runs both the ordinary matchmaking relay and, by default, **one persistent VS. galaxy**. It reads `settings.yml` in its working directory or the file specified with `--config /absolute/path/settings.yml`.

The Linux installer creates `/opt/solarsim-java/settings.yml` and a `solarsim-relay.service` systemd unit. Edit the configuration with `sudoedit /opt/solarsim-java/settings.yml`, then restart the service. Configuration changes are not applied to already-generated galaxies unless you explicitly reset them.

## settings.yml

```yaml
server:
  mode: dedicated
  game_mode: vs
  account_mode: online
  # Blank uses the local relay; use a trusted public relay for external hosting.
  relay_address: ""
  name: "SolarSim Galaxy"
  password: ""
  visibility: public
  data_dir: "/opt/solarsim-java/data"
  port: 47620
  max_players: 256
  pause_when_empty: false
  autosave_seconds: 300
  speed_index: 3
galaxy:
  seed: random
  shape: spiral
  stars: 330
  habitable_percentage: 50
  hyperlanes: normal
  hazard_percentage: 30
  reveal_map: false
  fog_of_war: false
  computer_civilizations: true
  native_peoples: true
relay:
  public: true
  connections_per_ip: 256
  no_browser: true
  no_upnp: true
```

Settings are parsed as a restricted, safe YAML subset: two-space-indented scalar values, optional quotes and comments. Unknown or duplicate settings are errors.

| Setting | Values | Behavior |
| --- | --- | --- |
| `server.mode` | `dedicated` / `relay` | Host your own persistent galaxy plus relay, or relay only. |
| `server.game_mode` | `vs` / `coop` | Independent civilizations and alliances by default; Co-op shares one civilization. |
| server.account_mode | online / offline | NAG-verified admission or guest-friendly. Dedicated defaults online; player-hosted defaults offline. |
| server.relay_address | blank or host[:port] | Select an external relay for the dedicated room; blank uses local relay. |
| relay.public | true / false | Permit public LIST discovery. Default false; private code-based joins still work. |
| `server.name`, `server.password` | Text | New galaxy name and optional access password. |
| `server.data_dir` | Directory | Persistent engine saves, civilization profiles, and diplomacy records. |
| `server.port` | 1024–65534 | TCP relay/game port; management panel uses the next port on localhost. |
| `server.max_players` | 1–256 | Authoritative dedicated room capacity. |
| `server.pause_when_empty` | `false` / `true` | By default the galaxy keeps running without connected players. |
| `server.speed_index` | 0–6 | Startup fixed speed: 0=0.25×, 1=0.5×, 2=0.75×, **3=1×**, 4=1.5×, 5=2×, 6=4×. |
| `server.visibility` | `public`, `private` | Private servers stay out of the server list; players join with the server code. |
| `server.autosave_seconds` | 30–86400 | Save interval, default five minutes. |
| `server.log_retention_days` | 1–365 | How long logs are kept, 30 days by default. |
| `server.offline_registration` | Boolean | With `account_mode: offline`, players register a name and password of their own for this server. |
| `galaxy.seed` | `random` or 0–999999 | Deterministic generation seed, applied only on new/reset. |
| `galaxy.shape` | `spiral`, `barred_spiral`, `elliptical`, `ring`, `irregular` | Same shape options as the game. |
| `galaxy.stars` | 50–2000, steps of 10 | Star count for a newly generated galaxy. |
| `galaxy.habitable_percentage` | 0–100, steps of 5 | Habitable world percentage. |
| `galaxy.hyperlanes` | `sparse`, `normal`, `dense`, `very_dense` | Density of galaxy connections. |
| `galaxy.hazard_percentage` | 0–50, steps of 10 | Fraction of hazard stars. |
| `galaxy.reveal_map` | Boolean | Start with the map fully explored. |
| `galaxy.fog_of_war` | Boolean | Hides other civilizations' territory from players without diplomatic access to it. |
| `galaxy.computer_civilizations` | Boolean | Computer-run civilizations to meet, trade with and fight. `false` leaves the galaxy to the players. Applies to a new galaxy. |
| `galaxy.native_peoples` | Boolean | Experimental. Peoples who can't travel in space yet live on some worlds: players can study, trade with, ally with or rule them. The server keeps them; in VS. each player has their own standing with them. Applies to a new galaxy. |
| `galaxy.scenario` | `mod:mode` or empty | A game mode from an installed mod, for a new co-op or Versus galaxy. In Versus every player starts with what the mode gives, and wins or loses on their own. What the mode fixes, such as the number of stars, replaces the settings above. |
| `galaxy.worldgen` | `mod:name` or empty | A galaxy type from an installed mod, for a new galaxy. |
| `mods.enabled` | Boolean | Run the mods in the `mods` folder of the data directory. |
| `mods.push_client_mods` | Boolean | Send players the mods they don't have. With `false` they must install the same versions themselves before they can join. |
| `mods.max_push_mb` | 0–256 | The most that all mods sent to one player may be together. |
| `mods.trusted_mods` | `id=SHA-256, …` | Mods that run here even if the sandbox check refuses them. Only for code you trust. |
| `mods.allowed_http_hosts` | `host, …` | Web hosts mods may ask. Empty: none. |
| `mods.blocked_mods` | `id, …` | Mods that never start here. |
| `mods.denied_permissions` | `mod:permission, *:permission` | What mods may not do: `players` (kick and ban), `time`, `chat`, `packets`, `commands`, `save`, `http`. |
| `mods.command_access` | `command=who, mod:command=who` | Who may use a mod's command: `everyone`, `operator` or `nobody`. |
| `mods.max_packets_per_second`, `mods.max_packet_kb_per_second` | 1–1000, 1–65536 | What the mods of one player may send; more is dropped. |
| `mods.max_tasks` | 1–100000 | Scheduled tasks one mod can have waiting. |
| `mods.max_tick_ms` | 0–1000 | A mod that takes longer of each tick, on average over 100 ticks, is stopped. 0: no limit. |
| `map.enabled`, `map.public` | Boolean | A read-only web map on the port below the server's, and whether other computers can open it. |
| `map.port` | `auto`, 1024–65535 | The map's port. `auto`: the port below the server's. |
| `relay.panel_port` | `auto`, `off`, 1024–65535 | The panel's port on this computer. `auto`: the port above the server's. `off`: no panel. |
| `relay.no_browser`, `relay.no_upnp` | Boolean | Don't open the panel in a browser, and don't ask the router to open the port. |
| `relay.connections_per_ip` | 8–1024 | Relay connection limit for clients sharing a public NAT address. This is **not** room capacity. |

## Admin console

Open the panel through a secure SSH tunnel (not the public Internet):

```bash
ssh -L 47621:127.0.0.1:47621 your-server
```

Open `http://localhost:47621/` on your own computer, use **Dedicated game → Run command**. The same commands can be entered on the Java process's stdin or sent from the server with:

```bash
curl -fsS -X POST http://127.0.0.1:47621/api/server/command \
  -H 'X-Relay-Panel: 1' --data 'status'
```

Only loopback requests are accepted, and the endpoint requires POST and the panel header.

| Command | Result |
| --- | --- |
| `help`, `status`, `players` | List commands, report game state, list connected players. |
| `pause`, `resume`, `speed 1` | Administrator-controlled simulation time. |
| `speed 0.25`, `speed 2`, `speed 4` | Other supported fixed speeds (also 0.5, 0.75, 1.5). |
| `save` | Persist active galaxy and VS. diplomacy. |
| `backup` | Save and create a ZIP under `/opt/solarsim-java/backups/`. |
| `reset confirm` | Disconnect players, save, **create a backup first**, then generate a new galaxy using settings.yml. |
| `kick <id or name> [reason]` | Disconnect a player. |
| `ban <id or name> [reason]`, `unban <name>`, `bans` | Keep a player out, let them back in, list who is banned. Bans outlast restarts and resets. |
| `mods` | List the mods that run, and why others don't. |
| `alliances`, `wars` | List diplomacy relationships. |
| `war <id> <id>` | Declare war between two connected civilizations. |
| `war <id> <id> alliance` | Expand the declaration to both sides' allied factions. |
| `peace <id> <id>` | Admin-enforced peace between two civilizations. |

**Only admins can change dedicated time**, even in dedicated Co-op mode. **User-hosted VS.** is also fixed at 1× with no time controls for host or guests; **user-hosted Co-op** retains shared time controls.

## Game modes and diplomacy

User-hosted rooms can select Co-op or VS. and a player limit from **2 to 32** inclusive (the host occupies a seat). Dedicated rooms support a configurable **1 to 256** players.

**Co-op:** players share species, stockpiles, colonies, and research as in the existing game.

**VS.:** each joining player selects a species, starts in a separate home system, owns separate resources and research, and is associated with a persistent profile token. In Menu → Players → Diplomacy, a player can invite/accept/break alliances, declare individual war, declare war between alliances, and offer or accept bilateral peace. Alliances share explored systems, **not resources**. War states and accepted peace are saved across restarts.

In this alpha, war declarations establish hostile diplomatic status and notifications. A fully authoritative **combat, conquest, siege and territory-transfer system** is not implemented yet. Online mode verifies the NAG account and binds VS. profiles to the account ID. Offline identities are self-selected. The VS. economy is still experimental.

## Galaxy files and backups

The main engine save and room code are still stored in `/opt/solarsim-java/data/solarsim.properties` to preserve save compatibility. Each save also exports:

```text
/opt/solarsim-java/
  settings.yml
  data/
    solarsim.properties
    galaxy/
      world.json                 # informational snapshot, regenerated on save
      diplomacy.txt              # admin-editable alliances and wars
      civilizations/
        <player-uuid>.civ        # admin-editable player civilization
  backups/
    galaxy-YYYYMMDD-HHMMSS-SSS.zip
```

**Stop the game before editing `.civ` or `diplomacy.txt`.** The server imports supported edits when the galaxy is started again. Edits to `world.json` are informational only; change generation options in `settings.yml` and use the reset command to apply them. Back up files before making direct changes. Do not modify a world while the server is saving.

The `reset confirm` command backs up the data directory before resetting, and a reset never silently replaces the previous engine save slot. For rollback of deployment changes, use the Linux migration or update backup.

The server runs protocol **62** (Alpha 0.8.8c2). All four client platforms must use matching protocol 62.

**Authentication security:** The game encrypts a short-lived NAG OAuth access token for the host, and the host validates it over HTTPS using Accounts. This is not a server-bound signed assertion: the host can access the short-lived token, and a hostile relay could substitute the public key during the first connection. Only use online mode with trusted operators until NAG provides signed, server-bound proofs. Never transmit refresh tokens or Discord credentials.

**Saving:** Only the game host or dedicated server stores the multiplayer galaxy. Visiting players do not create local galaxy saves, including when the host/relay disconnects. Existing single-player saves are preserved.

The configured 256-seat maximum is **not a performance guarantee**. Integration tests currently verify several simultaneous clients, separate civilization state, alliances, warfare declarations, admin time controls and persistence; load testing at 256 is still required.

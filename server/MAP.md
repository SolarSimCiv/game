# Live Galaxy Map (dedicated SolarSim server)

A read-only, server-authoritative map of the dedicated galaxy, built into the standard SolarSimServer.jar. No separate Node.js application, database or world-generation process is required.

## Ports and URLs

For the default `server.port: 47620`:

| Port | Service | Address |
| --- | --- | --- |
| 47619 | Public live galaxy map | `http://server-ip:47619/` |
| 47620 | Multiplayer relay and game | `server-ip:47620` |
| 47621 | Loopback-only administration panel | `http://localhost:47621/` |

By default the map uses the configured relay port **minus one**, and the panel the port plus one. With a custom relay port N, the map runs on N-1 and the panel on N+1. To choose them yourself, set `map.port` and `relay.panel_port` in `settings.yml` (`relay.panel_port: off` turns the panel off). Disable the map by setting `map.enabled: false` in `settings.yml`. The map cannot access the admin console.

The map serves:

- `/` — interactive mobile-friendly galaxy viewer
- `/api/galaxy` — live, read-only, permission-filtered galaxy snapshot, refreshed every five seconds
- `/api/me` — NAG session status
- `/auth/start`, `/auth/callback`, `/auth/logout` — sign-in flow
- `/health` — health status

There are no game mutation endpoints. A snapshot is constructed on the host simulation thread, then serialized without exposing live mutable game objects.

## Public territorial map and private system interiors

**Everybody** sees star positions, system names, hyperlanes, the civilization that claims each settled system, online counts, wars and alliances, and the public diplomatic status bulletin.

**Only authorized viewers** get the interior (stellar properties, planet and moon names, their orbital layouts):

1. The NAG account that controls the system through its own civilization.
2. A NAG account currently allied with a controlling civilization.
3. A NAG account with a **physical visit** recorded for the system, provided that account is not currently at war with the controlling civilization and has not previously declared war against it. A subsequent alliance can grant permission again.

The system interior is hidden from guest users regardless of `galaxy.reveal_map`. Own colony facilities and population figures are limited to that civilization, not visiting or allied players. Private civilization news is likewise account-scoped.

Physical visit history is distinct from the game's `Civ.seen` discovery information (which can be obtained by sensors, telescopes or allies). Arrivals now append to the persisted `Civ.visited` record. Existing older saves retain the homeworld as visited; their other historical voyages cannot be reconstructed automatically and must be revisited to qualify.

VS. civilizations are matched to the same stable NAG account-derived UUID used by the multiplayer authentication flow. The UI never supplies a trusted account id, seat number, or civilization identifier. In shared co-op, a verified NAG account with a current authenticated multiplayer connection can view the shared civilization.

## Optional Not a Glitch sign-in

Guest mode works without credentials. For online sign-in, the operator must configure a **registered confidential NAG OAuth client** and an **HTTPS reverse proxy** in front of port 47619. The callback URL must be registered in Accounts and must match exactly:

`https://map.example.com/auth/callback`

Run the server with these environment variables, set through a secure systemd EnvironmentFile (not committed):

```text
SOLARSIM_MAP_PUBLIC_URL=https://map.example.com
SOLARSIM_MAP_NAG_CLIENT_ID=solarsim-map
SOLARSIM_MAP_NAG_CLIENT_SECRET=<secret stored only on the server>
```

The client id is an example: use the id actually registered with Accounts. Never expose the OAuth secret in the browser or a public configuration file. An nginx/Cloudflare proxy should forward the map's `/` endpoints to `http://127.0.0.1:47619`; retain the separate loopback-only administration interface on 47621.

The map's browser session uses an opaque, Secure, HttpOnly, SameSite=Lax cookie, PKCE with an independently generated state, a short-lived in-memory login flow, refresh-token rotation, and Accounts' `/oauth/userinfo` identity verification. If OAuth is not configured, the API reports login unavailable and fails closed rather than guessing identities.

Configure firewall/reverse proxy access only for the public map listener and never expose 47621 as part of map hosting. For encrypted public access, prefer an HTTPS reverse proxy/tunnel and allow only the intended hostname.

## Builds and tests

```sh
./gradlew :server:test :server:jar
java -jar server/build/libs/SolarSimServer.jar --config settings.yml
```

The JUnit tests cover map HTTP routes and write-method rejection, saved travel history, public ownership visibility, guest denial of system internals, NAG account-to-civ identity, owned/visited/allied permissions, private colony statistics, active wars, and retained aggression after peace.

**Deployment note:** Building the code does not restart any running dedicated server. Preserve and back up the existing saved galaxy and settings before replacing a production JAR; an existing server must restart to gain the 47619 listener. The map requires no data migration or separate storage.

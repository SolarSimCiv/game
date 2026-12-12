# SolarSim relay: host online games from your own computer

The relay lets SolarSim players on **any** network (mobile data, other homes' Wi-Fi) play together.
The host phone and every friend connect to your computer, and the relay passes the game between them.
It never reads or saves the game.

It comes with a **panel** in your browser at **http://localhost:47621**. The panel shows:
- the address your friends type into the app, with a Copy button,
- whether your router lets phones from outside reach your computer,
- every game running: its code, how many players, how long it has run, data used, last activity, and a **Close** button,
- a live log of games opening, players joining and leaving, and wrong codes.

The panel only opens on the computer running the relay. Nobody else can see it or close games.

## 1. Install Java (once)

You need Java 11 or newer, the **JDK** (not just the runtime). The free one: https://adoptium.net (Temurin 21, JDK).
- Windows: or run `winget install EclipseAdoptium.Temurin.21.JDK`
- Mac: or run `brew install --cask temurin`
- Linux: `sudo apt install openjdk-21-jdk-headless`

## 2. Start it

Keep all the files in one folder, then:
- **Windows:** double-click `start-relay.bat`. If Windows Firewall asks, allow Java on **Private and Public** networks.
- **Mac:** double-click `start-relay.command`. The first time, right-click it and choose **Open**.
- **Linux:** `./start-relay.sh`

Keep the window open while people play. Closing it stops the relay.
The panel opens by itself. If it doesn't, go to http://localhost:47621.

## 3. Let phones reach your computer

Look at **"Can phones reach this computer?"** in the panel.
- **Green tick:** your router opened the port by itself (UPnP). You're done.
- **Yellow "!":** open your router's settings page (often http://192.168.1.1 or http://192.168.0.1, or the address on the router's sticker).
  Find **Port forwarding** (sometimes called Virtual servers or NAT).
  Forward **TCP port 47620** to your computer's address, which the panel shows. Then press **Check again**.
- **Red "!" (carrier NAT):** your internet provider shares one internet address between many homes, so phones outside can't reach you.
  Phones on your own Wi-Fi still can. To fix it, ask your provider for a public IPv4 address, or run the relay on a small cloud server
  (see "Cloud server" below).

## 4. Play

1. Every player opens SolarSim: **New Galaxy > Multi-player > Relay server**, and types the address shown under
   **"Tell your friends"** in the panel. They only do this once.
2. The host taps **Host a game**. The bar at the top of their screen shows a code like `XKW-FGE`.
3. Friends tap **Join a host** and type that code.

You'll see the game appear in the panel.

**Tips**
- Your home internet address can change, for example after a router restart. If friends suddenly can't connect, check the panel and send them the new address.
  A free dynamic-DNS name (No-IP, DuckDNS) gives you a name that always points home. Type that name into the app instead.
- Keep the computer awake while people play. Turn off sleep, or at least don't let it sleep while plugged in.
- Different port: `java SolarSimRelay.java 47630`. The panel then moves to port 47631. Friends type `address:47630`.
- Options: `--no-browser` (don't open the panel) and `--no-upnp` (don't ask the router).

## Server browser and dedicated games (optional)

**Listing a game:** in the game, Multi-player > Host a game has a **List publicly** switch and an optional **Password**.
A listed game shows up for everyone in Multi-player > **Servers**, which looks at the default relay, your own relay, and any
relays added under **Browse relays**. Unlisted games stay private: only people with the code can join.

**A dedicated game** is an always-on galaxy that lives on the relay computer instead of anyone's phone. Players find it in
Servers, it pauses while nobody is in it, and it keeps its galaxy and room code when it restarts. It uses
`SolarSimServer.jar` (from the "Build Relay" workflow, or `./gradlew :server:jar`), which is the relay plus the game:

```
java -jar SolarSimServer.jar --game --name "Our Galaxy" --password secret
```

- `--game` starts the dedicated game. Without it, it is the plain relay, and you can start the game from the panel.
- `--name` names a new galaxy. `--new` starts a new galaxy even if one is saved.
- `--password` (or the `SOLARSIM_SERVER_PASSWORD` environment variable) is what players must type. Leave it out for an open game.
- `--data DIR` is where the galaxy, room code and settings are saved (default `solarsim-server-data`).
- The panel (http://localhost:47621) gets a **Dedicated game** section: start, stop, new galaxy, password, and kick a player.
- Docker: `relay/Dockerfile.server` (saves in the `/data` volume).

A dedicated game holds up to 4 players. It runs the whole galaxy, so it needs far more memory and CPU than the relay alone.

## Cloud server instead (optional)

- `docker build -t solarsim-relay . && docker run -d --restart=always -p 47620:47620 solarsim-relay`.
  There, check `docker logs`, because the panel only answers inside the container.
- Or with systemd: copy `SolarSimRelay.java` to `/opt/solarsim/`, copy `solarsim-relay.service` to `/etc/systemd/system/`,
  then run `sudo systemctl enable --now solarsim-relay`.

## Limits built in

- Up to 2000 games, 4 joiners waiting per game, 24 connections per address.
- Codes use 31 easy-to-read characters (no 0/O, 1/I/L). A host whose connection drops reconnects and keeps its code.
- Game data is not encrypted. It is only star-map state, but anyone who knows your address can host games on your relay.

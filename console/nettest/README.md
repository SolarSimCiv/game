# Trying online play without a console

This builds the console game for Linux (or WSL) with no screen, sound or buttons. It is the same game code and the same
`hal/src/hb_sock.c` and `hb_gzip.c` the consoles run, played from a script. It is never shipped.

```
./gradlew -PnetCheck :console:overlayTeaVmRuntime
bash console/nettest/build.sh /tmp/nettest
HB_HOME=/tmp/p1 HB_SCRIPT="name Wii; relay localhost:47620; code ABC-DEF; frames 10; state" /tmp/nettest/nettest
```

Generate again without `-PnetCheck` before building for a console.

- `HB_HOME`: the player's folder, one for each player.
- `HB_ACCOUNTS=http://localhost:49700`: the account service to use instead of the real one, for account-only games. Start
  the stand-in with `python3 console/nettest/accounts.py`, then `link; accounts; new; host coop` hosts one.
- `HB_FAST=1`: as many frames as it can, instead of 60 a second.
- `HB_CFLAGS=-fsanitize=address` (or `thread`) when building: checks the socket code.

Commands, separated by `;`: `name N`, `relay ADDRESS`, `species N`, `frames SECONDS`, `find CODE` (or `*`, on the LAN),
`list RELAY`, `private SERVER`, `servers` (the list in the game), `pick N` (joins one of them), `directory`,
`code CODE [PASSWORD]`, `type TEXT` (answers the box asking for text), `found` (starts in VS), `new` (a new galaxy),
`host coop|vs [PASSWORD]`, `shop` (changes a resource), `chat TEXT`, `stall SECONDS` (freezes the game), `leave`, `state`.

A server to play on: `java -jar SolarSimServer.jar --config settings.yml`; a relay:
`java relay/SolarSimRelay.java 49620 --no-browser --no-upnp`.

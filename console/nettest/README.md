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
- `HB_CLOUD=http://localhost:3996/api/cloud-saves`: the website to use for cloud saves, with the same stand-in for accounts.
- `HB_SAFE=177,0,177,63`: pixels to keep clear at the left, top, right and bottom, as an iPhone asks for.
- `HB_FAST=1`: as many frames as it can, instead of 60 a second.
- `HB_CFLAGS=-fsanitize=address` (or `thread`) when building: checks the socket code.

Commands, separated by `;`: `name N`, `relay ADDRESS`, `species N`, `frames SECONDS`, `find CODE` (or `*`, on the LAN),
`list RELAY`, `private SERVER`, `servers` (the list in the game), `pick N` (joins one of them), `directory`,
`code CODE [PASSWORD]`, `type TEXT` (answers the box asking for text), `found` (starts in VS), `new` (a new galaxy),
`host coop|vs [PASSWORD]`, `shop` (changes a resource), `chat TEXT`, `stall SECONDS` (freezes the game), `leave`, `state`.
Cloud saves, after `link`: `cloud put|get|swap|delete N` with the newest galaxy, `galaxies` (what is in each), `title`, `forget`
(deletes the newest), `open`.

A server to play on: `java -jar SolarSimServer.jar --config settings.yml`; a relay:
`java relay/SolarSimRelay.java 49620 --no-browser --no-upnp`.

## Visual and modding regression scripts

The same TeaVM game can render actual frames headlessly through the common HAL renderer. Use WSL/Linux with GCC, then start from the repository root:

```bash
./gradlew -PnetCheck :console:overlayTeaVmRuntime
bash console/nettest/build.sh /tmp/solarsim-nettest
HB_SCREEN=640x480 HB_PLAT=wii HB_FAST=1 HB_HOME=/tmp/solarsim-wii-smoke \
  HB_SCRIPT="frames 2; shot /tmp/solarsim-wii-menu.png; state" /tmp/solarsim-nettest/nettest
```

Set `HB_SCREEN` to any `WIDTHxHEIGHT` (e.g. `960x544` for Vita or `2532x1170` for an iPhone). `HB_PLAT` selects the console-specific presentation, `HB_DENSITY` overrides scale, `HB_ASSETS` overrides the assets directory, and `HB_HOME` isolates game/mod saves. `HB_SCRIPT` accepts commands separated by semicolons. Visual commands are `shot FILE` (writes a PNG), `tap X Y`, `press BTN`, `stick X Y`, and `frames N`. `rich`, `research`, `launch` and `slots` play the first technology and a station launch. `craft KIND` puts a craft over the homeworld and `overlay N` opens a panel; `HB_AUDIO=1` lists every sound and song the game opens. Mod tests support `accept` (says yes to a server's mods), `running`, `mods`, `modtoggle ID`, `modtap N`, `modstate`, `order VERB,ARGUMENT` (uses mod content, such as `order research,mymod:drive`), `load N`, `save`, and `days N`. `gen ID SEED STARS` makes a galaxy by a mod's world generation (`-`: the usual one) and prints its shape, `people ID` picks a mod's species, `commander BODY [PAGE]` puts someone with that body in the Commander row, or opens the creator on that page, `globe ZOOM [found]` turns the homeworld as a globe, that much closer, and founds a city on it, `create` starts in it, `home` prints what the homeworld is, `mode ID` picks a mod's game mode for `create`, `family SECONDS [SCROLL]` lets a family lead Groundwork's people that long and shows its page, `atlas N` opens the Technology Atlas N steps closer to a mod's technologies, `day N` lets quests and events have that many days, and `story` prints how they stand. For online tests, use a local dedicated server and the existing `relay`, `host`, `code`, `find` and `state` commands above. No release files are produced by these scripts.

When switching back to real Wii/Vita/Xbox builds, **regenerate the standard TeaVM sources without `-PnetCheck`** before compiling. The mock nettest entry point is not the release game.

## The same mod everywhere

`parity/mod` is a mod made of data and scripts. `ParityTest` plays sixty days with it on the JVM, the `parity` command does
the same in the console game, and both must print `parity/expected.txt`, to the last digit:

```bash
./gradlew :server:test --tests '*ParityTest'
./gradlew -PnetCheck :console:overlayTeaVmRuntime
bash console/nettest/build.sh /tmp/nettest && bash console/nettest/parity/check.sh /tmp/nettest/nettest
```

After a change that is meant to give other numbers, copy `server/build/parity.txt` over `expected.txt`. For a real Wii, Vita or
Xbox build, compile the `-PnetCheck` sources in a copy of the project with an `hb_check_script` that answers
`frames 1; parity`, put the mod in its `mods` folder and compare its log.

## Native HAL regression tests

```bash
bash console/hal/test/run.sh
```

The native GCC suite exercises input queue/multi-touch tracking, raw DEFLATE, CRC-32 and path fill. GitHub's console workflow runs it before the desktop tests and TeaVM generation. It does not substitute for hardware/emulator checks, gameplay tests, or Apple Metal compilation.
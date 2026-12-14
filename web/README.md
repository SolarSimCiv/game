# SolarSim Civ Web — experimental Java browser port

This is an **experimental, non-release** workstream on the `web` branch. It
compiles the **existing SolarSim Java galaxy generator** with TeaVM to a
browser-runnable JS bundle. The native Android/Windows/VR clients and the
released 0.8.8c3 files are not modified.

## Present implementation

- Original `Galaxy.java`, `Notables.java` and `Magnetars.java` are copied
  during Gradle build, rather than recreating them in JS.
- The original `Body`, `SimView` and `Hazard` world-generation helper
  methods are extracted by `scripts/make-shims.py` into slim Java shims.
  UI/gameplay classes cannot be compiled directly for browsers.
- `JavaRandom` overrides TeaVM's bounded `nextInt(bound)` mapping with
  the JVM's mapping; otherwise seeded game worlds immediately diverge.
- `WebMain` produces a generated system+hyperlane JSON snapshot and
  calls a browser callback.
- The website's matching `web` branch renders that snapshot on Canvas at
  `/play` and provides NAG-only single-slot **configuration** storage.
- All five original galaxy shapes are selectable, with the native default
  330-star generator request. Additional special/hazard sites may be generated.

## Build and smoke test

Requires JDK 21+, Python 3, Node.js 22+ and internet access for Gradle
dependencies. From the repository root:

```powershell
python web/scripts/make-shims.py
.\gradlew.bat -p web generateJavaScript --no-daemon
node web/scripts/test-generated.js
node web/scripts/random-compare.js
```

On Linux replace `.\gradlew.bat` with `./gradlew`.

The bundle is written to
`web/build/generated/teavm/js/solarsim-galaxy.js`.
Copy this and its map to `SolarSimCiv-website/js/` on the matching website
`web` branch (not the live website). Do not add `web/build/` to Git.

## Important unfinished functionality

**This is a galaxy-map preview, not full game compatibility.**
No interactive Civ game simulation, no native game-state serializer, and
the website now has an experimental, origin-checked WebSocket-to-native
relay byte tunnel; however no playable browser network adapter exists yet.
The map currently shows *read-only* public multiplayer rooms.

**Deterministic parity is incomplete.** The same seed on the JVM and
TeaVM now agrees on the initial star names and seeds after the
`JavaRandom` fix, but later hazards, classifications and hyperlanes
diverge. For seed 123456789 / spiral / 330: the JVM generator reports
341 systems and 240 hyperlanes; the current TeaVM output reports 341
systems and 191 hyperlanes. This discrepancy must be resolved **before**
the browser edition is considered world/save compatible with native
clients. `scripts/compare-snapshots.py` shows the mismatch.

The website one-world restriction is currently **NAG-authenticated
generation metadata only** (name, seed, shape, star count). It is **not
yet a persistent playable saved galaxy**. Guests cannot save. Full
progression must eventually be serialized from the common game core
and stored under the same server-enforced NAG-only world slot.

Nothing in this branch should be deployed as the full released game.

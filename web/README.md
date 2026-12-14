# SolarSim Civ Web — experimental Java browser gameplay port

This is an **experimental, non-release** workstream on the `web` branch. It
builds the **original SolarSim Civ Java simulation** with TeaVM and connects
a subset of its gameplay actions to the matching website `web` branch.
Released Windows/Android/VR builds are unaffected.

## Native fullscreen client workstream

The **new** `WebNativeScreen` adapter compiles the game's original
`TitleGalaxy.java` (unchanged source, with only the existing TeaVM
`JavaRandom`/floating-point compatibility filter) into JavaScript.
Its `android.graphics.Canvas`/paint/shader/path shim records original
Android draw calls for replay on a browser Canvas2D. This is the first
step toward mounting **SimView** and **CivView** as the sole browser UI
instead of recreating them in HTML.

The private `/play` experiment now opens the fullscreen Canvas by default
(`/play/native` is an alias, `/play/legacy` retains the old dashboard).
It demonstrates the original animated title galaxy, a transitional native-style
menu layout and galaxy creation, plus directly interactive Canvas HUD panels
for the native Java Civ economy, technology research, diplomatic actions,
and strategic warship fleets. The game now enters a **star-system view** by
default, built from original native Galaxy planet and moon orbit records,
with a separate strategic galaxy overlay, planet selection, pan, adjustable
zoom and native civilization clock pacing (0.25–4 days per second; 1 day per second
by default). The five-button bottom HUD now uses native speed-down/speed-up,
pause, save, and galaxy/system controls rather than temporary day-skip buttons.
The calendar follows native SimView's 30-day months and 360-day years.
The browser system now advances bodies with the original SimView softened
Newtonian gravitational interaction (`G=1`, `EPS2=.01`) and two half-kick
velocity-Verlet integration. The physics clock accumulates elapsed frame time
independently of civilization day changes, and the Java smoke test explicitly
checks physicsTime progression. Its system camera now uses the native SimView
absolute zoom bounds (0.02–300), native initial system framing and camera
tracking of the selected moving planet. Bodies now scale in apparent size
all the way through the native zoom range, with simple illuminated hemisphere
shading rather than flat 12-pixel discs. Real generated stars, planets and moons
participate in a first collision-merger path using the native 0.9× summed-radius
contact threshold and conserving mass, center of mass, and linear momentum.
A swept segment test catches high-speed impacts passing between frames,
while overlap is also checked before each integration step.
JVM regressions test merges in either mass order, distant non-collisions,
binary stars, moon systems, orbital determinism, momentum and energy stability.
This remains a **subset** of SimView: high-energy shattering and impact ejecta,
native Materials mixing, tidal disruptions, full star/black-hole interactions,
wind, adaptive substeps, special system extras, detailed surface textures and
spacecraft are not yet connected. The private web save now stores a separate
versioned `simphys1` snapshot alongside the unchanged native `civ23` text:
current-system body identities, surviving masses and radii, exact positions,
velocities, collision history/count, gravitational simulation time and fractional
integration remainder. The restore validates galaxy system seed and civilization
day before atomically replacing physics. Legacy Civ-only worlds still load and
start with freshly generated orbits. The physical state of other star systems,
all gameplay-camera settings and native spacecraft aren't stored yet.
It is **not yet** a real full SimView/CivView port: body physics,
orbital piloting, station launch/drop, complete menus, frame-integrated
simulation, sound, native save-file equivalence beyond Civ, and live
cross-platform multiplayer are still missing. Only the title galaxy
rendering is sourced directly from the original view code right now.
The rest of the browser UI is a transitional adapter, not parity.

The existing `/play` experimental client remains available separately
until the native UI/client passes gameplay and compatibility tests.
Run `node web/scripts/test-native-screen.js` after building TeaVM to
verify original title Canvas instructions, native-style screen navigation,
Java civilization founding and simulated day advancement. Run
`node web/scripts/test-native-layout.js` to verify all title, mode, and
world-creation buttons remain inside the canvas and do not overlap on
320–1280px wide mobile portrait, landscape, and desktop viewports. Text
is truncated inside each native button and additionally clipped using
original Canvas save/clip/restore operations to avoid overlapping on iOS.

## Working now

- The original game `Galaxy.java`, `Notables.java`, `Magnetars.java`,
  and its model-level `Hazard.java` logic run in browser JavaScript.
- The shared game model compiles directly from source: `Civ.java`,
  `Materials.java`, `Logistics.java`, `Supply.java`, `Rivals.java`,
  `RivalSupply.java`, `War.java`, `Diplomacy.java`, `Pirates.java`,
  `Strand.java`, `Sites.java`, `Chokes.java`, `Wilds.java`, `Doctrine.java`,
  `Arms.java`, `Drive.java`, `Hull.java`, `Weapon.java` and `Lore.java`.
- Native `CivView.ensureHome` / sister-world setup is extracted as pure Java
  (`WebHome`) so starting a civilization follows the game's home generation.
- `WebCivGame` creates a native Civ, advances the `Civ.tick` economy, applies
  native technology/research prerequisites, homeworld farm upgrades and
  resource-market buys/sells. It displays colony population, income and
  resources, research, goals and news.
- The native rival civilizations now spawn through `Rivals.place()` and
  advance using the original `Rivals.tick()` and `Logistics.day()` daily
  simulation alongside `Civ.tick()`. Native rival diplomacy, warfare,
  exploration and supply models execute, though their complete player
  controls and real-time game-loop integration remain unfinished.
- Native diplomacy is now interactive after first contact: trade and cohabitation treaties, gifts, chart exchanges, passage, leases, migrants, proposals, joint institutes and peace talks call the original `Diplomacy`/`War` model with its prerequisites and resource costs. Native warship construction/scrapping and cause-based war declarations are also available. These are model-level features, not complete native fleet/flight controls.
- Native `Civ.save()` and `Civ.load()` are exposed. The matching website
  branch persists the actual `civ23` text to **one server-enforced NAG account
  world**, not to localStorage. Guests never save.
- All five original galaxy shapes are selectable, with 330 base stars.
- The website also has an origin-checked WebSocket-to-SSCIVR1 byte tunnel.
  It is transport groundwork only; browser multiplayer is **not playable**.

### Build / verification

Requires JDK 21+, Python 3 and Node.js 22+.

```powershell
python web/scripts/make-shims.py
.\gradlew.bat -p web generateJavaScript --no-daemon
java -cp web/build/classes/java/main net.notaglitch.SolarSim.WebCivSmoke
node web/scripts/test-generated.js
node web/scripts/test-parity-matrix.js
```

On Linux use `bash ./gradlew -p web ...` instead of the Windows wrapper.

The two tests exercise actual `Civ.found`, `Civ.tick`, research-capable
model code, upgrades, trading, native save/load and TeaVM JavaScript execution.
The TeaVM bundle and source map are in
`web/build/generated/teavm/js/`, copied to the matching website `web`
branch's `js` directory. Do not add `web/build/` to Git.

### Important limitations

**This is not full SolarSim Civ yet.** The large Android `CivView.java` and
`SimView.java` interaction and orbital-physics layers are not ported to
browser APIs. In particular, players cannot yet pilot spacecraft, launch
stations, settle other worlds through the native flight/drop process,
manage fleets or rival encounters through complete UI workflows, or
host/join native multiplayer games from the browser.

The browser executes the real shared Civ core but does not yet connect
every native Civ gameplay subsystem to the frame/AI tick and input loop.
Its economy uses `Civ.deposits` type defaults where full live world
compositions are unavailable.

**World-generation parity is substantially improved.** The browser's
`JavaRandom` fixes TeaVM's bounded random mapping, and `WebMath` fixes
TeaVM 0.17's incorrect `Math.IEEEremainder()` quotient rounding in spiral
arm/hazard placement. `test-parity-matrix.js` compares the native JVM and
TeaVM versions at the SAME founding lifecycle stage over **all five galaxy
shapes and two seeds**: star identities, kinds, hazards, counts and
hyperlane connections now match. Minor coordinate differences (under
0.001 game units) and occasional one-channel one-bit color differences
remain due to runtime floating-point behavior. Entire multiplayer
synchronization, save files and orbital physics still need more testing.

The original case (`seed=123456789`, spiral, 330 initial stars) now yields
**240 hyperlanes on both runtimes** instead of the previous 191 vs. 240.

Native rivals now spawn and progress through the original `Rivals` and
`Logistics` tick code. This is NOT a complete UI or real-time update loop.

Do not deploy this as the full game or claim compatibility with 0.8.8c3
multiplayer yet.

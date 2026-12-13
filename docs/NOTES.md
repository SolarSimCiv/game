# SolarSim Civ — maintenance notes

## Surface visuals checklist (keep up to date)
Every time something new can be built on, dropped onto, or run from a world, update
`CivView.drawSurface` / `limbGlyph` (and the colony badges in `drawWorld` if it needs one) so it
shows on the planet itself. Currently covered:

- Settlements: city lights on the night side (scale with population); domes on worlds that need them
- Farms, mining rigs (one derrick per level, blinking light), spaceports (pad + beacon)
- Telescope bases (white dome, sweeping slit)
- World operations: Magma Tap (vent), Ice Core Drill (tower + vapour), Deuterium/Helium-3 (cloud-top
  platform on a tether), Chem Refinery (tanks + flare stack), Ring Miner (drone out on the ring),
  Deep Core Bore (derrick); offline operations draw greyed out
- Native biospheres on living worlds: green glints

Also check, when adding a craft kind: `Civ.KIND_*` arrays (names, desc, mass, cost, upkeep, tech),
`Civ.newCraftName`, `Civ.LAUNCH_ORDER`, `CivView.KIND_COLOR`, `CivView.drawCraft` (sprite) and
`CivView.drawCraftFx` (what it does in orbit).

## PC controls (PcInput.java)
When adding a new HUD button or overlay, consider giving it a key in `PcInput.key()` and listing it in
`PcInput.KEYS` (shown in Options → Keyboard & mouse). Free letters: I J K N P Q U V X Y Z.

## Star bases (K_STARBASE = 16, tech T_STARBASE = 409)
- Must orbit a star (`wantStar` in CivView frame + prediction). Crew in `CraftRec.staff` (millions, saved col 14).
- Starts with 8M crew, grows (faster with a settled world in the system or when linked) to `baseCrewCap()`; eats food.
  Needs `BASE_MIN_CREW` (20M) to be active: `Civ.baseActive(k)`.
- Active base = port for its system (`hasPort`, `ownsSystem`), launch site without Shipyard (`launchSites`),
  starship source (`starshipSource`), satellite source (`satSource`, range `satRange()`).
- Satellites go through `transit` with `Starship.kind` (saved col 7); 2.5x slower per jump than starships.
  On arrival the craft gets `inbound=true` (saved col 15) so arrival/parking code treats it like a starship.
- Shuttles: `CivView.drawShuttles` between the base and the nearest settled world in the system (visual only).
- Base links: `Civ.baseLinks()` pairs working bases within `satRange()` jumps (via `Specials.jumps`); they join
  `linkedSystems()` like freight. Drawn as supply ships on the galaxy map (`drawBaseLinks`) and as convoys leaving
  the base in a system (`drawBaseConvoys`).
- Crew ships: `Starship.kind == K_STARBASE`, `Starship.crew` (saved col 8); `CivView.sendCrew`, fleet speed.

## Orbital station buff
- A powered K_STATION in orbit boosts colonies on its host and on that host's moons: `Civ.stationOver(c)`,
  +`STATION_BUFF` (15%) output and pop cap. Shuttles to each served colony: `CivView.stationTargets` + `shuttleRun`.

## Relay server (relay/SolarSimRelay.java)
- Host: `Net.relayLoop` keeps "SSCIVR1 HOST [code]" open, answers PING, opens "SSCIVR1 ACCEPT id" per "CONN id".
- Joiner: `Net.joinRelay(code)` sends "SSCIVR1 JOIN code", waits for "OK", then the normal game protocol.
- Address from prefs key "relay" (Multi-player > Relay server), default `SimView.DEFAULT_RELAY`.
- Codes: 6 chars from 23456789ABCDEFGHJKMNPQRSTUVWXYZ, shown ABC-DEF. Test: RelayTest (runs the relay in-process).

## Species and zones (step 1a)
- `Civ.species` decides which zone of a world your people live in: aquatic = ocean, terrestrial = land, robotic = rock.
  `Civ.aquatic()` / `robotic()` are just species checks now (city lights in `CivView.waterCities` follow them).
- Zones come from the drawn surface: `BodyRenderer.markLand` flags land and rock features (`Look.land[]`, `Look.rock[]`, `Look.bare`),
  `zoneAt` picks the topmost feature, `zones(body)` samples the sphere. Ice worlds: 35% hidden sea, 65% rock; toxic: 40/60 land/rock (fixed).
  If you change what a world type draws, rerun SpeciesTest: its census shows zones and caps for every world type against the old caps.
- Body surfaces are seeded with `Body.worldSeed(sys.seed, name)` (SimView.populateSystem, CivView moon/sister creation), so a world
  measures and looks the same on every visit. `CivView.zonesOf` caches by seed+name+type (+surf for the homeworld).
- `Civ.baseCap(...)` is the one capacity formula; `CivView.arrivalScore` / `remoteScore` and the world panel use it too.
- Versioning: bump `Civ.SAVE_TAG` when the save changes shape, `Net.PROTO` when the co-op save or messages do.

## Robot economy (step 1b)
- Robots reuse the FOOD slot as Energy: never add a robot-only resource index; show names through `civ.resNames()` / `resShort()` / `resColor()`.
- New user-facing text that mentions food, farms or famine: pass it through `civ.say(...)` (panel `line()` and events already do),
  or write a robot version when word swaps read badly (see `tutorialWhy(s, species)`, `economy()`, `alertLine()`).
- Hunger balance (`Civ.tick`): `growGlobal` gates growth on production covering needs; robots move starving units to `Colony.dormant`.

## Uncovered pockets (step 2)
- Pocket stars live at `systems[base() ..]`. Never insert stars before them, and never renumber: colony, save and lane data use star indices.
- `revealPocket(id)` must be called in id order (0, 1, 2), since each pocket's names and links depend on the stars already there. Saves write the `p` lines in that order, and co-op sends `POCKET` the same way.
- The pocket generator is seeded from `seed` and `id` only. Changing it, or `buildPlanets`, changes pockets in existing saves: bump the save tag if you do.
- `rebuildLanes()` must keep pockets out of the base lane build (it removes them, builds, and adds them back); otherwise lanes across the whole galaxy shift.
- Tests: PocketTest and CoopPocketTest (scratchpad harness). `CivView.POCKET_P` is non-final so tests can force a reveal.

## Rival civilizations (step 3a)
- State: `Civ.rivals` (`Rival`), `Civ.rcols` (`RCol`: sys, body, type, mass, pop, cap), `Civ.rivalsPlaced`. Save lines `rivals`, `rival`, `rcol`; co-op keys `rival\tid` and `rcol\tsys\tbody`.
- Logic: `Rivals.place` (once per game; catches up to `civ.day`), `Rivals.tick` (daily, from `CivView.tick`, host only). `CivView.rivalsOn = false` keeps them out of a test.
- Co-op: `Coop.absorb` copies the host's lists and `reputation` to joiners. Joiners may sign deals (their changed `rival` line goes to the host as a diff); the host still runs all rival logic.
- First contact is announced on each phone by comparing `met` flags (`CivView.greetRivals`); the set is seeded with already-met rivals when a galaxy loads, so reloading doesn't repeat it.
- Ownership checks: `Civ.rivalAt(sys, body)`, used by `settleBlock` (settling) and `CivView.dropBlock` (every drop).
- Tuning knobs: `Rivals.count`, `GROW`, `maxWorlds`, `reach`, the expansion interval and the 60% fill rule in `tick`, `capOf`.

## Diplomacy (step 3b)
- Rules in `Diplomacy.java`; deal state on `Rival` (save fields 13 to 33; older lines get `base = mood`), `Civ.reputation` (save line `rep`).
- Each deal function returns an error text or null; the UI shows the text as a toast. Attitude needs: `Diplomacy` constants at the top.
- Economy hooks in `Civ.tick`: trade income and tenant rent into credits, lease rent out, institutes into `specialResearch`. Shared worlds: `Civ.mayShare`, `Civ.sharedZones`, `Rivals.capOf`.
- `Diplomacy.daily` (host only, from `Rivals.tick`): attitude drift, border tension, souring deals ending, lease debt, offers.
- UI: `CivView.diplomacy()` (`O_DIPLO`, ids `C_DIP_*`, actions `DA_*`). Proposals are announced per phone via `offerSeen`, keyed by `offerSeq`.
- Tests that hold a `Rival` across co-op pumps must look it up again with `civ.rival(id)`: the host's absorb replaces the objects.

## Shuttles (system view, CivView "shuttles in a system")
- Ships are world-space objects (`Ship`), flown each frame by `flyRoute`/`flyShip`; the galaxy-map supply lanes still use the old `runShuttles`.
- Gravity of every star, world and moon, scaled per route (`kg`) so an orbit round the route's main attractor (the station's world, or the star for a star base) at the craft's height takes `ORBIT_SECONDS`. Ship time runs at the game speed (`shipTf`; paused: normal pace).
- A flight: `planOrbit` tries arcs bent either way and sooner/later arrival (shooting with `coast`), keeps one that clears every world with the smallest burn; burn (`BURN`), coast with checks and correction burns, braking (ZEM/ZEV), then a strong docking hold for the last moments.
- Dock spots are fixed angles on the end (`dockAng`, `arrAng`), picked at launch: worlds don't turn in this view, so a spot moves exactly with its world. Station routes dock on different sides (`End.turn`).
- Keeps clear of worlds (soft push + hard limit `hardR`) and of other ships (closest-approach dodge, both turn right).
- ShuttleTest measures: min gap to the planet, ship-ship distance, docking timeouts, smoothness, at 1x/4x/0.25x.

## Star look and events (step 3b follow-up)
- `BodyRenderer.drawMainStar`: glow, tapered corona streamers, lens spikes that fade as the star fills the view, prominences whose loop centres sit inside the star (feet hidden under the opaque disc), granulation, faculae, spots (only when large), limb darkening, corona rim. The old disc was drawn with a leftover 25% paint alpha.
- Bodies draw back to front (`SimView.DRAW_ORDER`): stars, rubble, planets (big first), moons, craft. Trails are Catmull-Rom curves.
- Great solar storm: `SimView.addStorm` — a front and gale for ~22 real seconds at any speed; pushes everything outward (worlds and moons alike by a little, craft more, rubble a lot), magnetosphere bows on worlds, buffets shuttles (`stormAt`).
- Galaxy game timing: shocks spread over `Shock.seconds` real seconds (flare 6, nova 9, supernova 16); flare glow fades by `Body.flareFade` per frame.
- Galaxy map: `CivView.galGlow` (supernova, magnetar beams, kilonova, swallowed star, great storms, strong flares), and a dying giant swells and reddens. Local to each phone.
- Rotation: `SimView.updGalRot` turns against the arms' winding so arms trail; `GAL_SPIN` stops ellipticals and irregulars.

## Stellar collisions (galaxy event)
- `CivView.COLLIDE_P` gives the chance per day by galaxy type. Expected collisions per 1000 days: spiral 0.05, barred 0.05, elliptical 0.67, ring 0.13, irregular 0.40. Spirals only pair systems in the dense core (0.3 × extent).
- The host rolls the event (`startCollision`): B is the nearest valid system to A, never a home system (yours or a rival's), and the cap is max(3, 6% of base). `civ.collides` maps b → {a, daysLeft, total}. It is saved as a `collide` line and synced in co-op through `Coop.absorb` and `keyOf` (PROTO 6).
- The warning comes `COLLIDE_WARN` (150) days ahead: news, plus a dashed path and pulsing halos on the galaxy map. B drifts toward A.
- At impact (`collide`, host only):
  - B's colonies, craft, mods, ops and rival colonies are lost.
  - Colonies and rival colonies in A lose a quarter of their population.
  - Craft in A get a blackout.
  - Starships and traders heading to B are redirected to A.
- `syncCollisions` (every phone) merges B into A: A gains 0.7 of B's mass, the lanes are rebuilt, and a glow plus nebula cloud appears on the map.
- If you are watching A, `intruder` brings B's star in from the edge. `steerPlunger` moves it on a guided curve (about 10 s real time, since the galaxy game's physics is too slow to show it) and then merges it with `SimView.collide`. The plunger is exempt from the escape check.
- Encounter outcomes are rolled by the host at the start and stored as `q[3]`: 30% crash (`ENC_CRASH`), 20% capture (`ENC_CAPTURE`), 50% near miss (`ENC_MISS`). The save line carries the outcome; PROTO is 7.
  - **Capture** (`capture`, `applyCapture`): B's star joins A as a companion in `a.sStars`, at `captureDist` (1.6 × A's outermost orbit). B's worlds inside 0.22 of that distance (`keptWorlds`) come along, orbiting the companion through `host`, and colonies on them move to A. Watching A, `captured` brings the star and its worlds in, then releases them on a circular orbit around the stars' centre of mass. The galaxy map labels A as binary or trinary (`Galaxy.kindLabel`).
  - **Near miss** (`nearMiss`, `missPos`): B swings around A and drifts off over `missDays`, and signals are briefly scrambled. Watching either star, the other one sweeps through the outskirts (`flyby`).
  - `SimView.galaxyTick` no longer merges a system that is in an encounter (`inEncounter`).
- **Rogue worlds:** after a crash or capture, B's worlds that don't stay are thrown out as `SimView.Rogue`s (`flingWorlds`, seeded by B, so they are the same on every phone). They move at 0.12 to 0.45 galaxy units a day on the physics clock.
  - Any rogue planet (also ones that escaped a system on their own) that comes within max(3 × radius, 8 units) of a system rolls once (`roguePass`, 35%). If anyone lives there, comet showers hit: +25% metals for 40 days or −15% food for 30 days.
  - A rogue entering a system (`rogueArrive`, one roll per rogue and system, the same on every phone) has four outcomes:
    - 35%: captured into a wide orbit (+30 science if you are there).
    - 25%: slingshot. Population drops 5% and craft lose contact for 10 days.
    - 10%: hits a world, preferring inhabited ones. That world loses 45% of its population, and the rogue is destroyed.
    - 30%: passes through.
  - Effects apply on the host only.

## Visual polish (shaders)
- Star spikes are tapered gradient needles, not hard lines. Prominences are soft arches with a radial fade. The corona rim is thin and warm.
- Planets: lobed land masses with a shelf, ice caps, puffy clouds, and a gradient rim light on the sunward limb.
- Black hole: Doppler-shaded disk, a lensed ring that is bright on top, a shadow, a photon ring, and a hot spot.
- Trails fade with smoothstep alpha bands and a soft glow near the head. Craft orbits fade around the ellipse away from the craft (SweepGradient).
- Galaxy events use galBlast: needles, expanding shock rings and a fading nebula cloud. The kilonova is a large gold and violet blast.
- Spheres of influence (`buildTerritories`): a union of circles around each civ's systems, with bridges between near neighbours. Each civ loses the area around other civs' cores. Small pockets are dropped. Edges are rounded with CornerPathEffect and the result is cached by zoom step. The radius grows when zoomed out so it stays at least about 15dp on screen.

## Stellar mergers, remnants, moons from impacts, belts
- `starMerger` is now a real explosion: a long flash, a shock front across the system and a glowing remnant cloud that billows out (`Remnant.target`).
  - Two ordinary stars: a luminous red nova (`REM_MERGE`).
  - Two neutron stars: a kilonova (`REM_KILO`, gold and violet). If the merged mass is ≥ 12000, it collapses into a black hole.
  - Two white dwarfs with merged mass ≥ 4000: a Type Ia supernova that destroys both.
- Remnants are drawn as a soft shell, glowing gas clouds, and tapered filaments (a SweepGradient per arc) instead of hard coloured arcs.
- Moons from impacts (`MoonDisc`): a big oblique merge (impactor ≥ 8% of the target, off-centre, total mass ≥ 0.5, 60% chance) throws up a debris disc. The disc gathers into a moon at 3–4.5 planet radii after about 6 real seconds. Skipped if the orbit would lie beyond 0.35 Hill radii, or if the planet already has 3 moons.
- Planet surfaces turn with the game clock (`spinClock`, capped at 2 days/s), not the frame counter. They stop when paused.
- Belt rubble is `Body.inert` with other rubble: rubble pairs neither attract nor collide. Only disc planetesimals (`accretes`, save flag 16) clump together. Belt rocks avoid each planet's feeding zone (±3.5 Hill radii). In Shattered Reach the core moved to 1.55 so its fragments sit on both sides of it.
- PROTO = 8.

## Hyperlanes, wormholes, storm length
- `Galaxy.buildLanes` works Stellaris-style:
  - Candidate lanes are each star's 12 nearest neighbours.
  - A lane is kept only if it passes the length gate (`LANE_GATE` × local spacing, the mean of the 3 nearest) and the lens around it holds no other star (`LANE_BETA` per density setting: 2.0 = tree-like, 1.15 = dense). Degree cap is `LANE_DEG`.
  - The resulting pieces (mostly whole arms and clumps) are joined by a spanning set of shortest non-crossing bridges. Dense settings add a few extra bridges.
  - Arms become corridors and bridges become choke points. Far arms on a single bridge stay backwaters.
- Wormholes use `drawVortex`: a glow, spiral arms, a rotating SweepGradient rim and, inside a system, a window of the far side's stars. On the galaxy map the link is a gradient thread that fades out mid-way, with sparks. It is bright when either end is selected.
- Great solar storm: `CivView.STORM_SECONDS` = 103 s at 1x, the alarm music's 80 s hold plus its 23 s outro. Storm age runs at max(1, speed) up to 4x. The total push is the same at any speed.

## Nebula tint, star births
- `CivView.nebulaAt(st)` gives the colour and strength of the cloud a system sits in. Sources:
  - An exploded supernova's remnant, radius 55 × its age.
  - A nebula pocket, at strength 0.75.
- `drawNebulaTint` paints that cloud behind the system: a wash, 7 parallax blobs, 3 dark dust lanes and grains.
- Star births (`starBirths`, host only, `Galaxy.PK_BIRTH`):
  - A supernova's cloud forms its first new star 900–1300 days after the blast.
  - A second may follow 600–1100 days later: 70% chance in a nebula-kind system, otherwise 40%.
  - Real nebulae turn only a few percent of their gas into stars, so 2 is the cap.
  - The newborn is a red dwarf (75%) or an orange star, 16–38 units from the remnant.
  - It is revealed like a pocket, with id `BIRTH0 + parent*4 + k`, so co-op copies match. Lanes join it to the parent and its nearest star.
  - Inside, it has a young dusty disc (`newbornDisk`): accreting planetesimals and warm dust.

## Galaxy Hub (`Hub.java`)
- Opened with the "Galaxy Hub" button on the galaxy map's card. It replaces the card's old Diplomacy button. The button shows an unread count.
- Tapping a star on the map closes the hub and shows that star's card.
- Three tabs:
  - **Feed**: galaxy news, diplomacy, co-op chat, pings and players' doings, newest first, with up to 80 entries.
    - Entries that point at a star (`CivView.newsAt` or the galGlow just before `news()`) are tappable and centre the map on that star.
    - Co-op adds a "Say something" box (editText) and quick phrases.
  - **Players**: everyone in a co-op galaxy and the star each one is looking at, with Find buttons. The host also sees the invite code. Single-player shows how to start co-op.
  - **Civilizations**: civilizations you have met, with mood, home and agreements. Talk opens diplomacy; Find centres the map.
- Co-op messages:
  - `CHAT` is "id\ttext" and `MARK` is "id\tsys".
  - The host restamps the sender id from the connection, then relays to everyone else, like `EV`.
- Pings:
  - The selected star card in co-op has a Ping button.
  - Every player's map shows pulsing rings and a pin labelled with the player for 25 s, with an edge arrow when the star is off screen.
  - Other players' current stars show a coloured "P2"-style tag below the star.
- The feed is not saved. It resets when the galaxy changes.
- PROTO = 9.

## Fragment clipping fix
- Bodies from one impact share a `group` and may overlap for their first 1.5 time units, so ejecta isn't swallowed on the spot.
- That grace now holds only while the pair is moving apart. A fragment that falls back into its planet collides at once.
- Before, the planet's age reset on every merge and civ time runs about 50× slower, so a fragment could circle through the planet for minutes.

## Galaxy generation 7: more to find, more room (GEN = 7, PROTO = 10)
- Civilizations keep the generation they were founded with. Only new galaxies (and creative saves) get gen 7.
- **300 notable systems.** The third hundred adds:
  - 16 one-of-a-kind worlds or moons (unique tags VOLC to GATE; each borrows an existing effect).
  - 17 systems with space objects (rings, belts, comets, rogue worlds, panel swarms, dust).
  - 67 distinctive layouts.
  - All 100 pass NotableCheck. Grindstone's outer belt was moved out to 5.6–6.6 hz.
- Notables now take 10% of eligible stars in gen 7: 8% in gen 5–6 (which draw only from the first 200), 6% in gen 4. No repeats, so 300 notables last until about 3000 stars.
- Comet and rogue names in specs must be one word: the spec splits on spaces, and a second word starting with P, S, C, B or X is read as a token.
- **Size and density:**
  - The star slider goes to `SimView.MAX_STARS` = 2000.
  - Gen 7 galaxies are drawn out by `Galaxy.scale` = 1.3 × √max(1, n/500): 1.3 at 330 stars, 2.6 at 2000.
  - Star coordinates and the background dust are scaled after placement, before lanes. Lanes are scale-free; travel is counted in jumps.
  - `extent()`, the map's fit zoom, the galaxy glow, the pinch-zoom floor, the title galaxy, the create-screen preview and supernova nebula reach all follow the scale.
  - The minimum star gap is about 20% larger (`dMax`). Arm width is unchanged, but more stars go toward the outer arms (radius power 0.72 instead of 0.85).
  - `Galaxy.genStars` is the star count asked for. Saves and the co-op galaxy line use it, because `base()` now includes sites.
- **Deep-space sites** (`Notables.SITES`):
  - Types: Brown Dwarf, Rogue Drift, Lone Black Hole, Silent Maw, Dark Cloud, Ice Shroud, Derelict Fleet (HULK: ruins effect) and Silent Station (STATION: +3 science a day).
  - About one per 35 stars (3–60). Each sits 55–170 unscaled units from the nearest star, and sites stay at least 150 apart.
  - `st.special = S_NOTABLE0 + Notables.count() + v`, and `Galaxy.isSite(st)` identifies them. Sites may repeat.
  - Lane building leaves sites out (`off()`), then hangs each one on a single dead-end lane to its nearest star, so a site is never a shortcut through a choke point.
  - Kept out of rival homes (`Rivals.livable`), star collisions (`collOk`) and wormhole ends.
  - A Dark Cloud tints its own sky (`nebulaAt`).
  - Black-hole sites need mass ≥ 60000 to render as black holes (`Body.updateRadius`).

## Galaxy generation 8: hazard stars, 300 site kinds (GEN = 8, PROTO = 11)
- **Hazard stars** (`Hazard.java`): a second population, `StarSys.hz` = type (12 types: magnetar, flare star, pulsar graveyard, Wolf-Rayet, X-ray binary, LBV, cataclysmic variable, buried protostar, carbon star, shattered system, hypergiant, twin furnace). Built from spec strings via `Notables.buildSpec`; never habitable, never on lanes (`off()` excludes them), not rival homes.
- **Share**: create menu row HAZARD STARS (None/10..40%/Half, default Half). It is packed into the galaxy's lanes argument: `lanesArg = lanes | hazPct << 4` (`Galaxy.lanesArg`). Saves and co-op `galaxyLine` pass `lanesArg`; gen < 8 ignores the high bits. `genStars` = total; ordinary stars = total − hazard.
- **Placement** `Galaxy.addHazards`: 40% along the arm distribution, 60% anywhere in the disc, kept 0.55×dMax apart (grid lookup). Magnetars need `FIELD+10` (45 unscaled) clear of every ordinary star, so their dead zone only covers hazard space.
- **Gameplay**: techs `T_HZNAV` (410) and `T_HZMINE` (411), both Orbiters tier 3. A working star base sends hardened craft straight across open space (range 150×scale, +70 Fusion, +80 Antimatter). The flight is blocked if its line crosses a magnetar field, and magnetars can't be targeted. A survey charts the star (`civ.hzCharted`: science, exotics, map view). Rigs (`civ.hzRigs`) add `Hazard.YIELD` to production each day. Each arrival risks `ARRIVE_LOSS[danger]`, and each rig has a daily loss chance of 0.0012×danger; Radiation Hardening and Planetary Shields reduce both. Dice: `civ.hzRoll` (an LCG, saved). Save lines: `hzc`, `hzrig`, `hzroll`, plus ship fields 9 (hz) and 10 (job). Co-op keys: hzrig by name, hzc by line.
- **UI**: hazard stars are drawn under the lane stars (`Hazard.drawMap`): a hazy dot, a warning triangle, a dashed violet ring for each magnetar dead zone, and a gold dot where rigs work. In civ mode, map taps skip them; pick them from the Galaxy Hub's **Hazards** tab (also the "Hazard stars" button on the galaxy card), which offers All/Charted/Mining filters, sorts nearest first, and selects a star on tap. The galaxy card of a hazard star shows Hardened survey and Mining rig.
- **Sites**: `Notables.SITES` now holds 308 kinds (20 families of 15, plus the original 8). Gen 8 galaxies get about one site per 22 ordinary stars (4 to 100), with no kind repeated. Gen 7 galaxies keep picking from the first 8 (`FIRST_SITES`). `brownSite`/`cloudSite` are driven by flag arrays, and cloud sites get the nebula tint. Generator: scratchpad `nb/sites.py`.

## Spheres of influence as a field (CivView.buildTerritories)
- A 240² grid over the galaxy (`TERR_N`; extent `g.extent()`×1.08). Each holding pushes influence out to a reach of `code/10 × 6.5 × scale`: home 15, colony 11, working star base 9, hazard mining rig 5 (`INF_*`). A people's pushes combine as a soft union, `T·ln Σ exp((reach−d)/T)` with T = 13×scale, so nearby worlds fill the space between them.
- A **galaxy mask** (cached per galaxy) limits territory to the galaxy's rough shape: within 50×scale of any star, hazard stars included, blurred over a 5×5 window. It is cut out of every magnetar dead zone, so influence runs up to hazard zones and wraps around them.
- **Contested space**: civ c holds a point where min(P_c, mask, (P_c − P_other)/2 − 0.9×scale) > 0. The border falls where the pushes balance (halfway between equals), with a hair of gap between the two outlines.
- **Contours**: marching squares with linear interpolation. Fill = merged rows of full cells plus the boundary cell polygons; outline = the crossing segments. Drawn in galaxy coordinates under `canvas.concat`: a faint fill, a soft 7dp inner glow, and a 1.5dp line. The build is rekeyed on holdings and positions and takes about 10-25 ms.
- **Smoothing**: the marching-squares crossings are joined into closed loops (keyed by grid edge), rounded with 3 rounds of Chaikin corner cutting, and drawn as quad curves through midpoints. The same loops fill the region (EVEN_ODD, so magnetar holes stay open) and outline it. The galaxy mask is blurred over 4 passes so outlines don't hug single stars.

### Rounded notches (smooth-min)
Where two fields meet with a hard `min` (territory vs galaxy mask, territory vs the midline gap, mask vs magnetar cutouts) the contour gets a sharp cusp. `CivView.smin(a,b,k)` = (a+b-sqrt((a-b)^2+k^2))/2 blends them over width k: kr=16*scale for mask/territory, 0.6*kr at the border gap, 18*scale around magnetar fields.
Magnetar dead zones are first merged into one blob with an exponential smooth union (k=14*scale), so circles close together no longer leave pinched pockets, and then cut from the mask. contour() drops closed loops under 6000*scale^2 (scraps of territory cut off in a pocket; a whole colony zone is ~18x that).
Magnetar dead zones on the map use the same pipeline (Hazard.buildZones/drawZones): exponential smooth union of the fields (k=14*scale), CivView.contour, cached per galaxy, drawn through the galaxy matrix with a dashed edge.
Neighbouring territories split exactly at (f-o)/2 with a hard min (no gap, no rounding), so both sides trace the same line and junctions close; each outline is clipped to its own fill so the two coloured borders sit flush, side by side.

### Gen 9: tighter arms
Spiral arm width 0.2 -> 0.145 rad (core-side pass 0.16 -> 0.12), barred spiral 0.17 -> 0.125, and the spread across an arm is a normal draw cut at 2 sigma (`armSpread`), so few stars stray into the gaps. Hazard stars: 70% follow the arms, 30% go anywhere in the disc (was 40/60). PROTO 12.
Strays: after the ordinary stars, specials and sites are placed, `convertStrays` turns 80% of the ordinary stars sitting more than 1.6 arm widths out of their band (`offBand`: spiral and barred arms past the core/bar, a ring galaxy's ring outside r=300) into hazard stars (never magnetars). Only when hazard stars are on. They count toward hazCount.

### Rival spread, hazard default
Rivals.place: the first rival still aims for ~0.3 of the galaxy's jump diameter from you (a neighbour you will meet); every later one maximises (jumps to the nearest home so far, yours included)^2 x cap^0.25 x jitter, so homes spread around the galaxy instead of all ringing yours. Default hazard share 30% (cHaz=3). PROTO 13.

### Craft art
`drawCraft` draws small spacecraft instead of flat glyphs on a disc: a soft radial halo in the kind's colour (cached shader per kind), then parts from helpers: `panel` (blue solar cells), `foilBox` (gold foil bus), `cylinder`/`cylinderV` (pale pressure hull with a colour band), `dish`, `navLight` (blinking), `hexPath`. Star Base keeps its wheel. Test: robo3 CraftShot renders every kind at 5x and real size, plus ten kinds orbiting the home world.

### War (step 5)
`War.java` holds all of the war rules, as plain Java that runs on the host. `Rivals.tick` calls `War.civDay` once a day and `War.day` once per rival after `Diplomacy.daily`.

- **Fronts:** `pickFront` chooses the front with a BFS from the attacker's worlds. When the rival attacks, your homeworld is chosen only as the last target, and `capture` turns a fall there into a raid.
- **Captured worlds:** if your species can live on a captured rival world, your settlers (20 pop) move in. Otherwise the world is just removed from the rival.
- **Lost worlds:** a world you lose becomes an RCol. Your craft that orbited it are moved into `civ.destroyed`, and CivView then kills their bodies.
- **Unrest:** `Civ` uses `uc = max(crowdUnrest, War.unrest)` as its unrest target. A related fix: the clamp that rounded small unrest to 0 used to keep slow-growing unrest at zero forever, and now applies only when the target is also below 0.005.
- **Interface:** in CivView, `warRoom()`, `warSection(r)`, `drawWarFronts` (galaxy) and `drawBattles` (system view). Declaring war is armed for 8 s by the first tap (`warArm`).
- **Test:** robo3 WarTest/WarRunner, with screenshots war_room, war_detail_war, war_galaxy, war_battle, war_alert and war_econ. PROTO 16.

### War reasons (step 5b)
The war rules are all in War.java:
- `CB_*` reasons and their tables (`CB_REP`, `CB_WEARY`, `CB_JUDGE`, `CB_STRENGTH`).
- `reasonBlock` and `goalFor`.
- `stanceFor`, which gives a score that maps to an `ST_*` stance.
- `react`, which runs on declaration and on their attack, with `CB_DEFENCE`.
- `setStance`, which applies the effects.
- `overreach`.
- Claims are a string field, `"sys:body;..."` (`addClaim`, `dropClaim`, `claimsHeld`).

`civDay` runs the grievance timers, the per-rival embargo (it is held while that rival's stance is embargo and you are at war) and the aid shipments; stances reset to neutral in peace. `Diplomacy` sets `grievTreaty` when a rival withdraws from cohabitation or ends a lease you were paying. In CivView, the declare rows use `DA_WAR + cb` (11..15), and `warArm` = rival id * 8 + cb. PROTO 17.

#### Closed lanes, lent ships, favours
- **Closed lanes:**
  - `War.closedLanes(civ)` holds the systems with worlds of rivals that are at war with you or embargoing you, minus your own settled systems.
  - `War.route` routes around them using `Galaxy.routeAvoiding`.
  - CivView's `routeFor` replaces `v.galaxy.route` everywhere except `Specials.jumps`.
  - `civDay(civ, g, dt)` sets `Freight.cut` (transient), and `linkedSystems` skips cut lines.
- **Lent ships:** `Rival.lent`, set when the stance becomes ST_AID and cleared on any other stance or in peace. It counts in `yourStrength` through `lentStrength`.
- **Favours:** `Diplomacy.OF_FAVOUR` (6), proposed by `War.favours`, which is called from `makePeace` and when a rival is wiped out. PROTO 18.

### Visitors: comets and interstellar objects
In CivView, `rollVisitors` runs once a day, from the same loop as flares and star events, and only on the host:
- **Where:** every system with a settled colony of yours, plus the system on screen.
- **How often:** `COMET_P` (1/160) and `ROCK_P` (1/340) per system per day.
- **Hit chance:** `HIT_P_COMET` 0.18 and `HIT_P_ROCK` 0.25.

**On screen:** `spawnVisitor` puts a real Body (`Body.impactor` = 1 for a comet, 2 for a rock) on a path it plans itself:
- Prediction uses star-only leapfrog (`kepler`). It predicts where the target will be after T, sets the arrival velocity (comets just above escape speed, rocks with 2.2–3.2× circular speed of excess), and back-integrates the visitor to 2–2.4× the target's orbit.
- It iterates T until it settles; the step is damped. The impact point needs the final T: a stale T made aimed comets miss by about 50 units.
- A miss is aimed 5–15 radii off.
- Light visitors are `debris`. The escape code removes visitors silently.

**Impacts:** `SimView.collide` calls `civView.impact` before merging the two bodies, once per visitor. Damage is `impactShare(m, v/vEsc)` = 0.5·(m/0.25)^1.2·√ratio, clamped to 0.5–75%, capped at 40% on a homeworld:
- Defence platforms orbiting the world cut it ×0.35 each, up to 2.
- It wrecks 0–3 buildings and adds unrest.
- A hit of 12% or more on your world is a news card.
- Rival worlds take the same damage.

**Off screen:** `visitorRemote` resolves the visitor in one step. A miss can give science when you have presence there. A hit picks a world, half the time one of yours.

**Display:**
- Visitors draw a dashed marker ring and their name.
- Comets get a minimum tail length.
- The info card (`visitorLines`) predicts the closest approach over about 800 days and shows "ON COURSE FOR X" with the expected toll.

Visitors are switched off when `starEventsOn` is false, so existing tests stay deterministic. Test: robo3 VisitTest (4/4 aimed rocks hit, the aimed comet hits, an aimed miss passes, the severity table, platforms, remote rolls).

## Main menu, Options and volume

**Volume:** `SimView.volMaster`, `volMusic` and `volSfx` (0–1) are saved as `opt.vol.master/music/sfx` (percent). Old saves fall back to the old `opt.music`/`opt.sfx` switches (80% or 0). `applyVolumes()` pushes master·music into `AmbientMusic.setLevel` and master·sfx into `Sfx.level`; zero switches each off. Sliders step in 5% and apply live. On release they save, and the master and effects sliders play a sample click.

**Options (screen 4):** a scrolling list (`listRect`/`listScroll`) with sections SOUND (three slider cards, style `ST_PANEL` = 18), DISPLAY, SIMULATION and MORE (keyboard, special thanks, delete all).

**Title:** Continue (named after the last save) is the big button when a save exists, with New Galaxy under it; then a 2x2 grid of Saved Games, Sandbox, Options and Quit. The galaxy sits between the title and the buttons, with a version footer.

**Title galaxy:** `TitleGalaxy` draws a real galaxy the way the in-game map (`drawGalaxy`) does. It uses the same glows, dust, hyperlanes, wormholes (`drawVortex`), dim hazard stars, star halos by kind, black holes (`drawHole`) and breathing life rings. Every star shows as charted, with no civ overlays. Mark sizes scale by `k` = clamp(half / 300dp, 0.55, 1) so the smaller galaxy is no busier than the map. It turns at the map's `GAL_SPIN` for its shape, so ellipticals and irregulars stand still.
- **Seed per launch:** `MainActivity.onCreate` calls `TitleGalaxy.reroll()` when `bundle == null`. That is a fresh launch: a recreated activity, such as after rotation, keeps the galaxy. The seed is 1–999999, like New Galaxy's. `roll(seed)` derives the name (`Galaxy.randomName`) and the shape from the seed (spiral 38%, barred 24%, ring 15%, irregular 12%, elliptical 11%). Stars, life, lanes and hazards come from the Create screen's current settings, and the galaxy is rebuilt when they change.
- **Turning:** `TitleGalaxy.turn(nanoTime)` advances a static angle by real time, at 0.072 rad/s × `spin()`, which is exactly the map's `GAL_SPIN`: ellipticals and irregulars stand still on the title, as they do on the map. Gaps over 0.1s count as one 60fps frame, so there's no lurch after the app has been in the background. The angle is static, so turning the phone (which rebuilds the view) carries on smoothly. The direction matches the map's (d = -angle). The generator's arms have angle = twist·r with twist > 0, so turning towards a smaller angle makes the arms trail.
- **Fit:** the galaxy sits in the space under the subtitle (down to the buttons in portrait, to the bottom edge in landscape). Its diameter is min(0.9w portrait or 0.45w landscape, 1.05 × the free height).
- **Footer:** "SolarSim 8.5 · name, shape galaxy · seed N".
- **New Galaxy:** `openCreate` from the title starts from the title galaxy's seed, name and shape, so the preview is the galaxy you were looking at.
- **Test:** MenuTest rolls 5 seeds (shots `title_seed_*`) and checks that Create matches. It also checks: the same angle after 1s at 60 and at 120 fps, a pause adds one frame, arms trail (twist > 0 while stars turn to a smaller angle), a rebuilt view keeps the angle, and landscape shots (`title_land*`).

**In game:** the Powers menu has a Sound toggle (`U_MENU_SOUND`) beside the close button. It mutes the master volume and restores the previous level (`volUnmute`).

Test: robo3 MenuTest (dragging sliders, saved prefs, scrolling, reload, title with a save, in-game mute and unmute).

## Tech tree rework and doctrines

**Caps (plan 1):**
- `refreshMods` keeps `keepCache[e]` = the product of (1 − v) for cost effects (E_UPKEEP, E_LFUEL, E_COST, E_RCOST), so cuts multiply.
- Floors: upkeep 0.1, launch fuel 0.1, cost 0.2, research cost 0.6.
- `researchSpeed()` = `softSpeed(raw)`: linear up to 1.5, then 2 − 0.5·e^(−(raw − 1.5)/0.5).
- `sellPrice` caps the tech part at `PRICE_CAP` 1.2, then adds the Free Market +0.05.

**Effect lines (plan 2):** `Civ.techImpact(t)` works out the change from your current production, upkeep, slots and craft counts. A leading "!" means "nothing for you now" and is drawn amber; other lines are cyan, under the description.

**Families (plan 3):**
- `FAM_OF`, `FAM_RANKS` and `FAM_NAME` are built from names matching `X I/II/III` (at least 2 ranks).
- The tech data is unchanged (one id per rank), so saves, prerequisites and `techsInTier` work as before. Each level counts toward ages.
- `techShown(t)` shows a family once, at the rank `famShown` (the first one not yet researched, or the last).
- Card titles read "Name · level k of n" or "· all n levels". Slots and news use `techLabel`.

**Species:**
- `Tech.only` marks species discoveries; `forMe` hides other species' discoveries and blocks them in `techAvailable`.

| Species | Discoveries |
|---|---|
| Aquatic | Deep Habitats (ocean cap ×1.3), Tidal Power (+3 credits and +1 fuel per sea world), Living Ships (starships need no food, +2 craft dv) |
| Terrestrial | Terrace Farming (+20% food, +10% growth), Megacities (terran and bio cap ×1.25), Continental Grid (+15% credits, crowd unrest ×0.7) |
| Robotic | Self-Replication (−20% craft metal), Distributed Mind (+1 slot, +0.1 research speed), Overclocking (+12% credits, metal, fuel and science, energy use ×1.1) |

- `BRANCH_COST[species][branch]` multiplies `techSci`.
- `SPECIES_NAMES_TECH` renames some techs per species. Robot Domes become Cold-Weld Habitats: lifeless worlds hold 25% more units (`speciesCap`).

**Doctrines (`Doctrine.java`):**
- State: `civ.doctrine[7]` (−1 = undecided) and `civ.reformIn`. They are saved on the `doctrine` line and copied in `Coop.absorb`.
- The Doctrines tab is research tab 6, with buttons `C_DOC` + d·3 + o.
- `Doctrine.block`/`choose`: the first pick is free; a reform costs 200·(age+1) credits and −3 reputation, then 720 days of waiting.
- Pacifism needs no fleet and no war. Choosing Isolation ends trade pacts, cohabitation and leases, and clears their offers.
- Each species has native ways (`NATIVE`) worth +3% output each.
- `Doctrine.out(civ, r)` multiplies output through `Civ.outMul` (together with the species discoveries).
- Other hooks:
  - Economy: `upkeepFactor`, `capMul`, `growMul`, young-colony growth, `kindCost`/`payloadCost` (starships, settlement pods), `crowdUnrest`, the `crowdTick` migration rate, `tradeIncome`, `sellPrice`, `techSci`, `rawResearchSpeed`, `gateNeed()` and `myResearchDays` (Gate).
  - Diplomacy: attitude in `target`, reputation loss ×, border tension, blocks, migrants and emigrants, institute cost and attitude, the reputation cap, no proposals when isolated or closed.
  - War: ship cost and upkeep, platforms, fleet strength, weariness, declare reputation, embargo decay.
  - Rivals: tech growth.

Test: robo3 TechTest (families, impact lines, species gating and names, first choice and reform, Great Worlds capacity, Free Market credits, Isolation, Pacifism, Militarism ship cost, save round trip, shots `tech_*`).

## Weapons of physics (Arms.java, CivView "weapons of physics" section)

**Techs:** T_BOMBARD 423 (tier 2), T_TUGS 424 (tier 3) and T_STARKILL 425 (tier 4), all in BR_STATION.

**UI:** the body card gets a Weapons button (`C_ARMS_OPEN`) once any of the three is researched. It opens overlay `O_ARMS` = 10 (`armsPage`), with cards `C_ARMS` + 0 bombard, +1..3 tug modes, +4 star, +5 cut the engines. Each card shows the physics, the expected harm and the political cost.

**Bombardment:**
- `bombard(tgt)` plans the path like `spawnVisitor` (kepler run backwards from the impact point) and spawns a 0.12-mass slug, `impactor` = 3. Speed is √(vEsc² + (2.5·vCirc)²).
- A hit goes through `impact()` → `strike(..., kind 3)`. A bombarded front world adds f to your siege.
- `Civ.slugs` (saved) tracks slugs in flight. A slug that lands while you are away strikes remotely in `slugTick`; one that misses is dropped 30 days after its ETA.
- `slugsLoaded()` marks live slugs again when a system loads (the snapshot does not keep `impactor`) and clears spent ones.
- Cost: 150 credits, 200 metal, 80 fuel. Reload: 30 days.

**Tugs:**
- `Civ.Tug {sys, body, host, mode, days, total, r0}` is saved. `tugStep(dt)` runs every physics substep (SimView.advance), only in the system on screen.
- RAISE: prograde thrust, 0.2·vc in total, stopping before the far point of the orbit passes 0.45 of the Hill radius.
- FREE: prograde thrust, 1.2·vc, until the moon leaves its planet's Hill sphere (`tugHost`).
- LOWER: kills the tangential velocity (angular momentum) until the periapsis is below 0.85 of the planet's radius, then coasts down. The engines give up after 3 × the planned burn.
- Moons only (≤ 0.6 mass). Cost scales with mass.

**Collisions:** `SimView.collide` calls `civView.worldsCollide(big, small, relSpeed)` before a merge or a shatter (not for hit-and-run, debris, craft or impactors). It:
- removes your colony (never the homeworld) and rival worlds on the smaller body;
- strikes the bigger one with f = min(0.95, (0.25 + 40·m_small/m_big)·√(v/vesc)), kind 4 (platforms can't stop a moon);
- counts an atrocity if a LOWER tug did it.

**Star:**
- At 8000 mass or more, `civ.novae` gets a 60-day countdown, and the existing `supernova(sys)` (which now also removes rival worlds there) does the rest.
- Lighter stars get `v.nova(star)` physically, 60% deaths on every world, and 60 days of craft blackout.
- Cost: 2000 credits, 1500 fuel, 800 exotics.

**Politics:** `Arms.atrocity(civ, sev, victim, what)`. `infamy` (0–100, −0.01 a day) lowers `Diplomacy.target` by 0.3·infamy. The `arms` save line holds infamy, slugIn and atrocities. Save tag `civ5`, `Net.PROTO = 20`.

Test: robo3 ArmsTest: the blocks (peace, own world, Pacifism), slug flight and hit, a moon dropped on a rival world, freeing and raising, save round trip, own sun refused, heavy-star supernova and light-star superflare. Shots `arms_*`.

## Wild regions (Wilds.java, CivView "wilds" section)
- `Wilds.of(galaxy)` is cached on galaxy identity + system count; built from `Random(g.seed*131+7)`: k-means++ then 12
  regions grown along a neighbour graph (6 nearest, only within 2.5x local spacing; separate pieces bridged by their
  shortest gap at 3x cost), Dijkstra from all seeds, seeds moved to the member star nearest the middle (10 rounds).
  So regions run along arms and edges follow the galaxy's shape. k = clamp(round(stars/40), 5, 18). Not saved: worked out again on load, same on every phone.
- `civ.wilds` is set in CivView.tick (economy works without the map) and in buildWilds. `Civ.wildKind(sys)` → -1 if none.
- Economy hooks in Civ.tick: `cp[i] *= Wilds.out(kind, i)`, cap × `Wilds.cap`, growth × `Wilds.grow`.
- Map: `buildWilds` makes one soft field per region from its charted stars, plus a fog field from uncharted ones; each
  is cut by `min(val, -civMax)` so claimed space wins, and split halfway between neighbours (top-2). Drawn by
  `drawWilds` under the civ fills. Labels move below "you are here" when they would overlap it.
- Look (genre convention: colour and bright lines mean ownership): by default regions are muted toward grey, fade as
  the map zooms out, have a soft inner haze and only a faint dashed rim close up; names are big, faint, letter-spaced
  and run along the arm (principal axis of nearby charted stars), biggest regions first, at most 4 when zoomed out, clear of rival names (rivalNameBoxes) and tried at up to 5 spots along the region,
  never overlapping. The "Regions" button on the galaxy top bar (CivView.regionLens, C_REGIONS, Icons.REGIONS) is a
  map mode: full colour and solid rims (bonuses are on the star cards, not the map).

## Chokepoints (Chokes.java)
- Chokes.of(g) is cached on galaxy + neighbors array + system count. build(): for each star, cut = stars outside the biggest
  piece when it is removed (wormholes ignored); keep the biggest cuts, spaced 2+ jumps apart. side[i][s] labels each system's
  piece without gate i; beyond(i, from, s) compares labels.
- Holding: youHold (colony or non-starship craft not inbound); rivalHolder (an RCol in the system). Both = contested, always open.
- yours(): civ.gates setting; theirs(): war → closed, trade/cohab → open, mood < −40 closed, < 0 toll, else open.
- Chokes.daily (host, from Rivals.tick after War.civDay): fills tollIn/tollOut (Civ economy adds/subtracts CR), cutOff (those
  colonies count as unlinked), r.blockaded, r.grievBlock (War CB_BLOCKADE = 5; CB_DEFENCE moved to 6).
- Walls: War.closedLanes adds closedToYou; Rivals.expand BFS uses closedTo(civ, g, r) as walls and likes gate systems ×1.35.
  Traders skip your closed gates, avoid tolled ones ×0.6, pay TRADER_TOLL on arrival at a tolled gate.
- Save: "gate", "toll" (after arms), "rblock" (after the rcol loop, so the rivals exist).

## Wormholes as routes (Galaxy.routeAvoiding / hops) and hidden wormholes
- Galaxy.route(a,b) = routeAvoiding(a,b,null,null): BFS over lanes plus wormTo(x) as one jump. wormShut = mouths whose
  wormhole can't be used (both ends checked). hops(from,max,walls,wormShut) is the shared BFS; Rivals.bfs calls it.
- Chokes: gates = lane chokes + every wormA/wormB mouth (lane[], mouth[], to[]). cut[] for a port = jumps saved (-1 only
  way). Cache also keyed on g.wormA identity (pocket reveals replace it). uses(g,ch,i,home,d0,worlds) = {use, hard, cut}.
- Your ports: wormShutTo (rival expansion); theirs: wormShutToYou (War.route, freight cut). routeToll / mouthToll /
  wormBlock for passages; enterWormhole bounces a craft (CraftRec.wormBounce) at a shut mouth.
- Hidden: Galaxy.hiddenWorms() (seeded, excludes base mouths/hazards/sites/black holes), hiddenKind(k), pocket id
  HIDDEN0 + k, kinds PK_GARDEN..PK_SHIMMER, POCKET_EFFECT; rimPockets() skips them. CivView.findHidden (host, daily)
  fills civ.anomaly (save "anom"); uncoverPocket's hidden branch writes the news (hiddenFinder: "" you, name, null).
  Civ.pocketKind applies the effects next to the wild-region ones.
- The in-system mouth (SimView.updateWormBody) stands still beside the stars' centre of mass at wormR, angle wormAng0;
  wormSpot() puts it in the widest gap between the worlds' orbits (ratio > 1.9, at the geometric mean), else 1.45x past
  the last world. It has no gravity (mass 1e-9) and nothing rails onto it (rail() refuses it as a host).
- Parking (CivView "parking at a wormhole mouth"): a craft with orbit=true and host = the mouth's name holds station; the
  frame loop pins it at mouthPark's offset (1.6-4 mouth radii) with the mouth's velocity, and railed() counts it. Craft
  coming out (placeAtMouth, not starships) arrive parked; a slow craft drifting within 3 radii and not heading in parks
  (driftsToPark); buttons Hold at mouth (within 10 radii) / Leave mouth (circular solar orbit); any burn unparks (unrail).
- Button ids: C_GATE 2970, C_MOUTH 2971 (2949/2950 belong to C_ARMS_OPEN / C_ARMS).

## Wormhole politics
- Rival fields: passage, passUntil (pass you bought, days), soldPass (pass they bought), blockDays; saved on the rblock
  line (fields 4-7). Chokes.theirs: passage/passUntil/trade/cohab open; keeper(r) (id-based) tolls below KEEPER_MOOD.
  Chokes.exempt(r) = passage or soldPass: closedTo/wormShutTo/daily/set skip them.
- Chokes.gatesOf (theirs, as they treat you), yoursOn (your non-open gates they use), passPrice, stanceNews (static seen
  map, first sight only takes note). Diplomacy: passageBlock/signPassage/endPassage, buyPassBlock/buyPass, hurtBy,
  OF_PASSAGE / OF_BUYPASS proposals. War: BLOCK_PATIENCE breakout declaration. Rivals.gateWorth.
- CivView: DA_PASSAGE 18, DA_BUYPASS 19 (DA_WAR + reason uses 11..16), gatesSection, routeNote (SimView star card).

## Magnetars in system view
- Body.magnetar (stype 2 only), set in populateSystem when the system's hz is MAGNETAR; saved as flag bit 32 in scene lines.
- typeName "Magnetar"; Lore K_MAG pool and text; stats line "spins once every N seconds · field ~10¹¹ T"; violet body, glow and beams; arrival toast uses the hazard name.
- Galaxy card lines use fitLine(): fit, then cut at a word with "…" instead of clipping mid-word.

## Magnetar systems (Magnetars.java)
- 20 hand-built designs (TEXT title/blurb/prize, SPEC in Notables.buildSpec format, YIELD per rig). Galaxy.addHazards ends with Magnetars.assign: a shuffled deck deals designs to magnetars so none repeat until all 20 are used; StarSys.mag holds the index (regenerated from the seed, not saved).
- World rules: Magnetars.forced keeps only rock, ice, lava, gas giant and ice giant (air, seas and life are stripped: oceans/terran/bio become rock inside 1.3 hz, ice outside; desert/toxic become rock). Never habitable. Thunder Moons turns its giant's moons to lava.
- Worlds in a magnetar system carry Body.magnetar; their lore adds a line saying what the star did to them.
- Faraday Hulls (T_FARADAY 426, Orbiters tier 4, so Ascendant Age; needs Star Base and Superconductors) is the only tech a magnetar asks for: Hazard.why skips Hazard Navigation and Mining Rigs for magnetars. Faraday craft reach 1.8x as far from a star base and cost late-game amounts (Magnetars.SURVEY_COST, RIG_COST); 10% arrival loss before shielding. Hazard.blocker never counts the target itself, so a craft can go to a magnetar but never through another one's field.
- First chart of a magnetar: 600 science. A rig remembers its design (HzRig.mag, saved as hzrig field 5) and yields Magnetars.YIELD, a late-game haul (about 250 a day).
- The worlds never change; your craft do. The field wears a Faraday rig down: its haul falls to half over RIG_LIFE (700 days), then it fails. Starquakes (Civ.hzTick, about one per QUAKE_DAYS = 420 at each magnetar where you have rigs, rolled on the saved hzRand) destroy every rig there, and surveys arriving that day (Civ.magQuake). The galaxy-wide starquake news skips magnetars you mine. Expected rig life is about 340 days, a haul of about 5x its cost.
- PROTO 25, SAVE_TAG civ9.
- **The hybrid**: after dealing, Magnetars.assign turns one magnetar per galaxy (its own Random, so the rest keep their designs) into design 20, HYBRID "Storm Lighthouse", a pulsar/magnetar hybrid that is never dealt. Body.hybrid (with magnetar set) is scene flag bit 64; typeName "Pulsar-magnetar hybrid"; the arrival toast and stats line name it; drawn with pulsar-fast beams that stutter, spin glitches and frequent outbursts (no field lines are drawn).
- Its haul is Magnetars.YIELD[20] (the richest row, about 350 a day) times Magnetars.surge(day, sys): two slow tides between 0.2 and about 1.8, plus a glitch (6 days in every 90, logged as GLITCH) that adds twice the haul again; about 1.13 on average. Starquakes come every HYBRID_QUAKE_DAYS = 200 (Magnetars.quakeDays). Over a rig's life it earns about what a magnetar rig does (~68k vs ~70k), far less evenly. No saved fields; PROTO 51 because galaxies differ.

## Materials: what bodies are made of (Materials.java)
- Body.comp: shares of the body's mass by material (names, colours, fractions summing to 1). Amount in tonnes = share × mass × Materials.TONNES (1 mass unit ≈ 10²¹ t; the solar preset's Earth is 6.0).
- First roll (lazy, from the body's seed): a realistic bulk for its kind (Materials.bulk: rocky worlds about 55% silicates and 32% iron, gas giants 70% hydrogen, and so on), then the Lore pool's notable materials share what's left, from Rich (a few %) down to trace. Energy entries (solar energy, radio pulses, magnetic flux...) weigh nothing: they show as "energy" chips, never as tonnes.
- Matter is kept: merges mix by mass (Materials.absorb, also star mergers); catastrophic impacts give the survivor and every debris piece the mixed composition; hit-and-run debris, tidal shards and detonation fragments inherit the parent's; moons gathered from an impact disc inherit the planet's. Black holes keep no composition. Grow and Shrink scale every amount.
- Saved as field 12 of the scene body line (Name~share~colour|...). The card shows up to 6 chips, largest first: "Iron 32% · 1.9×10²¹ t".
- Meant to become the real inputs for satellites, orbiters and star stations (next step: map material classes to build costs and draw them down).
- Lava worlds far from warmth say "Molten: tidal heating" (or "field-heated" at a magnetar) instead of "Frozen".
- PROTO 26.

## Material classes replace metals and fuel
- Materials.classOf: every material is Structural (iron, nickel, titanium, magnesium, copper, rare metals...), Volatile (hydrogen, helium, water and ices, methane, ammonia, CO/CO2, deuterium...), Exotic (helium-3, thorium, neutronium, diamonds, degenerate matter...) or Inert (silicates, basalt, soil, biomass...).
- The old METAL and FUEL slots are now Structurals and Volatiles (Civ.RES_NAMES/RES_SHORT; indices unchanged, so every cost and yield carries over). Exotics stays EXO.
- What a world gives comes from what it is made of: Civ.deposits(..., comp) takes structurals/volatiles/exotics richness from Materials.richness (class share × 3.2 / × 2.2 / 0.05 + share × 120, on the old scale); fertility still comes from the type table. CivView.compOf finds the live body when its system is on screen (so merges and impacts change what it yields), else rolls the galaxy record's composition (cached). The homeworld's floors stay.
- Average richness now (struct/volat/exo): rocky 1.42/0/0.05, terran 1.22/0.07/0.05, ocean 1.0/0.44, ice 0.38/1.17, lava 1.19/0/0.41, toxic 1.12/0.03/0.38, gas giant 0/2.2/0.24, ice giant 0/1.72, comet 0/1.34. Rocky and terran worlds no longer give volatiles: those come from ice worlds, giants and comets.
- Body cards add a line: "Structurals 31% · Volatiles 18% · Exotics trace". Resource text across techs, costs, hints and specials says structurals/volatiles; planet flavour text about physical metal is unchanged.
- PROTO 27.

## Mining draws down what worlds are made of
- Every world holds workable reserves per class: Civ.RESERVE_PER_MASS (50,000) units × class share × the world's mass. One unit is then 2×10¹⁶ t, so the reserves are the class's real tonnes. CivView.reservesOf works them out; Civ.Deposits.reserves hands them to the economy (null in headless sims: no depletion).
- Civ.mined (key sys:body → structurals, volatiles, exotics dug out) grows by what each colony extracts each day: mines and colonists' own extraction, tech multipliers included. Saved as "mined" lines; in co-op the host digs and the joiner takes its record (Coop.absorb, keyOf "mined").
- Yield scales by Civ.seamFactor(left) = √left, and 0 once 1% or less is left: half the yield at a quarter left. Events at three-quarters worked out and when a class runs out (once each, via surveyed "seamlow:"/"seamout:").
- A level-5 mine on a medium rocky world works its structurals out in a few thousand days; small moons go in months; gas giants' volatiles never run out. Exotics are thin everywhere.
- Body cards: chips show tonnes left ("worked out" when gone) and a line "Mined out: Structurals 40% · Volatiles none · Exotics none there" for worlds your people have dug into.
- Off-screen worlds keep their changed make-up: CivView.world reads the body from the system's saved scene (StarSys.saved) when there is one, so a merged or struck world yields from what it is now; only untouched systems use the galaxy's roll. Cached per scene string.
- PROTO 31, SAVE_TAG civ10. Test: DepleteTest.

## Recipes and local stockpiles
- Six key materials (Materials.KEY_NAMES): Iron, Titanium, Silicates, Rare metals, Water, Helium-3. Materials.KEY maps material names onto them (Iron oxide and Molten metals count as iron; Basalt and Dust as silicates; Platinum, Iridium, Gold and Rare earths as rare metals; Water ice and Subsurface ocean as water).
- Mining yields them as a byproduct: Materials.keyYield splits each day's structurals/volatiles/exotics by each key material's share of its class on that world (Civ.Deposits.comp → CivView.compOf). Silicates come at up to 2× the dug structurals, so rocky worlds give glass.
- Civ.matStock: per-system stockpile (system index → 6 amounts), saved as "mstock" lines. Home starts with Civ.START_MATS.
- Recipes: Civ.KIND_MATS per craft kind, Civ.PAYLOAD_MATS per base; Nano-fabrication (×0.7) and Self-Replication (×0.8) cut them like the class costs. Civ.kindMats/payloadMats.
- Civ.supplyNet(sys): the system itself first, then every other trade-network system (linkedSystems minus cut-off ones), but only if sys is on the network. affordMats/payMats/missingMats/matsFor work over it; payMats takes locally first.
- Checked at launch (launchWith, autopilot start), base drops (startDrop; refunded into the system on a pod race), starships and interstellar satellites (from their source system). Menus show both costs via Civ.fullCostText.
- The star's card lists "Stockpile here" and, if linked, "With the trade network".
- Co-op: the host fills stockpiles. The joiner's spends go in the Diff as "mdelta\t<sys>\t…" lines (Coop.mstockDeltas) and the host adds them (Coop.addMats), like credits. mstock lines are skipped as plain sets.
- Helium-3 comes from giants, not mines: a Helium-3 Scoop gives Civ.HE3_SCOOP (3/day × the op's level and sensor multiplier) and a Gas Harvester HE3_HARVEST (1/day), into that system's stockpile. Ice giants give HE3_ICE (0.4×). Civ.he3Factor is 0 in the home system: helium-3 is an expansion goal. The giant's card says so; the Helium-3 chip is hidden there.
- The Star Base needs no helium-3 (it would have blocked expansion); the Ascension Gate needs 1,500.
- Civ.recipesOn = false turns recipes off. Tests whose builds aren't about recipes call TestKit.fillMats instead, so the switch never leaks between tests.
- Material tiers (PLAN Step 5k, 2026-12-10). Tier 1 (station, survey, lab, relay, mirror, terraforming, starship, the four sensors, mine, pod and telescope bases) uses only iron, silicates and water, so the home system builds all of it. Tier 2 (gas harvester, defence platform, spaceport base) adds a little titanium; the spaceport stays tier 2 because it links systems. Tier 3 (ring, Dyson, star base, gate) needs titanium and rare metals. START_MATS has no rare metals.
- Home titanium (PLAN 5k A2): Materials.TI_CRUST (0.016) titanium per unit of structurals dug on any world at least TI_CRUST_MIN (25%) structurals, on top of lore titanium. Civ.inexhaustible(sys, body) is true for the home world and its moons (named "<home> I", "<home> II"...): mining skips seamFactor and digOut there. Civ.maxMine(colony) caps them at HOME_MINE_CAP (3), and production uses min(level, maxMine(c)). Their card says "Mining: never runs out · mines here stop at level 3".
- PROTO 33 (helium-3; 34 with the moon fix; 35 with the tiers; 36 with home titanium), SAVE_TAG civ11. Tests: MatsTest; MatsBalanceTest guards the tiers (every tier-1 recipe from home within 10–30 days in all 10 galaxies, no titanium, rare metals or helium-3 in tier 1, rare metals in every tier-3 recipe, none in the start stock).


## Homeworld moon spacing
- The two home moons used to sit at the edges of a narrow band (2.6 planet radii and 0.2 Hill radii), about 2.2 mutual Hill radii apart. Neighbouring moons closer than ~3.5 scatter each other: moon II went eccentric and merged into moon I (or hit it on day 1) in 22 of 24 generated home systems. Storms, ambient wind, other planets and the integrator were each ruled out by isolating them.
- CivView.moonBand(pr, hillR, planetMass, moonMasses, k) now places each moon CivView.MOON_SPACING (6) mutual Hill radii outside the previous one (and ≥25% further), all inside 0.4 Hill radii (prograde moons are safe to ~0.5). Home setup and settleHomeMoonsLive use it; old tight saves fall back to k = 4, then to the old band.
- SisterTest asserts no home moon is lost over ~210 days in 24 systems (0 now). PROTO 34.

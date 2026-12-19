# SolarSimCiv: Roadmap

Read this first when resuming in a new session. Build with `build.sh`. Tests use a Robolectric harness (`robo-tests.zip` in the source backup).

## Design pillars
- **Living space is the main scarce resource.** Growing populations need more room, and that pushes civs toward each other.
- **Cooperation first.** Sharing worlds, treaties, leases and trade are the normal way to get space.
- **War is possible but expensive.** It is a last resort for when space is desperately short, not something to do for fun.
- **Cosmic events shape the galaxy.** They add stars, destroy them, open wormholes and hit civs that are weakened by war.
- **No compatibility with old saves or older app versions** from step 1 on. Bump the save version so old saves show "This save is from an older version and can't be loaded". Bump the co-op protocol version so mismatched players are refused with "Your friend needs to update".

## Build order
1. Species and world model (below)
2. Cosmic events and uncovered worlds
3. Rival civs and diplomacy
4. Space pressure
5. War, as the last resort
6. Live multiplayer: together, independent or competitive
7. Guilds: combined factions with a shared treasury, accessed by code or permission
8. Persistent servers: seasonal galaxies, growing toward an MMO-style setup if player numbers call for it

---

## Step 1: Species and world model
Split it into 1a and 1b so each part finishes in a working, buildable state.

### 1a (done, 2026-12-09)
Status: built and tested (SpeciesTest, CoopVerTest, full suite). What went in:
- `Civ.species` (SP_AQUATIC / SP_TERRESTRIAL / SP_ROBOTIC), picked with the SPECIES row on Create Galaxy (`SimView.cSpecies`), saved as a `species` line.
- Zones: `Civ.Z_OCEAN / Z_LAND / Z_ROCK`. Measured by `BodyRenderer.zones(body)` on the drawn surface (area-weighted grid over `zoneAt`). Kept on `Colony.zones` and `Colony.mass` (saved), filled in by `CivView.measureColonies()`. Surfaces are now deterministic: `Body.worldSeed(sysSeed, name)`.
- Capacity: `Civ.baseCap(species, ptype, mass, zones, moon) = CAP_BASE (3700) x sizeMul (cbrt(mass/4), 0.3..1.4) x habitability`, with habitability = sum of zone share x `ZONE_FIT[species]`, times `TYPE_FIT[species][ptype]`.
- Homeworld surface follows species (`Body.surf`): aquatic about 70% sea, terrestrial about 60% land, robotic dry with about 45% rock. Home caps are about 2.7B, 2.35B and 2.4B (it was 2.4B).
- Robots settle any solid world but comets without domes (`Civ.canSettle`, `needsDomes`). The robotic homeworld is ore-rich. The sister world is terran for terrestrials and robots.
- Save tag is `civ3`: old civilization saves are listed as "This save is from an older version and can't be loaded". Co-op `Net.PROTO = 2`, sent in HELLO and WELCOME; a mismatch is refused with "Your friend needs to update".
- World panel shows "Ocean x% · Land y% · Rock z% · room for N <species>" (the zone bar replaces it in 1b).

The original 1a brief:
- **Species choice on the new-game screen.** Options are Aquatic, Terrestrial and Robotic. It sets which worlds are habitable for you and where your homeworld can be.
  - Replace `Civ.aquatic()`, the current random hash, with the chosen species. City lights (`CivView.citySites` / `waterCities`) follow it.
- **Real terrain percentages per world: ocean, land and rock/minerals.**
  - Use the same numbers as the drawn surface: `BodyRenderer.markLand` / `isLand` / `hasWater`.
  - Ocean worlds are mostly ocean with islands. Terran worlds are mixed. Bio worlds are mostly land.
  - Barren and rocky worlds are all rock. Robots can use them.
  - Robot "bio" homeworld: little water, more terrain and minerals.
- **Population capacity = planet size × habitability, split into zones.**
  - Today `Civ.baseCap(ptype, moon)` uses only the planet type. Size has to count as well.
  - Aquatic lives in the ocean zone, terrestrial in the land zone, robotic in the rock zone.
  - Keep the existing capacity bonuses (techs, stations, terraforming).

### 1b (done, 2026-12-09)
Status: built and tested (EconTest: boom, famine or blackout, recovery for all three species; metal shortage; save round trip). What went in:
- Coverage: `Colony.otherPop` (transient, 0 until rivals arrive in step 3) and `Colony.share()`. A world's pop-driven output uses everyone living there, then each civ keeps its population share.
- Robots: the FOOD slot holds **Energy** (`Civ.resNames()/resShort()/resColor()`). Farms are power plants (`farmNameOf`, `farmRich` = `energyRich(d)` from fuel deposits). Every world gives off a little energy, and each 100M units also use `ROBOT_METAL` (0.25) metal a day.
  A shortage of energy, or of metal for repairs, works like famine (unrest, the lesson), but units go **dormant** (`Colony.dormant`, saved) instead of dying, and wake when there's power to spare. Unrest doesn't cut robot metal output, so a metal shortage can't spiral.
- Wording: `Civ.say(text)` turns food, farm and famine words into energy, power plant and blackout for robots (panel lines, events, tech descriptions, tutorial). The famine lesson (99), step 4 and the economy page have written robot versions; step 1's "why" names your species.
- Zone bar in the world panel (`CivView.drawZoneBar`): ocean, land and rock widths from the world's zones, each filled with your colour (`CIV_COLORS[0]`) as far as your people use it.
- Rebalance: growth now needs today's harvest to cover today's needs (`growGlobal`, full growth at a 5% surplus), so populations settle instead of overshooting into famine. Aquatic, terrestrial and robotic homeworlds settle at about 1.8B, 1.7B and 1.6B with 3 farms, with 0 famine flips.
- Co-op `Net.PROTO = 3` (the economy changed; step 2 raised it to 4). Saves stay `civ3` (the new column is optional).
- Not yet: tech names are still organic ("Soil Science"); only their descriptions are reworded for robots.

The original 1b brief:
- **Output split by coverage.** A world produces as a whole. Each civ on it receives a share equal to its share of that world's population.
- **Robot economy.** Metal and energy replace food. Robots don't starve; they run short of energy. Reuse the famine and unrest system: an energy shortage works like famine.
- **Zone bar UI.** Each world gets a bar split into ocean, land and rock, filled with each civ's colour. Show it in the world panel.
- **Rebalance** food, growth and famine for the new capacities. Check that the population still settles at a stable level (see the FoodTest harness).
- **Tutorial:** update the text for the species choice and the robot economy. The famine lesson (step 99) has a robot version: energy shortage.
- **Test, screenshots, APK.**

---

## Step 2: Cosmic events and uncovered worlds
### Single-player part (done, 2026-12-09)
Status: built and tested (PocketTest: no pockets before the Interstellar Age, 3 at most, every pocket star reachable, base lanes and wormholes unchanged, same stars from the same seed, save and reload; CoopPocketTest: a late joiner gets earlier pockets and a new pocket reaches joiners live). What went in:
- `Galaxy.revealPocket(id)` builds pocket `id` from the galaxy seed, so every device and every reload makes the same 5–10 stars. Three kinds (`PK_NEBULA`, `PK_CLUSTER`, `PK_WORMHOLE`). Nebula and cluster pockets sit just past the rim with 2 hyperlanes to the nearest base stars. Wormhole pockets sit further out, reached only by a new wormhole from a base star that had none. About 45% of pocket stars have life.
- Pocket stars are appended after the base stars, so base indices (saves, colonies, lanes) never move. `rebuildLanes()` builds the base network without them and then adds the pocket links back (`applyPocketLinks`).
- `CivView.rollGreatEvents`: from the Interstellar Age (`POCKET_AGE` = 3), a 1-in-300 chance per day while fewer than 3 pockets exist (`MAX_POCKETS_SOLO`). Galaxy news names the pocket, how many stars hint at life, and how to get there.
- Saves: `galState` starts with `p\tid` lines, and `revealSavedPockets` re-runs them before anything else loads. The slot line keeps the base star count (`galaxy.base()`). No save version bump: older civ3 saves simply have no pockets.
- Co-op: the host rolls; `POCKET` tells joiners, and WELCOME's galState carries pockets uncovered before they joined. `Net.PROTO = 4`.
- Galaxy map pan limit grows with `galaxy.extent()`.
- Not yet (multiplayer steps): reveals by player count, the settling period for new players, ruins, seasons.

The original step 2 brief:
- The galaxy is generated from a seed. Generate extra stars that start dormant. A cosmic event reveals a pocket of 5–10 of them, for example: a nebula clears, a new wormhole opens, or a hidden cluster is spotted.
- Single player: rare late-game reveals.
- Multiplayer (later): reveals triggered by player count, roughly one pocket per 3–4 joiners.
- New pockets go at the edges or behind new wormholes. Each has a settling period where only new players can claim, so veterans can't grab everything at once.
- Never delete stars when players leave. Abandoned colonies become ruins. Seasons cap growth.
- Note: fog of war already exists (`Civ.java`, around line 953). The new part is stars that don't exist until revealed.

## Step 3: Rival civs and diplomacy
Split into 3a (rivals exist, grow and are met) and 3b (diplomacy).

### 3a (done, 2026-12-09)
Status: built and tested (RivalTest: placement, species mix, 1500 simulated days, rules, contact, save round trip, an older save catching up, screenshots; CoopRivalTest: joiners get the host's rivals, follow their growth, and see first contact). What went in:
- `Rivals.java` (plain Java, for a server later) places and runs them; their state is in `Civ` (`rivals`, `rcols`, `rivalsPlaced`), so saves and co-op copies carry it. Only the host runs them.
- Placement: about one rival per 70 stars (2 to 6). Both organic species always; a machine civ from 3 rivals on (2 at most from 5). Homes are living worlds (machines: dead rock), aimed at about a third of the galaxy's width from you (6 to 14 jumps), at least 3 jumps from each other.
- Life: worlds grow at 1.2% a day toward their room (`Civ.baseCap` for their species, raised a little as they advance). Progress (`tech`, in ages) speeds up with population and widens their reach (1 + age jumps). Every 45 to 110 days, if their worlds are over 60% full, they settle the best free world in reach; never in your systems or another rival's. Organic rivals use domes on lifeless worlds from their third age. Supernovae take their worlds too. Roughly 8 to 10 worlds each by day 1500.
- Contact: when your sensors (sensor range of your colonies), telescopes (`civ.seen` with fog of war) or a visit reach one of their worlds. FIRST CONTACT news on every phone (`CivView.greetRivals`); a nearby new rival world is announced.
- Shown: their territory on the galaxy map (soft disc and ring in their colour, the home ringed twice and named), a line on the star card, a ring and name with population on their worlds in the system view, and the world panel (zone bar in their colour, who they are, numbers, attitude). Their worlds can't be settled or dropped onto (`settleBlock`, `dropBlock`).
- Saves of earlier versions get rivals on load, fast-forwarded to the save's day. Save tag unchanged; co-op `Net.PROTO = 5`.
- Not yet: rivals don't share worlds with you (`Colony.otherPop` stays 0 until cohabitation treaties), attitude (`mood`) doesn't change yet, and they have no economy beyond population and progress.

### 3b (done, 2026-12-09)
Status: built and tested (DiploTest: every deal, offers, border tension, broken treaties, save round trip, screenshots; CoopDiploTest: a joiner's deal reaches the host, a host proposal reaches the joiner and can be accepted there). What went in:
- `Diplomacy.java` (plain Java) holds the rules; the deals live on each `Rival` and are saved with it. Co-op `Net.PROTO = 6`.
- A Diplomacy screen (galaxy card, colonies overlay, a rival's world panel, or a proposal's news card): every rival met with attitude, worlds and deals, then a page per rival with an attitude bar, any proposal (Accept / Decline) and the deals below.
- Attitude drifts toward a target: their nature, plus your reputation, plus treaty bonuses, minus crowding near their worlds. Each deal needs a minimum attitude, and the screen says how far off you are.
- Deals:
  - Trade pact: credits each day from both populations.
  - Cohabitation: either side may settle the other's worlds. A shared world's room is split per zone by how well each species fits it, shown as a two-colour zone bar.
  - Lease: rent a world of theirs (daily rent); ends if you run out of credits.
  - Migrants: take in their people (cooldown), or send yours (they pay per million).
  - Star charts: reveal their region. Joint institute: adds research.
  - Gifts: raise attitude, by less each time.
- Rival proposals arrive every 90 to 210 days (trade, cohabitation, migrants, or a tenant asking to lease room on your world), as news on every phone, and expire.
- Reputation (`Civ.reputation`, host-owned): falls when you break deals, which also costs attitude. New colonies near their worlds cause border tension.
- Not yet: help in cosmic disasters, joint projects beyond the institute, rivals dealing with each other.

The original step 3 brief:
- AI civs of all three species, placed on worlds that suit them. One or two robot civs at most.
- Cohabitation treaties ("your aquatics may settle our oceans"), land leases (rent paid each month), migration deals, trade, joint projects, reputation.

## Step 4: Space pressure
### Done (2026-12-09)
Status: built and tested (CrowdTest: no pressure before the Interplanetary Age, a full home world builds crowding to about 12% and output -19%, a new linked world with room draws 540M settlers and the crowding eases, then returns once both are full; save round trip; a crowded rival asks sooner). What went in:
- `Civ.crowdPool`: on a world past 90% full (`CROWD_FILL`), fed people who want room add 0.4% of its population a day (scaled by how full it is). 3% of the pool gives up each day, so a civ whose worlds are all full settles at about 13% crowding. Starts with the Interplanetary Age (`crowdOn`), never in the tutorial.
- Pressure to migrate: `crowdTick` moves the pool as settlers to your linked worlds with room (not starving, food not limiting), up to 15% of the pool and 10% of the free room a day, split by room. One news line when a wave starts.
- Unrest: crowding alone brings unrest from 3% crowding up to 0.6 at 15% (`crowdUnrest`), the same output hit as famine (farms unaffected) but never as deep; whichever is worse wins. "Overcrowded!" news with the ways out, and "The crowding eases" when it ends.
- Shown: the alert under the resource strip (OVERCROWDED · x% want room · output -y%), an Economy paragraph with the remedies (settle, uncover, terraform, cohabitation, leases, migrants), and "full: people want room" on a full world's panel.
- Rivals: a crowded rival makes its next proposal (tenant, migrants, trade, cohabitation) after 45 to 105 days instead of 90 to 210.
- Save line `crowd`; co-op `Net.PROTO = 14`.
- Not yet: rivals' own crowding unrest, and crowding pushing rivals toward war (step 5).

The original step 4 brief:
- Full zones cause overcrowding. That brings unrest (the same "produce less" effect as famine) and pressure to migrate.
- New space comes from expansion, uncovered worlds, terraforming or deals.

## Step 5: War, as the last resort
### Done (2026-12-09)
Status: built and tested (WarTest: building ships needs Warships research; declaring takes two taps, ends every deal, costs 20 reputation and starts a 200-day embargo; your 11 ships besiege and take three Veoth worlds over ~130 days until the Veoth are gone; weariness and unrest climb; the save round-trips; the embargo ends on its own; a rival attacking you stalls at your homeworld while the war wears both sides down). What went in:
- `War.java` (plain Java, host-run). Fleet strength = ships x (1 + 0.25 x age) for you, ships x (1 + 0.25 x (tech - 1)) for a rival; defence platforms add 3 each to the world they orbit.
- Research: Warships (T_WARSHIP) and Defence Platforms (T_DEFENSE, a new launchable craft K_DEFENSE), both in the Stations branch after the Shipyard.
- Warships cost 120 credits, 200 metal and 60 fuel, with upkeep of 1.5 credits and 0.3 fuel a day each. You build and scrap them in the War room on the Diplomacy page.
- A war has one front: the defender's world nearest the attacker. The siege moves by 0.05 x (A/(A+D) - 0.45) a day, and the world falls at 100%. Both sides lose ships each day, and the contested world loses people and buildings. Your homeworld never falls: a "capture" there is a raid (10% of its people, a farm and a mine are lost, weariness rises) and the attackers fall back.
- War-weariness grows each day of war and with every ship lost. It brings unrest of up to 0.7 (whichever unrest is worst counts) and fades in peace.
- When you declare war: reputation falls by 20, every other civilization's mood toward you drops by 15, and the embargo blocks all trade for 200 days. The rival's mood goes to -100.
- Peace: they accept when tired, when losing, or when their own attack has stalled; after that a one-year truce holds. A tired rival proposes peace itself (OF_PEACE). A crowded, hostile and much stronger rival may rarely declare war on you.
- What you see: an AT WAR alert, an Economy paragraph, the war section on the rival's page, a red front marker on the galaxy map, and a siege ring with weapon fire around the contested world in the system view.
- Save lines `war` and `rwar`. The co-op protocol is now `Net.PROTO = 16`.

The original step 5 brief:
- Fleets and defences have daily upkeep.
- War-weariness raises unrest at home.
- Fighting destroys infrastructure and population in the zone being contested.
- Aggressors face embargoes and lose reputation.
- Cosmic events don't pause for wars.
- Battles resolve automatically. Launched orbital defences use the existing launch system.

## Step 5b: Reasons for war (from IDEAS.md, "Justifying war")
### Done (2026-12-09)
Status: built and tested. WarTest covers:
- Each reason is offered only when it applies.
- The preview of how other civs would react.
- A land grab: 2 embargoes and 1 condemnation.
- Their attack on you: allies back you, one sends aid, and the world they take becomes your claim.
- A war to take back your worlds: reputation −10, the front goes for the claimed world first, then overreach turns supporters into critics and then into embargoes.
- A save round trip.
- A withdrawn cohabitation treaty becomes a grievance.

What went in:
- **The reason you give** when you declare war (a "Declare war" row per reason you have, each with what it costs and how others would react):

  | Reason | When it applies | Strength | Reputation | Weariness | Goal |
  |---|---|---|---|---|---|
  | Land grab | always | weak | −20 | x1.5 | no limit |
  | Our people need room | your worlds are crowded | fair | −10 | x1.0 | 2 worlds |
  | Taking back our worlds | they hold a world they took from you | fair | −10 | x1.0 | the claimed worlds |
  | They broke a treaty | for a year after they withdrew from cohabitation or ended your paid lease | strong | −3 | x0.7 | 1 world |
  | They attacked us | for two years after they declared war on you | strong | −3 | x0.7 | 1 world |
- **Each other civilization takes a side**, from the reason, its mood toward you, your deals, kinship with either side and its species. Sea peoples dislike wars of choice. Machines care about kept rules. Land peoples, and anyone crowded, understand land hunger. The sides are: send aid, support, stay neutral, condemn or embargo.
  - Aid arrives every 45 days during the war: 80 credits, 60 metal and 40 food.
  - An embargo ends the trade pact with that civ, holds while the war lasts, and runs 100 days after peace.
  - When they attack you, nobody condemns you.
- **Overreach:** a reason-limited war that takes more worlds than its goal costs 6 reputation per extra world, and turns backers into critics and critics into embargoes.
- **Claims:** a world a rival takes from you is remembered and can be the reason for a war to take it back.
- The global embargo is gone: embargoes are now per civilization.
- What you see: the war page's cause line, a goal-reached warning, who backs whom, grievances on the War heading, and the other civs' stance in the list.
- **Closed lanes:** a system holding a world of a civilization that is at war with you or embargoing you is closed to your ships, unless you live there too.
  - Starships and satellites route around closed systems. Routes take detours or fail ("The X closed this system to your ships").
  - A freight line whose every route crosses closed lanes is cut, so its port drops off the network until the lanes reopen.
  - Closed systems get a red no-entry ring on the galaxy map.
- **Lent ships:** a civilization that sends aid also lends 1 + its tech level in warships. They count in your strength while the war lasts.
- **Favours:** when a war ends, everyone who backed you asks for something in return: 300 credits if they sent aid, 120 if they supported you.
  - Pay: +10 mood and +2 reputation.
  - Refuse: −20 mood and −3 reputation.
  - Ignore it: −15 mood and −2 reputation.
- Save: the `rwar` line is extended. The co-op protocol is now `Net.PROTO = 18`.
- **Not yet:**
  - full allies who join the war
  - building a case before declaring
  - "defending an ally" (rivals don't fight each other yet)

## Step 5c: Tech tree rework and doctrines
### Done (2026-12-09)
- **Capped effects fixed:** cost cuts multiply (each cuts what is left) instead of adding into a hard floor. Research speed has a soft cap: past ×1.5 it creeps towards ×2. The market price cap is ×1.2.
- **Real effects on cards:** every tech card shows what it would do for your empire now ("For you now: about +3 food a day"), or an amber note when it would do nothing yet.
- **Families:** the 87 "I/II/III" families (261 ranks) show as one card with levels. Each level still counts toward the next age.
- **Species variation:**
  - 3 discoveries for each species.
  - Branch costs that differ by species.
  - Species names for some techs, such as Cold-Weld Habitats for robots, which now gives robots real room.
- **Doctrines:** a separate tree of 7 big decisions with 3 ways each, covering growth, economy, foreign policy, military, people, knowledge and destiny. Each decision opens with an age. The first choice is free; a reform costs credits and reputation, and there is a 720-day wait between reforms. Each species has native ways that give +3% output each. The effects hook into growth, the economy, diplomacy, migration, war, rival tech and the Gate.
- Save tag `civ4`, `Net.PROTO = 19`.

### c7.1 Technology Atlas - galaxy-style research branches (2026-12-15)
- Keep six color-coded research families radiating from Planetary Age, but
  replace their spiral paths with **forked hyperlane-like research networks**.
- Each family gets a main route with side branches and secondary offshoots.
  Node spacing is designed to prevent overlaps while panning and zooming.
- The connections group technologies visually; actual prerequisites still appear
  on selection. Preserve research costs, levels, ages, saved progress, species
  variation, circular icons, and green/gray completion rings.
- Deterministic coordinates for each branch with collision/regression tests.
  Presentation-only: no save or multiplayer protocol change.

### Atlas brought into development (2026-12-16)
- Ported from the c7.1 release branches: `TechTreeMap`, the CivView/SimView hooks and its tests. The rest of c7.1 (Dyson phases, protocol 72, Discord, multiplayer menus) is not part of this.
- **Header without overlaps:** on phones it takes two rows (title + Close, then -, +, Center, Recommended, Doctrines), one row from 760dp. Recommended and Doctrines are reachable on every width. The family legend shows only where it has room (1160dp).
- **Panel tab strip:** Empire / Fleet / Supply / Research / Diplomacy under the header, as on every other panel.
- **No tap-through:** the HUD buttons hidden under the atlas no longer take taps.
- **Toasts** sit under the atlas header, clear of the tech details card.
- **Tutorial:** while it runs, Research opens the card list, where its steps point (age card, Spacecraft, Transfer Autopilot). Afterwards Research opens the atlas; "Tech atlas" in the card list switches back.
- Tech cards: a badge that sits above the cost button no longer overlaps it.

### Atlas as a spiral galaxy (2026-12-16)
Decided from screenshot mock-ups with the user.
- **Arms:** each research family winds into one arm of a logarithmic spiral (`TWIST` 1.2; looser 0.6 and tighter 1.3 were compared, and 1.6 makes nodes overlap). Techs sit 1.8× further apart (`SPREAD`).
- **Upgrades as moons:** a tech is the planet (its level 1); its upgrades (levels 2, 3...) orbit it as moons numbered I, II... from the innermost ring. Moons orbit with play time, inner ones faster, so they stop while paused. Tech names on the map leave the level out; the moons show it. The tech card, its requirements, research slots, the card list and news all name them the same way (`Civ.techLabel`: "Cryogenic Tanks", "Cryogenic Tanks · Upgrade I").
- **Labels** sit outside a tech's outer moon ring and avoid other techs' rings.
- **Research lights the galaxy (2026-12-17):** unresearched techs and moons are grey. While research runs, the colour spreads from the centre out; on completion it fills over about 2 s. Each star belongs to its nearest tech: grey and faint until that tech is researched, then coloured and brighter, and a soft glow in the branch colour sits behind researched techs. Rims: green done, blue under way, light grey ready, faint grey locked. Lanes stay faint grey until researched, then glow in the branch colour, and unresearched names are dimmed (from the parallel atlas work, 5dd920d, which this replaced for nodes, moons and stars). Chosen from mock-ups and animations with the user.
- **Galaxy look:** about 4200 stars, thinning exponentially from a yellow bulge, mostly along blue arms. All stars show when zoomed out; zoomed in, only those clear of the techs (worked out once per layout). The glow (disc, arm gas, bulge) is drawn once into a bitmap and scaled each frame. It fades as you zoom in (to 30% at close zoom), so the opening view on the core is not washed out; the user picked this over a smaller or cooler core.

## Step 5d: Weapons of physics
### Done (2026-12-09)
Three war techs in the Stations branch. Each works through the real simulation of the system on screen, and each is an atrocity whatever the reason for the war.

| Tech (age) | What it does |
|---|---|
| Kinetic Bombardment (Interplanetary, needs Warships) | A real slug on a planned path. It can miss, and platforms break it up |
| Orbital Tugs (Interstellar, needs Bombardment and Fusion Torch) | Engines push a moon: raise its orbit (it stays inside the planet's Hill sphere), throw it free, or drop it on its planet |
| Stellar Destabiliser (Ascendant, needs Tugs and Stellar Engineering) | A star of 8000 mass or more collapses into a supernova in 60 days, killing every world there. A lighter star can only throw a superflare that kills 60% of people on every world |

- **Rules:**
  - You must reach the system (a colony or craft there).
  - You must be at war with any people you strike.
  - Not your own sun.
  - Pacifism forbids all three.
  - In co-op, only the host can use them.
- **Politics (`Arms.atrocity`):**
  - Reputation falls by 6 × severity (bombardment 1, moving an inhabited world 2, a moon drop 3, a star 6).
  - The victims' attitude falls by 30 × severity, everyone else's by 5 × severity.
  - Lasting infamy cools everyone's attitude.
  - Your own people grow weary.
  - Severity 3 or more brings condemnation or embargoes; destroying a star brings an embargo from everyone.
- **Collisions:** world-on-world collisions now kill the people of the lost world at once, and strike the world it hits (deaths scale with the mass ratio).
- **Not yet:** rivals using these weapons against you.
- **To be replaced:** Orbital Tugs gives way to Phase O's moon engines (a construction project that moves a moon by rule, peaceful uses first), mode by mode in O2–O4.

## Step 5e: Wild regions
### Done (2026-12-09)
- Unclaimed space has a character: the galaxy's stars fall into 5-18 named natural regions (Wilds.java, grown along a graph of
  neighbouring stars so they follow the arms, from the galaxy seed, so every co-op phone agrees). Kinds: ore drift (+20% metal), verdant reach (+15% growth,
  +10% food), shimmer veil (+30% exotics), quiet deep (+20% science), ash wastes (+30% fuel, 10% less room), crossroads
  (+15% credits). Every kind appears before any repeats.
- Effects apply to every colony in the region (Civ.tick: output, cap, growth), claimed or not.
- Galaxy map: each region holds a soft, dashed territory wherever no people claims the space; names in capitals at the
  middle of the region's charted stars. Uncharted space lies under a dark fog with a dotted edge until scouted.
- Star cards (galaxy and in-system) show the region and its effect. Test: WildTest (10 checks).
- Quiet by default (muted, fades when zoomed out, names along the arms); a "Regions" map mode shows full colour.

## Step 5f: Chokepoints
### Done (2026-12-09)
- The galaxy finds its own gates (Chokes.java): stars whose loss cuts a big piece off the lane network (at least 8 stars or 4%),
  at most one per ~35 stars, none within 2 jumps of another. From the lanes only, so every co-op phone agrees.
- Hold one (a colony, outpost, mine or parked craft, with no people sharing the system) and set it Open / Toll / Closed from the
  galaxy card. Toll: 0.6 cr a day per rival world beyond it, 8 cr per merchant passing; they grumble. Closed: rivals can't
  expand through it, their worlds beyond are blockaded; closing angers them (−20, others −3) and costs reputation.
- Rivals hold gates too: friends and treaty partners leave them open, cool peoples charge a toll, bitter or warring ones close
  them. A closed gate cuts your worlds beyond off from your network, your routes avoid it, and a peacetime blockade is a
  reason for war ("They blockade us") for as long as it lasts and a year after.
- Map: a small diamond under each charted gate in the holder's colour; red bar = closed, gold dot = toll. Card line
  "◆ Gate (N beyond): holder, policy". Test: ChokeTest (19 checks). SAVE_TAG civ6, PROTO 22.
- Neutral zones: not yet.

## Step 5g: Wormholes as highways, hidden wormholes
### Done (2026-12-09)
- Wormholes are a one-jump shortcut for everyone: your routes and starship times, rival expansion and contact, war fronts
  and freight all use them (Galaxy.route / routeAvoiding / hops). Merchants still keep to the lanes.
- Every mouth is a "wormhole port" gate, held from its own end by whoever has a world or craft there. Shutting a port
  shuts only the wormhole (the system's lanes still pass): the traffic goes the long way round. Tolls: your ships pay
  10 cr per tolled mouth they pass (starship launch, or a craft flown in by hand); your tolled port earns 0.6 cr a day per
  rival world whose way home it shortens. A bitter people turns your craft back at its shut port.
- Gate effects are measured by reachability now: a world "uses" a gate when its way home gets longer without it. A
  blockade = cut off, or a detour of 6+ jumps and half as long again (wormholes bypass most lane gates, so a pure cutoff
  is rare). Worlds only drop off your network when there is no way at all.
- Hidden wormholes: max(2, stars/150) seeded systems (up to 6) hide a mouth. Charted ones show a faint dashed violet ring
  and "◌ Gravitational anomaly" on the card. Hold the system for 12 days (rivals take twice as long) to find it; it opens
  to a themed pocket past the rim behind that star: Garden (growth +25%, food +20%, most stars living), Forge (metal +40%),
  Reliquary (science +40%), Shimmer (exotics +60%). The finder holds the door. They don't count toward the 3 event pockets.
- In a system, the mouth is a fixed rip (no orbit, no gravity) in the widest gap between the planets' orbits. Craft
  park beside it (holding station): those coming through arrive parked, slow drifters stop there, Hold at mouth / Leave
  mouth buttons. Test: WormFlyTest (parking checks).
- Test: ChokeTest (now 44 checks). SAVE_TAG civ7, PROTO 23.

## Step 5h: Wormhole politics
### Done (2026-12-09)
- Passage rights (Diplomacy page, needs attitude -25): each side's gates and ports open to the other whatever either set.
  Ending it: -8 mood. Transit pass: pay 60 + 50 per lane gate (100 per port) credits for 360 days of open passage through
  a people's gates, sold unless they are bitter (< -50). Both end with a war.
- Their offers: when your gate tolls or shuts out a people, they propose passage rights (if they hold gates of their own
  and like you well enough) or offer 80-320 credits for a year's pass; accepting exempts them from your gates.
- Tollkeepers: a third of the peoples toll even neutral neighbours (below +20) unless trading or with passage.
- Rivals value gates when settling: lane gate x1.35, wormhole port x1.4-2.2 (by jumps saved; a pocket's door the most).
- A long blockade (90+ days, they bitter and stronger) may make them declare war to break it.
- Diplomacy page "Gates and passage": their gates as they treat you, yours on them, and the two deals. Star card route
  line notes tolls or "gates shut to you: N jumps the long way". News when a people tolls, shuts or reopens a gate your
  routes use. Test: ChokeTest (politics section). SAVE_TAG civ8, PROTO 24.

## Step 5i: Magnetars as one-of-a-kind systems
### Done (2026-12-09)
- System view shows magnetars as magnetars: violet star and beams, its own lore and stats.
- 20 designs (Magnetars.java), dealt without repeats. Each has a title, look and prize, and only worlds a magnetar allows (bare, airless, never habitable).
- Faraday Hulls (Ascendant Age) is the only tech needed to reach a magnetar; nothing passes through one. Late-game costs and hauls; the field wears rigs out over about 700 days, and starquakes destroy everything of yours in the system.

## Step 5j: Real materials
### Done (2026-12-09)
- Every body holds real tonnes of each material: a realistic bulk for its kind, plus the lore's notable materials. Merges, impacts, breakups and new moons keep the matter. The card shows share and tonnes.
- Material classes (structurals, volatiles, exotics) replace metals and fuel: each world's yield comes from what it is made of.
- Mining draws down each world's reserves: yields taper and stop when a class is worked out; cards show what's left. (2026-12-10)
- Worlds changed by merges and impacts keep their make-up when their system is off screen. (2026-12-10)
- Craft and bases need named key materials (iron, titanium, silicates, rare metals, water, helium-3) on top of their class costs. Mining brings them up in proportion to each world's make-up. (2026-12-10)
- Key materials are stored per system where they're mined. Builds draw from their own system first, then from the trade network; cut-off systems use only their own stock. (2026-12-10)
### Next
- Homeworld moons were unstable: fixed 2026-12-10 (see NOTES "Homeworld moon spacing").
- Materials, world use and supply lines: Step 5k below, phases A–E.

## Step 5k: Materials, world use and supply lines
Agreed with the owner 2026-12-10. Organised as phases A–E; each phase ends with a working build, its tests, a full suite run and a package. Bump PROTO for economy or wire changes, GEN for composition changes, SAVE_TAG for new saved state (old saves need not load).

### Design goals
1. **The home system is the tutorial.** Everything needed to learn the game and build early to mid-game craft comes from the starting system. A new player never has to leave home to unblock a basic mechanic.
2. **Rare materials are what exploring is for.** Titanium in quantity, rare metals and helium-3 come from other systems and gate mid to late structures, not early craft.
3. **Raw output is the limit, not one special ingredient.** Early craft cost only common materials; how fast you build depends on how much you mine overall.
4. **Supply lines are ships.** Materials stop teleporting. Freighters carry cargo between systems; lanes can be cut, ships take time, distance matters, and cargo can be lost.
5. **Every world has a character.** Pollution, a focus bonus and two kinds of farm steer what each world is for, without forbidding anything.
6. **Events work at 4x.** Players sit at top speed (4 days a second). No event may cost them something in seconds; see "Event pacing rules".
7. **Rival empires follow the same rules** as players: tiers, supply lines, route events, requests.

### Settled decisions
- Home world and its moons never run out; their mines stop at level 3 (Civ.HOME_MINE_CAP). Other worlds deplete, then rich deposits drop to a permanent floor of about 20% of their first yield.
- Spaceport base is tier 2 (titanium, no rare metals): it links systems, so it can't need materials only other systems have.
- Chemical drives are for planet-to-planet trips within a system; travel to other systems is always automatic.
- The resource bar keeps overall totals per class, with a drop-down per class showing the key materials collected; spending uses the stock where you build.
- Fuel is a standing choice per craft design (whatever is easiest for your empire to get), not per trip. Fuel can be shipped anywhere; it just takes time.
- Autopilot stays; flying by hand within a system earns a good chunk of research.
- Megaprojects are construction sites fed by deliveries, and they are meant to be targets.
- One request system for all deliveries (see Phase C).
- No Civ VI-style site layout on worlds (too much tapping on a phone).
- No "skip to next event" button; the speed settings stay as they are (top speed 4 days a second).

### Material tiers
| Tier | Materials | Where from | Builds |
|---|---|---|---|
| 1, home | iron, silicates, water | every system, home included | stations, survey satellites, labs, relays, mirrors, terraforming arrays, colony starships, the four sensors, mine, pod and telescope bases |
| 2, home trickle | titanium (small) | every rocky world's crust; home always has some | gas harvesters, defence platforms, spaceport bases, freighter hulls |
| 3, explore | titanium (rich), rare metals | rich worlds in other systems | ring habitats, star bases, Dyson collectors, the gate |
| 4, explore far | helium-3 | gas and ice giants outside home | fusion drives, the gate |

### Baseline (MatsBalanceTest, 10 galaxies, 2026-12-10)
Best single-world rate a day for a level-3 mine, median, at 0 / 1 / 2 jumps from home:
iron 7.8 / 7.8 / 7.8 · titanium 0.01 / 0.19 / 0.34 · silicates 6.9 / 6.9 / 6.9 · rare metals 0.00 / 0.02 / 0.04 · water 5.5 / 5.5 / 5.5 · helium-3 0 (mines never give it).

Days to afford from an empty stockpile, a level-3 mine on the best world for each material, median [worst]:

| Recipe | home system | ≤1 jump | ≤2 jumps |
|---|---|---|---|
| Orbital Station, Solar Mirror, Mining Rig, Settlement Pod | 3–4 [5] | same | same |
| Terraforming Array, Colony Starship | 10–12 [15] | same | same |
| Survey Satellite | never | 96 [1421] | 56 [261] |
| Sensors (imagers, radar, ring surveyor) | never | 144–192 [2131–2842] | 84–112 [392–522] |
| Comm Relay | never | 192 [2842] | 112 [522] |
| Orbital Lab | never | 385 [5683] | 224 [1045] |
| Telescope Base | never | 241 [3552] | 140 [653] |
| Gas Harvester | 1355 [never] | 375 [never] | 30 [1358] |
| Defence Platform | 2709 [never] | 751 [never] | 60 [2715] |
| Ring Habitat | 5419 [never] | 1501 [never] | 119 [5430] |
| Spaceport base | never | 878 [never] | 172 [1358] |
| Dyson Collector | never | 1444 [21k] | 838 [3917] |
| Star Base | never | 13k [never] | 929 [20k] |
| Ascension Gate | never (helium-3 from scoops only) | | |


---

### Phase A: the tutorial start (all local to one system, low risk)
**A1. Material tiers.** Done 2026-12-10, PROTO 35. Tier-1 recipes use only iron, silicates and water; every one comes from home in 1–15 days in all 10 test galaxies (they were "never" before). START_MATS has no rare metals. Ring Habitat gained 10 rare metals so every tier-3 recipe needs them. MatsBalanceTest guards all of it.

**A2. Home titanium and the inexhaustible home.** Done 2026-12-10, PROTO 36. Home titanium went from a median 0.01 to 0.19 a day; the harvester and spaceport base take at most 69 days from home and the defence platform at most 138, in all 10 galaxies. Ring Habitat, Dyson, Star Base and Gate still read "never" from home.
- Every world at least 25% rock and metal yields Materials.TI_CRUST (0.016; 0.012 left the defence platform at 184 days) titanium per unit of structurals dug, on top of lore titanium. Ice worlds, ocean worlds and comets get none. Compositions don't change (no GEN bump).
- Civ.inexhaustible(sys, body): the home world and its moons are never drawn down. Civ.maxMine(colony) stops them at HOME_MINE_CAP (3); production uses min(level, cap).
- Their card says "Mining: never runs out · mines here stop at level 3".
- Tests: MatsTest (crust titanium, home moon never drawn down, the cap, home trickle, card line); MatsBalanceTest (harvester, defence platform, spaceport base each affordable from home within 150 days in every galaxy).
- If every home system turns out to have rocky moons, no separate "guarantee a titanium world" step is needed.

**A3. Pollution, focus and farms.**
- Pollution per world: one number on the card; mining and industry raise it, it fades slowly once they stop. Effects by world:
  - bio and terran worlds: open farms lose output, people lose health and happiness;
  - airless rocks and moons: almost nothing;
  - ice worlds: water yield a little;
  - a telescope base on a polluted world sees slightly less (about −15% survey reach and detail) and gives a little less science.
- Card line: "Pollution: low · farms −10% · telescope view −15%".
- Focus bonus: a world used for one thing (only farms, only mines, only a telescope) gets about +20% at it. Mixing is allowed, just without the bonus.
- Two kinds of farm (the code already splits them in Civ.farmName and farmYield):
  - open farms, bio worlds only: high food scaling with fertility, cheap, low upkeep, hurt by pollution; improved by Crop Genetics and Soil Science;
  - dome farms, any other settled world: about half the food, the same everywhere, built from silicates and water, higher upkeep, sealed so pollution can't reach them; improved by Hydroponics, Habitat Domes and Vertical Farms.
- Species keep their own names (robots' power plants, aquatic kelp farms). Check the homeworld is always a world where the tutorial's level-3 farm is an open farm.
- Later techs ease pollution: orbital refining at a station, plus the existing Recycling, Ecosystems and Climate techs.

**A3 done (SAVE_TAG civ15, PROTO 42).** Colony.pol (0..1, saved) heads for 0.12 per mine level (up to the home cap) + 0.05 for a spaceport + 0.04 per surface dockyard level, ×0.85 Recycling, ×0.7 Designer Ecosystems, ×0.85 Climate Engineering, ×0.7 with a station overhead (the refining moves up). It rises 2% of the gap a day and fades 0.4% a day (a Lv3 home mine: 0.36 after about 8 months; two months after closing it, still 0.28). Effects: open farms −40% × pollution; terran and bio worlds hold 15% × pollution fewer people and add up to 0.2 unrest (weighted by population); ice worlds' water −20% ×; a telescope base sees and earns up to 15% less (all of it from pollution 0.25), and an array's reach on the map shrinks with its haziest base. Card lines: "Pollution: low · farms −11% · room for people −4% · clearing", "Focus: mining +20%" or "Focus: none · …", and the farm kind. Focus: a world with only farms, only a mine or only a telescope gets ×1.2 at it. Farms: open farms on bio worlds (Crop Genetics now only helps them); dome farms elsewhere, sealed from pollution, ×1.2 with Habitat Domes, 1.5× upkeep, and 8/6 silicates and water per level on top of the usual cost. Robots' power plants are neither and ignore pollution. Hydroponics keeps its +25% for every farm (it's also the tech that allows dome farms). Homeworlds are always bio worlds (CivView.ensureHome), so the tutorial's Lv3 farm is always open. PolTest.

**A4 done.** A mining rig and a telescope base may share a moon (the drop rules and the pod-race refund no longer forbid it); trackHome counts a moon for both. The goal now always needs one of each, since even a single moon can hold both. Tutorial step 5 asks for the telescope on any home moon, the mined one included ("a clean one sees best"). A shared moon loses the focus bonus and, as the dust builds up, 15% of the telescope's view. PolTest.homeMoonGoalAllowsASharedMoon.

**A5 done (first part).** A craft flown by hand (no autopilot target) that reaches orbit around a world earns science: 25 the first time, +40 for each of your homeworld's moons, +10 for a clean arrival (already in a good orbit, no braking), 6 for a repeat after 90 days, at most 100 a day (Civ.flyArrived, saved as "flown"/"flyday"). The aim card adds "Fly it yourself: about +N science" once a target is picked. Co-op: only the machine flying that system (Coop.flies) pays it, into the shared civ. Not yet: dv-efficiency and gravity-assist bonuses (needs the best-transfer estimate at arrival); craft don't land, so "landings" became the home-moon arrival bonus. FlyTest.

**A6 done (first part).** CivView.kindOf (headlines) and kindOfEvent (log lines) give every existing event a kind. Crises: a dying giant, stars on a collision course and a destabilised star, each only when something of yours is there (otherwise a warning), and a rival declaring war on you. Warnings: a great solar storm (a crisis when craft of yours are in flight in that system), famine, blackout. Everything else is news. Options · EVENTS sets, per kind, notify only / slow to 1 day a second / pause (defaults: news and warnings notify, crises slow); saved as opt.ev.N; in co-op only the host sets the pace. The destabiliser's countdown went 60 → 120 days. Great storms now last 103 s at 4x, 210 s at 1x and 420 s at a quarter day a second (SimView.stormRate, √speed); the push per frame is already divided by the storm's frames, so the total push is unchanged. PacingTest checks the kinds, the storm lengths, that every crisis countdown leaves at least 60 real seconds at every speed, and that a crisis slows (or pauses) the game while a warning doesn't. Not yet: the storm's music following it (alarm, then a calmer aftermath theme: needs a track), the crisis banner's one-tap actions, and staged failures.

**A4. The home moon goal.** Still "a mining rig and a telescope base on your homeworld's moons", but both may share one moon (the telescope then pays the pollution penalty). Unlocks the Transfer Autopilot as now.

**A5. Manual-flight research.**
- Flying a craft by hand within a system earns research: first manual transfer to each body, a clean orbit insertion, dv close to the best transfer, gravity assists, landings. The first manual landing on each home moon pays well.
- Repeats on the same body pay less (a cooldown per body), and there's a daily cap. Autopilot flights earn nothing extra.
- The launch panel shows the reward up front: "Fly it yourself: about +40 science".
- Co-op: the reward goes to whoever flew; the host checks it.

**A6. Event pacing (first part).** The rules below, applied to the events that already exist:
- Great solar storm (today it's the reverse of what's wanted: 103 s at 1 day a second, 26 s at 4x):
  - length by speed: 103 s at 4x, about 3½ minutes at 1 day a second, 7 minutes at the slowest speed (a quarter day a second), so it gets longer as you slow down without taking over a session;
  - scale its strength down as it lengthens so the total push stays the same (moon safety; SisterTest checks);
  - music follows the storm: the alarm loop while the front passes and the gale peaks, then a calmer aftermath theme for the fade, then the outro;
  - it's a crisis (slows to 1 day a second) only when you have craft in flight in that system; otherwise it's a warning and plays at full speed with its music;
  - check how often great storms happen before settling the lengths.
- Supernova warning (180 days), stellar collision (150 days) and star destabiliser (60 days, raise to about 120) become crises that drop the speed.
- Audit every other existing event (war declarations, rival attacks, flares, eruptions, star events) and give it a kind.
- Settings: pause, slow down or notify, per kind.
- Test: after any crisis alert, at least 60 real seconds pass before anything is lost, at every speed.

### Phase B: exploring for rare materials
**B1. Ore enrichment.** Mines dig veins, not averages. Titanium = structurals dug × min(0.25, 0.01 + 6 × titanium share); rare metals = structurals dug × min(0.08, 0.003 + 8 × rare share) plus exotics × a fixed rate, outside home only. Bump PROTO.
**B1 done (PROTO 43).** Materials.keyYield(comp, dug, veins): outside the home system titanium = structurals dug × min(0.25, 0.01 + 6 × titanium share) and rare metals = structurals dug × min(0.08, 0.003 + 8 × rare share) + exotics dug × 0.02; the home system keeps the averaged yield (A1/A2), and iron, silicates and water dig the same everywhere. MatsBalanceTest, best world a day at 0 / 1 / 2 jumps: titanium 0.23 / 0.23 / 0.62, rare metals 0 / 0.12 / 0.36; days to afford: Ring Habitat never / 230 / 107, Dyson Collector never / 310 / 84, Star Base never / 804 / 402. A plain crust now gives 0.01 titanium per unit dug outside home (was 0.016), so within one jump the home world is still the best titanium source until B2's rich worlds. VeinTest.
**B2. Rich worlds.** Lore entries above "abundant" mark a rich world: enrichment caps ×2, the card says "Rich titanium" or "Rich rare metals". Never at home. Lore titanium weight 4 → 7. Deep Core Bore adds titanium; Magma Tap and Ring Miner add rare metals (outside home). The sister world's "Ore-veined" bonus and the Forge pocket give ×1.5 titanium. Bump GEN if lore weights change.
**B2 done (GEN 14, PROTO 44).** Materials.rich(body) reads the world's lore: titanium, or any rare metal, at "Rich" (amount ≥ 0.8, the level above "Abundant") sets RICH_TI / RICH_RARE; CivView caches it with the world (WorldRec.rich, richOf) and passes it to the economy (Deposits.rich), where it doubles that vein's cap, outside the home system only. The world card says "Rich titanium" / "Rich rare metals" outside home. Lore titanium weight 4 → 7. Deep Core Bore +0.15 titanium a day at level 1, Magma Tap +0.05 and Ring Miner +0.03 rare metals (× level and sensor bonuses), outside home (Civ.OP_KEY). An Ore-veined sister world and a Forge pocket give titanium ×1.5. Of 400 rocky worlds 53 are rich in titanium, none in rare metals (rare-rich worlds are deserts, terran and lava worlds). MatsBalanceTest at 0 / 1 / 2 jumps: titanium 0.25 / 0.83 / 1.01, rare metals 0 / 0.04 / 0.12 (down from B1's 0.12 / 0.36: titanium now crowds platinum and iridium out of rocky lore); Star Base never / 552 / 335 days, Dyson Collector never / 807 / 271 (worse than B1's 310 / 84), Defence Platform 104 / 29 / 21. For B6: win back rare metals (lore weights or the rare vein slope), and count operations in the balance test. VeinTest.

**Known flaky: TraderTest.** Its "a merchant lands within 400 days of a long drought" check passes or fails on the same code (landings after 183 or 316 days, or none), so something in merchant movement isn't deterministic. Seen during B2, which doesn't touch merchants.

**Known order-dependent: LogisticsTest.** "The tanker brings fuel home" failed once when run in the same JVM after EconTest, MatsTest and others (the tanker hauled nothing), and passes alone. Some static state from an earlier test leaks into it.
**B3. Depletion floor.** Rich deposits taper to about 20% of their first yield instead of zero.
**B3 done (PROTO 45).** A rich world (B2's flags, outside home) keeps a floor under its seams: Civ.seamFactor(left, floor) with RICH_FLOOR 0.2, on structurals for either flag and on exotics too for rare metals (Civ.seamFloor). Ordinary worlds still run dry. A worked-out rich seam says "worked out down to its deep veins · yields hold at a fifth" instead of "no … left", and the world card adds "Deep veins: mines here keep a fifth of their first yield". VeinTest: a rich world mined dry still makes 0.77 structurals a day where an ordinary one makes none.

**B4. Resource drop-downs.** The top bar keeps class totals. Tapping one lists the key materials in it, each with its total, daily change and amount in transit; tapping a row lists it by system. Group or label so rare metals aren't confusing (most come from rocky worlds, not from the exotics class).
**B4 done.** The structurals, volatiles and exotics chips on the resource bar each have their own tap area and a small ▾; credits, food and science still open Economy. A chip opens its class's drop-down (CivView.O_MATS, matsPage): each key material with its total stock, what's in miners' holds (Logistics.inTransit, the only cargo of key materials until Phase C's freighters) and its daily change, plus where each comes from. Structurals list iron, titanium, rare metals and silicates; volatiles water; exotics helium-3, with a note that rare metals sit under structurals because most come from rocky worlds. Tapping a material lists it by system, largest stock first, with each system's daily change. The daily change is Civ.matRate: each system's stockpile change across an economy tick, smoothed over about 3 days, kept in memory only (no save or protocol change); spending on builds happens outside the tick, so it shows what mining and hauling add. DropTest (screens and the chip tap areas, the rate following mining), shots b4_*.

**B5. Tell the player.** Star card: stock and daily income. Galaxy card: rich worlds in surveyed systems. Guide entries for tiers and where each material comes from.
**B5 done.** A star's card on the galaxy map shows its system's key-material stock with each material's daily change (CivView.sysMatLine, from Civ.matRate) and the rich worlds you know of there (sysRichLine); the card grows a line for each. With no star selected, the galaxy card lists every rich world you've found (galRichLine). "Known" means surveyed (the world, or its whole system) or settled, outside home (CivView.knownRich, cached on the survey and colony counts). The guidebook has a MATERIALS section (Guide entries m:tiers, m:<key>, m:rich): material tiers from the start, each key material once you first stock it (its tier and where it comes from), and rich worlds once you know of one. Guide ids are free-form, so the save format is unchanged. DropTest.tellThePlayer, shots b5_*.

**B6. Balance.** MatsBalanceTest: tier-3 "never" from home; tier 3 affordable within about 250 days with one rich world; rich worlds give 3–5× an ordinary world.

**B6 done.** MatsBalanceTest now also measures rich worlds against the median ordinary world outside home that has the material at all, and the days to afford each tier-3 project with one rich world within 2 jumps (the one that suits that project best) plus your best mines within 1 jump; both are guarded. Before tuning, no world could be rich in rare metals: lore gave scarce finds at most 0.58, under Materials.RICH_LORE. Lore now lets a rare-metal find be plentiful (GEN 15), titanium veins start higher (TI_VEIN_BASE 0.01 -> 0.03), rare-metal veins grow more gently with their share (RARE_VEIN_K 8 -> 4), and the Star Base needs 90 titanium instead of 150 (150 alone took ~450 days on the best titanium-rich world). Result over 10 galaxies: rich worlds give titanium x3.8 and rare metals x4.1; with one rich world, Ring Habitat 120 days, Dyson Collector 205, Star Base 270 (medians); tier 3 still never from home. Galaxies with no rich world in reach take 400-1200 days, which is the point of surveying. The Ascension Gate stays "never" in this test: it needs helium-3, which comes from scoops and harvesters, not mines. Also: tests pin the title galaxy (TitleGalaxy.fixedSeed), because the Create screen starts from its shape and a random one made every test galaxy's shape random; the balance numbers and TraderTest now repeat from run to run. PROTO 46.

### Phase C: supply lines (the big one)
**C1. Local stock only.** Builds draw only from the system they're built in. Civ.supplyNet pooling goes away. The balance test switches to measuring delivery time too.

**C2. The request system.** Every place that needs materials writes a request: *where, what, how much, how urgent*. Each day the network takes requests from most to least urgent, finds the nearest system with spare stock (stock beyond its own requests), loads a freighter and sends it. A request shrinks as cargo arrives; a lost freighter puts the amount back on the request.

| Who writes it | Example | Priority |
|---|---|---|
| A stranded world | "Okora needs 50 water" | 1, emergency |
| The player, by hand | "Move 500 titanium from Vel to home" | 2 |
| A construction site or queued build | "Ring at Taris needs 20 titanium" | 3 |
| Craft that need fuel | "Keep 30 days of water at Okora" | 4 |
| A stock level the player set | "Keep 200 iron at Vel" | 5 |

- Each system's card shows "Needs" and "Incoming". The player can add a manual order, raise a priority, or rush a convoy.
- Rival empires use the same system. In co-op only the host runs it; arrivals go through the mdelta path.
- New features add a request type, never a new delivery system.

**C3. Freighters.** Lines join hubs (spaceports, star bases; later stations for in-system lines); the existing Freight lines become them. In the system on screen, freighters fly the shuttle paths (CivView.Ship: a smooth band that bends round every world as drawn); everywhere else they follow a timetable. Cargo in flight is saved. Bump SAVE_TAG.

**C1–C3 done (one change: C1 alone would have stalled every build away from home).** Builds draw only on their own system's stockpile (Civ.supplyNet is just the system; Civ.missingMats says "in this system"). A build that's short says what's missing and orders it (Civ.needMats -> Supply.orderShortfall): a priority-3 request per material, set to the largest shortfall asked for, so tapping again doesn't double it. Build requests and stock levels carry a target (the stock their system should reach): each day they're worked out again from the stock there, end once it gets there by any means (its own mines too), and hold that much back from other systems' requests; a fixed order ("Order 50") holds back everything of that material in its system. Stock levels can't be raised (order by hand instead). Supply.java holds the requests (where, what, how much, priority, optional source), the loads in flight and the stock levels kept per system. Each day (in Logistics.day, so host-only in co-op) loads arrive, stock levels become priority-5 requests for what's short of them, and requests are answered from most to least urgent, oldest first: the nearest system with spare stock (stock beyond its own stock level, and none of a material it has asked for itself) along your lines sends loads of up to 40. Lines join hubs (home, spaceports, star bases): the existing freight lines, freighter runs and star-base links; each starts one load a day, plus one for each freighter running it, and a load uses a slot on every line of its path. A load takes the freighter time for its jumps (Logistics.legDays, 14 days a jump before Fusion). A request that can't be answered says why (no spaceport, no line, no spare anywhere your lines reach, lines full today). The star card has a Supply button (also each row of a material's by-system page): the system's stock with what's coming, a stock level to keep (25 to 1000) and "Order 50" per material, its needs (raise a priority, cancel) and incoming loads (rush one for fuel: it arrives in half its remaining time), and the lines that touch it. Requests, loads and stock levels are saved (SAVE_TAG civ16) and merged in co-op (Coop.keyOf req/load/keep, absorbed like vessels); stockpile changes travel as mdelta. PROTO 47. MatsTest's network check now expects the order and the delivery instead of a draw on home. MatsBalanceTest adds the delivery trip for materials mined away from home (tier 3 with one rich world: Ring Habitat 134 days, Dyson Collector 205, Star Base 284). SupplyLineTest (rules) and DropTest.supplyPage (screens, shots c_*). LogisticsRunner gives the orbital dock's system its own stock before building there.
Not done yet: freighters flown on screen in the system you're watching (they run on the timetable everywhere for now), rivals using requests, priorities 1 and 4 (C5), losses on the way (C4).

**Supply loads ride dockyard ships (SAVE_TAG civ26, PROTO 74).** No more shipless loads. A freighter (or a tanker, for water and helium-3) leaving its dock takes up to three loads (Supply.SLOTS) for where it's going, most urgent first, from the spare stock there, one hold slot each (40 × its hull's cargo, less its weapon's); it has paid its own fuel, so the loads ride along (Supply.board, at departure in Logistics.day). They arrive with it (Supply.arrive) and follow its timer; a ship lost on the way takes them with it, and their orders ask again. A freighter or tanker docked with no route is sent where supply needs it (Vessel.supplyRun: one run, then it waits for orders again; a run whose order was met before it left is called off). No free ship of the right kind docked where the spare stock is: the order says "Waiting for a freighter: spare at X, but no free freighter docked there". Freight lines, freighter runs and star-base links now only mark routes; a load flies its ship's hyperlane route. Loads saved before civ26 finish on their own timers. Screens: on the galaxy map each load is a dot on a stream in its material's colour along its ship's route; in a system the ship carrying loads shows each in one of its three hold slots, drawn at least SLOT_SHIP big. SupplyFleetTest.

**Fix (after C1–C3): colony starships bring a settler kit.** With local stock only, a starship reaching a new system couldn't drop its settlers: the settle pod's iron and water had to be in that system, which has no stockpile and no line (lines need a spaceport, which needs a colony first). Now a colony starship unloads the settle pod's materials (Civ.payloadMats(P_SETTLE)) into the stockpile of the system it arrives at (Civ.unloadSettlerKit), and the arrival message says so. It happens where the transit entry turns into the craft record in Civ.tick: once per ship (the entry is gone after), host-only in co-op (joiners get the stockpile in the snapshot), and not again on reload, on re-entering the system or through a wormhole later. No new saved field or co-op message. SettlerKitTest.

**Fix: the first spaceport in a new system.** The settler kit covered the settle pod but not the spaceport (60 iron, 10 titanium, 20 silicates, 10 water), and no line could bring those parts until the system had a spaceport, so a new system could never get one. Now a spaceport dropped in a system no line reaches (not home, not a hub) takes what that system lacks of its parts from the home stockpile (Civ.portFromHome, dropSplit, affordDrop, payDrop, needDrop; used by CivView.startDrop and the drop buttons). Local stock is used first. Other builds there still need local stock or a line. No new saved field or co-op message. FirstPortTest.

**Colonizing package.** Settlers dropped in a system with no spaceport of yours (not home, not a hub) come with one: the settle pod costs the spaceport's credits and parts as well (Civ.colonyPackage, dropCost, dropMats), takes the parts local stock first and the rest from home like a first spaceport, and the colony lands with its spaceport, so lines reach it at once. The drop panel names it "(with a spaceport)". Later colonies there are settlers only. The pod keeps the choice made at the drop (Pod.withPort); pods aren't saved. No new saved field or co-op message. FirstPortTest, SettlerKitTest.

**C4. Route events.** All are news (they never slow the game). Each route shows its risk ("Risk: moderate · crosses the Kessa belt"). Losses are capped at about 10% of a route's cargo per month. If the player is watching that system, the incident plays out on screen.

| Event | Effect | What reduces it |
|---|---|---|
| Asteroid or debris strike | 1–2 freighters and their cargo lost | Obstacle Avoidance, tougher hulls, routing round the belt |
| Pirates out of wild space | Cargo stolen, ships damaged | Escorts, defence platforms, Shields |
| Solar storm or flare | Ships shelter: delayed, not lost | Radiation hardening, timing |
| Engine failure | Ship drifts as a wreck; salvage recovers ship and cargo | Better drives, maintenance techs |
| Hazard star or wormhole shortcut | Faster, higher incident chance | Choosing the safer route |
| Lucky find | Comet or derelict: free cargo or a site to survey | Nothing; it's a reward |

**C4 done (for loads on the timetable).** Each load's trip is rolled when it leaves (Supply.roll), along the hyperlanes it flies (War.route, closed lanes avoided), and saved with it, so a save or the co-op host replays it the same; at most one thing happens, partway through. Chances per trip: a belt strike 3% for each belt crossed (the load is lost; Obstacle Avoidance halves it), raiders 12% for each system an enemy at war holds (30–70% stolen; an escort running the line x0.6, a defence platform at either end x0.7, Planetary Shields x0.7), a solar storm 3% a jump (it shelters, 3–6 days late; Radiation Hardening and Space Weather Monitors halve it each), an engine failure 2% (salvaged with its cargo, 5–10 days late; Fusion halves it), a lucky find 1.5% (a quarter more aboard). Losses on a route stay under a tenth of what it carried in the last 30 days (Civ.routeLog); a strike past that is a near miss. What's lost goes back on its request by itself (the request counts only what arrives). All of it is news. The supply page shows each line's risk ("Risk: moderate · crosses the belt at Kessa · 2 unclaimed systems"), what befell a load still on its way, and the total lost. Supply.eventsOn lets tests that time deliveries turn incidents off. SAVE_TAG civ17, PROTO 48. SupplyLineTest (incidents, cap, tech cuts, odds over 4000 rolls, saving), DropTest shot c_supply_lines.
Not done yet: incidents playing out on screen when you watch the system (with freighters flown on screen), routing round a belt, hazard-star and wormhole shortcuts, finds that give a site to survey.

**C4 pirates (done): pirates are on the map, not dice.** Pirates.java, host-run. From day 120 one pirate base sits in unclaimed space 3–8 jumps from home and at least 3 from every world you hold (a belt preferred). It never settles or spreads. Every 30 days, while fewer than 2–4 are out (more as the years pass), it sends a raider along the hyperlanes (8 days a jump) to a system your freight lines or ships fly through within 7 jumps of it. The raider lies in wait there for 30–60 days, or until its hold has 80, then flies home and unloads into the base's hoard. Any load or ship of yours that comes into a system with a raider meets it. Guards fight first: an escort on the line (1.5), the ship's convoy escorts (1.5 each) and convoy (0.5), and defence platforms in that system (3 each), against the raider's 2. Winning destroys the raider (60% of wins; a 60-credit bounty) or drives it off home. Unguarded, it takes 30–70% of the load (at most 35% of what the route carried in 30 days), plunders a freighter (its run earns half) or takes a tanker's or miner's cargo. A lone, unescorted ship is seized 4% of the time. A platform also fires on a raider flying into its system. Your warships can storm the base (defence 8, growing with the years, plus raiders docked there): win and you get a 600-credit bounty plus its hoard, and its raiders scatter; lose and you lose ships, but its defences are damaged and repair slowly. 30 days between assaults; a new gang sets up 400 days after a base falls. Galaxy map: the base is a red diamond with crossed blades, raiders are red darts flying the lanes or circling a star. Star card: a red pirate line and a "Storm the base" button. Opening a system with pirates in it shows a warning and puts it in the news. Line risk reads "Risk: high · pirates at X". The rolled "pirates in unclaimed space" chance is gone. Saved (pbase, raider lines), co-op keys raider:id. PirateTest.
Not done yet: raiders drawn in the system view, pirates raiding rivals. Bribes and pirate havens moved to Phase R (R3).

**C5. Stranded worlds and rescue.** A world with water can always make basic fuel, so it's never fully stuck. A dry world depends on deliveries and becomes stranded when its lane is cut, its fuel freighter is lost, a storm damages its depot, or a hazard closes its route.
- Warning first (fuel under 60 days), then the crisis: craft can't leave; the colony rations (slow loss of people and morale) with a countdown.
- A priority-1 rescue request goes out automatically. The crisis banner offers one-tap actions: rush the convoy (costs fuel), divert another freighter, fly a tanker by hand (earns the manual-flight bonus).
- Rescued: morale and loyalty boost, a little research. Not rescued: rationing, then unrest, then the colony breaks away as an independent outpost (wild region) that can be won back. Never destroyed outright.
- Can't happen at home (home always has water and never runs out). Rivals can be stranded too.

**C5 done.** Strand.java, host-run from Logistics.day. A spaceport outside home runs on basic fuel made from water: 0.25 water a day per spaceport world in the system, plus 0.05 per craft of yours in orbit. A world with water of its own (at least 1% water or ice in its makeup: Colony.wet, worked out once in the tick) makes its own and is never stranded. So are home, and worlds without a spaceport. A new dry port starts with 240 days of tanks. From then on it keeps a priority-4 fuel request for 120 days of water, warns under 60 days (starting tanks counted), and is stranded when the water runs out. Stranded: nothing launches or is built there (affordMats and missingMats say so, and needMats orders nothing else), a priority-1 rescue request goes out for 60 days of water, and its people ration (0.2% a day). After 120 days rationing turns to unrest (0.5% a day, and unrest at home rises 0.05). After 240 days the colonies break away into Civ.outposts: kept whole, with their port, so lines still reach them (Supply.hub), shown as "Independent outpost". Delivering 50 water there wins them back, with 120 days of fresh tanks. Rescued in time: +40 science and unrest −0.05. The supply page has a red banner with "Rush" for the first water load on its way, the star card has a line for a dry world's fuel (amber) or a crisis or outpost (red), and a stranded system pulses red on the galaxy map. Saved as strand and ocol lines. SAVE_TAG civ18, PROTO 49. StrandTest, DropTest shot c_supply_stranded.
Not done yet: rival worlds stranded (with C7), diverting another freighter, and flying a tanker by hand for the manual-flight bonus; storms damaging a depot.

**C6. Construction sites.** Ring Habitats, Star Bases, spaceport bases, Dyson Collectors and the Ascension Gate. Small craft still pay in full at launch.
- Placing one needs no materials up front; it writes requests for its whole recipe. Work progresses with what has been delivered and stalls with "waiting for 120 titanium".
- The site card shows a bar per material and the next arrivals. Cancelling refunds delivered materials to that system.
- Sites are targets: blockade, raid deliveries, attack the site. A cut-off site stalls.

**C6 done (Ring Habitat, Dyson Collector, Star Base, Ascension Gate).** Sites.java, host-run from Logistics.day. These four aren't paid for in key materials at launch any more: in the launch panel, the button beside the launch site becomes "Build site" (a spaceport or home system needed) and opens one in that system with nothing up front. A site keeps priority-3 build requests (marked as site orders) for whatever of its recipe isn't built in yet, as the stock its system should reach, so that stock is held back from other systems. Each day it builds in up to 1/20 of each material from the system's stock (1/60 for the Gate), so it takes at least 20 days (60), and longer as deliveries allow. Short of something it stalls and says so ("Ring Habitat 17% · waiting for 40 titanium"); a stranded system's site stalls, and none can be opened there. Finished, it's in the news and the craft launches from that system (by hand or autopilot) for its credits and fuel alone, which uses the site up. One site per kind per system. The supply page has a Construction section: each site's progress and what it waits for, the next delivery, a bar per material (built in, and in stock but not yet built in) and Cancel, which puts what was built in back into the system's stock. The star card lists the system's sites. Saved as site lines (and the request's site flag); co-op keys a site by its system and kind, so a guest's and the host's never clash. SAVE_TAG civ19, PROTO 50. SitesTest, DropTest shot c_supply_site. StarbaseRunner and BaseNetRunner launch star bases with sites off (Sites.on).
Not done yet: spaceport bases as sites (they're still paid at the drop), sites as targets in a war (attacking or blockading one), rival sites (C7).

**C7. Rival empires on the same rules.** Their builds, megaprojects and fuel go through requests and freighters, so blockades and raids work on them.

**C7 done (rival supply runs, settlers and a star fortress).** RivalSupply.java, run from Rivals.tick, so it's host-only in co-op and also runs in the catch-up when rivals are placed. Rivals stay without stockpiles, but what moves between their worlds is now ships on the hyperlanes (8 days a jump, routed round your closed gates and wormhole ports by Chokes.closedTo and wormShutTo):
- **Supply runs:** a world outside the rival's capital system (home, or its most populous world once home is lost) gets one from the capital about every 60 days. With no supply for 90 days it stops growing, from 180 days it loses 0.2% of its people a day, and after 360 days it breaks away and is gone from their worlds. A run that arrives resets the clock.
- **Settler ships:** Rivals.expand founds a world in a system they don't hold yet with a settler ship from their nearest system (one at a time). The world appears only when the ship gets there and the world is still free. Worlds in systems they already hold are settled at once, as before.
- **The star fortress:** from their third age with 3 or more worlds, each world outside the capital sends a construction run home about every 40 days. Each run adds a tenth, and a capital with no other worlds builds it alone in 600 days. Done, it makes their homeworld 1.5 times harder to take (War.theirWorldDef) and adds a jump to their reach.
- **What stops a ship:** with no way through, it can't leave or it turns back, so your closed gate really cuts their worlds off. A pirate raider lurking where it comes in takes it about a third of the time (into the raider's hold). At war, your defence platforms in a system and your fleet in systems you hold destroy most that come through.
- **Shown:** on the galaxy map, the ships of peoples you've met fly the lanes in their colour (settlers bigger, construction runs square), and the fortress fills a ring at their capital. A rival's page shows "Supply: 4 ships under way · 1 world cut off · star fortress 60%". News covers their worlds stalling or breaking away, pirates or your forces taking their ships, and the fortress finished.
- **Saved and synced:** rship lines, rshipseq, rmega (the fortress) and three new rcol fields (days without supply, next run, next construction run). Co-op keys a ship by its id and absorbs them like raiders. SAVE_TAG civ20, PROTO 52. RivalSupplyTest.

Not done yet: their requests for fuel and materials (they have no stockpiles), your freighters and theirs meeting, raiders targeting rival lanes on purpose, sites as war targets on both sides, and rivals supplying their war fronts (L5).

**C8. Tests.** Requests: a queued build raises one, the nearest spare stock fills it, a manual order goes first, a site's requests are fed by priority, a lost freighter re-raises its amount. Freighters: trip time as expected, cut lanes stop them, save/load keeps cargo in flight, co-op host and joiner agree. Routes: loss cap holds. Rescue: a stranded dry world is rescued automatically; failure leads to breakaway, not destruction. Sites: start empty, progress with deliveries, stall, refund. Retire TestKit.fillMats wherever a test is about supply.

**C8 done.** Most of the list was already covered as each step was built: SupplyLineTest (a queued build raises a request, nearest spare stock first, a manual order first, trip time, cargo saved in flight, the loss cap and a lost load asked for again), StrandTest (a dry world rescued in time, or stranded, rationing and breaking away rather than destroyed) and SitesTest (start empty, build from deliveries, stall, refund). SupplyC8Test adds the rest:
- A cut lane (War or an embargo) sends nothing new and the order says "No line reaches it". A load already under way still arrives, and the order goes once the lane reopens.
- On one line: a manual order, then a build (what sites and queued builds raise), then a stock level.
- Co-op: the joiner's copy of the host's orders and loads reads back identically. Every req, load and keep line has its own key, and a load moving on updates its line in place.

TestKit.fillMats stays only in BaseNet, Collide, Crowd, Shuttle and Starbase runners, which aren't about supply (no supply test uses it).

### Phase D: drives and hulls
The tech tree already has Chemical Rockets, Ion Drives, Nuclear Thermal Rockets, Fusion Torch and Antimatter Catapult, but they're flat dv bonuses. Make them drive types with real trade-offs:

| Drive | Thrust (getting going, near planets) | Efficiency (range, fuel per trip) | Fuel | Best for |
|---|---|---|---|---|
| Chemical (solid and liquid) | high | low | water and volatiles | launches, moon hops, planet to planet within a system |
| Ion | very low: slow to climb out of or brake into a gravity well | very high | a little propellant (see fuel note) | long in-system lines to the outer planets, cheap bulk freight |
| Nuclear thermal | medium | medium | water | all-round mid-game freight |
| Fusion | high | high | helium-3 (tier 4) | fast lines between systems |
| Antimatter | very high | very high | late-game | anything, two jumps |

- Trip time = time near each end (shorter with more thrust) + cruise time (shorter with more efficiency). A freighter can carry a chemical kick stage plus an ion cruise drive once both are researched.
- Each craft design (launchers, in-system freighters, interstellar freighters, starships, warships) has a chosen drive; the systems those craft use raise fuel requests automatically. Panels list drives with trip time and fuel use; a drive whose fuel isn't stocked locally is greyed with "no helium-3 here · 30 arriving in 9 days".
- Hulls set cargo and toughness: iron frames → titanium hulls (more cargo per trip) → composite or rare-metal hulls.
- Existing upgrades fold in: Turbopumps and Engine Clusters raise chemical thrust; Ion Grids and Plasma Thrusters raise ion efficiency; Cryogenic Tanks and Propellant Depots extend range; Hull Printing lowers hull cost. No big new tech list.
- Fuel note (to decide when Phase D starts): launches keep burning volatiles; drives in space burn a key material. "Ion needs power" has no resource behind it: either ion uses a little water or helium-3 as propellant, or power comes from a solar mirror or station reactor.
- Tests: chemical beats ion on a planet-to-planet hop; ion beats chemical on a long in-system line; fusion refuses without helium-3.

**Fuel decided (D start):** launches keep burning volatiles. Drives in space burn a material from the stock of the system they leave: water for chemical, nuclear thermal and ion (a tenth of what chemical needs), helium-3 for fusion and antimatter. A chemical drive with no water to hand burns volatiles, as every ship did before drives.

**D1 done (drive types for your ships and supply loads).** Drive.java. A trip is the two wells (0.5 day each at thrust 1) plus the cruise (13 days a jump, 1 day an AU at efficiency 1):

| Drive | Thrust out / in | Efficiency | Fuel per trip vs chemical | Needs |
|---|---|---|---|---|
| Chemical | 1 / 1 | 1 | water ×1 (or volatiles) | nothing |
| Ion | 0.12 / 0.12 | 3 | water ×0.1 | Ion Drives |
| Chemical kick + ion | 1 / 0.12 | 3 | water ×0.45 | Ion Drives |
| Nuclear thermal | 0.6 / 0.6 | 1.6 | water ×0.5 | Nuclear Thermal Rockets |
| Fusion | 1 / 1 | 3 | helium-3 ×0.25 | Fusion Torch |
| Antimatter | 2 / 2 | 5 | helium-3 ×0.05 | Antimatter Catapult |

- Chemical keeps the old times (14 days a jump, 2 inside a system). A 1 AU hop is 2 days chemical against 8.7 ion; a 30 AU line is 31 chemical, 18 ion and 15 kick + ion.
- Each Logistics ship has a drive: Auto (the fastest drive whose fuel is stocked at its dockyard) or one you pick with the new drive button on its row, which toasts the trip and fuel ("Ion · 12 days · 4 water a run"). A pinned drive with no fuel waits with "No helium-3 here · needs 18 · 30 arriving in 9 days", and its system raises a fuel request (P_FUEL) for two runs. A ground dockyard's climb to orbit still burns volatiles.
- Supply loads fly on the fastest drive with its fuel at the source and burn it (a full 40-unit load weighs half a freighter). With none, the order says "No fuel to fly it".
- Fusion research no longer speeds every ship by itself: they need helium-3 for the fusion drive.
- Saved: vessel drive and drive used, load drive. SAVE_TAG civ21, PROTO 53. DriveTest.

Not done yet: hulls (D2), the tech folds (Turbopumps, Ion Grids, Cryogenic Tanks and the rest raising thrust, efficiency and range), per-design drives for launchers, starships and warships, greying drives in a build panel, and rivals on drives.

**D2 done (hulls).** Hull.java. Each Logistics ship has a hull, picked for new ships with a "New ships: Titanium hull" button above the dockyards (it cycles only researched hulls):

| Hull | Needs | Cargo | Toughness | Mass | Built with (instead of the frame's iron) |
|---|---|---|---|---|---|
| Iron frame | nothing | ×1 | ×1 | ×1 | iron |
| Titanium | Zero-G Foundries | ×1.4 | ×1.4 | ×0.9 | 40% of the iron, plus titanium half the frame's iron |
| Composite | Molecular Assemblers | ×1.6 | ×1.2 | ×0.7 | 30% of the iron, plus silicates |
| Rare-metal | Arc Furnaces | ×1.3 | ×2 | ×1.15 | half the iron, plus rare metals |

- Cargo scales a freighter's earnings per run, a tanker's hold and a miner's haul.
- Toughness divides belt-strike and raid chances on a leg, and the chance pirates seize a lone ship.
- Mass scales the fuel of every run and the climb from a surface dockyard.
- Hull Printing (E_COST) cuts the key materials of every hull, to half at most.
- Saved: vessel hull, and vhull (the choice for new ships); co-op copies the choice. SAVE_TAG civ22, PROTO 54. HullTest.

Not done yet: weapons and refits (the loadouts below), hulls for warships and starships, and supply loads by hull (a line's capacity is still 40 a load).

**D3 done (weapons and refits).** Weapon.java. Each Logistics ship has a weapon slot, picked for new ships with a button beside the hull button (it needs Warships):

| Weapon | Raids (its group) | Belt strikes (its group) | Cargo | Mass | Pirates taking a lone ship | Extra cost |
|---|---|---|---|---|---|---|
| None | ×1 | ×1 | ×1 | +0 | ×1 | nothing |
| Point defence | ×0.85 | ×0.6 | ×0.9 | +0.1 | ÷1.2 | 20 cr, 15 structurals, 5 iron, 5 silicates |
| Railgun | ×0.6 | ×1 | ×0.75 | +0.3 | ÷2 | 25 cr, 30 structurals, 20 iron, 5 titanium |
| Missiles | ×0.5 | ×1 | ×0.85 | +0.15 | ÷2.5 | 35 cr, 20 structurals, 10 volatiles, 5 iron, 5 titanium, 5 silicates |

- Every armed ship in a group multiplies the group's chances (Logistics.groupGuns), on top of convoys, escorts and hull toughness.
- Missiles fire a salvo of 4 structurals and 4 volatiles on each leg through enemy space, and don't count with none to hand.
- Refit: each ship row has a Refit button that brings a docked ship to the hull and weapon chosen for new ships. Each new part costs its price less half the old part's (a new hull also costs a quarter of the kind's credits), and the ship is out of service 4 days. It keeps its name, route, cargo and runs.
- Saved: vessel weapon and refit days, vweap (the choice for new ships); co-op copies the choice. SAVE_TAG civ23, PROTO 55. WeaponTest.

Not done yet: saved designs (the escort becomes a design), rivals building with the same parts, and weapons on warships and starships.

**Saved designs done (rules, saves and co-op; the screen comes with the Phase U picker).** Design.java. A design is a name plus a kind (freighter, tanker, miner, escort), a hull, a weapon and a drive (Auto or a pinned one):
- The defaults are the four kinds as they were built before, except the escort, which carries a railgun (an escort has no hold, so the gun costs it no cargo).
- Add, rename, change and remove designs. Names are unique (case ignored), up to 24 characters; up to 16 designs; parts not yet researched can't be saved; the last design of a kind can't be removed.
- A dockyard builds to a design (Logistics.buildDesign): the kind's cost plus the weapon's, and the hull's and weapon's materials. A design whose part was lost (research taken back) can't be built.
- A docked ship refits to a design of its own kind (Logistics.refitDesign), priced as a D3 refit. A design that differs only in its drive just changes the ship's drive setting: no cost, no days out of service.
- Design.of tells which design a ship matches, for the ledgers.
- Saved as design lines, only once the list has been made (an untouched game keeps the defaults without writing them). Co-op keys each design by its name. SAVE_TAG civ24, PROTO 56. DesignTest.
- The design screen replaced the old "New ships" hull and weapon buttons (see "Design screen done" below).

**Rivals build with the same parts.** Each rival ship (supply run, settler, construction run) is launched with a hull and weapon for its rival's age: iron and point defence to start, titanium from age 2, a railgun from age 3, a rare-metal hull from age 4. How hard it is to stop is 0.5 × the hull's toughness × the weapon's fight, the same numbers as your ships (was 0.5 + 0.25 a tech level). Saved on the rship line; ships from older saves take their parts from the rival's age.

**Design screen done (Picker DESIGN and BUILD sheets).** Fleet has one "Ship designs" button where the hull and weapon buttons were:
- The sheet lists every design (kind, credits, parts; a warning if a part needs research) and a "+ New" tile for each kind, then the hull, weapon and drive rows side by side with their numbers (a drive shows its days and fuel a jump for this design's mass). Unresearched parts are greyed with the reason.
- Before → after against the saved design: cargo, toughness, raids on its group, mass, drive and what it builds for.
- Buttons: Save changes and Save as new for a changed design; Remove for an unchanged one (not the last of its kind); Save design for a new one. New designs are named from their parts ("Titanium railgun freighter", "Freighter 2"). Tapping the selected design again renames it in the game's text box (up to 24 letters; a name another design has, in any case, is refused). Ships match a design by its parts, so they stay with it; in co-op a rename is the old name's line going and the new one's coming. No format change. DesignTest, PhaseUTest.
- A dockyard's build button builds straight away when its kind has one design, and opens the build sheet when it has more: each design with its parts, cargo or raids, credits and materials, then credits and ship count before → after.
- Refit opens on the first design of the ship's kind with other parts, with a Design row above hull and weapon (Custom for other parts). A design that only changes the drive says so and costs nothing.
- Supply loads take the roomiest researched hull among your freighter designs.
- PhaseUTest covers it (u_picker_design, u_picker_build). Steps 1 and 4 of the test now pause the game clock: they set up docked ships and alerts and check them, and a game day passing in between would send the ships off. Its made-up rival also gets a world, so the rivals update doesn't remove it.

Not done yet: weapons on starships.

**Warship designs done.** Warships are a design kind (Design.WARSHIP, after the four Logistics kinds); the War room builds them, not a dockyard:
- The default "Warship" is an iron frame with a railgun: today's warship, power 1, 120 credits, 200 structurals and 60 volatiles, no key materials. A warship has no drive (it doesn't fly routes) and needs a weapon.
- Power a ship = hull toughness × weapon fight ÷ a railgun's: titanium 1.4, rare-metal 2; point defence 0.6, missiles 1.25 (rare-metal missiles 2.5). Cost: the base plus the weapon's cost over a railgun's; materials: what the hull adds over iron for an escort's frame, and the weapon over a railgun, taken from your home system. Your doctrine scales the cost as before.
- The fleet keeps its count and the power of an average ship (Civ.fleetAvg). Strength is count × power × your multipliers; a battle's blow takes fewer of a tougher fleet's ships (the same strength); scrapping takes an average ship. Pirate assaults and lent ships work as before.
- War room: "power x a ship" in the fleet line. Build ship builds straight away with one warship design, and opens the build sheet with more (each design with its power, toughness, fight and cost; warships and fleet strength before → after). The design sheet shows warships with hull and weapon only, and power before → after.
- Saves from before (civ23, civ24) open as they are (Civ.DIRECT_TAGS): every warship had power 1, and the default warship design joins their list. Save civ25, protocol 62 (one above merging's 61). DesignTest, PhaseUTest (u_picker_build_warship).
- Toasts too long for one line now wrap onto up to four (they used to shrink and then run off the screen).

**Tech folds and supply loads by hull done.** The existing upgrades now act on the Phase D drives (Drive.chemThrust, ionEff, fuelMul); there is no new tech list, and each research card says what it adds:
- Turbopumps I–III and Engine Clusters I–III: +5% chemical thrust a rank (the kick stage's climb too), up to +30%: shorter wells.
- Ion Grids I–III (+10% a rank) and Plasma Thrusters (+10%): ion efficiency (ion and kick + ion), up to +40%: a shorter cruise.
- Cryogenic Tanks I–III and Propellant Depots I–III: 4% less fuel a trip a rank, to 76% at most.
- Ships' runs, supply loads, Auto's choice of drive and the drive line in the ship panel all use them. Drive.trip without a civ is the plain number (tests and the pre-drive leg estimate).
- A supply load carries 40 in an iron frame, and the hull chosen for new ships scales it (titanium 56, composite 64, rare-metal 52); a full load's weight is scaled by that hull's mass, so a better hull also burns less fuel per unit.
- Not saved (all derived), so no format change. DriveTest.

**Rivals choose drives.** Each rival ship flies on the drive for its rival's age: chemical (8 days a jump, as before), nuclear thermal from age 2 (5.6), fusion from age 3 (3.0), antimatter from age 4 (1.8). That's the same ratio as your own trips on those drives. Rivals don't burn fuel for it (their economy is abstract). Saved on the rship line; ships from older saves take theirs from the rival's age. The galaxy map moves them at their own speed. DesignTest.

Not done yet in Phase D: per-design drives for launchers and starships; hulls and weapons for starships. (Warships have designs; they don't fly routes, so they have no drive.)

**Ship loadouts (planned, not built).** Each Logistics ship is built from three slots instead of a fixed kind:

| Slot | Choices (unlocked by research) | What it sets |
|---|---|---|
| Hull | iron frame → titanium → composite or rare-metal | cargo, toughness (belt strikes, raid survival), mass, build materials |
| Engine | chemical, ion, nuclear thermal, fusion, antimatter (the Phase D drives), or a chemical kick stage plus an ion cruise drive | trip time, fuel type and fuel per trip, which routes it can fly |
| Weapon | none, point defence, railgun, missiles (more later) | raid defence and attack, mass, upkeep; needs Warships |
- Weapons: point defence shoots down belt rocks and missiles (lowers belt-strike and raid chance for the ship and its convoy); a railgun is cheap and heavy, good against raiders; missiles are light and strong but use up ammunition (structurals and volatiles) on each fight. An empty weapon slot gives cargo instead, so armed freighters carry less.
- Weight matters: every part adds mass, and Logistics fuel already scales with mass, so a heavy armed hull costs more per trip.
- Choose the parts at the dockyard when building. Cost, materials, mass, cargo, toughness, speed and fuel all come from the parts.
- Refit: a docked ship can swap one or more parts for the new part's cost minus half of the old part's, and is out of service for a few days. It keeps its cargo, route and history.
- Saved designs: the player names designs (for example "Ion hauler, titanium, no weapon" or "Fusion escort, composite, railgun"). Today's freighter, tanker, miner and escort become the default designs; an escort is just a design with a weapon and no cargo space.
- Part picker (decided with D3): designs are made in a picker sheet, not by tapping cycle buttons. It lists each slot's researched choices side by side with cargo, toughness, mass, trip time, fuel and cost, greys what can't be built with the reason, and shows the totals for the design. The same sheet does refits (pick a design or parts for a docked ship, see the refit cost) and replaces the hull, weapon and drive cycle buttons.
- Rival empires use the same parts (with C7), so their raiders and escorts are built the same way.
- Save and protocol change: bump SAVE_TAG and PROTO.
- Tests: titanium carries more than iron; a weapon lowers raid losses and the armed ship carries less; point defence lowers belt strikes; a fusion engine refuses without helium-3; a weapon needs Warships; a refit keeps cargo and history and costs the difference; designs survive save and load and sync in co-op.

### Phase U: the interface (after saved designs, before Phase E)
The panels grew one phase at a time and nobody went back to reorganize them: freight lines sit in Market, dockyards and ships in Colonies, supply orders on a page of their own; some choices cycle on each tap, some open a panel, some only work from the right system view; results often show only in a toast. Fix it as one pass, keeping what works (the galaxy and system views, and messages that say exactly why something is blocked).

1. **Tabs by what you're doing:** Empire (worlds, growth, upkeep), Fleet (dockyards, ships, designs), Supply (stockpiles, orders, freight lines, construction sites), Research, Diplomacy (rivals, war, trade). The market moves under Supply or Empire.
2. **One picker pattern:** every choice with options (ship parts, drives, payloads, freight routes, targets) opens the same sheet: choices side by side with their numbers, unavailable ones greyed with the reason, totals for the result. No more cycle buttons. The part picker from saved designs is the first one.
3. **Ledgers:** sortable tables of worlds, ships and lines, a compact row each, with status as icons. Each row's actions work from the table (drop a payload, refit, reroute), not only from the system view.
4. **Alerts tray:** a persistent list of what needs you (stranded worlds, ships waiting for fuel or a berth, orders no line can reach, sites stalled, wars declared). Tap one to jump to it. Toasts stay for news only.
5. **Tap and hold for details** instead of the long grey footers: rules, formulas and requirements go in a popup.
6. **Before and after:** wherever there's a choice, show what changes (trip time, risk, fuel, earnings) before you commit.
- Tests: screenshot tests for each new tab and the picker; every action reachable from its ledger row; each alert jumps to the right place; old saves open on the new tabs.

**Phase U step 1 done: the picker sheet (Picker.java).** One pop-up over any panel: options side by side with their numbers, greyed ones say why (tapping one says it again), a NOW tag on the current choice, a before → after table (green better, red worse), the total, the block reason in amber, and one button that commits; nothing changes before it. Back closes it first. Used for new ships' hull and weapon, a ship's drive and route (trip, fuel, chance it comes back, credits a run) and refits (hull and weapon rows, the refit cost from Logistics.refitCost, applied with Logistics.refit). A sheet is a list of groups, so saved designs come in as one more group whose options set the others. Fixed on the way: the ship buttons' ids (route, scrap, hold, drive, build) overlapped the Galaxy Hub's and the hub swallowed the first ships' route and scrap taps; they moved to 40000+. No save or protocol change. Test: PhaseUTest (shots u_picker_*).

**Phase U step 2 done: tabs by what you're doing.** The bottom bar is Launch, Empire, Fleet, Supply, Research, Diplomacy, and every tab panel has a strip across the top to move between tabs without closing. Empire: worlds, totals a day, upkeep. Fleet: dockyards, parts for new ships, ships, spacecraft, starships in transit. Supply: the market (at the top, where the famine lesson points), each system's stockpile (a row opens its page), all orders, construction sites, lines. The materials and system supply pages sit under Supply. The old ids still work (C_ECON opens Empire, C_COLONIES Fleet, C_MARKET Supply), so saves, tests and keys are unchanged; keys E C T R P O. Hints that named the Market or Colonies tab now name Supply and Fleet.

**Phase U step 3 done: ledgers (Ledgers.java).** Sortable tables of worlds (Empire), ships and craft (Fleet) and lines (Supply): column headers sort, a second tap flips; status is a coloured mark and problems sort first. Row actions: worlds Go, Supply, Drop (from your station over it); ships Route, Drive, Refit (the pickers), Hold, Scrap; craft Go, Drop; lines Open (the far end's page) and Reroute (the route picker for a freighter on it). Lines combine freight lines, freighter runs (stalled ones shown red) and star-base links.

**Phase U step 4 done: the alerts tray (Alerts.java).** Worked out each frame, never saved: empty treasury, famine, wars, stranded worlds (Strand), ships that can't leave (Vessel.wait), orders no line or fuel can fill (Supply.Req.status), stalled sites, proposals waiting. A chip under the resource strip shows the worst and the count; it opens the tray, crises first, and each alert jumps to where it's fixed (the system's supply page, the ship's row in Fleet, the rival in Diplomacy, Supply's market).

**Phase U step 5 done: tap and hold for details.** Holding a button (450 ms) opens a popup with its rules and numbers; the lift doesn't also tap. The long grey paragraphs became one-line info rows (tap or hold): how the market, supply and materials work, food and upkeep, parts and refits, ship costs and convoys, this game's runs. Back or any tap closes the popup.

**Phase U step 6 done: before and after.** Every picker has a before → after table (cargo, toughness, fuel a run, trip, chance it comes back, earnings). The stock-level cycle button is now a picker (what it orders now, what it holds back). Holding a trade, a ship build or Open line shows credits and stock before → after; a trade's toast says what changed.

**After Phase U: satellites and launch pads.** The galaxy map's satellite kind button opens the picker: every satellite kind with what it studies and its cost, greyed with the research it needs, the star base it leaves from and the days to arrive, and Send. A launch can start from a press anywhere; pressing on the world picks the side it leaves from. A tap or a short brush (under 12% of a full pull) launches nothing, and each launch ends launch mode, so stray touches can't send more. No aim is bent or refused: the craft leaves exactly as aimed, from the pad on the world's side where that direction runs along the surface. The side is set by where you press (or the first drag) and the pad slides round the world as the drag turns. Near the world, the path is drawn as the world sees it, so a path that leaves it isn't drawn across it.

### Phase Y: Dyson swarms worth building (decided 2026-12-15, before Phase E)
Today a Dyson Collector is a flat income building: 600 credits, 500 metal, 60 exotics plus glass and wiring, for +30 credits and +6 science a day around any star. The swarm grows on screen (rings at 1–3 collectors, swarm at 4–7, frame at 8–14, sphere at 15+, `CivView.swarmTier`), but no stage changes anything, and the Ascension Gate needs only the tech, not a swarm. The baseline puts one collector at about 840 days of exploring for its materials. Fix: every stage you can see unlocks something, which star you pick matters, a sphere has a real cost, and each species gets there its own way.

**Stages and what they unlock**

| Stage (collectors at one star) | Organics (aquatic, terrestrial) | Robots |
|---|---|---|
| Solar Mirror (exists) | The cheap early taste: a small energy bonus to one world | Same |
| Rings (1–3) | Credits and science as now, times the star's brightness | **Energy** into the system's stock, like a large power plant |
| Swarm (4–7) | **Power hub:** ion drives leaving the system need no water; dockyards, mines and sites there work faster | Same, and dormant units in this system wake first |
| Frame (8–14), needs Swarm Logistics | **Star lifting:** helium-3 and a little exotics from the star into the system's stock | Star lifting, plus metal for robot repair upkeep |
| Sphere (15+), needs Matrioshka Shells | **Beamed power** to your worlds 2–3 jumps away; science in the system doubled | The sphere counts as living space (a colony with a rock zone), and beamed energy keeps far colonies running |
| Ascension Gate | Needs a finished sphere at the star it's built beside | Same; for robots, a finished sphere plus Matrioshka Shells is also a thinking star whose compute counts as population |

**Star choice.** Collector output scales with the star's brightness, roughly from 0.3× for a red dwarf to 3× for a bright star (numbers set with the balance test). The Dyson Relic's ×2 stays. Magnetars and black-hole systems get their own rule or none, decided at Y1.

**Costs.**
- A sphere dims its star: worlds in that system get colder and grow less food. Organics wrap empty bright stars, not their own sun. Robots grow nothing and lose nothing, so they can wrap their home star early: their head start.
- A sphere is seen across the galaxy (a dimmed star with an infrared glow on the galaxy map). Organic rivals within a few jumps grow tense; robot rivals envy it. In a war, a frame or sphere is a target worth raiding.
- Stellar events keep hitting it: flares boost, gamma bursts scorch collectors. A sphere also shields the worlds inside it from flares.
- Robots' weak spot is depending on it: if a sphere powers the empire and is scorched or raided, units go dormant on every world it feeds. Spreading over several stars, or keeping power plants, is the answer.

**Showing it.** A news item and a goal at each stage ("Your swarm at Vega is now a frame: star lifting begins"). The star card shows the next stage and what it unlocks ("4 more collectors → star lifting, +X helium-3 a day"). The galaxy map shows every civ's frames and spheres.

**Later, with Phase E:** allies or a guild build one sphere together and share its output by collectors paid for.

**Build order** (each a working, tested build; bump SAVE_TAG and PROTO whenever the save or co-op format changes):
1. **Y1:** output by star brightness; robots' collectors give energy; the star card shows the stage and the next unlock. MatsBalanceTest measures payback days for a full sphere at a median and a bright star.
2. **Y2:** stage bonuses: power hub (swarm), then star lifting (frame).
3. **Y3:** dimming, the galaxy-map glow, rival tension and robot rivals' interest.
4. **Y4:** the sphere: beamed power, doubled science, the robot sphere colony, and the Gate needing a finished sphere.

**Y1 done (PROTO 70, no save change).** Civ.starLight by star kind: red dwarf 0.35, orange 0.65, Sun-like 1, blue giant 3, binary 1.5, white dwarf 0.3, pulsar 0.5, black hole 0.15 (its disc's glow), supermassive black hole 2 (the core's furnace); unknown stars count as 1. Civ.dysonLight is that times the Dyson Relic's 2. A collector earns DYSON_CR 30 credits and DYSON_SCI 6 science a day times its light, techs and flares; robots also get DYSON_ENERGY 4 energy (enough for about 400M units at a Sun-like star). The stage rule moved to Civ.swarmStage (rings 1, swarm 4, frame 8 with Swarm Logistics, sphere 15 with Matrioshka Shells); CivView.swarmTier draws by it. The star card (system view) shows "Light for collectors ×3 · each earns …" and "5 collectors · Dyson swarm · 3 more → Dyson frame (needs Swarm Logistics)". Tech and craft descriptions and the research hint use the light. DysonTest. Payback (MatsBalanceTest, added in the tidy-up after Y4): a full sphere with Swarm Logistics and Matrioshka Shells (×2.5) and no optics repays its 45,000-credit price (credits plus lifted exotics at base prices) in a median 61 days (worst 79) at a median star (light ×0.65) and 13 days at the brightest (×3), over 10 galaxies; materials, mostly 30 rare metals a collector, remain the real cost. Earlier note: the card names the next stage but not yet what it unlocks (that comes with Y2's bonuses).

**Y2 done (PROTO 70 with Y1, no save change: stages are worked out from the collectors).** Civ.hub(sys) is a swarm (stage 2+) of yours. In a hub system: an ion drive leaving it needs no water and a kick + ion burns only its kick stage (Drive.powered, used by fuelled and burn, so pick and supply runs follow); construction sites build 1.5× faster (Sites.day, HUB_SITE); mines dig 25% more (HUB_MINE); robot worlds don't power down in a blackout, and dormant units there wake twice as fast. Civ.lift(sys): a frame lifts at its light, a sphere at twice that. Civ.liftStars (each tick): LIFT_HE3 2 helium-3 a day into the system's stock (the home system too: a frame is late enough not to undercut the tier-4 rule), LIFT_EXO 0.5 exotics, and robots LIFT_METAL 4 metal, all times the lift. The star card adds "Now: …" and "Next, Dyson frame: star lifting …" (STAGE_GIVES). DysonTest: ion leaves a hub dry, a kick stage burns its share, a hub site builds 1.5×, a frame at a blue giant lifts 6 helium-3 a day and a sphere 12, no lifting without Swarm Logistics, robots in a scorched swarm's system stay lit while others power down. Not done: dockyards working faster (no clear rule for "faster" yet: ask when L-phase dockyards are revisited).

**Y3 done (PROTO 71, no save change).** Civ.dimming(sys): a frame shades its system 25% (DIM_FRAME), a sphere 60% (DIM_SPHERE); robots 0. It cuts the land's own harvest and open farms in that system; dome farms are lit and unchanged. Diplomacy.swarmTension, in each rival's day: your frames (FRAME_TENSION 4) and spheres (SPHERE_TENSION 10) within SWARM_JUMPS 3 of their worlds lower the attitude they settle to; robot rivals feel 1.5× (ROBOT_ENVY) and the news reads as envy ("covet the power of your swarm … want a share of that star") rather than fear ("alarmed … darkening a star near their worlds"). News and a one-off mood drop come when a frame first comes in reach or grows into a sphere; the count (Rival.swarmSeen) isn't saved, and a reload doesn't repeat the news. "What they want" names the swarm, before trade. The star card warns before a frame ("A frame will dim the star 25%, a sphere 60%") and after ("The star is dimmed 25% · open fields here grow less · neighbours notice"). Galaxy map: your frames and spheres glow in dull infrared (CivView.drawGalaxyCivInfo), a sphere larger and brighter. DysonTest: a frame takes 25% and a sphere 60% of an organic home's harvest, robots lose nothing; tension for a frame, a sphere, robots' 1.5×, none from far away; news once. Not done: a sphere shielding its worlds from flares (to Y4). The glow was checked in a screenshot (tidy-up after Y4): a sphere at home and a frame next door both draw; at default zoom the home marker covers most of a home sphere's halo.

**Y4 done (PROTO 72, no save change).** A sphere (stage 4): beams power to every system of yours within BEAM_JUMPS 3 (Civ.beamedSystems, worked out once a tick; Civ.hub counts a beamed system as a swarm's own, so ion drives, sites, mines and robot worlds there all get the Y2 power-hub rules). Science made in its system is doubled (SPHERE_SCI: the colonies' and the collectors' own). Robots: their worlds in the system share SPHERE_CAP 3000 more room (units living on the shell); none for organics, and a sphere with no world of yours in its system houses no one. A flare from its star blacks out nothing there (Civ.shielded; CivView.flareNow), and the collectors still drink it in. The Ascension Gate is built only in a system with a finished sphere (Civ.gateBlock: in launchWith and Sites.start, saying how many collectors are left and whether Matrioshka Shells is missing). The star card's sphere line lists all of it. Fixed with it: the star card and the Dyson research hint now include the global science pace (SCI_RATE 0.75), which Y1 left out, so they no longer overstate science by a third. DysonTest: beam reaches 2 jumps both ways and not 7; science doubles; robots gain about 3B room and organics none; no Gate site without a sphere, one with it, none next door. Not checked: the flare shield through CivView (only Civ.shielded is tested; FlareTest still passes).

- Tests: a bright star out-earns a red dwarf; a robot collector ends a blackout; stages unlock at 4, 8 and 15 (and not without their tech); star lifting fills helium-3; dimming cuts an organic world's food but not a robot's; beamed power reaches 2–3 jumps and no further; the Gate refuses without a sphere; a scorched sphere starts a robot blackout; save round trip and co-op sync for each new field.

### Phase O: moon engines (decided 2026-12-16, before Phase E; the war side is still open)
Today's Orbital Tugs (Step 5d) are a weapon in a menu: pay, pick raise, throw free or drop, and the moon is pushed by thrust in the live physics. That has three problems. The physics only runs in the system on screen, so a push that takes months can't happen while you're elsewhere, offline, or on an MMO server (which works out orbits from formulas). It never touches materials, construction sites or supply lines. And as a weapon it is only a bigger, slower bombardment. GEN 16 gave giants families of 2-6 moons, so moons are now worth building a mechanic on. Fix: replace the tug with **moon engines**, a construction project on the moon that moves it slowly, by rule, for peace first and war second.

**How an engine works**
- **A construction site on the moon** (Sites): a mass driver that throws the moon's own rock to push it. Materials are delivered over supply lines like any megaproject; a bigger moon needs a bigger engine and more time. It produces some ore as it throws rock, so moving a moon and mining it go together.
- **Moved by rule, not by thrust.** Each day the engine changes the moon's orbit by a set amount (its distance, then its shape), worked out from the orbit's numbers. This runs off screen, while you're offline and on a server; the live physics only shows the result when the system is on screen, and snaps to it if they drift apart.
- **The engine is a structure** on the moon, with a state everyone can see: where the moon is heading, how fast, and how many days are left. It can be attacked, and another civ can build its own engine on the same moon to push against yours: net thrust decides.
- **Seen and predicted.** The system view draws the moon's future path and where it will be in N days; the galaxy map marks moons under way.

**Peaceful uses (first, and allowed under Pacifism)**
- **Warm an icy moon:** move it closer to its giant; tidal heating melts a subsurface ocean and the moon becomes living space for aquatic peoples. This ties moon engines to the game's main scarce resource.
- **Capture a moon or asteroid** into orbit round your own world: a mine on your doorstep with no supply line, or a new colony site.
- **Guard moons:** park a moon in an orbit where it catches incoming bombardment slugs.
- **Moons as trade:** move a moon to a neighbour's giant as part of a deal, or lease it.
- **Moon habitats and tidal heating without moving** are the cheap first step: a giant's inner moons can already be warm enough to settle.

**War: a new concept, not today's tug**
The war side changes the idea of war in this game: a moon is a slow, visible, long-range strike rather than an instant one, and the threat matters as much as the hit. Not yet decided; to settle before O3.
- **Dropping a moon on its own planet:** months of thrust, seen by everyone. The world below gets an alert, the predicted path and a countdown; it can evacuate, counter-push, attack the engine or rally its neighbours.
- **Launching a moon at another system:** the engine throws the moon free of its planet and its star, aimed at a star a few jumps away. It becomes a rogue world on the galaxy map (SimView.Rogue, which already drifts between stars and rolls its arrival the same on every phone), on a journey of years. When it arrives it is captured, slingshots through and shakes the orbits, hits a world, or passes through, as rogue worlds do today; the launcher's aim decides the odds, not the outcome. On the way it can be tracked, deflected by the target's own engines, or broken up by bombardment into a debris stream that hits weaker and spreads out.
- **Threat as leverage:** aiming a moon (at its planet or at another system) and making a demand is a diplomatic act: holding the threat costs reputation every day, carrying it out on people is an atrocity (Arms.atrocity), and backing down costs face.
- **Rules carried over from Step 5d:** a strike on people needs a war with them; Pacifism forbids aiming at people; co-op host only. Whether rivals use moon engines against you is part of the open war design.

**In the MMO (Phase E)**
- Slow by design, so offline players are protected: a drop or an interstellar launch takes long enough to log in, and a civ with engine tech can counter-push automatically, the way automatic requests answer other crises.
- Big moons need more engines than one civ can easily build: guilds move them together, and thrust adds up.
- A giant's moons become territory worth holding or a treaty.
- Server rules: aiming at an inhabited world only during a declared war; an atrocity brings sanctions across the galaxy.
- A seasonal ranking for engineering, alongside trade and cooperation.

**Build order** (each a working, tested build; bump SAVE_TAG and PROTO when the save or co-op format changes)
1. **O1:** moon habitats and tidal heating for moons that already orbit close to a giant (no moving yet).
2. **O2:** the moon engine as a construction site; orbit changes by rule, on and off screen; raise, lower toward its giant (warming) and capture. Replaces the tug's raise mode.
3. **O3:** war design settled; slow drops with counter-pushing, attacks on the engine and the countdown. Replaces the tug's drop mode.
4. **O4:** launching a moon at another system as a rogue world, with tracking, deflection and break-up. Replaces the tug's throw-free mode; Orbital Tugs is retired.
5. **O5:** guild engines for Phase E. Threats as diplomacy move to Phase R (R5).
- Tests: an engine moves a moon by the same amount on screen and off; a warmed moon gains living space; a capture holds; net thrust from two civs decides; a drop gives the warning, the path and the countdown; a launched moon travels as a rogue and arrives by the existing rules; offline catch-up gives the same result as watching.

### Phase P: pacing the mid game (decided 2026-12-17, before Phase E)
**Baseline (PaceTest, 3 galaxies, 2026-12-17).** The scripted player reaches the Gate on day 7017-7479 (2.1 h at 1x, 31 min at 4x). Median day each age starts: Orbital 21, Interplanetary 535, Interstellar 2054, Ascendant 4460. Ages last about 21, 500, 1500, 2400 and 3000 days. The longest stretch with nothing to do is 66-119 days in the Orbital Age, 272-362 in the Interplanetary (up to 91 s at 4x), 91-178 in the Interstellar and 131-207 in the Ascendant, where there is one decision every 29-31 days.

**Where the time goes.**
- *Waiting for the Jump Drive (about days 540-1340).* The bot launches nothing new for about 800 days after the Interplanetary Age starts. It is research time, not science: Civ.researchDays gives fixed work-days divided by research speed (at most ×2, Civ.MAX_RSPEED), and the chain is Reusable Boosters 150 → Nuclear Thermal Rockets 480 → Jump Drive 720 work-days, one after another. A trial with 4 labs built by day 260 (instead of 1 until day 1500) changed no age or Gate day at all.
- *No goals after about day 1650.* The last goals met are "Hold colonies in 4 star systems" and "Reach a population of 10 billion" (days 1351-1651). Nothing points the player anywhere for the last 75-80% of the game.
- *The Ascendant Age is a research wait.* Its techs take 1440-2880 work-days and the Gate 3600 (Civ.GATE_DAYS), with research speed already near its ×2 limit.

**What the bot leaves out** (PaceRunner): it follows the Recommended path and keeps every slot full, so no player beats its age days, and most will be slower. It doesn't fly (launches land after 6/12/30 days), and rivals, flares and star events are off. It never builds Dyson collectors, Star Bases, hazard rigs, Ring Habitats, harvesters, dockyards, ships or warships, and never uses doctrines or sells goods. Its "longest wait" overstates the gaps for a busy player, but nothing points a player at those things and none of them brings the next age closer.

**Targets** (PaceTest guards them once P5 is in):
- No wait longer than about 120 days in any age.
- At least 3 goals in every age from the Orbital Age on, the last met within about 300 days of the Gate.
- The Gate by about day 4500-5000 (about 20 minutes at 4x), and no age longer than about 1200 days.

**Build order.**
0. **P0: the single-player clock.** In standard single player only (co-op keeps the listed days), match research time to what there is to do: Interplanetary research days ×0.75, Interstellar and Ascendant ×0.5, the Gate half (and the Jump Drive road trimmed, see P2). Research and construction-site days become ruleset settings (Civ.researchPace, Civ.sitePace) so an MMO season can run slower.
1. **P1: a goal chain for every age.** 4-6 goals each for the Interplanetary, Interstellar and Ascendant Ages, each one unlocking or pointing at something: a Dyson stage (Phase Y), a Star Base, a charted hazard star, a first moon engine (Phase O), a first steady supply line, a Ring Habitat, 20 and 40 billion. Goals show the next one, as the early ones do. Cheapest change with the biggest effect.
2. **P2: shorten the road to the Jump Drive.** Trim the serial chain (NTR and the Jump Drive's own 720 days) so it lands nearer day 800-900, or let it start in parallel (Jump Drive needs Ion Drives only, NTR becomes a range upgrade). Add one earlier step outward to fill what's left: a probe to the nearest star that comes back with a target world and a goal.
3. **P3: active play shortens the ages.** Each goal met cuts the research days still left on techs of the current age, say 5% each up to 30%, so busy players move faster and waiting is no longer the only road. It must cut days, not science, or it changes nothing (see the lab trial).
4. **P4: rework the Ascendant wait.** Either the research speed limit rises in the last age, or the Gate becomes a built megaproject in stages (like the Dyson sphere) with its research days cut to match, so the last age is building and defending, not watching a bar.
5. **P5: a pacing director and the bot's update.** If nothing has happened for about 120 days, bring something forward: an event, a merchant, a rival contact, a discovery (inside the Event pacing rules below). Teach PaceRunner the mid-game builds (Dyson collectors, a Star Base, a dockyard and ships, hazard rigs) so "decisions" counts what a real player can do, and make the targets above assertions.
6. **Later, if gaps are left:** a "skip to the next thing to do" button that speeds up until something needs you.

**P0 done (no save or protocol change, 2026-12-17).** Standard single player only: Civ.soloDays shortens the listed Civ.researchDays, and Civ.soloClock (set by CivView every tick, off while a co-op session is on, on host and joiner alike) picks it. Co-op keeps the listed days, so co-op is unchanged and PROTO stays 73. In single player Interplanetary techs take IP_DAYS 0.75 of their listed days (270-540), Interstellar and Ascendant LATE_DAYS 0.5 (360-720, 720-1440), and the Gate 1800 work-days (3600 listed). The Jump Drive road is SOLO_NTR 225 and SOLO_JUMP 360 (480 and 720 listed), so it lands on day 877-929 (was 1266-1341) without changing the tree. Civ.researchPace and Civ.sitePace multiply research and site days (1 here; not saved until a ruleset sets them). Shortening the clock showed a trap: Recommended kept suggesting Ascendant buffs at 200-650 exotics while the Gate waited for its 4000, and one pace galaxy (Riargan) spent 14,750 exotics on buffs and reached the Gate on day 9421. Civ.recommendBuffs now leaves out a buff that would leave too few exotics for the main road's next step; Riargan spent 1170 on buffs instead (this fix applies in every mode). PaceTest (3 galaxies): Interplanetary 504-536, Interstellar 1434-1566, Ascendant 2583-2845, Gate 4090 / 4367 / 5616 (median 18 min at 4x, was 31). Longest waits: Interplanetary 98-158 days (was 272-362), Interstellar 83-159, Ascendant 88-125. Riargan's Ascendant Age still takes 2791 days: it has 9 systems and few exotic worlds, so exotics, not research, set its pace; P5's bot (hazard rigs, the big exotics source) should show whether a player there is stuck or only the bot. ClockTest: single player's research-day bands and Jump Drive road, co-op keeping the listed days, a slower researchPace, and buffs that leave the Gate its exotics. Still to check (with P5, rivals on): rivals advance on their own clock (Rivals.java, 0.0008 an age a day scaled by population), not research days, so against a faster player they are now relatively behind; they may need the same 0.75/0.5 speed-up.

**Tests.** PaceTest: days per age, longest wait and goals per age against the targets, at 3 seeds (and 10 before the phase ends). GoalTest: every new goal can be met and is suggested in its age only. The Jump Drive lands by about day 900 at the bot's pace. A goal met cuts the right research days and no more than the cap. Save and co-op versions bump if goals or research state change format.

### Phase R: leverage and demands (decided 2026-12-19, after Phase P, before Phase E)
**Why.** Player feedback: being pressured by other people into doing what they want could be this game's selling point, the thing that makes it a great 4X rather than a good mash-up. Civ VI's demands are shallow: a yes or no for a mood change, used to bully for short-term gain. Here, rivals, pirates and your own people should want things for reasons, back them with something they can really do, and remember how you answered. Pressure is also what the mid game lacks (Phase P): something to handle between projects that grows out of the systems already built (supply shortages, gates, migrants, pirates, reputation, doctrines, moons), not more tech.

**What exists.** Rivals already have a nature (Rival.base) and an attitude that drifts toward a target (Diplomacy.target), they make offers (trade, cohabitation, migrants, rent, passage, favours, buying passage) and an ignored offer costs a little attitude. They react to borders, gates in their way and your Dyson swarms. Pirates are real bases and raiders (C4), but they can only be fought. None of it is pressure: nothing is backed by a threat and nothing is remembered.

**Principles** (every demand meets all five)
1. **A real reason.** A demand comes from the asker's own state: a rival short of water (RivalSupply), cut off by your gate (Chokes), crowded (Diplomacy.crowded), scared of your swarm or fleet; a pirate base that wants its hoard; a faction of your own people that is going without. The card says why, and the player can check it on the map.
2. **Real leverage.** The asker names what they'll do if refused and can actually do it: embargo, close their gates, stop the migrants or send them home, raid a named line, back a rival in a war, strike or slow a world, aim a moon. A demand with nothing behind it isn't made.
3. **Memory.** Each asker keeps a short record of you: gave in, haggled, refused, called a bluff, broke a promise. Giving in makes the next demand likelier and bigger; refusing a bluff that isn't carried out makes them (and everyone who saw it) ask less. Carrying out a threat costs the asker too, so a weak asker often won't.
4. **More than yes or no.** Accept; haggle (a smaller share, or something else of theirs in return); stall (buy time at a price); counter-demand; turn to a third party (an ally, a pact, the pirates); refuse. Each shows what it costs and what they'll likely do before you choose (Phase U "before and after").
5. **Several at once.** The interest comes from juggling: the rival who wants water, the pirates who want a toll on that same line, the miners who want it protected. One answer can settle two demands or start a third.

**Who presses you**
- **Rivals:** resources at a price you don't like, passage through your gates, a world or a system's mining rights, taking in or sending back migrants, stopping a project near them (a Dyson frame, a moon engine), joining or staying out of a war. Their nature shapes how they ask: proud peoples threaten, traders bargain, the weak ask for protection and offer something for it.
- **Pirates:** protection money for a line or system (paid, the raiders leave it alone for a term, and the base grows richer); bribes; hire them against a rival's lines; let a base stand in exchange for a cut of its hoard; pirate havens that a rival protects (C4's "not done yet" items move here).
- **Your own people** (from IDEAS: factions with demands, building on unrest): factions by world and by job (miners, colonists, a species living with others, the homeworld) that want a line protected, a dome built, a war ended or started, a doctrine kept. Ignored, they go slow, then strike, then (far colonies) talk about independence, each stage slow and announced (Event pacing rules).
- **Moon threats** (Phase O's O5 moves here): aiming a moon and naming a demand is the strongest leverage there is, held at a daily reputation cost, as written in Phase O.

**With the lanes, transports and rivals proposal** (IDEAS.md, "Pace, lanes, armed transports and three winning arms", 2026-12-19; not decided yet). If jumps become slow (about 180 days uncharted, 120 charted, 30 relayed), distance becomes part of leverage, and Phase R should be built to work with or without it:
- **A threat must be deliverable.** An asker only threatens what its ships or lines can reach before the deadline, so a far rival bargains while a neighbour threatens. Deadlines are at least the asker's travel time, never less than the 60-day floor.
- **Relays and lanes as leverage:** a toll on your relays, a demand to cut or share a relay, a threat to cut theirs in war, a claim on a chokepoint or a unique system (a notable star, a wormhole, a good Dyson star).
- **Privateers:** a rival that's refused can raid your freighters through pirates or its own privateers, which is the reason to arm transports in that proposal. Armed freighters and convoys answer the threat without giving in.
- **Rivals racing for the same win:** demands follow the race (stop your Dyson frame, stay out of the core, sell the exotics the Gate needs).

**Leaders** (from IDEAS: leaders with traits). Each rival is led by someone with 1-2 traits (proud, greedy, cautious, vengeful, honest, bluffer) that change when leaders change (on a war lost, a famine, an age). Traits decide how often they ask, how far they push and whether they carry out a threat, so reading the leader is part of answering. You learn traits by dealing with them (and later by espionage).

**Pacing.** Demands follow the Event pacing rules: a deadline of at least about 60 days at 4x, consequences in slow stages, at most one or two open at a time early on, more in the late game. Phase P5's pacing director can bring one forward in a quiet stretch. Doing nothing gives a known, acceptable result (the threat's first stage), never a sudden loss.

**MMO (Phase E).** Players make demands of each other with the same card, leverage and memory; server rules cap what can be threatened against offline players. A galaxy-wide record (who gives in, who bluffs) makes reputation matter between real players.

**Build order** (each a working, tested build; bump SAVE_TAG and PROTO when the save or co-op format changes)
1. **R1: the demand card and memory.** One Demand type (who, what, why, the threat, the deadline, the answers with their costs), a Demands panel under Diplomacy and in the alerts tray, and each rival's record of your answers. First demands from rivals' real shortages and blocked passage, backed by embargo and closed gates.
2. **R2: leaders and traits.** Traits drive how often and how hard they press and whether they carry out a threat; leaders change; the rival page shows what you know of them.
3. **R3: pirates you can deal with.** Protection money, bribes, hiring raiders, havens.
4. **R4: your own factions.** Factions by world and job, their demands, and the slow stages of ignoring them (go slow, strike, independence talk for far colonies).
5. **R5: big threats.** Rivals backing each other's demands, demands about wars, and moon threats (Phase O's O5, after O4).
- Tests: every demand names a reason that is true in the state; a threat that's carried out does what it said; giving in raises the next demand and calling a bluff lowers it, for that asker and for others who saw it; deadlines and stages follow the Event pacing rules at every speed; doing nothing never loses more than the first stage; PaceTest shows demands filling quiet stretches without raising the longest wait.

**R1 done (SAVE_TAG civ27, PROTO 75, 2026-12-19).** Demands.java (plain Java), run from Diplomacy.daily on its own dice so proposals roll as before; the state lives on Civ.Rival (dKind, dSys, dBody, dAmt, dDays, dIn, dStalled, dHaggled, dSeq and the record mGave, mHaggled, mCarried, mCalled), saved as one "rdemand" line per met rival (Coop.keyOf: one per rival), and reaches a co-op guest in the host's snapshot. Three kinds, each from a reason you can check: **Open your gates** (your closed gate cuts their worlds off, Diplomacy.hurtBy), **Supply a world** (one of their worlds away from the capital has had no supply for RivalSupply.STALL, 90 days) and **Take our people** (their worlds are full, you have room, and they're cooler than +5, so they demand instead of asking; a warmer people still proposes migrants politely, and never both at once). The threat for all three is an embargo for a year (EMBARGO 360): their worlds close to your ships (War.closedLanes) and trade with them stops. Deadline 90 days (DEADLINE); a reason that goes away drops the demand without counting as an answer; war ends it; no new demand while they embargo you, during a truce, or past the limit (one open at a time until the Interstellar Age, then two). Answers: **Give in** (passage free for a year, the supplies, or their people settle on the world they named), **Haggle** once (haggleChance 0.35 + 0.1 a bluff you called − 0.1 a time you gave in + attitude/200: half the supplies or people, or they pay 40-160 credits for passage; failing annoys them), **Stall** once (60 days for 60 credits and a point of reputation), **Refuse** (carryChance 0.45, +0.2 for a people bigger than yours, −0.2 for one under half, ±0.15 for attitude, ±0.1 per threat carried out or bluff called; carried out: the embargo; backed down: a bluff called). A deadline passed is a refusal. Memory: Demands.press (how often they ask) is 1 + 0.4 a time you gave in + 0.15 a lesser deal − 0.3 a bluff called, plus a third of the same from every other civilization's record (they all hear), from 0.3 to 2.5; Demands.size (how much) grows 25% a time you gave in, to double. Screens: the Diplomacy list row says "Demand: … · N days" in red with Answer; the rival's page has a demand card, kept short on purpose (chosen with the user): what they want with the days left in a pill (amber, red in the last 30), the reason in one line (Demands.reason), the threat in one line, four plain buttons (Give in, which reads Accept once a haggle won a lesser deal, Haggle, Stall, Refuse; greyed when they can't be used) each with its cost or odds in a few words underneath (Demands.answerShort: "Free passage", "45% they pay", "+60 d · 60 cr", "55% risk"), and your record with them as a footer (Demands.recordShort: "Gave in once · 1 bluff called"); the full sentences (Demands.text, answerText, record) stay for tap-and-hold and the page when no demand waits; "What they want" names the demand; the alerts tray has it (red in the last 30 days); news when one is made, dropped, or carried out. DemandTest (13: reasons, give, haggle, stall, refuse both ways, deadline, a reason gone, the limit, war, save, the co-op key, the room demand), DemandScreenTest (a closed gate brings a passage demand; the list, the card, a haggle and giving in from the card; shots demand_list, demand_card, demand_haggled, demand_answered). Measured over 4000 days in 3 galaxies with rivals met and the player doing nothing: no demands in two (nothing gave them a reason), 7 in the third if you always give in and 5 if you always refuse (first on day 1060). Demands come from friction the player creates (gates, borders, swarms, crowding), so R2's traits and the lanes proposal are what make them common.

**Open decisions.** Whether rivals press each other (and you can take sides) from R1 or only from R5; how many demands can be open at once by age; whether factions replace or build on today's unrest; whether R1 waits for the lane times (above) or goes first and scales its deadlines when they change.

### Phase E: the MMO
- Protect offline players: sieges on construction sites and colonies take time, and defences hold for a set period.
- Server-checked manual flights (Steps 6–8 notes already say launches aren't verified yet); daily cap on the reward.
- Market valve: in single player a spaceport can buy tier-3 materials from passing traders at a steep, capped price while traders are on. In MMO galaxies it's emergency-only, priced from what's scarce galaxy-wide, or off.
- Bombardment pollutes: a garden world can be ruined without invading it.
- Pacing: nobody can pause a shared galaxy, so crises are notify-only there; automatic requests and slow failure stages carry the load.

---

### Event pacing rules (all events, all phases)
Top speed is 4 days a second, so a 40-day countdown is 10 real seconds.
1. **Every event is one of three kinds:**

| Kind | Examples | What the game does |
|---|---|---|
| News | Freighter lost, lucky find, seam running low, eruption | Log entry and toast. No speed change. |
| Warning | Dry outpost under 60 days of fuel, risky route, rival massing ships | Banner and star-card marker, well before any crisis. No speed change. |
| Crisis | World stranded, war declared, megaproject attacked, supernova or collision warning | Drops to 1 day a second (or pauses), banner with one-tap actions. |

2. **Prepare, don't react in seconds.** Automatic requests respond to crises at once; a player who does nothing usually gets an acceptable result. Acting improves it.
3. **One-tap actions** in the crisis banner (rush, divert, fly it yourself).
4. **Failure comes in slow, reversible stages,** announced one at a time, well over 100 days in total.
5. **Settings** per kind: pause, slow down or notify. Co-op: the host's setting applies to both players. MMO: notify only.
6. **Test:** after any crisis alert, at least about 60 real seconds pass before anything is lost, at every speed.


## Step 5l: Believable scale, the simple menu, and logistics
Agreed 2026-12-11. Order: **S (scale) → M (menu) → L (dockyards, ships, belts, convoys)**. The rest of Phase A (A3–A6) slots in between where it fits. L reworks Phases C and D above rather than adding a second delivery system.

### Why scale first
Every later system (capture zones, launch dv, mining yields, fuel per trip, convoy timing) is tuned on top of body sizes and distances. Rescaling later would mean tuning twice.

### Scale survey (SizesTest, 3 systems, before S)
| | Real | Before S |
|---|---|---|
| Star radius ÷ rocky planet radius | 109 (Sun/Earth) | 17–20 |
| Gas giant ÷ rocky (mass, radius) | 318×, 11× (Jupiter) | gas giants 3–6 masses, same size as rocky worlds |
| Moon radius ÷ planet radius | 0.27 | 0.13–0.17 (fine for small moons) |
| Moon orbit in planet radii | 60 | 1.5–4 |
| Planet orbit ÷ star radius | 215 | 9–14 |

### Phase S: believable scale
True scale isn't playable (planets under a pixel, the star covering the inner orbits). **Believable scale:** size ratios right wherever bodies are seen side by side; distances stay compressed.
**S1. Bodies.**
- Gas giants 50–300× a rocky world's mass, 4–11× its radius (low density). Ice giants about 15× mass, 4× radius.
- Stars about 50× a rocky world's radius (from about 18). Orbits move out about 1.6× to make room; star mass rises with the distance cubed so a year lasts about as long as before (game pacing unchanged).
- Moons orbit at 6–15 planet radii (inside the Hill sphere). Gas giants get the big moon families.
- Ships stay icons; stations and rings draw to scale only when zoomed in close.
**S1 done (GEN 10, SAVE_TAG civ12, PROTO 37).** Radius factors live in Body: STAR_K 1.5 (was 0.9), GAS_K 1.5, ICE_K 1.2, MOON_K 1.1 (light, icy moons: about a third of a rocky world across, was an eighth), rocky 0.5. Gas giants weigh (0.003–0.006)×star (cap 120), ice giants (0.0008–0.0016)×star (5–30). Moons start 3 planet radii out, at most 0.4 Hill. Orbits were kept where they were instead of moving out: the inner bound still uses the old star size (Galaxy.genStarRadius), so the closest planet sits 2.8–8 star radii out. Result (SizesTest, 4 systems): star ÷ rocky 26–50, giant ÷ rocky 3–8, all moons bound after 120 days. The sandbox Solar System's moons moved out to match. Super-Earths: about one rocky or living world in six weighs 9–18 (r 1.0–1.3); homeworlds may reach mass 9 (r 1.04), since a heavier home costs a 2-dv station more to leave. Binary pairs keep at least 1.6× their touching distance (Galaxy.binaryGap) so the bigger stars never merge at the start.
**S2. Re-tune what depended on the old scale.** Capture zones and the Assist lock solver; launch dv and the orbit-snap band; mining yields tied to a world's class, not raw mass (or gas giants flood the economy); population caps; collisions and moon formation; zoom limits; tutorial camera; about 20 tests. Bump GEN, SAVE_TAG and PROTO.
**S3. Tests.** SizesTest asserts the ratios above. Transfer, snap, aim, tutorial and balance tests pass on the new scale; the pacing test's age times stay within 20% of the baseline.

### Phase M: the simple menu (proposed; waiting for approval)
- Top bar: Galaxy and Menu only (Guide moves into Menu; Goals already opens from the goal row).
- Tabs: Launch, Research, Colonies, Economy (Market inside Economy; the resource bar also opens it).
- Time row: Pause · ‹ speed › · Follow · Home, icons only except the speed.
- Launch: muted cost under the craft name; "From" and "To"; a Free | Assist switch; the aim card has 2 lines (tips only in the first launches).
- Rates drop "/d" (the Economy page says "per day" once).

### Phase L: dockyards, ships, belts and convoys
**L1. Dockyards.** Built on or above any world you hold. On the surface: cheap to build, but each launch pays to climb out of the gravity well. In orbit: costs titanium, launches are cheap. (Built as proposed.) Levels 1–5 set how many ships can be in flight at once (about 2, 4, 7, 11, 16) and unlock bigger hulls. The existing Orbital Shipyard tech becomes the orbital dockyard.
**L2. Ships.** Freighters (bulk), tankers (fuel), miners (belts), escorts and warships. Ships burn fuel every trip, scaled by mass and distance (Phase D drives apply). Orbiters (stations, satellites, rigs) pay once at launch and then cost almost nothing.
**L1–L2 done (Logistics.java).** Dockyards need the Jump Drive and a spaceport on the world; levels 1–5 keep 2/4/7/11/16 ships in flight (all dockyards add up). Surface: 80 cr, 120 structurals (×1.8 per level); each departure pays 8 fuel × hull × cbrt(world mass ÷ 4) to climb out. Orbital: Orbital Shipyard plus a station overhead, 140 cr, 200 structurals and titanium; departures pay no climb. Ships: Freighter (60 cr, 90 struct, 20 volat; earns 2 cr per day of a run; a running route links the far system into the network) and Tanker (hauls up to 160 fuel per run from your Gas Harvesters in systems the network doesn't reach). Every run burns 2 × jumps × 6 × hull fuel (a run inside one system counts as half a jump), so a freighter's 5 runs burn about 2.5× a station's whole launch. Ships waiting show why (berth, fuel, closed lanes). Body card: Dockyard / Orbital dock / Lv buttons. Colonies tab: "Dockyards and ships" (build, route, scrap). Escorts and warships join with convoys (L4) and supply (L5); miners with belts (L3). LogisticsTest covers caps, upgrade, fuel vs orbiters, orbital vs surface, freighter links, tanker haul, no-fuel wait and save.
**L3. Asteroid belts.** Generated in many systems between the rocky worlds and the gas giants. Miner ships work them for metals and some rare metals: slow, but they never run out. They become the mid-game source of titanium and rare metals (works with Phase B). Belts are also a route hazard (C4).
**L3 done (Galaxy.addBelt, Logistics miners).** About a third of systems with planets have a belt (GEN 11). Usually it sits in a wide gap (outer orbit at least 1.7× the inner) between a rocky world and the next giant (75%); a few lie past a last rocky world (35%). Each belt has 30–60 rocks and a richness of 0.6–1.4. It is drawn from its own random stream, so the planets are unchanged. Notable systems keep their own belts, and get an ordinary one only if they have none. The galaxy card says "asteroid belt". Miner (80 cr, 100 struct, 25 volat; iron and titanium to build; hull 1.2) needs Asteroid Tracking plus a dockyard. It flies to an explored belt up to 3 jumps away, works it 6 days and brings home, per mining day × richness × the structurals bonus: 8 structurals, 6 iron, 2 titanium, 2 silicates and 0.3 rare metals, into its home system's stockpile. A miner 2 jumps out gives about 0.2 titanium a day, more than the home trickle of 0.16; a belt at home gives several times that. LogisticsTest covers belt frequency, the tech gate, explored-only targets, the mining stop, three runs' haul, and a shot of the belt. Still open: belts as a route hazard (C4); rivals' miners (with L5).
**L4. Convoys.** 3 or more ships on the same route within a short window merge into one convoy (automatic by default; whether the player can form them by hand is open). A convoy shares one timetable, flies as a formation, and route events cost it less per ship. Escorts protect the whole convoy.
**L4 done (Logistics: convoys, hold, escorts, route hazards).** Ships on one route that leave within 2 days fly as one group: a later ship catches up, and the group keeps the timetable of its slowest ship. 3 or more make a convoy. Hold, a per-ship toggle in the fleet list, keeps a ship docked until 3 ships on its route are ready, then they all leave together. Escort (90 cr, 120 struct, 30 volat; iron and titanium) needs Warships. It is offered the routes your other ships from its system fly. Hazards are rolled at the end of every leg:
- a belt strike: 4% per belt crossed. Out: the ship limps home 3 days late. Home: its hold is lost, and a freighter earns half.
- a raid, only at war: 15% per system on the route that holds an enemy colony. The ship is lost.
Each ship's chance is ×0.5 in a convoy, ×0.6 per escort against raids and ×0.8 per escort against belts, never below 10% of the base. Escorts are never struck by rocks. The route toast shows how many ships come back alone vs in a convoy with 2 escorts (72% vs 95% for one enemy system). The galaxy map draws a convoy side by side, escorts in red; the fleet list says "convoy of 4 (1 escort)" and counts ships lost. LogisticsTest: hold waits for 3, they leave together, a late ship joins, escort gate, escort joins, risk per ship, and a 400-day war run (convoy about 6% lost vs lone about 30%); save keeps hold and convoy. Still open: rivals raiding without a full war, and hand-formed convoys beyond Hold.
**Home moons kept safe (with L4).** Belt rocks keep a strict 6-Hill-radius margin from any rocky world that has moons, and generated belts start beyond it (GEN 12). Elsewhere rocks still prefer to stay out of a world's feeding zone (3.5 Hill radii) but are placed anyway, so hand-made hazard and notable belts keep their rocks. Before this, rocks from a belt next to the homeworld were sometimes flung into it and knocked its moons off (SisterTest failed in about 1 system in 10). The world just outside home is also kept at least 8 mutual Hill radii away (Galaxy.spaceFrom). Belts are generated before the homeworld and its sister are placed, so after placing them CivView refits the system's belts (Galaxy.refitBelts): each keeps its widest stretch clear of every world, or is dropped. The civ's homeworld always gets the strict margin, because its moons are added only after the scene loads.
**Moons in hand-made systems fixed (with L4).** S1 made giants bigger but the hand-written moon distances of notables, hazard stars, specials and Sol were never moved, so many moons spawned inside their planet or its Roche limit and died at once. A system sweep (SystemSweep, not in the suite: 1705 systems in 5 galaxies) found 210 broken systems in the L3 build. Moons are now placed by SimView.moonDists: clear of the surface and Roche limit, inside 0.4 Hill radii of the planet's closest approach to its star, neighbours at least 18% apart. Tides now see a moon's physical size (Body.physR), not its drawn size. After the fix about 12–26 of 1705 systems still lose a moon in 200 time units (mostly magnetar hazard worlds, Moon Swarms, a few notables), and NotableCheck has 7 of 300.
**Moons that don't fit are left out (GEN 13).** Moons now need a step outward to the next one of at least 18% and 4 mutual Hill radii (SimView.moonStep), so heavy moons spread further apart. When a world has no room for all its moons inside 0.4 Hill radii, its smallest ordinary moons are dropped (Galaxy.fitMoons, at generation and again after CivView moves the home worlds); special moons always stay. Spread moons stop at about 0.34 Hill radii. Hand-made fixes: notable worlds with moons move outward (up to 3×) until their moons fit; no notable world starts inside its star's tidal limit (Hotfoot); Doublet's captured twin is a quarter of its world (was 35%) and its world moves out until the twin fits; the Moon Swarm giant sits at 6× the habitable distance (was 3.5×); Sol's giants moved out (Jupiter 420, Saturn 660, Uranus 920, Neptune 1180) so all four Galilean moons fit; the Twin-Sun Waltz suns sit further from the hole (600 and 1500) and their worlds clear of the suns' surfaces. Sweep: 1705 systems, 0 losing a moon (was 17); NotableCheck 3 of 300, different ones each run (chance encounters, comets). Moons are packed from where they were written first (a home moon placed by CivView stays put) and only squeezed to the surface margin when that doesn't fit; SisterTest 0 of 24.
**Giants get moon families (GEN 16, PROTO 73, 2026-12-16).** Screenshots of starting systems showed giants nearly bare: 46% had no moon and 31% one, because generation spaced moons 1.5-1.8x apart from a few radii out and stopped at 0.4 Hill. Now gas giants are written with 2-6 moons and ice giants 1-4, 1.25-1.45x apart and without the stop, and fitMoons keeps what fits (dropping the smallest). Round a giant, moons step at least 1.3x outward (SimView.moonStep; 1.18 elsewhere): packed at 1.18, a full family lost a moon in about 11 of 1705 systems in SystemSweep. Giants also keep their moons inside 0.36 Hill (a lone moon at 0.34; 0.4 elsewhere): moons parked at 0.39-0.40 were swung about by the star and lost in 2 systems. Moon names go to VIII. For every world, a moon starts at least 2 planet radii out and, round a ringed world, past the rings (drawn to 2.35) by its own width (SimView.moonNeed; the data's fitMoons sees rings too). A moon is drawn at least 0.15 of its planet across (SimView.MOON_MIN, moonFloor: its saved k; tides still see its matter through Body.physR), so a giant's moons, 0.03-0.07 of it, no longer read as background stars. Home moons were already larger and are unchanged. Saved galaxies keep their GEN; the 2-radius, spacing and size rules also apply when an older galaxy's system loads. Result: giants with no moon 47% → 27% (ice giants 50% → 30%), up to 6 moons round gas giants; SystemSweep 0 of 1705 systems lose a moon; SisterTest 0 of 24 home moons lost.

**Merchants always reach you.** Merchants could start on a hazard star, which sits off the lanes, and never leave: in one pace galaxy all four did, no merchant ever landed, and the game stuck in the Interstellar Age with 30 exotics (the Ascendant Age costs 200). Now merchants start only on stars joined to home by lanes, one stranded off them (older saves) moves back, and after 300 days with no landing every merchant heads for your nearest system. Merchants also land at any settled colony with a spaceport, not only living, ocean and terran worlds, so domed and robotic colonies trade too. Pace test: all three galaxies reach the Gate (days 7061 to 10176), buying 18,000 to 20,000 exotics from 46 to 66 merchant visits (was 0 to 14,000). TraderTest checks the start, the stranded merchant and the drought.
**Crash report screen.** A crash is now recorded before the app closes (CrashReport, installed first thing in MainActivity). The next launch shows it on a plain Android screen with Copy report and Continue, so a phone-only crash can be sent to the developer. The desktop build leaves CrashReport out.
**L5. Peak logistics.** A war front that gets convoys at a steady rhythm earns a supply bonus to siege and defence. Supply-line status: thin → steady → overflowing. "Steady supply to a front" becomes a goal. Rivals use the same rules (C7).
**L5 done (Logistics: supply, PROTO 41).** In a war, a convoy (3 or more ships flying together, miners excepted) that reaches the front counts as one delivery. When you defend, the front is your world under siege; when you attack, it is your settled system nearest the enemy world (your ships can't land on theirs), and the news says when the front moves. Over the last 60 days: thin (fewer than 2 convoys, or none in 30 days), steady (2 or more: your side fights 20% harder at the front), overflowing (5 or more: 35%). The bonus multiplies your strength in War.day whether you attack or defend, and fades as deliveries age out. War status and the fleet list show the supply level and what to do about it. New goal 13 "Keep a war front steadily supplied" (Civ.G_SUPPLY): wartime only, so Civ.nextGoal never suggests it in peace. Saves keep deliveries ("supply" lines). SupplyTest: a lone ship isn't supply; one convoy is counted once and still thin; two make it steady and meet the goal; staggered convoys make it overflowing; a save keeps them; supply stops and it runs thin, then deliveries are forgotten; in peace the goal isn't suggested. Still open: rivals supplying their fronts (C7), and supply shown on the galaxy map.
**L6. Tests.** Dockyard level caps ships in flight; surface vs orbital launch cost; ships burn more fuel than orbiters on the same trip; belts yield and never run out; ships merge into a convoy at 3; convoy losses per ship lower than single ships; a steadily supplied front gets the bonus and loses it when supply stops.
**L6 done (tests only, no format change).** LogisticsRunner already covered surface vs orbital departures, ships vs orbiters' fuel, the Lv1 berth wait and convoy vs lone losses at war; SupplyTest covers the front bonus. Added: every dockyard level's cap (2/4/7/11/16) and two dockyards adding up; a miner run 15 times keeps the belt's richness and fills the same hold every visit (1.00, 6.0 each in the test galaxy); two ships leaving together fly as a pair with a lone ship's raid risk (15% a leg), and a third makes it a "convoy of 3" at half that. Phase L is complete.

### Open decisions
- Convoys: decided automatic plus Hold (L4 done).
- Phase M menu changes (proposed, not approved).
- Phase O war design: moons as slow, visible strikes and threats (drops, launches at other systems), before O3.
- Phase P: the Ascendant fix (higher research speed limit or a staged Gate), before P4. The Jump Drive road was trimmed by days in P0; whether NTR also becomes a range upgrade is still open.
- Phase R: rivals pressing each other from R1 or R5, demands open at once by age, factions on today's unrest, and the order against the lane-time proposal in IDEAS.md.
- Merchants heading for your worlds more often (currently 8% of hops; ask once the UI work is done).

## Steps 6–8: Multiplayer and servers
- The server runs the game. Phones send intents ("build farm", "launch probe") and the server decides outcomes.
  - `Civ.java` and `Galaxy.java` use only standard Java (`java.util`), so a server JVM can run them.
  - `CivView` and `SimView` are Android-only.
- Launch results need checking on the server, or launches need to be simplified in shared worlds.
- Each galaxy is one self-contained unit with its own save. Accounts, guilds and the server list live in a separate service, so guilds can span galaxies later.
- Use a versioned protocol. Simulate idle colonies lazily (catch up on elapsed time when needed) so one server can hold hundreds of players.
- Run seasons of 4–8 weeks, then reset with a winner screen.
- Start with one seasonal test galaxy for 8–20 players on the existing VM.
- If accounts are added, Google Play requires a privacy policy, the Data safety form and account deletion.

---

## Current infrastructure
- **Relay:** Go relay running on a Google Cloud e2-micro at 35.238.238.217, ports 47620 and 47621. The address is set as `SimView.DEFAULT_RELAY`.
  - Rotate the panel password; it was exposed in a screenshot.
  - Before release, reserve a static IP or set up a domain.
- **Relay source:** `relay-go/`, with setup guides `GOOGLE_CLOUD_SETUP.md` and `HOME_COMPUTER.md`.

## Small open items
- The five old tests once failing on stale assumptions (StarTest, PlayTest, SisterTest, SpecTest, ScopeTest) all pass,
  run together and in the full suite (2026-12-15, after Y4).
  ShuttleTest was stale (read the old shuts map; station shuttles are CivView.Ship in c.ships now): rewritten, passes.
  PlayTest was stale (drop buttons are target*NPAYLOAD+payload since the telescope base): fixed.
  ScopeTest hard-coded moon names from an older galaxy: now picks them from the home system.
  SpecTest assumed every galaxy has a Waltz (now one of six black-hole variants): it builds any missing unique system first.
  ScopeTest also tapped the old sound toggles (now volume sliders): it checks the sliders instead.
  SisterTest failed after BaseTest, which leaves CivView.sistersOn off: SisterTest now turns it on. CoopSyncTest is timing-sensitive (real-time threads) and can miss its 0.6 homeworld-gap limit under suite load; it passes alone.
  SisterTest now fails if a home moon is lost (it was 22 of 24 systems; 0 since the spacing fix).
  The test suite needs the repo's relay/ folder on the test classpath for RelayTest and CoopSyncTest.
- Composer names for the Special Thanks page
- `trader_lines.txt` content, if the user provides it
- Optional: make capture rings work only with aim assist on
- Older pending tasks: telescope bases on moons, more surface visuals, default song and sound effects with settings

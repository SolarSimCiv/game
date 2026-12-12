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
### Next
- Optionally draw builds from the world they're made at (local stockpiles) instead of one shared pool.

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
- Backlog: five old tests fail on stale assumptions (StarTest: no supernova news at index 0; PlayTest: no button 20003;
  SisterTest: no sister world found; SpecTest: no diamond world found; ScopeTest: dropBlock with a null target).
  Run each alone first: some may only fail after another test leaves a static switch off.
- Composer names for the Special Thanks page
- `trader_lines.txt` content, if the user provides it
- Optional: make capture rings work only with aim assist on
- Older pending tasks: telescope bases on moons, more surface visuals, default song and sound effects with settings

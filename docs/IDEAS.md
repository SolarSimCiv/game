# SolarSimCiv: Ideas and future design (beyond PLAN.md)

This is the brainstorm and design file. PLAN.md is the build order the coding session follows. Ideas move from here into PLAN.md once they are decided.

## Game modes (main menu)
| Mode | Status | Notes |
|---|---|---|
| **Sandbox** | Exists | Creative tools, no civ. Later: pick a species, spawn rival civs, trigger cosmic events by hand. Useful for players and for balance testing. |
| **Campaign** (single player) | Exists; steps 1–5 extend it | Player's speed control. Current tech tree. "Campaign" suggests a story: consider chapters or milestones, a galaxy mystery and an ending, plus a free-play option that keeps today's endless game (a "Custom Galaxy" setting or a separate menu entry). |
| **Multiplayer** | Co-op exists; step 6 adds more | Live sessions, co-op or competitive. Everyone starts together, so the current tech tree works. |
| **Living Galaxy** (working name) | New | Persistent seasonal servers. Alternatives: Persistent Galaxy, Open Galaxy, Frontier, Galaxy Online. |

All modes share one simulation (`Civ.java`, `Galaxy.java`). Living Galaxy is a ruleset on top of it, not a separate game.

## Goals by mode
- **Campaign:** the story is the path to the win condition. Chapters lead there: first colony, first contact, the galaxy mystery. The ending is the payoff.
- **Multiplayer:** choose win conditions per match, for example population, economy, cooperation score, mystery solved or the last civ standing. The match ends when one is met.
- **Living Galaxy:** no single win.
  - Season arcs: a galaxy-wide story unfolds week by week through cosmic events, and every player lives through it together.
  - Shared goals for the whole server or a guild, for example "build the gate before the supernova".
  - Rankings in several categories, a season finale and a winner screen.
  - Then a new season with the next chapter of the story.
- **Sandbox:** no goals.
- **Campaign follows Living Galaxy:** when a Living Galaxy season ends, its story arc is added to Campaign as a new chapter that can be played solo.
  - Campaign grows with every season. Players who missed a season can experience it, and returning players can relive it.
  - A Campaign chapter could reflect what happened in that season: which guild finished the gate, whether the supernova hit.
  - Show credits or notes from the real season ("Season 3: the Gate held").
  - Server-wide goals become solo versions. AI civs take the roles real players had, as allies or enemies. Example: an AI faction races you for the gate, or wants the supernova to destroy a rival. The player chooses whether to cooperate, compete or sabotage. A rival guild in the real season can become an AI enemy faction in the chapter.
  - Content updates arrive on a natural schedule. Each season's story gets written once and used twice.

## Justifying war
To declare war, you state a reason. Other civs judge it, and that decides how expensive the war is.
- **Reasons:**
  - **Strong:** they attacked you or an ally; they broke a treaty.
  - **Medium:** desperate overcrowding (zones full, famine); reclaiming a lost world.
  - **Weak:** none, just a land grab.
- **Each other civ reacts** based on the reason, its relationship with each side, and its species' values:
  - It supports, stays neutral, condemns, embargoes (stops trading), closes its hyperlanes and wormholes to your ships, or joins the defender.
  - Closed lanes stop your traders and force long detours. This uses the existing trader and hyperlane system.
- **A weak reason** brings a large reputation loss, likely embargoes and closed routes, and more war-weariness at home.
- **A strong reason** brings only a small penalty. Others may even help.
- **Support for a justified war:**
  - **Lighter forms:** open their lanes to your ships; give better trade prices; send aid (resources, food, energy).
  - **Stronger forms:** embargo the aggressor; lend defences or fleets; join as a full ally.
  - **What decides the level:** how strong your reason is, how much they like you, how much they fear or dislike the aggressor, and whether supporting you costs them much.
  - **Supporters can ask for something in return:** a share of the peace terms, a treaty, or a favour owed later.
  - **The war leader keeps reputation only if they fight fairly.** Going beyond the stated goal (taking more worlds than the reason covered) turns support into condemnation.
- **Preparation:** you can build a stronger case before declaring (gather evidence of treaty breaking, wait for diplomatic support). Your rivals can also see that war may be coming.
- **Peace:** a negotiated peace restores trade and routes over time. Reputation recovers slowly.
- **Living Galaxy:** guilds and players vote on their reaction. Server-wide embargoes are a powerful way to deal with bullies.

## Supply, storage and specialised worlds
**Exists today:** colonies connected to the network (a port or the home system) share one global pool of resources. Unconnected colonies keep a local stock (up to 300 per resource) and send it into the pool once connected. Credits and science are always global. A world can have both farms and mines, and mining causes no damage.

- **Storage:** resources exist only where they're stored, on planets and stations, never satellites. Each site has a capacity; stations can be upgraded into depots. The empire total is still shown, but a build can only use resources stored at or near its site.
- **Supply lines:** cargo ships carry resources between storage sites (reusing the trader and shuttle flights).
  - Standing routes are automatic ("20 food a day from A to B").
  - Closed lanes and war zones slow or block routes. Blockades become a weapon; hub stations become valuable.
- **Specialised worlds:** each world is either a farm world or a mining world, never both. Possible later specialties: research, industry, a haven for population. Changing specialty takes time and costs something.
- **Mining slowly ruins the biosphere:**
  - Each world has a biosphere health value. Mining lowers it slowly (months of game time), cutting food and living capacity. If it falls too far, the world becomes barren rock.
  - To robots, a barren mineral world is an improvement.
  - Recovery: stop mining and it heals slowly; ecology techs speed it up.
  - Conflict: mining a shared world angers the other species living there, which is a strong reason for war or for a "no mining" treaty.

## Terraforming as a skill
**Exists today:** the Terraforming Array (+60% population cap through an orbiter) and Climate Engineering (+10%). These are flat bonuses only.

- **Main purpose: an expensive way to make an uninhabitable world habitable for your species.** It's a major investment, not a routine upgrade.
  - **Cost:** large amounts of metal, energy, exotics and credits, delivered by supply ships over the whole project. It's slow: years of game time, in stages. The upkeep weighs on the economy while it runs.
  - **Risk:** stalling halfway (blockade, famine, war) wastes the progress so far. Cosmic events can damage a project.
  - **Payoff:** a whole new home world, which is worth it when space is desperately short. Price it so that most players do a few at most.
  - **Cheaper option for co-op and guilds:** share the cost of a joint project (a guild megaproject).
- **A Discoveries track:**
  1. Heal biospheres slowly.
  2. Shift terrain a few percent per project.
  3. Faster shifts and climate control.
  4. Revive barren worlds.
  5. Full world rebuild (a megaproject).
- **Changing zones:** flooding gives aquatics room; draining gives terrestrials room; stripping gives robots room. Projects are slow and need resources delivered by supply ships.
- **It answers space pressure peacefully.** On a shared world, terraforming without agreement is a strong reason for war; a joint terraforming treaty is a reason to cooperate.
- **Every mode uses it:** a Campaign goal (restore a ruined homeworld), multiplayer tension, Living Galaxy guild projects.

## More grand-strategy ideas (to choose from)
Best fits for the pillars are marked ★.
- ★ Factions within your population with demands, building on unrest. (Moved to PLAN.md Phase R, R4.)
- ★ Colony autonomy: neglected distant colonies can declare independence and become a new AI civ.
- Leaders and governments with traits that change over time. (Leaders with traits moved to PLAN.md Phase R, R2.)
- Federations or pacts with shared rules (a precursor to guilds).
- ★ A galactic assembly where civs or players vote on rules for everyone.
- Vassals and protectorates as an alternative to conquest.
- Light espionage: scouts and sensors reveal rivals' plans.
- Borders and influence; peaceful border agreements.
- ★ Chokepoints: hold key lanes or wormhole mouths, charge tolls or block access. (Done: lanes Step 5f, wormhole ports Step 5g.)
- Neutral zones (nebulae, protected ancient sites).
- Strategic resources found only in special places; megaprojects only one civ can finish.
- ★ A galactic crisis that forces enemies to cooperate.
- ★ Refugee waves after disasters: take them in at a cost in space and food, in exchange for reputation.
- Legacy timeline of your empire's history.

## Campaign final goal: crossing into a new dimension
- **The story arc:**
  - Early: strange readings near wormholes and exotic matter.
  - Middle: the galaxy mystery points to another dimension; ancient ruins hold clues.
  - Late: a gate megaproject, the hardest build in the game. It needs exotics, supply lines and allies.
  - Ending: you cross over.
- **Builds on what exists:** exotics, wormholes, ruins, rare stellar events and megaprojects.
- **Leakage drives future content:**
  - Opening the gate, or attempts at it, causes rifts.
  - Things leak back: anomalies, strange matter, and eventually new playable species from the other side.
  - Each new species arrives as an update: a new Campaign chapter where they come through, then playable everywhere.
- **The other dimension can have different physics,** and the game has a real physics engine. Gravity could be stronger or weaker, orbits could behave strangely, light or time could work differently. Launching there would feel new, and dimension species could carry those traits.
- **Living Galaxy:** rifts can open during seasons as cosmic events. A season arc can be "the rift opens"; the server works together to seal it, study it or exploit it. That season then becomes the Campaign chapter that introduces a new species.
- **To decide:**
  - Is crossing over hopeful (a new home), dangerous (something on the other side), or both?
  - Is the other side empty, or already inhabited?
  - Do leaking species arrive as allies, enemies, or refugees? Refugees tie into space pressure.

## Core rule: keep the simulation independent of speed
Results must depend only on how much game time passed (`dt`). Never on frame rate or the chosen speed. Advancing 50 hours in one step must give the same result as many small steps. Follow this in steps 1–5, so Living Galaxy can reuse everything.

## Time and speed by mode
- **Single player:** the speed timer as now.
- **Multiplayer:**
  - Everyone picks a speed and the game uses the slowest choice; or the host decides.
  - Auto-slow to 1× during launches, battles and events.
- **Living Galaxy:**
  - Fixed server pace, about 1 game day per real hour. Work backwards from the season length.
  - Offline progress: the server catches up on elapsed time.
  - Personal speed-ups: spend resources (cost grows with the time saved), earned boosts, speed techs, guildmates helping each other. Cap them daily.
  - Never sell speed-ups for real money. Sell cosmetics only.
  - Offline safety: automatic policies (for example, auto-buy food), capped damage while away, a shield after some hours offline.
  - Inactive players: growth stops after about 7 days away. Later their colonies become neutral or abandoned.
  - Galaxy paces: Blitz (10×, 1 week), Standard (1×, 6 weeks), Relaxed (0.5×, 3 months). Start with Standard only. Add others when there are enough players.

## Physics and launches in Living Galaxy
- **Orbits:** calculate positions from the game date with orbit formulas; no continuous physics on the server. Add a "preview orbits" view that speeds up only the visuals, for planning launch windows.
- **Launches**, to decide:
  - **A.** Fly in real hours, like fleet timers.
  - **B.** Compressed flight: simulate quickly, then apply the outcome.
  - **C (recommended).** Mix: short local hops are compressed; long flights between planets or stars take real time.
- **Server workload:** run a launch's physics once when it's fired, check it, and store the path and arrival. After that, only the arrival is an event.
- **Traders and shuttles:** visual only, generated on the phone.

## Pace, lanes, armed transports and three winning arms (proposal, 2026-12-19)
Lumi's notes from the dev chat, with measurements from the code. PLAN.md's Phase P (pacing the mid game) is the build order this would feed. Nothing here is decided yet.

### Where things stand (default galaxy, Ioterrin start, measured 2026-12-18)
| Trip | Days now |
|---|---|
| Home planet's year | 1404 |
| Satellite from low orbit to home's moon | 16–32 |
| Satellite to the next planet out (shortest-fuel path) | about 1000, plus the launch window |
| Freighter inside a system (chemical) | 2 |
| Freighter, one hyperlane jump | 14 |
| Colony ship, one jump | 28 (14 with Fusion Torch), whatever its drive |
| Rival ships and pirates, one jump | 8 |

The tree has 427 techs: 234 are I/II/III upgrade families (the atlas's moons), 193 are named techs, and about 50 do something of their own.

### Pace
- **Satellites stay as they are.** They fit the 4X pace.
- **Transport inside a system can stay quick.** A supply line that's running delivers steadily, so trip time matters less than hulls in flight, and the fleet is already capped by the dockyard.
- **Distance between stars should feel real.** A jump should take much longer than any trip inside a system: a first chemical crossing is a commitment of many months, not two weeks. Colony ships, freighters, rivals and pirates all follow one rule, set by the lane and the drive, instead of today's flat 28, 14 and 8 days.
- **Milestones first:** pick target years for the first moon colony, first other planet, first other star and the endgame, then set research and structure costs from them (P0 already shortened single player's research clock as a stopgap).

### Faster hyperlanes in the mid game, with setup
Fast lanes are something you build, not just research. Ideas to choose from:
- **Charted lanes:** a survey run (or a relay) charts a lane. Uncharted lanes are slow and risky; charted ones are faster for everyone of yours.
- **Lane relays (mid game):** a construction site at each end of a lane, with materials and upkeep. A lane with relays at both ends is several times faster for your ships. Relays need power (a swarm's beamed power could run them, Phase Y).
- **Fuel depots on the way:** long routes need a depot every few jumps, or ships fall back to the slow cruise.
- **Drive matters:** the Jump Drive opens lanes; later drives (fusion, antimatter) cut cruise time on top of relays.
- **Tension built in:** rivals can use your relays for a toll (as wormhole ports do, Chokes.java), cut them in war, or race you to a key chokepoint. A relay network is worth defending.
- Open: whether relays are shared with allies in co-op.

**Jump times (agreed with Lumi, 2026-12-19).** At 1× one game day is one second; at 4× it's four days a second.

| A jump on | Days | At 4× | At 1× |
|---|---|---|---|
| An uncharted lane (first crossing) | about 180 | 45 s | 3 min |
| A charted lane (after a survey) | about 120 | 30 s | 2 min |
| A lane with relays at both ends (mid game) | about 30 | 7-8 s | 30 s |
| A relayed lane, fusion or antimatter drive | 10-15 | about 3 s | 10-15 s |
| A trip inside a system (unchanged) | 2-9 | under 3 s | up to 9 s |

Today a colony ship takes 28 days a jump and a freighter 14. An uncharted crossing takes about as long as one research project (270-720 days in single player), so distance between stars feels real. A colony five uncharted jumps away is about 900 days (nearly 4 min at 4×), an early commitment; once the route is relayed, the same five jumps take about 150 days (under 40 s at 4×). Colony ships, freighters, rivals and pirates all use these lane times.

### Reasons to arm transports
Today a freighter's weapon slot only costs cargo (the hull ties to the dockyard). Give it a reason:
- **Raids where it matters:** pirates and rival privateers hit lone freighters at chokepoints, wild regions and wormhole ports. Valuable cargo (exotics) draws more raids.
- **Interdiction in war:** rivals block lanes and relays; an armed hull can force a way through.
- **Visible fights:** an armed freighter fights back on screen, which is fun to watch. Convoys (already in, L6) and escorts stay the other answer.

### More rivals, more tension
- **Rivals race for the same wins**, each with progress you can see. The strongest lever.
- Claims on unique systems: notable stars, wormholes, good Dyson stars.
- Border pressure as empires grow, embargoes, raids on supply lanes.
- More rival civs in a galaxy (a setting, scaled with galaxy size).
- Rivals advance on their own clock (Rivals.java), so a faster player leaves them behind; they need the same pace changes.

### Three arms, each with a win, and a true ending
Regroup the six branches into **Military, Science, Industry** (a fourth, **Spaceflight** for drives, craft and orbiters, is an option; with four, "Warfare" reads better than "Military"). Each arm ends in its own win:
- **Military, hegemony:** hold the galactic core or the rivals' capitals. Weapon tiers that each look different on screen: kinetic slugs, missiles, lasers, particle beams, relativistic kill vehicles, the Stellar Destabiliser.
- **Science, ascension:** the Ascension Gate (it already needs a finished Dyson sphere).
- **Industry, a megastructure economy:** Dyson stages up to Matrioshka shells and star lifting.
- **True ending:** research all three capstones to unlock one last project (see "Campaign final goal" below).

### Tech: polish first, then replace
- Polish the ~50 techs that do something, including the win structures, first.
- Replace % upgrades with unique techs over time rather than deleting them; the atlas's moons keep the families readable meanwhile.
- Unique ideas that use the physics (the game's strength):
  - Military: point-defence lasers that shoot down slugs and raiders on screen; armed decoy freighters; minefields at chokepoints; stealth scouts.
  - Science: a gravitational-lens telescope that reveals far systems; a wormhole stabiliser that opens a hidden wormhole; climate models that speed terraforming.
  - Industry: mass drivers that launch cargo from moons without fuel; space elevators for cheap launches; asteroid capture that drags a real asteroid into orbit; star lifting.

## Tech tree rework (before Living Galaxy; optional for other modes)
The current tree has 410 techs. About 363 are passive "+X%" buffs; about 47 unlock something new.
- **Discoveries** (about 40–60): unlocks you can see and use. Crafts, buildings, abilities, species-specific options. Some are either/or choices, for example military or trade.
- **Refinements:** passive buffs grouped into tracks (for example, "Habitat Engineering 1–10"), with diminishing returns or a cap, on a separate tab.
- **Living Galaxy:** both trees reset each season. Progress carried across seasons on an account is cosmetic only: titles, banners, badges.
- **Multiplayer:**
  - Optional catch-up for whoever is behind (cheaper research).
  - Co-op allies can share research.

## Uncovered worlds (detail for PLAN step 2)
- Generate dormant stars from the galaxy seed. Phones can rebuild them, so the server sends only "star N is now active".
- Each reveal is a cosmic event: a nebula clears, a wormhole opens, a signal is detected, a gravitational lens shows a hidden cluster.
- Settling period: only new players can claim a new pocket at first.

## Ideas to explore later
- **Shared world view:** a zone bar per world (ocean, land, rock) coloured by civ, plus a galaxy map filter for "who lives where".
- **Treaties as cards:** cohabitation, lease, migration and alliance shown as visible cards with terms and timers. Breaking one costs reputation.
- **Reputation shown publicly** next to a civ's name. The AI and players use it to decide deals.
- **Galaxy news feed:** cosmic events, wars declared, new worlds uncovered, records broken. Makes the galaxy feel alive, especially in Living Galaxy.
- **Season finale:** a big cosmic event in the last week, then a winner screen (largest population, best trader, most cooperative guild…). Several ways to win, not just military.
- **Species flavour:** each species gets 2–3 unique Discoveries and a unique look for cities and craft.
- **Notifications** (Living Galaxy): build done, ship arrived, treaty offered, event incoming. Players choose which.
- **Hazard gradient: a dangerous core, a quiet rim.** Hazard stars get denser toward the galactic centre (about 3× there, down to about 0.3× at the rim, a smooth falloff, not a ring), like a real galaxy's crowded old bulge, and the "galactic habitable zone" in between. Today they're spread evenly and kept clear of the core (`Galaxy.java`, around the "clear of the core" check).
  - Same total: the galaxy setup's hazard share (0–50%) stays; only where they go changes.
  - A reason to go in: the richest hazard yields, exotics, rare metals, strange-matter worlds and late-game materials sit near the core, so it becomes the late-game prize, not a place to avoid.
  - Fair starts: the player and rivals start at similar distances from the centre.
  - Lanes still cross the middle: check that hyperlane routes and wormholes still connect across the core.
  - Magnetars' dead zones still never cover ordinary stars, which is harder in a crowded core.
  - Reaching them stays as it is: hazard stars are off the hyperlanes and reached by hardened satellites flown straight from a crewed star base in range. A crowded core then asks for forward star bases near it, and magnetar dead zones become walls to route around.
  - Optional: more flares and supernovas near the core over time (the star-event system), so it feels alive.
  - Deep-space sites follow it by kind: lone black holes and dark clouds lean toward the core, brown dwarfs and derelicts toward the rim (`Galaxy.addSites` places them evenly today). Their one dead-end lane to the nearest star stays, so routes don't change.
  - Visitors come more often in core systems: the comet and interstellar-rock chances (`CivView.COMET_P`, `ROCK_P`) scale with how close a system is to the centre.
  - Objects inside a system (belts, comets, rings, rogues, dust) stay as they are: they belong to each system's own makeup.
  - Bump `Galaxy.GEN` (15 → 16) so saved galaxies keep their layout and only new ones use the gradient.
- **Accessibility and onboarding:** the active tutorial gets a short version for each mode. Living Galaxy needs its own introduction (pace, offline progress, shields).

## PC and mobile
- **Today:** an Android app. Rendering in `CivView`/`SimView` (about 16.7k lines) uses Android graphics. The simulation is plain Java and runs anywhere.
- **Option 1, quick:** Google Play Games for PC (Windows). Needs mouse and keyboard support, resizable windows and Google's PC checks. Cost: small.
- **Option 2, the real solution:** port the drawing and input to libGDX (Java). Runs on Android, Windows, Mac, Linux and iOS, and opens Steam. Cost: large. Do it before the big interface work in steps 3–6, because every new Android-only screen adds to the porting cost.
- **Option 3:** Unity or Godot. Means rewriting everything; not recommended.
- **Design rules from now:** controls that work by touch and by mouse; layouts that scale from phone to monitor; keyboard shortcuts optional. Living Galaxy cross-play between PC and mobile works naturally because the server is shared.
- **Decided:** mobile means Android only (no iPhone). Plan: Google Play Games for PC first. Port to libGDX later only if a Steam or Mac/Linux release is wanted.

## Before the Google Play release
- Static IP reserved (done). Budget alert set (to do). Consider a domain name for the relay.
- Store listing, privacy policy, Data Safety form.
- With accounts, Play also requires account deletion.

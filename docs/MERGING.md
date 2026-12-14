# Android integration
Standard Android / Google Play only. Base development 1d60d33; Android integration 2c24ed8. Preserve civ23; provisional protocol 56. Dedicated server and relay retained as Android multiplayer infrastructure.
Separate platform integration branches: merging-windows, merging-ovr-android, merging-ovr-desktop.
Audit Android multiplayer, Discord privacy UI, save compatibility and dedicated server; run Android unit tests and assemble standalone and Play variants. Do not publish experimental releases.

## 2026-12-13: development 626aa6f into merging 1744edd
- Merge bases: development / merging 1d60d33. android adds nothing over merging (android = merging = 1744edd).
- Brought in: Phase U interface and picker sheets, saved ship designs and the design screen, tech folding into drives, rival ship parts and drives.
- Conflicts, resolved by hand:
  - `Net.PROTO`: merging 60, development 56. Both sides changed the co-op format, so the result is **61**. Future bumps take one more than the highest on any branch.
  - `CivView` top-bar height: keeps development's collapse under an open picker sheet or details popup, and merging's tutorial position (`tutTop`).
- Saves: the save tag is now civ24. civ23 only lacks optional lines (designs; rival ship parts and drives, which default from the rival's age), so it opens as it is through `Civ.DIRECT_TAGS`. It doesn't take the legacy conversion, which would switch its physics pace. civ9 and civ14–civ22 convert as before. Covered by `SaveUpgradeTest.civ23OpensDirectlyWithoutConversion`.
- Dedicated server: its `KeyEvent` shim gained `KEYCODE_P` (Phase U's Diplomacy key).
- Fix found on merging itself: `Net.hostIsServer` was one static flag for the whole program, so in-process server tests gave players the wrong craft tag (`DedicatedServerTest.defaultDedicatedCapacityAcceptsMoreThanFourPlayers` failed on 1744edd). It is now `Net.toServer`, per connection.
- Tests (local, Windows):
  - `:server:test`: 11 tests, 0 failures.
  - `:app:assembleCombined`: builds and collects its four APKs.
  - Targeted app tests: DesignTest, PhaseUTest, CoopVerTest, XrSeamTest, HubTest, RivalSupplyTest, DriveTest, LogisticsTest all pass, with no `PLAY: FAIL` lines.
  - Full app unit suite (standaloneDebug, with `testBuildType` switched on locally; merging's build leaves app unit tests off): 223 tests, 2 failures:
    - `ScopeTest`: it tapped "Special thanks" without scrolling, and merging's new orbit-rate row had pushed it below the fold. merging 1744edd fails it the same way. Fixed in the test (it scrolls first); the game is unchanged.
    - `WindowTest.aFailedScanWaitsForTheWindow`: the autopilot's wait varies between runs with the same setup (32–119 days, against a 33-day estimate). development fails it the same way. The cause is in shared game code and is being looked into on development; not changed here.
    - ArmsTest logs its known soft line ("the moon broke free").
- Not checked here: the Go relay (no Go toolchain on this machine), CI on GitHub, and real-device or cross-platform multiplayer.

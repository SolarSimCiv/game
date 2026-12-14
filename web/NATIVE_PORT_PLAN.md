# SolarSim Civ: original-client browser port

## Product contract

The browser must run the **actual game's native menus, render and gameplay loops** (like Minecraft Classic), not an HTML dashboard. Preserve the original Java model and user-facing behavior. This branch remains experimental until accepted against the Windows 0.8.8c3 client. Restrict production testing to Andromeda's NAG account by stable account ID, not username alone. No guest saves; one saved `civ23` world per signed-in account; only default native world sizes, all five galaxy shapes; native multiplayer compatibility required.

## Confirmed native dependencies

- `SimView.java` (575 KB) implements physics tick, camera, galaxy renderer, title, menus, input and HUD; its current render pipeline is `tickSimulation -> renderWorld2D -> renderHud2D`.
- `CivView.java` (813 KB) implements civilization HUD, spacecraft/stations and flight, colony/war/diplomacy workflows.
- `TitleGalaxy.java` is the exact animated title artwork used by the game's title screen.
- The Windows port supplies Android-style drawing/input adapters built on Java2D. TeaVM cannot use those AWT classes; browser adapters need Canvas2D and Web APIs.
- Browser simulation already compiles `Galaxy`, `Civ` and core Rivals/War/Diplomacy/Logistics, and their 10-case JVM/TeaVM galaxy parity test passes.

## Incremental implementation milestones

1. **Native graphics ABI (started):** Compile original `TitleGalaxy.java` and its `Canvas` draw calls via browser paint/path/shader adapters. Add pixel-comparison reference tests against native render. Existing `WebNativeScreen` menus are temporary, not full native UI.
2. **Use the actual `SimView` menus:** Move `buildTitleUi`, `drawScreen`, `drawTitle`, `drawCreate`, `drawScreenBtn`, options and save-slot rendering to shared Java, with native button IDs, layout, state machine and touch events. Replace the temporary `WebNativeScreen` menu implementation rather than extending it indefinitely.
3. **Real-time world simulation:** Port the full `tickSimulation` fixed-step physics, body rendering and camera, with browser frame scheduling, touch/mouse/keyboard/pinch, screenshots and native asset/font/audio loading. Compare deterministic orbital state to Windows.
4. **Full `CivView` loop:** Share the original civilization HUD controls, station and ship launch, orbital flight autopilot, settlement pods, colonization, rivalry, war and upgrade screens, with native tick/update frequency. Remove transitional UI adapters.
5. **NAG + one-world persistence:** Browser Auth identity comes from the site session. Keep exactly one server-enforced save per account. Serialize the actual native save, including any additional full-game state that `civ23` alone does not cover; no saving for guests.
6. **Native multiplayer:** Adapt `SSCIVR1` over WebSocket with player authentication, system entry, input frames, host authority, ongoing snapshot/delta sync, reconnect/timeout and cross-play with the real Windows server and Android/Windows clients.
7. **Compatibility acceptance:** Golden screenshot/menu navigation snapshots, parity across shapes/seeds, 30-minute real-time physics drift, complete colony/spacecraft campaign, save/reload/replace limits, 2+ native/browser client sessions exchanging real changes, mobile/desktop/browser stress and accessibility tests.

## Current experimental bridge

`WebNativeScreen` is useful scaffolding and passes a TeaVM smoke test from original title artwork to menu selection, founding a native Java civilization, showing its galaxy map and advancing Civ days. It does **not** yet accomplish milestones 2–7. A protected `/play/native` route can host this work separately from the old prototype without announcing full compatibility or exposing unfinished assets publicly.

## Commands

```powershell
.\gradlew.bat -p web generateJavaScript --no-daemon
java -cp web/build/classes/java/main net.notaglitch.SolarSim.WebNativeSmoke
node web/scripts/test-native-screen.js
node web/scripts/test-generated.js
node web/scripts/test-parity-matrix.js
```

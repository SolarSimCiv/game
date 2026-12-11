# SolarSimCiv XR — 3D VR/AR Implementation Plan (`Quest 2/3`, `Android XR`, `Windows PCVR`)

## Engine Recommendation: **Shared Java Core + C++20 OpenXR 1.1 + Google Filament (PBR + `gltfio`)**

For **Quest 2**, **Quest 3**, **Google's Android XR Emulator**, **Windows PCVR**, and **100% live co-op compatibility** with the 2D Android/Windows builds, **Java Core + C++20 OpenXR 1.1 + Google Filament** is the cleanest and most compatible stack:

1. **Zero co-op drift or game-logic rewrite:** The existing Java engine (`SimView`, `CivView`, `Civ`, `Galaxy`, `Coop`, `Net.PROTO = 30`) runs natively inside the APK on Quest 2/3 & Android XR (and JVM on Windows PCVR). Any gameplay or netcode fix pushed to `main` merges straight into the XR builds.
2. **Smooth 72–90 Hz even on Quest 2:** Quest 2's Snapdragon XR2 Gen 1 has a much tighter GPU budget than Quest 3. Google Filament was built specifically for mobile Android GPUs (Vulkan + OpenGL ES 3.2, low draw-call overhead, PBR lighting, HDR bloom, and multiview stereo).
3. **Drop-in `.glb` table assets:** Filament ships with **`gltfio`** built in — dropping any `.glb` table model (from Blender / Sketchfab / Poly Pizza) into `assets/models/table.glb` loads with full PBR materials and lighting out of the box.
4. **Razor-sharp readable text on Quest 2:** Submitting existing 2D menus, colony cards, tech tree, and guidebook as native OpenXR **`XrCompositionLayerQuad`** layers lets the headset compositor sample them at full panel resolution instead of blurring them through the 3D eye buffer.
5. **Fits the Android Studio + IntelliJ + GitHub Desktop workflow:** No separate Unity/Godot editor project to keep in sync.

---

## 1. Repository & Folder Layout (`e:\Projects\SolarSim\`)

| Folder | Branch | IDE | Targets |
|---|---|---|---|
| `SolarSimCiv` | `main` | Android Studio | Android 2D phones/tablets (`:app`: `play` flavor with Google Play Games v2 + `standalone` flavor without GMS) + Relay CI |
| `SolarSimCiv-windows` | `windows` | IntelliJ IDEA | Windows 2D desktop (`:desktop`) + Discord SDK |
| `SolarSim-ovr-android` | `ovr-android` | Android Studio | **Meta Quest 2 & 3** (`quest` flavor + Meta Horizon Platform SDK) + **Android XR / Emulator** (`androidXr` flavor + Google Play Games Services v2) |
| `SolarSim-ovr-desktop` | `ovr-desktop` | IntelliJ IDEA | **Windows PCVR** (OpenXR: SteamVR / Quest Link / Virtual Desktop) + Discord SDK |

Each XR folder will be initialized as a standalone Git clone (real `.git/` directory for GitHub Desktop compatibility, just like `SolarSimCiv-windows`) sharing `app/src/main/java/net/notaglitch/SolarSim/` and `xr-native/` C++20 code.

---

## 2. VR & AR Modes

### Default: **VR Observatory Mode**
- Boots into a dark deep-space observatory environment (360° procedural starfield + subtle nebula dome).
- Renders a **3D hologram war table** at waist height (`~0.85 m` above floor, `~0.65 m` in front of the player):
  - Loads `assets/models/table.glb` via Filament `gltfio` when present (allowing any `.glb` table asset to be swapped in).
  - Includes a procedural dark-metal pedestal + glowing projector ring fallback so it looks complete without a custom `.glb`.
- The live 3D solar system floats directly above the table dish, with full two-hand grab/tilt/zoom **and** a 1-tap **"Snap to Table"** reset.

### Toggleable: **AR / Mixed-Reality Passthrough Mode**
- **Quest 3 (color) & Quest 2 (grayscale):** Activates `XR_FB_passthrough` (`XrCompositionLayerPassthroughFB`) behind the 3D scene and hides the VR skybox + virtual table.
- **Android XR (headset & emulator):** Switches to `XR_ENVIRONMENT_BLEND_MODE_ALPHA_BLEND` with transparent clear color (`alpha = 0`).
- **Two spatial placement modes in AR:**
  1. **Tabletop Anchor Mode:** Point at a real desk/table and tap trigger/pinch (or use OpenXR scene plane height) to snap the solar system cleanly onto the real table surface.
  2. **Free Scale / Room Blow-Up Mode:** Two-hand grip/pinch smoothly scales the solar system from **`0.35 m` miniature** up to **`6.0 m` walk-around room-scale**, letting players walk beside planets, moons, shuttles, and orbital stations (plus thumbstick zoom/pan/elevation for seated play).

---

## 3. Concrete Architecture & File Plan

### Milestone 1 — Shared 2D/XR Seam & Google Play Games v2 (`main` -> synced everywhere)
Applied cleanly to `main` and synced to `windows`, `ovr-android`, and `ovr-desktop`:
- **Modify `app/src/main/java/net/notaglitch/SolarSim/SimView.java`:**
  - Split `onDraw(Canvas)` into `tickSimulation()`, `renderWorld2D(Canvas)`, and `renderHud2D(Canvas)` (`onDraw` simply calls all three in order).
  - Add package-private `selectWorldPoint(double wx, double wy)` and `updateAimWorldPoint(double wx, double wy, int action)` so 3D ray intersections on the ecliptic plane select bodies, launch/burn craft, and trigger sandbox tools.
  - Hook `PlatformServices` calls cleanly at key gameplay events (goal completion, Ascension Gate victory, colony/population milestones, guidebook discoveries, co-op room state changes) with safe no-op defaults.
- **Modify `app/src/main/java/net/notaglitch/SolarSim/CivView.java`:**
  - Extract `updateShuttles()` from `drawShuttles(...)` so co-op shuttles update in XR without running 2D `drawWorld()`.
  - Expose computed burn prediction trajectory points from `drawAim0(...)` for 3D holographic burn arcs & capture rings.
- **Modify `app/src/main/java/net/notaglitch/SolarSim/BodyRenderer.java`:**
  - Add `bakeSphereTextures(Body, int[] albedo, int[] emissive, int w, int h)` reusing `Look`'s existing spherical lat/lon continents, clouds, ice caps, bands, city lights, and lava glow.
- **New `app/src/main/java/net/notaglitch/SolarSim/PlatformServices.java`:**
  - Clean platform-agnostic interface (default no-op implementation so desktop & unit tests require zero extra SDKs) covering:
    - `unlockAchievement(String key)` / `incrementAchievement(String key, int delta)`
    - `submitScore(String boardKey, long value)` (e.g., fastest Ascension days, peak population, colonized systems)
    - `showAchievementsUi()` / `showLeaderboardsUi()` (opens native UI or loads leaderboard entries for VR quad display)
    - `updateCoopPresence(String relayAddr, String roomCode, int players, int maxPlayers, boolean openJoin)` / `clearCoopPresence()` / `openInviteUi()`
- **Main Android Product Flavors (`SolarSimCiv`, `main` — `flavorDimensions += "store"`):**
  - **`play` flavor (`app/src/play/`):** Adds `playImplementation("com.google.android.gms:play-services-games-v2:22.1.0")`, `com.google.android.gms.games.APP_ID` `<meta-data>` in `app/src/play/AndroidManifest.xml`, and `PlayGamesServices.java` implementing `PlatformServices` via `PlayGamesSdk.initialize`, `GamesSignInClient`, `AchievementsClient` (`unlock`, `increment`, `getAchievementsIntent`), and `LeaderboardsClient` (`submitScore`, `getAllLeaderboardsIntent`), plus Achievements & Leaderboards UI buttons.
  - **`standalone` flavor (`app/src/standalone/`):** Zero Google Play Services / GMS dependencies or manifest metadata (uses the default no-op `PlatformServicesFactory`), ideal for GitHub Release sideload APKs, de-Googled Android devices, and fast dependency-free CI runs. Also update `.github/workflows/android.yml` to build & upload both `standalone` and `play` APKs cleanly.

### Milestone 2 — Native OpenXR 1.1 + Filament Core (`xr-native/`, shared by both OVR repos)
- **New `xr-native/CMakeLists.txt`:** C++20 shared library (`libsolarsim_xr.so` on Android NDK `arm64-v8a`; `solarsim_xr.dll` on Windows MSVC `x64`), linking Filament (`filament`, `backend`, `gltfio`, `ibl`) and the platform OpenXR loader; conditionally compiles `meta_platform.cpp` when `-DENABLE_META_PLATFORM=ON`.
- **New `xr-native/src/xr_session.cpp`:** OpenXR 1.1 instance/session/stereo swapchains, `XR_FB_passthrough` (Quest) + `ALPHA_BLEND` (Android XR), `XR_FB_foveation` (Quest 2/3 performance boost), `XR_FB_display_refresh_rate` (`72`/`90` Hz), controller + `XR_EXT_hand_tracking` action sets.
- **New `xr-native/src/solar_scene.cpp`:** Filament PBR scene graph — swappable `.glb` war table, HDR stars + bloom + solar flares, baked 3D rotating planets with axial tilt & annular rings, black hole accretion disc, low-poly craft/shuttles/pods, instanced debris belts, 3D orbital trail ribbons, and 3D spiral galaxy map with glowing hyperlanes.
- **New `xr-native/src/hud_quad.cpp`:** OpenXR `XrCompositionLayerQuad` renderer + ray-quad intersection returning `(u, v)` hits to Java (including native in-VR Leaderboard / Achievement / Invite panels).
- **New `xr-native/src/jni_bridge.cpp`:** Zero-allocation direct `ByteBuffer` snapshot reader + async planet texture uploader + input event queue.
- **New `xr-native/src/meta_platform.cpp` (`quest` flavor only, `-DENABLE_META_PLATFORM=ON`):** Native C++ JNI wrapper over Meta Horizon Platform SDK (`OVR_Platform.h` + `libovrplatformloader.so`):
  - **Lifecycle & Entitlement:** `ovr_PlatformInitializeAndroidAsGameEngine`, `ovr_Entitlement_GetIsViewerEntitled`, and per-frame `ovr_PopMessage()` loop forwarding callbacks to Java.
  - **Multiplayer & Group Presence:** `ovr_GroupPresence_Set` (passing destination API name, relay `lobbySessionId`, `isJoinable` synced with the **Invite Only / Open** co-op setting), `ovr_GroupPresence_LaunchInvitePanel` (opens Quest friend invite overlay), and `ovrMessage_Notification_GroupPresence_JoinIntentReceived` (automatically joins the host via `SimView.joinRelay(code)`).
  - **Leaderboards:** `ovr_Leaderboard_WriteEntry` and paged `ovr_Leaderboard_GetEntries` / `ovr_Leaderboard_GetEntriesAfterRank` (rendered inside an in-VR HUD quad panel).
  - **Achievements:** `ovr_Achievements_Unlock`, `ovr_Achievements_AddCount`, and `ovr_Achievements_GetAllProgress`.

### Milestone 3 — Android XR & Meta Quest Host (`SolarSim-ovr-android`)
- Gradle project with two product flavors sharing the same Java/C++ code (`flavorDimensions += "xrTarget"`):
  - **`quest` flavor:** Meta OpenXR Loader AAR, Meta Horizon Platform SDK (`OVR_Platform.h` + `libovrplatformloader.so`, enabled via `-DENABLE_META_PLATFORM=ON` and kept out of Google Play builds via flavor-scoped `quest/` source set), `com.oculus.intent.category.VR`, Quest 2/3 passthrough & hand-tracking manifest tags, and `MetaHorizonServices.java` implementing `PlatformServices` for Meta multiplayer invites/presence, leaderboards, and achievements.
  - **`androidXr` flavor:** Khronos/Android XR OpenXR loader, `android.software.xr.api.openxr` manifest tags (runs directly in **Google's Android XR Emulator**), and reuses `PlayGamesServices.java` (**Google Play Games Services v2** achievements & leaderboards inherited from `main`) with zero Meta SDK binaries included.
- Java XR host classes (`XrActivity.java`, `XrWorldPacker.java`, `XrHudSurface.java`, `XrInputBridge.java`, `XrSpatialAudio.java`) running `SimView.tickSimulation()` on a fixed-rate thread and rendering HUD quads + 3D world smoothly at 72–90 Hz.

### Milestone 4 — Windows PCVR Host (`SolarSim-ovr-desktop`)
- Reuses `:desktop` Java2D/JOrbis/`FileSharedPreferences` layer + `DiscordPresence` (showing `"Playing SolarSimCiv VR"`), replacing the 2D `JFrame` loop with `XrDesktopMain` + `solarsim_xr.dll` + Khronos Windows OpenXR loader (with an optional flat desktop mirror window).
- Adds `.github/workflows/ovr-android.yml` and `.github/workflows/ovr-desktop.yml` to build Quest APK, Android XR APK, and Windows PCVR zip automatically.

---

## 4. Local Machine & Developer Portal Prerequisites

- Android SDK location: `C:\Users\Andromeda\AppData\Local\Android\Sdk`
- **Android NDK + SDK CMake** need to be installed before compiling `SolarSim-ovr-android`:
  - In Android Studio: **Settings -> Languages & Frameworks -> Android SDK -> SDK Tools -> `NDK (Side by side)` + `CMake`** (or installed via `sdkmanager`).
- **Google Play Console (`main` + `androidXr` flavor):**
  - Enable **Play Games Services**, obtain the numeric **Play Games App ID**, and define Achievement & Leaderboard resource IDs mapped in `PlayGamesServices.java`.
- **Meta Horizon Developer Dashboard (`quest` flavor):**
  - Download the **Meta Horizon Platform SDK** (`OVR_Platform.h` + `libovrplatformloader.so`), place it in a gitignored local path / optional CI secret (never commit proprietary SDK binaries to a public repo), configure the **Meta App ID**, Destination API names, Leaderboard/Achievement API names, and complete **Data Use Checkup (DUC)** grants for User Profile, Group Presence, Leaderboards, and Achievements.

---

## 5. Verification Plan

1. **Automated Cross-Play & Platform Seam Test (`XrCrossPlayTest` + Robolectric):**
   - Headless flat `SimView` host + headless XR-mode `SimView` joiner (running `tickSimulation()` + `XrWorldPacker` + `BodyRenderer.bakeSphereTextures()` with zero 2D world drawing) over `SolarSimRelay`, verifying `Net.PROTO = 30` join, orbit sync, station launch, burn aim via `updateAimWorldPoint`, shuttle sync, and clean `PlatformServices` event triggers without requiring live Play Services / Horizon runtime in unit tests.
2. **Android 2D (`SolarSimCiv`, `main`) & Android XR Emulator (`androidXrDebug`):**
   - Verify both `:app:assembleStandaloneRelease` (zero GMS dependencies in APK / `AndroidManifest.xml`) and `:app:assemblePlayRelease` build cleanly, and `:app:testStandaloneDebugUnitTest` passes all Robolectric tests.
   - Verify **Google Play Games Services v2** (`play` flavor & `androidXr` flavor): initialization (`GamesSignInClient.isAuthenticated`), unlocking/incrementing achievements, and opening the native Achievements / Leaderboards overlays on phone/tablet and Android XR Emulator.
   - Boot `androidXrDebug` APK in Android XR Emulator -> verify VR observatory dome + table + spinning 3D solar system, AR `ALPHA_BLEND` passthrough toggle, two-hand room blow-up scaling, HUD quad clicks, and live co-op join against the Windows desktop build.
3. **Meta Quest 2 & Quest 3 (`adb install` of `questDebug` APK):**
   - Verify 72/90 Hz stereo smoothness (OVR Metrics Tool), Quest 3 color & Quest 2 passthrough (`XR_FB_passthrough`), controller + hand-tracking pinch/grab/zoom, crisp quad HUD text, and cross-play co-op with Quest 2 + Quest 3 + Windows PC in the same room.
   - Verify **Meta Horizon Platform SDK**: entitlement check succeeds, `ovr_Achievements_Unlock` / `AddCount` update Quest achievements, `ovr_Leaderboard_WriteEntry` / `GetEntries` display in-VR scores, and **Group Presence + Invite Panel + Join Intent** launch/connect friends straight into the active `SolarSimRelay` co-op room while respecting Invite Only / Open privacy.

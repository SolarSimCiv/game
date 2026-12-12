# xr-native

The native XR core of SolarSimCiv VR, built with OpenXR 1.1 and Filament. Both OVR branches share it:

- `ovr-android` builds `libsolarsim_xr.so` (arm64-v8a) for Quest 2/3 and Android XR.
- `ovr-desktop` builds `solarsim_xr.dll` (x64) for Windows PCVR: SteamVR, Quest Link, Virtual Desktop, WMR.

The Java game keeps running the simulation. Each tick it packs a **world snapshot** into a direct `ByteBuffer` and passes it to `XrNative.nativeSubmitWorld`. The native render thread draws the newest snapshot every frame and returns pointer and button events through `XrNative.nativePollInput`. The layouts are defined in `include/solarsim_xr.h` and mirrored in `java/net/notaglitch/SolarSim/XrNative.java`. If you change one, change both.

| File | What it does |
|---|---|
| `src/xr_session.*` | `XrRuntime`: the OpenXR instance, session, spaces and per-eye swapchains, plus FB passthrough, foveation and refresh rate |
| `src/xr_input.*` | Actions for Touch, Index, WMR, Vive, simple controllers and EXT hand interaction, with a pinch fallback from hand joints |
| `src/xr_app.*` | The render thread: the frame loop, Filament per eye, HUD/world pointing, grab-to-move and two-hand scaling, and modes |
| `src/solar_scene.*` | The Filament scene: bodies, rings, markers, path ribbons, the starfield and the war table (procedural, or a `.glb`) |
| `src/hud_quad.*` | The 2D HUD as OpenXR quad layers, so text stays sharp |
| `src/meshes.*`, `materials/*.mat` | Procedural meshes, and the Filament materials (compiled by `matc` and embedded in the library) |
| `src/world_snapshot.*` | Snapshot parsing and validation, and the game-to-render-thread handoff |
| `src/jni_bridge.cpp` | The `XrNative` natives |
| `src/meta_platform.cpp` | The Meta Horizon Platform SDK bridge (quest flavor only, `-DENABLE_META_PLATFORM=ON`) |
| `tests/ssxr_tests.cpp` | Host tests for the maths, snapshot parsing and an offscreen Filament render (Windows, no headset) |

## Dependencies

The dependencies are prebuilt binaries and are never committed. By default CMake looks in `../../xr-deps`, the folder beside the repos:

```
xr-deps/
  filament-windows/            filament-v1.81.2-windows.tgz (also provides matc for both targets)
  filament-android/filament/   filament-v1.81.2-android-native.tgz
  openxr-windows/              openxr_loader_windows-1.1.65.zip
  openxr-android/              org.khronos.openxr:openxr_loader_for_android:1.1.65 (the AAR, unzipped)
```

To use another location, set `SSXR_DEPS_DIR`, or set `FILAMENT_DIR`, `FILAMENT_TOOLS_DIR` and `OPENXR_DIR` individually. The Meta Platform SDK is proprietary. Point `META_PLATFORM_SDK_DIR` at a local copy, and never commit it.

## Building

Windows, with VS 2022 and a JDK in `JAVA_HOME` for `jni.h`:

```powershell
cmake -S xr-native -B build/xr-native-win -G "Visual Studio 17 2022" -A x64
```

```powershell
cmake --build build/xr-native-win --config Release
```

```powershell
build/xr-native-win/Release/ssxr_tests.exe
```

The test run writes `ssxr_render.ppm`, an offscreen frame of a sample system.

Android: the `ovr-android` app module builds this library by itself (`app/build.gradle.kts`), once the NDK and CMake are installed from Android Studio's SDK Tools and `xr-deps/filament-android` exists. The `quest` flavor targets arm64-v8a; `androidXr` adds x86_64 for Google's Android XR Emulator. Until then the APK builds without the library, and `XrActivity` falls back to the flat game. For the quest flavor, `meta.platform.sdk.dir` in `local.properties` turns on the Meta Horizon Platform bridge. The OpenXR loader comes from Maven (`org.khronos.openxr:openxr_loader_for_android`).

The Java side of the host lives in `java/`, shared with the desktop host:
- `XrNative`: the natives and the snapshot and event layouts.
- `XrWorldPacker`: packs SimView's state into snapshots and bakes the planet textures.
- `XrHudSurface`: the HUD panel. SimView is laid out at a tablet-like density.
- `XrInputBridge`: turns rays into world points and HUD touches.
- `XrSpatialAudio`: pans the sound effects toward what's happening on the table.

Windows PCVR: the `ovr-desktop` desktop module builds this library by itself (`:desktop:buildXrNative`, into `desktop/build/xr-natives/`) when `xr-deps/filament-windows` and `xr-deps/openxr-windows` exist (or `xr.deps.dir` in `local.properties`, or `SOLARSIM_XR_DEPS_DIR`):
- `:desktop:runXr` runs `XrDesktopMain` against the active OpenXR runtime (SteamVR, Quest Link, Virtual Desktop...). `-PxrArgs=--no-mirror` hides the mirror window.
- `:desktop:packageWindowsXr` makes the `SolarSimCiv VR` app-image and `desktop/build/distributions/SolarSimCiv-VR-Windows-x64.zip`.
- `XrDesktopMain --check` loads the library and reports without starting a session.

The desktop has its own `XrHudSurface` (`desktop/src/xr/java`, the same API on a `BufferedImage`); Gradle leaves the Android one in `java/` out of the desktop build.

## Still to check on a headset

- **Colour space:** whether the sRGB swapchain format gives correct gamma on each runtime, or whether images come out too bright.
- **Brightness:** light and exposure levels, and how bright the table rim and markers are.
- **Comfort:** the 90 Hz cap and foveation level on Quest 2.
- **Hand-joint pinch thresholds:** used where `XR_EXT_hand_interaction` is missing.

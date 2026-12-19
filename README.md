# SolarSimCiv

[![Build Relay Server](https://github.com/SolarSimCiv/game/actions/workflows/relay.yml/badge.svg?branch=android)](https://github.com/SolarSimCiv/game/actions/workflows/relay.yml?query=branch%3Aandroid)
[![Build Android](https://github.com/SolarSimCiv/game/actions/workflows/android.yml/badge.svg?branch=android)](https://github.com/SolarSimCiv/game/actions/workflows/android.yml?query=branch%3Aandroid)
[![Build Desktop](https://github.com/SolarSimCiv/game/actions/workflows/windows.yml/badge.svg?branch=windows)](https://github.com/SolarSimCiv/game/actions/workflows/windows.yml?query=branch%3Awindows)
[![Build Quest & Android XR](https://github.com/SolarSimCiv/game/actions/workflows/ovr-android.yml/badge.svg?branch=ovr-android)](https://github.com/SolarSimCiv/game/actions/workflows/ovr-android.yml?query=branch%3Aovr-android)
[![Build PCVR](https://github.com/SolarSimCiv/game/actions/workflows/ovr-desktop.yml/badge.svg?branch=ovr-desktop)](https://github.com/SolarSimCiv/game/actions/workflows/ovr-desktop.yml?query=branch%3Aovr-desktop)
[![Build Console & Mobile Ports](https://github.com/SolarSimCiv/game/actions/workflows/console.yml/badge.svg)](https://github.com/SolarSimCiv/game/actions/workflows/console.yml)

Android application, relay servers, and simulation test suite for **SolarSim Civ**.

## Project Structure

- `app/` — Android Gradle application module (`net.notaglitch.SolarSim`)
  - `app/src/main/java/` — Game and Android activity sources
  - `app/src/main/assets/` — Audio assets (`.ogg`, stored uncompressed) and `trader_lines.txt`
  - `app/src/main/res/` — App resources (`strings.xml`, launcher icon)
  - `app/src/test/java/` — JUnit + Robolectric unit and simulation tests (outputs written to `app/build/test-output/`)
- `docs/` — Design notes, plans, ideas, and notable systems list (`NOTES.md`, `PLAN.md`, `IDEAS.md`, `notable_systems.txt`)
- `relay/` — Standalone Java co-op relay server (`SolarSimRelay.java`) and launcher scripts
- `relay-go/` — Standalone Go co-op relay server module

## Opening in Android Studio

1. Open the root `SolarSimCiv` folder in **Android Studio** (**File > Open...**).
2. Ensure `local.properties` points `sdk.dir` to your Android SDK (or let Android Studio populate it).
3. Wait for Gradle Sync to finish, then select the `app` run configuration to build/run on a device or emulator.

## Command Line (Gradle)

Build debug and release APKs:

```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:assembleRelease
```

Compile and run unit tests:

```powershell
.\gradlew.bat :app:compileDebugUnitTestJavaWithJavac
.\gradlew.bat :app:testDebugUnitTest --tests net.notaglitch.SolarSim.ArrCheck --tests net.notaglitch.SolarSim.ShotTest --tests net.notaglitch.SolarSim.RelayTest
```

## Co-op Relay Servers

- Java relay: see [relay/README.md](relay/README.md)
- Go relay: see [relay-go/HOME_COMPUTER.md](relay-go/HOME_COMPUTER.md) and [relay-go/GOOGLE_CLOUD_SETUP.md](relay-go/GOOGLE_CLOUD_SETUP.md)

## Windows Build

The desktop version (Windows, macOS and Linux) lives on the `desktop` branch (its `desktop/` module compiles this same `app/src/main/java` game code against a Java2D desktop layer). Keep `app/src/main/java` identical on both branches so phones and PCs stay on the same co-op protocol (`Net.PROTO`).

# SolarSim Civ — Windows installer

This directory builds a branded Inno Setup installer **alongside** the existing
portable `SolarSimCiv-Windows-x64.zip`. It uses the **same jpackage app-image**,
so the EXE, bundled Java runtime, jars, native Discord DLLs and resources are
all installed together without requiring the user to install Java separately.

## Branding

The wizard graphics in `assets/` are generated from the 1024x1024 original
`installer/assets/solarsim-civ-icon-1024.png`, recovered from the SolarSim Civ
Antigravity project. The Setup icon is generated from that original file as
`installer/assets/solarsim-civ-icon.ico`. The game executable uses its existing
Gradle-generated icon, and the uninstaller uses the game's executable icon.

Run `python installer/generate_branding.py` with Pillow to rebuild the art.

## Terms and legal notice

`SolarSimCiv-Terms.txt` is a plain-text copy of the **official SolarSim Civ
Terms of Service**, dated December 11, 2026, from
https://solarsim.fun/terms.html. The installer shows this text and requires
agreement before proceeding. This is **not** an independently drafted EULA,
software-distribution license, or an open-source license. If the studio adopts
a separate desktop EULA later, review and replace this text accordingly.

## Installation and removal

The installer supports a standard Windows Programs & Features uninstall
entry, a Start menu shortcut, an optional desktop icon, and a launch-on-complete
checkbox. Files install under Program Files by default; user save data is not
deleted by the uninstall script.

## CI

Windows GitHub Actions installs the Inno Setup compiler after tests and
`:desktop:packageWindows`, generates the portable ZIP unchanged, compiles
`SolarSimCiv.iss`, checks the resulting installer, and uploads both artifacts.
The version is taken from `app/build.gradle.kts`.

`SolarSimCiv-Windows-Setup-x64-<version>.exe` is **not Authenticode signed**
unless a separate code-signing step and certificate are configured.

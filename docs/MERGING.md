# Unified integration plan

Experimental branch, not a release. Development base 1d60d33; Android common ancestor d94632fc. Android merged in 2c24ed8; platform source import 1f76660. Windows-draw-shims includes Windows; do not merge its reverted L5 history blindly. Quest and PCVR share identical xr-native trees at the inspected tips.

## Remaining integration gates
- Preserve development gameplay and civ23 saves; protocol 56 is provisional and intentionally rejects older clients. Decide old-save migration separately.
- Audit auto-merged Coop, Hub, Net, SimView, CivView, BodyRenderer and platform lifecycle. Restore Discord host privacy controls alongside public listing/password UI. Verify dedicated host seat semantics and relay metadata.
- Audit Quest and PCVR shared Java hooks against platform branches; imported source trees are not proof of functional integration. Reconcile desktop and server graphics shims with new renderer APIs.
- Verify Gradle variant configuration, standalone, Google Play, Quest, Android XR, desktop, server, native dependencies and packaging. Preserve release signing outside Git. Add isolated Windows/Quest/PCVR CI; avoid publishing experimental artifacts to production.
- Run Gradle tasks to discover exact variant names, then compile and run unit tests for app, desktop and server; run Go relay tests. Test logistics, materials, combat, save/reload, deterministic co-op, dedicated server, public/private/password sessions, reconnect and cross-platform play. Test XR input, HUD, audio and native rendering on actual headsets.
- Keep all original branches intact until all gates pass. Use separate test saves and a test relay.

## Initial test commands (Windows)
`gradlew.bat tasks --all`
`gradlew.bat :app:assembleStandaloneDebug :app:assemblePlayDebug :app:assembleQuestDebug :app:assembleAndroidXrDebug`
`gradlew.bat :desktop:test :server:test`
`gradlew.bat :app:testStandaloneDebugUnitTest`

These commands are proposed, not verified. Android SDK and optional XR dependencies are required; see xr-native/README.md. Do not treat a flat fallback APK as a successful native XR test.

# People Creator

A little standalone character creator, drawn with the same math-based art style as the game. The "Build People Creator" workflow builds, tests and signs the Windows exes and the Android APK whenever this branch is pushed.

- `art/` the people, `shared/` the creator's screen, `desktop/` its window and the single-file starter, `test/` taps all over it
- `build-windows.ps1 -Arch x64` builds `people/out/People Creator.exe` (JDK 25); it is signed when the signing step has set up the certificate
- `build-android.sh` builds `people/out/People Creator.apk`, signed with the game's release key
- `build-bundle.sh` then makes `people/out/People Creator.aab` from it for Google Play

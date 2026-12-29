# SolarSim People

A little standalone character creator, drawn with the same math-based art style as the game. The "Build People" workflow builds, tests and signs the Windows exe whenever this branch is pushed.

- `art/` the people, `shared/` the creator's screen, `desktop/` its window and the single-file starter, `test/` taps all over it
- `build-windows.ps1 -Arch x64` builds `people/out/SolarSim People.exe` (JDK 25); it is signed when the signing step has set up the certificate

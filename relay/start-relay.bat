@echo off
title SolarSim Relay
cd /d "%~dp0"
where java >nul 2>nul
if errorlevel 1 (
  echo Java is not installed. Install the free Java 21 JDK from https://adoptium.net
  echo   or run:  winget install EclipseAdoptium.Temurin.21.JDK
  pause
  exit /b 1
)
echo Starting the SolarSim relay. Keep this window open while people play.
echo The panel opens in your browser: http://localhost:47621
echo If Windows asks, allow Java on Private AND Public networks.
java SolarSimRelay.java %*
pause

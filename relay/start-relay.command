#!/bin/bash
# macOS: double-click to start the relay. First time: right-click > Open, because the file isn't from the App Store.
cd "$(dirname "$0")"
if ! command -v java >/dev/null 2>&1 || ! java -version >/dev/null 2>&1; then
  echo "Java is not installed. Install the free Java 21 JDK from https://adoptium.net (or: brew install --cask temurin)"
  read -n 1 -s -r -p "Press any key to close"
  exit 1
fi
echo "Starting the SolarSim relay. Keep this window open while people play."
echo "Panel: http://localhost:47621"
java SolarSimRelay.java "$@"

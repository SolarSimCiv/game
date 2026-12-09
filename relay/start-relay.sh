#!/bin/bash
# Linux: run ./start-relay.sh (needs Java 11+, e.g. sudo apt install openjdk-21-jdk-headless)
cd "$(dirname "$0")"
if ! command -v java >/dev/null 2>&1 || ! java -version >/dev/null 2>&1; then
  echo "Java is not installed. Install the free Java 21 JDK from https://adoptium.net (or: sudo apt install openjdk-21-jdk-headless)"
  read -n 1 -s -r -p "Press any key to close"
  exit 1
fi
echo "Starting the SolarSim relay. Keep this window open while people play."
echo "Panel: http://localhost:47621"
java SolarSimRelay.java "$@"

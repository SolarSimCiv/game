#!/bin/bash
# Build: javac -> dx -> zip (reusing original binary manifest/resources) -> apksig v1+v2
set -e
cd "$(dirname "$0")"
T=${TOOLS:-$(cd .. && pwd)/tools/tools}
OUT=build; rm -rf $OUT; mkdir -p $OUT/classes $OUT/apk
javac -nowarn --release 8 -encoding UTF-8 -cp $T/android-all.jar -d $OUT/classes $(find src -name '*.java') 2>&1 | grep -v -e '^Picked up' -e 'warning: \[options\]' -e '^Note:' -e '^1 warning' -e '^3 warnings' || true
[ -f $OUT/classes/com/solarsim/MainActivity.class ] || { echo "COMPILE FAILED"; exit 1; }
java -cp $T/dx.jar com.android.dx.command.Main --dex --min-sdk-version=21 --output=$OUT/apk/classes.dex $OUT/classes > $OUT/dx.log 2>&1 || true
grep -v '^Picked up' $OUT/dx.log || true
[ -s $OUT/apk/classes.dex ] && ! grep -q -e 'error' -e 'aborting' $OUT/dx.log || { echo "DEX FAILED"; rm -f SolarSimCiv.apk; exit 1; }
cp -r base/* $OUT/apk/
(cd $OUT/apk && rm -f ../unsigned.apk && zip -q -X -D -r ../unsigned.apk AndroidManifest.xml classes.dex res && zip -q -X -0 ../unsigned.apk resources.arsc && { [ -d assets ] && zip -q -X -0 -r ../unsigned.apk assets || true; })
jarsigner -keystore $T/key.p12 -storepass solarciv -sigalg SHA256withRSA -digestalg SHA-256 $OUT/unsigned.apk civ 2>&1 | { grep -v -e '^Picked up' -e 'self-signed' -e '^$' -e 'jar signed' -e 'Warning' -e 'The signer' -e 'POSIX' || true; }
java --add-exports java.base/sun.security.x509=ALL-UNNAMED --add-exports java.base/sun.security.pkcs=ALL-UNNAMED --add-exports java.base/sun.security.util=ALL-UNNAMED -cp $T/signer:$T/apksig.jar Finish $OUT/unsigned.apk SolarSimCiv.apk $T/key.p12 solarciv civ 2>&1 | { grep -v '^Picked up' || true; }
ls -la SolarSimCiv.apk

# bash all.sh : every test against what publish.mjs made, in groups that fit one computer; about six minutes
cd "$(dirname "$0")"; mkdir -p build; # PC_SAVE=<solarsim.properties of a PC up to 0.9.0> tries that too
r() { s=$SECONDS; timeout 200 node "$@" > "build/r-$(echo "$*" | tr " /" "__").log" 2>&1; echo "$* $((SECONDS-s)) s"; }
r online.mjs js mods & r online.mjs wasm mods & r sound.mjs & wait
r online.mjs js play & r online.mjs js accounts & r online.mjs js alone & wait
for k in js wasm; do r website.mjs $k page & r website.mjs $k phone & r website.mjs $k account & wait; r website.mjs $k iphone & r edges.mjs $k & wait; r website.mjs $k cloud & r mods.mjs $k files & r mods.mjs $k play & wait; done
r saves.mjs js own & r saves.mjs js files & r saves.mjs wasm own & r saves.mjs wasm files & r inputs.mjs & wait
for f in build/r-*.log; do echo "$f: $(tail -1 $f | cut -c1-200)"; grep FAIL $f | cut -c1-500; done

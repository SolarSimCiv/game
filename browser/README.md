# SolarSim Civ in a browser

The console version's Java, unchanged, made into JavaScript and WebAssembly by TeaVM. This is the `browser` branch: the `console`
branch plus this folder. To take over new game code, bring the `console` branch's changes here, then build. Run everything from
this folder. The tests expect the website, SDK and mod folders beside this one.

    node gen.mjs                      writes src/.../ConsoleNative.java, the calls that web/hal.js answers
    node prepare.mjs                  ../app and ../console/core -> gen/java, with the few changes a browser needs; web/assets
    gradlew --offline generateJavaScript generateWasmGC copyWasmGCRuntime
    node serve.mjs                    http://localhost:3020

Address options: `?wasm` WebAssembly, `?seed=63730` always that galaxy, `?scale=0.75` fewer pixels.
`node bench.mjs js` / `wasm` times each view, `node inputs.mjs` tries touch, keyboard and a made-up controller (hidden Edge).

`node saves.mjs js|wasm` saved galaxies and .ssworld files, `node sound.mjs` what is really heard,
`node online.mjs js|wasm play|accounts|alone|mods` multiplayer between hidden browsers and with the Java server (its classes must be
built in SolarSimCiv-windows), `node website.mjs js|wasm` the website's sign-in. None of these contacts a live server.

**Saves.** Three galaxies in the browser's own storage, in the PC's text format. "Download" gives `<Name>.ssworld`, a zip
of the galaxy's save folder as the coming installed games keep it: `<Name>/world.txt`, with `players.txt`, `mods.txt` and
`backup.txt` when needed, and `world.json`. Loads .ssworld, .zip, a save folder, or a PC's `solarsim.properties` up to 0.9.0.
`saves.mjs` also has the games' own code read and write these files (`check/`, needs SaveFolders-windows built).

**Mods.** As on consoles: data and `.solar` scripts run, Java code doesn't, so it takes the mods that list `ios` (no mod lists
browsers yet). From the mod site, from a file, or dropped on the page; each .ssmod is kept in IndexedDB as `mod:<file>` and put
back into the game's mods folder at every start (`BrowserMods.java`). A host's or server's mods are asked about, then used
until you leave. `node mods.mjs js|wasm files|play` and `node online.mjs js|wasm mods` test it; `node parity.mjs` compares
scripts with the other versions, line by line (its first lines say how to build for it).

**Online.** A page can't open the connections a relay needs, so the gateway (`../../SolarSimCiv-website/server/src/play/gateway.mjs`) passes them on: WebSocket to TCP, only for the
game's own first line, only to public addresses. It also passes on an allow-listed part of the account service and the relay list.

**Sign-in.** On the website (gateway option `site`, see `session.mjs` beside it) the website's own session is used: one click, or none when
already signed in, and the page only gets the 15-minute key. Anywhere else the game shows its code as on a console.

**solarsim.fun/play/.** `node publish.mjs` puts the built game into the local website as `play/` (not in its git): the site's own bar on
top, the game below it, files in a folder named after their contents. The website's `server/src/play.js` runs the gateway. Always
landscape: an upright phone is asked to rotate (for one that can't, the game lies sideways and its tilt sensor says which way up), a wide picture in a tall window. No Quit; fullscreen is in the bar, on the title screen and in
the pause menu, and where a browser has none (iPhone) the game fills the page. Turning a phone on its side goes fullscreen by itself, turning it back leaves it. Tests: `website.mjs js|wasm`, and `npm test` there.

**Cloud saves.** On the website only, three per account, below the browser's own galaxies (`BrowserCloud.java`, `H.cloud…` in hal.js). The
server part is the website's `server/src/cloud-saves.js`, shared with the installed games. Nothing goes up unless the player asks; an
upload names the revision the player saw. A swap first keeps the cloud's galaxy here, so stopping halfway leaves one too many. Test:
`website.mjs js|wasm cloud`.

**Live** at solarsim.fun/play/ since 2027-01-01. Still open: relays may allow only 24 connections per address and see every browser player as
the website's server. The site's menu, footer and home page link to it.

TeaVM 0.17.1 loses `window` in `Window.requestAnimationFrame` here, so frames go through `HB.nextFrame`.

Not tried: Safari, Firefox, real phones.

The game's own cloud saves screen is left out (`CloudSaves.java` here is empty): this build has `BrowserCloud.java`.

**iPhones and iPads.** An iPhone has no fullscreen for web pages, so its Fullscreen button explains adding the game to the Home
Screen (`app.webmanifest`); opened from there nothing is around it. That copy has saves of its own. Controls keep to the safe zone
(`H.safeInset`), the same way as in the installed iOS game. Test: `website.mjs js|wasm iphone`. `bash all.sh` runs every test.

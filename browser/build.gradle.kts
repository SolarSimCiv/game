import org.teavm.gradle.api.OptimizationLevel
// A test: the game's console sources, made into JavaScript and WebAssembly. Run "node prepare.mjs" first.
plugins { java; id("org.teavm") version "0.17.1" }
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
val parity = providers.gradleProperty("parity").isPresent // see parity.mjs
if (parity) layout.buildDirectory.set(file("build-parity"))
sourceSets { main { java { setSrcDirs(listOf(if (parity) "gen-parity/java" else "gen/java", "src")) } } }
dependencies {
    implementation(teavm.libs.interop)
    implementation(teavm.libs.jso)
    implementation(teavm.libs.jsoApis)
    implementation("net.notaglitch.solarsim:solarsim-api:0.3.0-0.9.0")
}
tasks.withType<JavaCompile> { options.encoding = "UTF-8"; options.isWarnings = false }
val readable = providers.gradleProperty("readable").isPresent
teavm {
    all { mainClass.set("net.notaglitch.SolarSim.ConsoleMain"); outOfProcess.set(false) }
    js {
        targetFileName.set("solarsim.js"); obfuscated.set(!readable); addedToWebApp.set(false)
        optimization.set(OptimizationLevel.AGGRESSIVE)
    }
    wasmGC {
        targetFileName.set("solarsim.wasm"); obfuscated.set(!readable); addedToWebApp.set(false)
        optimization.set(OptimizationLevel.AGGRESSIVE)
    }
}

import java.util.Calendar
import java.util.Properties

fun generateVersionCode(): Int {
    val cal = Calendar.getInstance()
    val yy  = cal.get(Calendar.YEAR) % 100
    val mm  = cal.get(Calendar.MONTH) + 1
    val dd  = cal.get(Calendar.DAY_OF_MONTH)
    val minutesSinceMidnight =
        cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    val ccc = minutesSinceMidnight / 2
    return "%02d%02d%02d%03d".format(yy, mm, dd, ccc).toInt()
}

plugins {
    alias(libs.plugins.android.application)
}

// Release signing: Android refuses to install an unsigned APK ("app-release-unsigned.apk ... installation failed").
// The keystore and its passwords never go in the repo: they come from local.properties on your PC
// (signing.storeFile, signing.storePassword, signing.keyAlias, signing.keyPassword) or from environment variables
// in CI (SIGNING_STORE_FILE, SIGNING_STORE_PASSWORD, SIGNING_KEY_ALIAS, SIGNING_KEY_PASSWORD). Without them the
// release APK stays unsigned, as before.
val signingProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.isFile) f.inputStream().use { load(it) }
}

fun signingSetting(localKey: String, envVar: String): String? =
    signingProps.getProperty(localKey)?.trim()?.takeIf { it.isNotEmpty() } ?: System.getenv(envVar)?.trim()?.takeIf { it.isNotEmpty() }

val releaseStoreFile = signingSetting("signing.storeFile", "SIGNING_STORE_FILE")
// signed only when the keystore and both passwords are there (a half-filled local.properties keeps building unsigned)
val releaseSigning = releaseStoreFile != null && file(releaseStoreFile).isFile &&
    signingSetting("signing.storePassword", "SIGNING_STORE_PASSWORD") != null &&
    signingSetting("signing.keyAlias", "SIGNING_KEY_ALIAS") != null &&
    signingSetting("signing.keyPassword", "SIGNING_KEY_PASSWORD") != null

android {
    namespace = "net.notaglitch.SolarSim"
    compileSdk = 36

    buildFeatures {
        buildConfig = true
    }

    defaultConfig {
        applicationId = "net.notaglitch.SolarSim"
        minSdk = 21
        targetSdk = 34
        versionCode = generateVersionCode()
        versionName = "8.7.1"
    }

    // Each distribution is a build type; Combined is exactly one selectable variant.

    signingConfigs {
        if (releaseSigning) {
            create("release") {
                storeFile = file(releaseStoreFile!!)
                storePassword = signingSetting("signing.storePassword", "SIGNING_STORE_PASSWORD")
                keyAlias = signingSetting("signing.keyAlias", "SIGNING_KEY_ALIAS")
                keyPassword = signingSetting("signing.keyPassword", "SIGNING_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            if (releaseSigning) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        create("standaloneDebug") {
            initWith(getByName("debug"))
            matchingFallbacks += listOf("debug")
        }
        create("standaloneRelease") {
            initWith(getByName("release"))
            matchingFallbacks += listOf("release")
            if (releaseSigning) signingConfig = signingConfigs.getByName("release")
        }
        create("playDebug") {
            initWith(getByName("debug"))
            matchingFallbacks += listOf("debug")
        }
        create("playRelease") {
            initWith(getByName("release"))
            matchingFallbacks += listOf("release")
            if (releaseSigning) signingConfig = signingConfigs.getByName("release")
        }
        create("combined") {
            initWith(getByName("release"))
            matchingFallbacks += listOf("release")
            if (releaseSigning) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    androidResources {
        noCompress += "ogg"
    }

    sourceSets {
        getByName("test") { java.directories.add("../relay") }
        listOf("standaloneDebug","standaloneRelease","combined").forEach { variant ->
            getByName(variant).java.directories.add("src/standalone/java")
        }
        listOf("playDebug","playRelease").forEach { variant ->
            getByName(variant).apply {
                manifest.srcFile("src/play/AndroidManifest.xml")
                java.directories.add("src/play/java")
                res.directories.add("src/play/res")
            }
        }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.jvmArgs("-Xmx3g")
                it.testLogging {
                    events("passed", "skipped", "failed")
                    exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
                    showExceptions = true
                    showCauses = true
                    showStackTraces = true
                    showStandardStreams = true
                }
                it.doFirst {
                    file("build/test-output/shots").mkdirs()
                    file("build/test-output/arms").mkdirs()
                    file("build/test-output/lanes").mkdirs()
                }
            }
        }
    }
}

dependencies {
    "playDebugImplementation"(libs.play.games.v2)
    "playReleaseImplementation"(libs.play.games.v2)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
}

afterEvaluate {
    tasks.withType<JavaCompile>().configureEach {
        if (name.endsWith("UnitTestJavaWithJavac")) {
            options.compilerArgumentProviders.removeIf { provider ->
                provider.javaClass.name.contains("JdkImage", ignoreCase = true) ||
                    runCatching { provider.asArguments().any { it == "--system" } }.getOrDefault(false)
            }
        }
    }
}



// Hide the unused built-in build types. The wizard lists exactly one Combined.
androidComponents {
    beforeVariants(selector().all()) { variant ->
        if (variant.buildType == "debug" || variant.buildType == "release") variant.enable = false
        when (variant.buildType) {
            "playDebug","playRelease" -> variant.minSdk = 24
        }
    }
}

// Building the literal Combined variant also builds every release APK.
tasks.matching { it.name == "assembleCombined" }.configureEach {
    dependsOn(":app:assembleStandaloneRelease", ":app:assemblePlayRelease")
}


// Collect every distribution's release and debug APK into one folder.
// Combined is a real Android Studio variant; this task runs after its assembly.
val combinedDistributions = listOf(
    "standalone" to "",
    "play" to "-gplay"
)
val collectCombinedApks = tasks.register("collectCombinedApks") {
    group = "distribution"
    description = "Gather all release and debug APKs under dist/combined"
    dependsOn(":app:assembleStandaloneRelease", ":app:assembleStandaloneDebug", ":app:assemblePlayRelease", ":app:assemblePlayDebug")
    doLast {
        val destination = rootProject.file("dist/combined")
        destination.mkdirs()
        var found = 0
        val ready = mutableListOf<Pair<File, File>>()
        combinedDistributions.forEach { (distribution, suffix) ->
            listOf("Release" to "", "Debug" to "-debug").forEach { (mode, debugSuffix) ->
                val variant = distribution + mode
                // Android Studio/AGP can put the final APK beside app/build.gradle.kts,
                // e.g. app/questRelease/, rather than app/build/outputs/apk/questRelease/.
                // Resolve the actual metadata instead of assuming one output layout.
                val candidates = listOf(
                    project.file(variant),
                    layout.buildDirectory.dir("outputs/apk/$variant").get().asFile,
                    layout.buildDirectory.dir("outputs/apk/$distribution/${mode.lowercase()}").get().asFile
                )
                val outDir = candidates.firstOrNull { directory ->
                    val manifest = directory.resolve("output-metadata.json")
                    manifest.isFile && runCatching {
                        val data = groovy.json.JsonSlurper().parse(manifest) as Map<*, *>
                        val entries = data["elements"] as List<*>
                        entries.isNotEmpty() && entries.all {
                            directory.resolve((it as Map<*, *>)["outputFile"].toString()).isFile
                        }
                    }.getOrDefault(false)
                } ?: error("Missing built APK and metadata for $variant. Searched: ${candidates.joinToString()}")

                val metadata = outDir.resolve("output-metadata.json")
                val parsed = groovy.json.JsonSlurper().parse(metadata) as Map<*, *>
                val elements = parsed["elements"] as List<*>
                elements.forEach { element ->
                    val info = element as Map<*, *>
                    val version = info["versionName"].toString().substringBefore("-")
                    val code = info["versionCode"].toString()
                    val source = outDir.resolve(info["outputFile"].toString())
                    check(source.isFile) { "Missing built APK: $source" }
                    val target = destination.resolve("SolarSimCiv-v$version-$code$suffix$debugSuffix.apk")
                    ready.add(source to target)
                    found++
                }
            }
        }
        check(found == 4) { "Expected 4 APKs, got $found" }
        check(ready.map { it.second.name }.toSet().size == found) {
            "Two APKs would receive the same output filename"
        }
        // Do not mix old version codes with the current Combined build.
        destination.listFiles()?.filter {
            it.isFile && it.name.startsWith("SolarSimCiv-v") && it.name.endsWith(".apk")
        }?.forEach { check(it.delete()) { "Cannot remove stale APK: $it" } }
        ready.forEach { (source, target) ->
            source.copyTo(target, overwrite = true)
            logger.lifecycle("[Combined] ${source.parentFile.name} -> $target (${source.length()} bytes)")
        }
        logger.lifecycle("[Combined] Collected $found APKs in $destination")
    }
}
tasks.matching { it.name == "assembleCombined" }.configureEach {
    finalizedBy(collectCombinedApks)
}

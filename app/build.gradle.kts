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

fun resolveFlavorSetting(gradleProp: String, localKey: String, envVar: String, defaultVal: String = ""): String {
    val g = providers.gradleProperty(gradleProp).orNull?.trim()
    if (!g.isNullOrEmpty()) return g
    val l = signingProps.getProperty(localKey)?.trim()
    if (!l.isNullOrEmpty()) return l
    val e = System.getenv(envVar)?.trim()
    if (!e.isNullOrEmpty()) return e
    return defaultVal
}

val playGamesProjectId = resolveFlavorSetting("playGamesProjectId", "play.gamesProjectId", "PLAY_GAMES_PROJECT_ID", "")
val playGamesProjectIdEscaped = playGamesProjectId.replace("\\", "\\\\").replace("\"", "\\\"")
val pgsSuppressProfileCreation = resolveFlavorSetting("pgsSuppressProfileCreation", "play.suppressProfileCreation", "PGS_SUPPRESS_PROFILE_CREATION", "false")
val gamejoltGameIdRaw = resolveFlavorSetting("gamejoltGameId", "gamejolt.gameId", "GAMEJOLT_GAME_ID", "1134138")
val gamejoltGameId = gamejoltGameIdRaw.toIntOrNull() ?: 1134138
val gamejoltPrivateKey = resolveFlavorSetting("gamejoltPrivateKey", "gamejolt.privateKey", "GAMEJOLT_PRIVATE_KEY", "")
val gamejoltPrivateKeyEscaped = gamejoltPrivateKey.replace("\\", "\\\\").replace("\"", "\\\"")

// Discord's Android partner SDK is a local proprietary AAR, not a Maven dependency.
// Leave it out of source control; specify -PdiscordSocialSdkDir=<extracted local SDK root>.
val discordSdkRoot = (providers.gradleProperty("discordSocialSdkDir").orNull
    ?: System.getenv("DISCORD_SOCIAL_SDK_DIR"))
    ?.trim()?.takeIf { it.isNotEmpty() }?.let { file(it) }
val discordAar = discordSdkRoot?.resolve("lib/release/discord_partner_sdk.aar")
val discordSocialEnabled = discordAar?.isFile == true &&
    discordSdkRoot?.resolve("include/discordpp.h")?.isFile == true &&
    discordSdkRoot?.resolve("jni/arm64-v8a/libdiscord_partner_sdk.so")?.isFile == true
val discordAppId = (providers.gradleProperty("discordAppId").orNull
    ?: System.getenv("SOLARSIM_DISCORD_APP_ID") ?: "1580459145897705545").trim()
require(discordAppId.matches(Regex("[0-9]{15,20}"))) { "discordAppId must be a Discord snowflake" }
// signed only when the keystore and both passwords are there (a half-filled local.properties keeps building unsigned)
val releaseSigning = releaseStoreFile != null && file(releaseStoreFile).isFile &&
    signingSetting("signing.storePassword", "SIGNING_STORE_PASSWORD") != null &&
    signingSetting("signing.keyAlias", "SIGNING_KEY_ALIAS") != null &&
    signingSetting("signing.keyPassword", "SIGNING_KEY_PASSWORD") != null

android {
    // AGP 9 creates local unit tests only for testBuildType by default;
    // the stock debug variant is disabled in this app.
    testBuildType = "standaloneDebug"
    namespace = "net.notaglitch.SolarSim"
    compileSdk = 36

    buildFeatures {
        buildConfig = true
    }

    defaultConfig {
        applicationId = "net.notaglitch.SolarSim"
        minSdk = 21
        targetSdk = 36
        versionCode = 261227200 // Alpha 0.8.8c8.7-snapshot8 (proto 86), synchronized between Android and Windows
        versionName = "Alpha 0.8.8c8.7-snapshot8"
        buildConfigField("boolean", "DISCORD_SOCIAL_ENABLED", discordSocialEnabled.toString())
        buildConfigField("String", "DISCORD_SOCIAL_APP_ID", "\"$discordAppId\"")
        buildConfigField("boolean", "ENABLE_ANDROID_DEX_MODS", "true")
        manifestPlaceholders["discordRedirectScheme"] = "discord-$discordAppId"
        manifestPlaceholders["discordAuthEnabled"] = discordSocialEnabled.toString()
        manifestPlaceholders["pgsSuppressProfileCreation"] = pgsSuppressProfileCreation
        if (discordSocialEnabled) {
            externalNativeBuild {
                cmake {
                    arguments += "-DDISCORD_SOCIAL_SDK_DIR=${discordSdkRoot!!.absolutePath.replace('\\', '/')}"
                }
            }
        }
    }

    if (discordSocialEnabled) {
        externalNativeBuild {
            cmake { path = file("src/main/cpp/CMakeLists.txt") }
        }
        packaging {
            jniLibs { pickFirsts += "**/libdiscord_partner_sdk.so" }
        }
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
            buildConfigField("String", "PGS_PROJECT_ID_OVERRIDE", "\"$playGamesProjectIdEscaped\"")
        }
        create("playRelease") {
            initWith(getByName("release"))
            matchingFallbacks += listOf("release")
            if (releaseSigning) signingConfig = signingConfigs.getByName("release")
            buildConfigField("String", "PGS_PROJECT_ID_OVERRIDE", "\"$playGamesProjectIdEscaped\"")
        }
        create("gamejoltDebug") {
            initWith(getByName("debug"))
            matchingFallbacks += listOf("debug")
            buildConfigField("int", "GAMEJOLT_GAME_ID", gamejoltGameId.toString())
            buildConfigField("String", "GAMEJOLT_PRIVATE_KEY", "\"$gamejoltPrivateKeyEscaped\"")
        }
        create("gamejoltRelease") {
            initWith(getByName("release"))
            matchingFallbacks += listOf("release")
            if (releaseSigning) signingConfig = signingConfigs.getByName("release")
            buildConfigField("int", "GAMEJOLT_GAME_ID", gamejoltGameId.toString())
            buildConfigField("String", "GAMEJOLT_PRIVATE_KEY", "\"$gamejoltPrivateKeyEscaped\"")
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
            getByName(variant).apply {
                java.directories.add("src/standalone/java")
                res.directories.add("src/standalone/res")
                manifest.srcFile("src/standalone/AndroidManifest.xml")
            }
        }
        listOf("playDebug","playRelease").forEach { variant ->
            getByName(variant).apply {
                manifest.srcFile("src/play/AndroidManifest.xml")
                java.directories.add("src/play/java")
                res.directories.add("src/play/res")
            }
        }
        listOf("gamejoltDebug","gamejoltRelease").forEach { variant ->
            getByName(variant).apply {
                manifest.srcFile("src/gamejolt/AndroidManifest.xml")
                java.directories.add("src/gamejolt/java")
                res.directories.add("src/gamejolt/res")
            }
        }
    }

    val testOutput = file("build/test-output") // a plain File, so the configuration cache can keep it
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.jvmArgs("-Xmx3g")
                it.systemProperty("solarsim.loadingScreens", "off")
                // 4 test JVMs side by side (about 12 GB). Co-op and relay tests use fixed local ports, so two of them
                // landing at the same moment can clash: if one fails on a port, run it alone
                it.maxParallelForks = 4
                it.testLogging {
                    events("skipped", "failed") // passing tests are in build/reports, the console only shows trouble
                    exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
                    showExceptions = true
                    showCauses = true
                    showStackTraces = true
                    showStandardStreams = false
                }
                it.doFirst {
                    for (folder in listOf("shots", "arms", "lanes")) File(testOutput, folder).mkdirs()
                }
            }
        }
    }
}

dependencies {
    // FileProvider allows Android's system package installer to read the verified APK.
    implementation("androidx.core:core:1.13.1")
    implementation("net.notaglitch.solarsim:solarsim-api:0.2.0-0.8.8c8.7-snapshot8")
    implementation("net.notaglitch.solarsim:solarsim-sandbox:0.2.0-0.8.8c8.7-snapshot8")
    "playDebugImplementation"(libs.play.games.v2)
    "playReleaseImplementation"(libs.play.games.v2)
    "gamejoltDebugImplementation"(files("libs-gamejolt/GJAPI.jar"))
    "gamejoltReleaseImplementation"(files("libs-gamejolt/GJAPI.jar"))
    if (discordSocialEnabled) {
        implementation(files(discordAar!!))
        implementation("androidx.browser:browser:1.8.0")
    }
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


androidComponents {
    onVariants(selector().all()) { variant ->
        // Match the Combined filename convention for every direct APK build.
        val suffix = when (variant.buildType) {
            "standaloneRelease", "combined" -> ""
            "standaloneDebug" -> "-debug"
            "playRelease" -> "-gplay"
            "playDebug" -> "-gplay-debug"
            "gamejoltRelease" -> "-gamejolt"
            "gamejoltDebug" -> "-gamejolt-debug"
            else -> return@onVariants
        }
        variant.outputs.forEach { output ->
            // Same output-naming technique used by AchievementTracker.
            val version = output.versionName.get().removePrefix("Alpha ")
            val code = output.versionCode.get()
            output.outputFileName.set("SolarSimCiv-v$version-$code$suffix.apk")
        }
    }
}

// Collect every distribution's release and debug APK into one folder.
// Combined is a real Android Studio variant; this task runs after its assembly.
val combinedDistributions = listOf(
    "standalone" to "",
    "play" to "-gplay",
    "gamejolt" to "-gamejolt"
)
val collectCombinedApks = tasks.register("collectCombinedApks") {
    // reads the project while it runs: such builds skip the configuration cache (gradle.properties) instead of failing
    notCompatibleWithConfigurationCache("uses the project at execution time")
    group = "distribution"
    description = "Gather all release and debug APKs under dist/combined"
    dependsOn(
        ":app:assembleStandaloneRelease", ":app:assembleStandaloneDebug",
        ":app:assemblePlayRelease", ":app:assemblePlayDebug",
        ":app:assembleGamejoltRelease", ":app:assembleGamejoltDebug"
    )
    doLast {
        val destination = rootProject.file("dist/combined")
        // Android Studio's Generate Signed APK wizard uses app/combined, not dist/combined.
        // Mirror the complete collection there, as AchievementTracker does.
        var found = 0
        val versionCodes = mutableSetOf<String>()
        val ready = mutableListOf<Pair<File, File>>()
        combinedDistributions.forEach { (distribution, suffix) ->
            listOf("Release" to "", "Debug" to "-debug").forEach { (mode, debugSuffix) ->
                val variant = distribution + mode
                // Combined itself is a standalone release build. Reuse its APK for the
                // standalone release in the collection, preserving wizard-supplied signing.
                val sourceVariant = if (distribution == "standalone" && mode == "Release") "combined" else variant
                // Android Studio/AGP can put the final APK beside app/build.gradle.kts,
                // e.g. app/questRelease/, rather than app/build/outputs/apk/questRelease/.
                // Resolve the actual metadata instead of assuming one output layout.
                val injectedOutput = project.findProperty("android.injected.build.output.dir")?.toString()
                val candidates = listOfNotNull(
                    project.file(sourceVariant),
                    layout.buildDirectory.dir("outputs/apk/$sourceVariant").get().asFile,
                    injectedOutput?.let { File(it, sourceVariant) },
                    injectedOutput?.let { File(it) }
                ).distinct()
                // Prefer the current build output over a stale Android Studio export.
                val outDir = candidates.filter { directory ->
                    val manifest = directory.resolve("output-metadata.json")
                    manifest.isFile && runCatching {
                        val data = groovy.json.JsonSlurper().parse(manifest) as Map<*, *>
                        val entries = data["elements"] as List<*>
                        entries.isNotEmpty() && entries.all {
                            directory.resolve((it as Map<*, *>)["outputFile"].toString()).isFile
                        }
                    }.getOrDefault(false)
                }.maxByOrNull { it.resolve("output-metadata.json").lastModified() }
                    ?: error("Missing built APK and metadata for $variant. Searched: ${candidates.joinToString()}")

                val metadata = outDir.resolve("output-metadata.json")
                val parsed = groovy.json.JsonSlurper().parse(metadata) as Map<*, *>
                val elements = parsed["elements"] as List<*>
                elements.forEach { element ->
                    val info = element as Map<*, *>
                    val version = info["versionName"].toString().removePrefix("Alpha ")
                    val code = info["versionCode"].toString()
                    versionCodes.add(code)
                    val source = outDir.resolve(info["outputFile"].toString())
                    check(source.isFile) { "Missing built APK: $source" }
                    val target = destination.resolve("SolarSimCiv-v$version-$code$suffix$debugSuffix.apk")
                    ready.add(source to target)
                    found++
                }
            }
        }
        check(found == 6) { "Expected 6 APKs, got $found" }
        check(versionCodes.size == 1) { "Variants have different version codes: $versionCodes" }
        check(ready.map { it.second.name }.toSet().size == found) {
            "Two APKs would receive the same output filename"
        }
        // Copy into a release folder for CI and the Android Studio output folder
        // for Generate Signed APK. Never delete the current build's source APK.
        val keep = ready.map { it.second.name }.toSet()
        listOf(destination, project.file("combined")).distinct().forEach { targetDir ->
            targetDir.mkdirs()
            targetDir.listFiles()?.filter { file ->
                file.isFile && file.extension == "apk" &&
                    (file.name.startsWith("SolarSimCiv-v") || file.name.startsWith("app-combined")) &&
                    file.name !in keep
            }?.forEach { stale ->
                check(stale.delete()) { "Cannot remove stale APK: $stale" }
            }
            ready.forEach { (source, namedTarget) ->
                val target = targetDir.resolve(namedTarget.name)
                if (source.canonicalFile != target.canonicalFile) source.copyTo(target, overwrite = true)
                logger.lifecycle("[Combined] ${source.parentFile.name} -> $target (${source.length()} bytes)")
            }
        }
        logger.lifecycle("[Combined] Collected $found APKs in $destination and app/combined")
    }
}
// Follow AchievementTracker: do not replace AGP's task dependencies.
// Build the other distributions, then mirror all resulting APKs into Combined.
afterEvaluate {
    tasks.named("assembleCombined") {
        dependsOn(
            ":app:assembleStandaloneRelease", ":app:assembleStandaloneDebug",
            ":app:assemblePlayRelease", ":app:assemblePlayDebug",
            ":app:assembleGamejoltRelease", ":app:assembleGamejoltDebug"
        )
        finalizedBy(collectCombinedApks)
    }
}


// Keep APK and AAB outputs independent: the wizard's APK selection assembles,
// while its AAB selection bundles. Both use the same variant suffix names.
val solarSimBundleFileProviders = mutableMapOf<String, org.gradle.api.provider.Provider<org.gradle.api.file.RegularFile>>()
val solarSimBundleOutputNames = mutableMapOf<String, String>()
val solarSimNamingSuffixes = mapOf(
    "standaloneRelease" to "",
    "standaloneDebug" to "-debug",
    "playRelease" to "-gplay",
    "playDebug" to "-gplay-debug",
    "gamejoltRelease" to "-gamejolt",
    "gamejoltDebug" to "-gamejolt-debug",
    "combined" to ""
)
androidComponents {
    onVariants(selector().all()) { variant ->
        val suffix = solarSimNamingSuffixes[variant.buildType] ?: return@onVariants
        val version = variant.outputs.first().versionName.get().removePrefix("Alpha ")
        val code = variant.outputs.first().versionCode.get()
        val desired = "SolarSimCiv-v$version-$code$suffix.aab"
        val original = variant.artifacts.get(com.android.build.api.artifact.SingleArtifact.BUNDLE)
        val variantName = variant.name
        solarSimBundleFileProviders[variantName] = original
        solarSimBundleOutputNames[variantName] = desired
        val cap = variantName.replaceFirstChar { it.uppercaseChar() }
        val publish = tasks.register("publish${cap}NamedBundle") {
            // reads the project while it runs: such builds skip the configuration cache (gradle.properties) instead of failing
            notCompatibleWithConfigurationCache("uses the project at execution time")
            group = "distribution"
            description = "Stage the named $variantName AAB"
            inputs.file(original)
            doLast {
                val source = original.get().asFile
                check(source.isFile) { "Missing final AAB: $source" }
                val injected = project.findProperty("android.injected.build.output.dir")?.toString()
                val directories = listOfNotNull(
                    source.parentFile,
                    project.file(variantName),
                    injected?.let { File(it) }
                ).distinctBy { it.canonicalPath }
                directories.forEach { directory ->
                    check(directory.isDirectory || directory.mkdirs()) { "Cannot create $directory" }
                    val target = directory.resolve(desired)
                    if (source.canonicalFile != target.canonicalFile) source.copyTo(target, overwrite = true)
                    // Individual builds expose one current versioned AAB per variant.
                    // Never remove the original file that AGP/Android Studio tracks.
                    directory.listFiles()?.filter { candidate ->
                        candidate.isFile && candidate.extension == "aab" &&
                            candidate.name.startsWith("SolarSimCiv-v") &&
                            candidate.name != desired &&
                            candidate.canonicalFile != source.canonicalFile
                    }?.forEach { stale ->
                        check(stale.delete()) { "Cannot remove stale AAB: $stale" }
                    }
                }
                logger.lifecycle("[AAB] $variantName -> $desired")
            }
        }
        tasks.matching { it.name == "bundle$cap" }.configureEach {
            finalizedBy(publish)
        }
    }
}

val collectCombinedBundles = tasks.register("collectCombinedBundles") {
    // reads the project while it runs: such builds skip the configuration cache (gradle.properties) instead of failing
    notCompatibleWithConfigurationCache("uses the project at execution time")
    group = "distribution"
    description = "Collect every distribution AAB in the Combined output"
    doLast {
        val ready = mutableListOf<Pair<File, String>>()
        val codes = mutableSetOf<String>()
        combinedDistributions.forEach { (distribution, suffix) ->
            listOf("Release" to "", "Debug" to "-debug").forEach { (mode, debugSuffix) ->
                val sourceVariant = if (distribution == "standalone" && mode == "Release") "combined"
                    else distribution + mode
                val provider = solarSimBundleFileProviders[sourceVariant]
                    ?: error("No AAB artifact for $sourceVariant")
                val source = provider.get().asFile
                check(source.isFile) { "Missing AAB: $source" }
                val filename = solarSimBundleOutputNames[sourceVariant]
                    ?: error("Missing AAB filename for $sourceVariant")
                val versionCode = Regex("SolarSimCiv-v[0-9]+\\.[0-9]+\\.[0-9]+(?:c[0-9]+(?:\\.[0-9]+)?)?(?:-snapshot[0-9]+)?-([0-9]+)")
                    .find(filename)?.groupValues?.get(1) ?: error("Invalid filename $filename")
                codes.add(versionCode)
                ready.add(source to filename)
            }
        }
        check(ready.size == 6) { "Expected 6 AABs, got ${ready.size}" }
        check(codes.size == 1) { "Inconsistent AAB version codes: $codes" }
        check(ready.map { it.second }.distinct().size == ready.size) { "Duplicate AAB names" }
        val combined = solarSimBundleFileProviders["combined"]!!.get().asFile
        val injected = project.findProperty("android.injected.build.output.dir")?.toString()
        val directories = listOfNotNull(
            rootProject.file("dist/combined"), project.file("combined"),
            combined.parentFile, injected?.let { File(it) }
        ).distinctBy { it.canonicalPath }
        directories.forEach { directory ->
            check(directory.isDirectory || directory.mkdirs()) { "Cannot create $directory" }
            val keep = ready.map { it.second }.toSet()
            directory.listFiles()?.filter {
                it.isFile && it.extension == "aab" &&
                    it.name.startsWith("SolarSimCiv-v") && it.name !in keep
            }?.forEach { stale -> check(stale.delete()) { "Cannot delete stale $stale" } }
            ready.forEach { (source, name) ->
                val target = directory.resolve(name)
                if (source.canonicalFile != target.canonicalFile) source.copyTo(target, overwrite = true)
                logger.lifecycle("[Combined AAB] $name -> $directory")
            }
        }
        logger.lifecycle("[Combined AAB] Collected ${ready.size} AAB files; APK assembly is separate")
    }
}
afterEvaluate {
    tasks.named("bundleCombined") {
        dependsOn(
            ":app:bundleStandaloneRelease", ":app:bundleStandaloneDebug",
            ":app:bundlePlayRelease", ":app:bundlePlayDebug",
            ":app:bundleGamejoltRelease", ":app:bundleGamejoltDebug"
        )
        finalizedBy(collectCombinedBundles)
    }
}

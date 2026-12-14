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

// Release signing: Android refuses to install an unsigned APK. The keystore and its passwords never go in the repo:
// they come from local.properties (signing.storeFile, signing.storePassword, signing.keyAlias, signing.keyPassword)
// or from environment variables in CI (SIGNING_STORE_FILE, SIGNING_STORE_PASSWORD, SIGNING_KEY_ALIAS,
// SIGNING_KEY_PASSWORD). Signed only when all four are there; otherwise the release APK stays unsigned, as before.
val signingProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.isFile) f.inputStream().use { load(it) }
}

fun signingSetting(localKey: String, envVar: String): String? =
    signingProps.getProperty(localKey)?.trim()?.takeIf { it.isNotEmpty() } ?: System.getenv(envVar)?.trim()?.takeIf { it.isNotEmpty() }

val releaseStoreFile = signingSetting("signing.storeFile", "SIGNING_STORE_FILE")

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

val releaseSigning = releaseStoreFile != null && file(releaseStoreFile).isFile &&
    signingSetting("signing.storePassword", "SIGNING_STORE_PASSWORD") != null &&
    signingSetting("signing.keyAlias", "SIGNING_KEY_ALIAS") != null &&
    signingSetting("signing.keyPassword", "SIGNING_KEY_PASSWORD") != null

/**
 * The native XR library (../xr-native) is built when the NDK and CMake are installed (Android Studio > SDK Manager >
 * SDK Tools) and the prebuilt Filament / OpenXR packages are in xr-deps (default ../../xr-deps; see
 * xr-native/README.md). Otherwise the APK is built without it and XrActivity falls back to the flat game.
 * local.properties may set xr.deps.dir and meta.platform.sdk.dir (the Meta Horizon Platform SDK: never committed).
 */
object xrNative {
    lateinit var deps: File
    var metaSdk: File? = null
    var ndkVersion = ""
    var cmakeVersion = ""
    var build = false
}
run {
    val props = Properties()
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { props.load(it) }
    val sdk = (props.getProperty("sdk.dir") ?: System.getenv("ANDROID_HOME"))?.let { File(it) }
    fun version(name: String): List<Int> = name.split('.').map { it.toIntOrNull() ?: 0 }
    val byVersion = Comparator<String> { a, b ->
        val x = version(a)
        val y = version(b)
        (0 until maxOf(x.size, y.size)).map { x.getOrElse(it) { 0 }.compareTo(y.getOrElse(it) { 0 }) }.firstOrNull { it != 0 } ?: 0
    }
    fun newest(dir: String): String? =
        sdk?.resolve(dir)?.listFiles()?.filter { it.isDirectory }?.map { it.name }?.maxWithOrNull(byVersion)
    xrNative.deps = file(props.getProperty("xr.deps.dir") ?: "../../xr-deps")
    xrNative.metaSdk = props.getProperty("meta.platform.sdk.dir")?.let { File(it) }?.takeIf { File(it, "Include/OVR_Platform.h").exists() }
    val ndk = newest("ndk")
    val cmake = newest("cmake")
    xrNative.ndkVersion = ndk ?: ""
    xrNative.cmakeVersion = cmake ?: ""
    xrNative.build = ndk != null && cmake != null && xrNative.deps.resolve("filament-android").exists()
    if (!xrNative.build) {
        logger.warn("xr-native: not building the native XR library (needs the NDK, SDK CMake and ${xrNative.deps}/filament-android): " +
            "the APK falls back to the flat game")
    }
}

android {
    namespace = "net.notaglitch.SolarSim"
    compileSdk = 36

    buildFeatures {
        buildConfig = true
    }

    defaultConfig {
        applicationId = "net.notaglitch.SolarSim"
        minSdk = 21
        targetSdk = 36
        versionCode = generateVersionCode()
        versionName = "0.8.8c3"
        buildConfigField("boolean", "DISCORD_SOCIAL_ENABLED", discordSocialEnabled.toString())
        buildConfigField("String", "DISCORD_SOCIAL_APP_ID", "\"$discordAppId\"")
        manifestPlaceholders["discordRedirectScheme"] = "discord-$discordAppId"
        manifestPlaceholders["discordAuthEnabled"] = discordSocialEnabled.toString()
        if (discordSocialEnabled) {
            externalNativeBuild {
                cmake {
                    arguments += "-DDISCORD_SOCIAL_SDK_DIR=${discordSdkRoot!!.absolutePath.replace('\\', '/')}"
                }
            }
        }
    }

    if (discordSocialEnabled) {
        packaging {
            jniLibs { pickFirsts += "**/libdiscord_partner_sdk.so" }
        }
    }

    // Each distribution is a build type; Combined is exactly one selectable variant.

    // Native XR CMake remains authoritative for Quest/Android XR.
    // In flat fallback mode Discord JNI CMake becomes the sole native root.
    if (discordSocialEnabled && !xrNative.build) {
        externalNativeBuild {
            cmake { path = file("src/main/cpp/CMakeLists.txt") }
        }
    }
    if (xrNative.build) {
        ndkVersion = xrNative.ndkVersion
        defaultConfig {
            externalNativeBuild {
                cmake {
                    arguments += listOf("-DSSXR_DEPS_DIR=${xrNative.deps.absolutePath}", "-DSSXR_BUILD_TESTS=OFF")
                }
            }
        }
        externalNativeBuild {
            cmake {
                path = file("../xr-native/CMakeLists.txt")
                version = xrNative.cmakeVersion
            }
        }
    }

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
        create("questDebug") {
            initWith(getByName("debug"))
            matchingFallbacks += listOf("debug")
            applicationIdSuffix = ".xr.debug"
            versionNameSuffix = "-quest"
            ndk { abiFilters += listOf("arm64-v8a") }
            if (xrNative.build && xrNative.metaSdk != null) {
                externalNativeBuild {
                    cmake {
                        arguments += listOf("-DENABLE_META_PLATFORM=ON",
                            "-DMETA_PLATFORM_SDK_DIR=" + xrNative.metaSdk!!.absolutePath)
                    }
                }
            }
        }
        create("questRelease") {
            initWith(getByName("release"))
            matchingFallbacks += listOf("release")
            if (releaseSigning) signingConfig = signingConfigs.getByName("release")
            applicationIdSuffix = ".xr"
            versionNameSuffix = "-quest"
            ndk { abiFilters += listOf("arm64-v8a") }
            if (xrNative.build && xrNative.metaSdk != null) {
                externalNativeBuild {
                    cmake {
                        arguments += listOf("-DENABLE_META_PLATFORM=ON",
                            "-DMETA_PLATFORM_SDK_DIR=" + xrNative.metaSdk!!.absolutePath)
                    }
                }
            }
        }
        create("androidXrDebug") {
            initWith(getByName("debug"))
            matchingFallbacks += listOf("debug")
            applicationIdSuffix = ".xr.debug"
            versionNameSuffix = "-androidxr"
            ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
        }
        create("androidXrRelease") {
            initWith(getByName("release"))
            matchingFallbacks += listOf("release")
            if (releaseSigning) signingConfig = signingConfigs.getByName("release")
            applicationIdSuffix = ".xr"
            versionNameSuffix = "-androidxr"
            ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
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
        listOf("questDebug","questRelease").forEach { variant ->
            getByName(variant).apply {
                manifest.srcFile("src/quest/AndroidManifest.xml")
                java.directories.add("src/quest/java")
                java.directories.add("src/xr/java")
                java.directories.add("../xr-native/java")
                res.directories.add("src/quest/res")
                if (xrNative.metaSdk != null) jniLibs.directories.add(File(xrNative.metaSdk!!,"Android/libs").path)
            }
        }
        listOf("androidXrDebug","androidXrRelease").forEach { variant ->
            getByName(variant).apply {
                manifest.srcFile("src/androidXr/AndroidManifest.xml")
                java.directories.add("src/xr/java")
                java.directories.add("../xr-native/java")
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
                it.maxParallelForks = 4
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
    "questDebugImplementation"(libs.openxr.loader)
    "questReleaseImplementation"(libs.openxr.loader)
    "androidXrDebugImplementation"(libs.openxr.loader)
    "androidXrReleaseImplementation"(libs.openxr.loader)
    "androidXrDebugImplementation"(libs.play.games.v2)
    "androidXrReleaseImplementation"(libs.play.games.v2)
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
            "questDebug","questRelease" -> variant.minSdk = 29
            "androidXrDebug","androidXrRelease" -> variant.minSdk = 34
        }
    }
}


androidComponents {
    onVariants(selector().all()) { variant ->
        // The same exact version/suffix naming is used by individual builds.
        val suffix = when (variant.buildType) {
            "standaloneRelease", "combined" -> "-OVR"
            "standaloneDebug" -> "-OVR-debug"
            "androidXrRelease" -> "-OVR-gplay"
            "androidXrDebug" -> "-OVR-gplay-debug"
            "questRelease" -> "-OVR-meta"
            "questDebug" -> "-OVR-meta-debug"
            else -> return@onVariants
        }
        variant.outputs.forEach { output ->
            // Same output-naming technique used by AchievementTracker.
            val version = output.versionName.get().substringBefore("-")
            val code = output.versionCode.get()
            output.outputFileName.set("SolarSimCiv-v$version-$code$suffix.apk")
        }
    }
}

// Collect every distribution's release and debug APK into one folder.
// Combined is a real Android Studio variant; this task runs after its assembly.
val combinedDistributions = listOf(
    "standalone" to "-OVR",
    "androidXr" to "-OVR-gplay",
    "quest" to "-OVR-meta"
)
val collectCombinedApks = tasks.register("collectCombinedApks") {
    group = "distribution"
    description = "Gather all release and debug APKs under dist/combined"
    dependsOn(":app:assembleStandaloneRelease", ":app:assembleStandaloneDebug", ":app:assembleAndroidXrRelease", ":app:assembleAndroidXrDebug", ":app:assembleQuestRelease", ":app:assembleQuestDebug")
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
                    val version = info["versionName"].toString().substringBefore("-")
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
        dependsOn(":app:assembleStandaloneRelease", ":app:assembleStandaloneDebug", ":app:assembleQuestRelease", ":app:assembleQuestDebug", ":app:assembleAndroidXrRelease", ":app:assembleAndroidXrDebug")
        finalizedBy(collectCombinedApks)
    }
}


// Keep APK and AAB outputs independent: the wizard's APK selection assembles,
// while its AAB selection bundles. Both use the same variant suffix names.
val solarSimBundleFileProviders = mutableMapOf<String, org.gradle.api.provider.Provider<org.gradle.api.file.RegularFile>>()
val solarSimBundleOutputNames = mutableMapOf<String, String>()
val solarSimNamingSuffixes = mapOf(
    "standaloneRelease" to "-OVR",
    "standaloneDebug" to "-OVR-debug",
    "androidXrRelease" to "-OVR-gplay",
    "androidXrDebug" to "-OVR-gplay-debug",
    "questRelease" to "-OVR-meta",
    "questDebug" to "-OVR-meta-debug",
    "combined" to "-OVR"
)
androidComponents {
    onVariants(selector().all()) { variant ->
        val suffix = solarSimNamingSuffixes[variant.buildType] ?: return@onVariants
        val version = variant.outputs.first().versionName.get().substringBefore("-")
        val code = variant.outputs.first().versionCode.get()
        val desired = "SolarSimCiv-v$version-$code$suffix.aab"
        val original = variant.artifacts.get(com.android.build.api.artifact.SingleArtifact.BUNDLE)
        solarSimBundleFileProviders[variant.name] = original
        solarSimBundleOutputNames[variant.name] = desired
        val cap = variant.name.replaceFirstChar { it.uppercaseChar() }
        val publish = tasks.register("publish${cap}NamedBundle") {
            group = "distribution"
            description = "Stage the named ${variant.name} AAB"
            inputs.file(original)
            doLast {
                val source = original.get().asFile
                check(source.isFile) { "Missing final AAB: $source" }
                val injected = project.findProperty("android.injected.build.output.dir")?.toString()
                val directories = listOfNotNull(
                    source.parentFile,
                    project.file(variant.name),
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
                logger.lifecycle("[AAB] ${variant.name} -> $desired")
            }
        }
        tasks.matching { it.name == "bundle$cap" }.configureEach {
            finalizedBy(publish)
        }
    }
}

val collectCombinedBundles = tasks.register("collectCombinedBundles") {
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
                val versionCode = Regex("SolarSimCiv-v[0-9]+\\.[0-9]+\\.[0-9]+(?:c[0-9]+)?-([0-9]+)")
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
        dependsOn(":app:bundleStandaloneRelease", ":app:bundleStandaloneDebug", ":app:bundleAndroidXrRelease", ":app:bundleAndroidXrDebug", ":app:bundleQuestRelease", ":app:bundleQuestDebug")
        finalizedBy(collectCombinedBundles)
    }
}


// Meta Horizon's immersive Quest acceptance check requires targetSdkVersion 34.
// AGP 9.2 does not expose a per-build-type targetSdk DSL setting (its Variant
// API only provides a read-only targetSdkVersion). Use AGP's official merged-
// manifest transformation point for only the two Quest variants. Other
// distributions keep the global targetSdk 36 and compileSdk 36 unchanged.
abstract class MetaQuestTargetSdk34ManifestTask : org.gradle.api.DefaultTask() {
    @get:org.gradle.api.tasks.InputFile
    abstract val inputManifest: org.gradle.api.file.RegularFileProperty

    @get:org.gradle.api.tasks.OutputFile
    abstract val outputManifest: org.gradle.api.file.RegularFileProperty

    @org.gradle.api.tasks.TaskAction
    fun rewriteManifest() {
        val source = inputManifest.get().asFile.readText()
        val sdkAttribute = Regex("android:targetSdkVersion=\"[0-9]+\"")
        check(sdkAttribute.containsMatchIn(source)) {
            "Quest merged manifest is missing android:targetSdkVersion"
        }
        val target = outputManifest.get().asFile
        check(target.parentFile.isDirectory || target.parentFile.mkdirs()) {
            "Cannot create output directory for Quest manifest"
        }
        target.writeText(sdkAttribute.replace(source, "android:targetSdkVersion=\"34\""))
    }
}

androidComponents {
    onVariants(selector().all()) { variant ->
        if (variant.buildType == "questRelease" || variant.buildType == "questDebug") {
            val capitalized = variant.name.replaceFirstChar { it.uppercaseChar() }
            val task = tasks.register<MetaQuestTargetSdk34ManifestTask>(
                "apply${capitalized}TargetSdk34"
            )
            variant.artifacts.use(task)
                .wiredWithFiles(
                    MetaQuestTargetSdk34ManifestTask::inputManifest,
                    MetaQuestTargetSdk34ManifestTask::outputManifest
                )
                .toTransform(com.android.build.api.artifact.SingleArtifact.MERGED_MANIFEST)
        }
    }
}

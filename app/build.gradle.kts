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
        targetSdk = 34
        versionCode = generateVersionCode()
        versionName = "8.7.1"
    }

    // XR builds (this branch): Quest, Android XR, plus a standalone flatscreen Android variant.
    // XR builds (this branch): "quest" for Meta Quest 2 / 3 (Meta Horizon Platform when its SDK is set up), "androidXr" for
    // Android XR headsets and Google's Android XR Emulator (Google Play Games Services v2). Both run the same game and
    // the same native renderer (../xr-native); XrActivity is the launcher, MainActivity the flat fallback.
    flavorDimensions += "xrTarget"
    productFlavors {
        create("standalone") {
            dimension = "xrTarget"
            isDefault = true
            // The main manifest launches MainActivity; no XR-only Java sources or headset features.
        }
        create("quest") {
            dimension = "xrTarget"
            minSdk = 29
            applicationIdSuffix = ".xr"
            versionNameSuffix = "-quest"
            ndk { abiFilters += "arm64-v8a" }
            if (xrNative.build && xrNative.metaSdk != null) {
                externalNativeBuild {
                    cmake {
                        arguments += listOf("-DENABLE_META_PLATFORM=ON", "-DMETA_PLATFORM_SDK_DIR=${xrNative.metaSdk!!.absolutePath}")
                    }
                }
            }
        }
        create("androidXr") {
            dimension = "xrTarget"
            minSdk = 34 // Android XR is Android 14
            applicationIdSuffix = ".xr"
            versionNameSuffix = "-androidxr"
            ndk { abiFilters += listOf("arm64-v8a", "x86_64") } // x86_64: Google's Android XR Emulator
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
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
        getByName("test") {
            java.directories.add("../relay")
        }
        // the XR host (XrActivity) and the shared XR Java (XrNative, XrWorldPacker, XrHudSurface...) in both flavors
        getByName("quest") {
            java.directories.add("src/xr/java")
            java.directories.add("../xr-native/java")
            if (xrNative.metaSdk != null) jniLibs.directories.add(File(xrNative.metaSdk!!, "Android/libs").path)
        }
        getByName("androidXr") {
            java.directories.add("src/xr/java")
            java.directories.add("../xr-native/java")
            java.directories.add("src/play/java") // PlayGamesServices, shared with main's play flavor
            res.directories.add("src/play/res")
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
    "questImplementation"(libs.openxr.loader) // XR library only for headset flavors
    "androidXrImplementation"(libs.openxr.loader)
    "androidXrImplementation"(libs.play.games.v2)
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


// Like AchievementTracker, register Combined as an actual Android build type.
android {
    buildTypes {
        create("combined") {
            initWith(getByName("release"))
            matchingFallbacks += listOf("release")
            if (releaseSigning) signingConfig = signingConfigs.getByName("release")
        }
    }
}

// Selecting a Combined variant also compiles all three release distributions.
// Android Studio's signing wizard only signs its selected variant unless
// shared release signing credentials are configured in Gradle.
tasks.matching {
    it.name.startsWith("assemble") &&
        it.name.endsWith("Combined") &&
        it.name != "assembleCombined"
}.configureEach {
    dependsOn(":app:assembleStandaloneRelease", ":app:assembleQuestRelease", ":app:assembleAndroidXrRelease")
}

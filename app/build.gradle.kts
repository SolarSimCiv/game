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

    // store builds: "play" has Google Play Games (achievements, leaderboards), "standalone" has no Google services at
    // all (GitHub releases, sideloading, de-Googled phones, fast CI)
    flavorDimensions += "store"
    productFlavors {
        create("play") {
            dimension = "store"
            minSdk = 24 // Play Games Services v2 needs Android 7.0; standalone keeps minSdk 21
        }
        create("standalone") {
            dimension = "store"
            isDefault = true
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
    "playImplementation"(libs.play.games.v2)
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


// Like AchievementTracker, expose "combined" as a real Android build type.
// Android Studio will list it alongside Debug and Release for each distribution flavor.
android {
    buildTypes {
        create("combined") {
            initWith(getByName("release"))
            matchingFallbacks += listOf("release")
            if (releaseSigning) signingConfig = signingConfigs.getByName("release")
        }
    }
}

// Signing a Combined variant also compiles the other release distributions.
// Only the selected variant receives Android Studio's wizard-supplied signing
// overrides; configure shared Gradle signing to sign every output together.
tasks.matching {
    it.name.startsWith("assemble") &&
        it.name.endsWith("Combined") &&
        it.name != "assembleCombined"
}.configureEach {
    dependsOn(":app:assembleStandaloneRelease", ":app:assemblePlayRelease")
}

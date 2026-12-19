import org.teavm.gradle.api.OptimizationLevel

plugins {
    java
    id("org.teavm") version "0.17.1"
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

val generatedBuildConfigDir = layout.buildDirectory.dir("generated/buildconfig/java")

fun parseAppVersionName(): String {
    val appBuild = file("../app/build.gradle.kts").readText()
    val m = Regex("""versionName\s*=\s*"([^"]+)"""").find(appBuild)
    return m?.groupValues?.get(1) ?: "0.8.8c8.4"
}

fun parseAppVersionCode(): Int {
    val appBuild = file("../app/build.gradle.kts").readText()
    val m = Regex("""versionCode\s*=\s*(\d+)""").find(appBuild)
    return m?.groupValues?.get(1)?.toIntOrNull() ?: 261218000
}

val generateBuildConfig = tasks.register("generateBuildConfig") {
    val outDir = generatedBuildConfigDir
    val versionName = parseAppVersionName()
    val versionCode = parseAppVersionCode()
    outputs.dir(outDir)
    doLast {
        val pkgDir = outDir.get().asFile.resolve("net/notaglitch/SolarSim")
        pkgDir.mkdirs()
        pkgDir.resolve("BuildConfig.java").writeText(
            """
            package net.notaglitch.SolarSim;

            public final class BuildConfig {
                public static final boolean DEBUG = false;
                public static final String APPLICATION_ID = "net.notaglitch.SolarSim";
                public static final String BUILD_TYPE = "release";
                public static final int VERSION_CODE = $versionCode;
                public static final String VERSION_NAME = "$versionName";
                public static final String DISCORD_APP_ID = "1580459145897705545";
            }
            """.trimIndent() + "\n"
        )
    }
}

val sharedJavaDir = layout.buildDirectory.dir("generated/shared/java")

val syncSharedJava = tasks.register<Sync>("syncSharedJava") {
    notCompatibleWithConfigurationCache("patches generated shared java")
    from("../app/src/main/java") {
        // Android-only & desktop-only files replaced by console/core overrides
        exclude("**/MainActivity.java")
        exclude("**/AndroidPads.java")
        exclude("**/PadStrip.java")
        exclude("**/AndroidDiscordSocial.java")
        exclude("**/AndroidLauncherScreen.java")
        exclude("**/NagAndroidStore.java")
        exclude("**/NagAndroidAvatar.java")
        exclude("**/NagAndroidFriends.java")
        exclude("**/DiscordAndroidTokenStore.java")
        exclude("**/CrashReport.java")
        // Replaced by console/core/src/main/java/net/notaglitch/SolarSim/* drop-in overrides
        exclude("**/Net.java")
        exclude("**/Online.java")
        exclude("**/NagApi.java")
        exclude("**/NagController.java")
        exclude("**/RelayDirectory.java")
        exclude("**/MultiplayerAccountCrypto.java")
        exclude("**/CivName.java")
        exclude("**/SolarSimLog.java")
    }
    into(sharedJavaDir)
    doLast {
        // Surgical TeaVM C compatibility patches applied ONLY to the copied build tree
        // (leaves app/src/main/java completely untouched for Android & Desktop).
        val base = sharedJavaDir.get().asFile.resolve("net/notaglitch/SolarSim")
        val bench = base.resolve("Benchmark.java")
        if (bench.isFile) {
            val orig = bench.readText()
            val patched = orig
                .replace("static Uploader uploader = json -> post(UPLOAD_URL, json);",
                         "static Uploader uploader = json -> null;")
                .replace("rt.availableProcessors()", "1")
                .replace("rt.maxMemory()", "0L")
            if (patched != orig) bench.writeText(patched)
        }
        val sim = base.resolve("SimView.java")
        if (sim.isFile) {
            val orig = sim.readText()
            val patched = orig
                .replace("java.net.InetSocketAddress a = Online.decode(code);",
                         "Net.Addr a = Online.decode(code);")
                .replace("t.join(6000);", "if (false) throw new InterruptedException();")
            if (patched != orig) sim.writeText(patched)
        }
        val vs = base.resolve("VsGame.java")
        if (vs.isFile) {
            val orig = vs.readText()
            val patched = orig.replace("new java.security.SecureRandom()", "new java.util.Random()")
            if (patched != orig) vs.writeText(patched)
        }
    }
}

sourceSets {
    main {
        java {
            setSrcDirs(
                listOf(
                    "core/src/main/java",
                    sharedJavaDir,
                    generatedBuildConfigDir
                )
            )
        }
    }
}

dependencies {
    implementation(teavm.libs.interop)
}

tasks.named<JavaCompile>("compileJava") {
    dependsOn(generateBuildConfig, syncSharedJava)
}

teavm {
    c {
        mainClass.set("net.notaglitch.SolarSim.ConsoleMain")
        minHeapSize.set(16)
        maxHeapSize.set(26)
        optimization.set(OptimizationLevel.BALANCED)
        obfuscated.set(false)
        shortFileNames.set(true)
    }
}

val teavmCDir = layout.buildDirectory.dir("generated/teavm/c")
val teavmRtOverlay = project.file("hal/teavm_rt")

val overlayTeaVmRuntime = tasks.register("overlayTeaVmRuntime") {
    notCompatibleWithConfigurationCache("copies generated files")
    dependsOn("generateC")
    doLast {
        val out = teavmCDir.get().asFile
        teavmRtOverlay.listFiles()?.filter { it.isFile }?.forEach { src ->
            src.copyTo(out.resolve(src.name), overwrite = true)
        }
    }
}

tasks.register<Exec>("buildWiiDol") {
    notCompatibleWithConfigurationCache("runs external devkitPPC toolchain")
    dependsOn(overlayTeaVmRuntime)
    commandLine(
        "C:/devkitPro/msys2/usr/bin/bash.exe",
        project.file("wii/build_wii.sh").absolutePath.replace('\\', '/')
    )
}

tasks.register<Exec>("buildVitaVpk") {
    notCompatibleWithConfigurationCache("runs external VitaSDK toolchain in WSL")
    dependsOn(overlayTeaVmRuntime)
    commandLine(
        "wsl", "-d", "Ubuntu", "-e", "bash",
        "/mnt/e/Projects/SolarSim/SolarSimCiv-console/console/vita/build_vita.sh"
    )
}

tasks.register<Exec>("buildXboxUwp") {
    notCompatibleWithConfigurationCache("runs external MSVC UWP toolchain")
    dependsOn(overlayTeaVmRuntime)
    commandLine(
        "pwsh", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File",
        project.file("xbox/build_xbox_uwp.ps1").absolutePath
    )
}

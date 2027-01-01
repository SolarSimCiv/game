import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.file.Files
import java.util.Calendar
import java.util.Properties
import java.util.zip.ZipFile
import javax.imageio.ImageIO

plugins {
    java
    application
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.isFile) f.inputStream().use { load(it) }
}

fun resolveSetting(gradleProp: String, localKey: String, envVar: String, defaultVal: String = ""): String {
    val g = providers.gradleProperty(gradleProp).orNull?.trim()
    if (!g.isNullOrEmpty()) return g
    val l = localProps.getProperty(localKey)?.trim()
    if (!l.isNullOrEmpty()) return l
    val e = System.getenv(envVar)?.trim()
    if (!e.isNullOrEmpty()) return e
    return defaultVal
}

val discordAppIdSetting = resolveSetting("discordAppId", "discord.appId", "DISCORD_APP_ID", "1580459145897705545")
val discordSdkDirSetting = resolveSetting(
    "discordSocialSdkDir",
    "discord.socialSdkDir",
    "DISCORD_SOCIAL_SDK_DIR",
    file("native/discord-sdk").absolutePath
)

val desktopFlavor = resolveSetting("solarSimFlavor", "solarsim.flavor", "SOLARSIM_FLAVOR", "standalone").lowercase()
require(desktopFlavor in setOf("standalone", "gamejolt", "steam")) {
    "Unsupported solarSimFlavor '$desktopFlavor' (expected standalone, gamejolt, or steam)"
}
val gamejoltGameIdSetting = resolveSetting("gamejoltGameId", "gamejolt.gameId", "GAMEJOLT_GAME_ID", "1134138")
val gamejoltGameId = gamejoltGameIdSetting.toIntOrNull() ?: 1134138
val gamejoltPrivateKeySetting = resolveSetting("gamejoltPrivateKey", "gamejolt.privateKey", "GAMEJOLT_PRIVATE_KEY", "")
val steamAppIdSetting = resolveSetting("steamAppId", "steam.appId", "STEAM_APP_ID", "0")
val steamAppId = steamAppIdSetting.toIntOrNull() ?: 0
val steamSdkDirSetting = resolveSetting(
    "steamworksSdkDir",
    "steam.sdkDir",
    "STEAMWORKS_SDK_DIR",
    file("native/steam-sdk").absolutePath
)
val steamSdkZipSetting = resolveSetting("steamworksSdkZip", "steam.sdkZip", "STEAMWORKS_SDK_ZIP", "")

fun parseAppVersionName(): String {
    // Windows-only hotfix versions must never bump the independent Android
    // channel or the server's RELEASE pointer.
    providers.gradleProperty("solarSimWindowsVersion").orNull?.let { override ->
        require(Regex("""\d+\.\d+\.\d+(?:c\d+)?(?:\.\d+)?""").matches(override)) {
            "Invalid Windows-only release version"
        }
        return override
    }
    val appBuild = file("../app/build.gradle.kts").readText()
    val m = Regex("""versionName\s*=\s*"([^"]+)"""").find(appBuild)
    return m?.groupValues?.get(1) ?: "0.8.8"
}

fun generateVersionCode(): Int {
    val cal = Calendar.getInstance()
    val yy = cal.get(Calendar.YEAR) % 100
    val mm = cal.get(Calendar.MONTH) + 1
    val dd = cal.get(Calendar.DAY_OF_MONTH)
    val minutesSinceMidnight = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    val ccc = minutesSinceMidnight / 2
    return "%02d%02d%02d%03d".format(yy, mm, dd, ccc).toInt()
}

val generatedBuildConfigDir = layout.buildDirectory.dir("generated/buildconfig/java")

val generateBuildConfig = tasks.register("generateBuildConfig") {
    val outDir = generatedBuildConfigDir
    val appBuildFile = file("../app/build.gradle.kts")
    val appIdEscaped = discordAppIdSetting.replace("\\", "\\\\").replace("\"", "\\\"")
    val flavorVal = desktopFlavor
    val gjGameId = if (desktopFlavor == "gamejolt") gamejoltGameId else 0
    val gjKeyEscaped = (if (desktopFlavor == "gamejolt") gamejoltPrivateKeySetting else "")
        .replace("\\", "\\\\").replace("\"", "\\\"")
    val stAppId = if (desktopFlavor == "steam") steamAppId else 0
    inputs.file(appBuildFile)
    inputs.property("discordAppId", discordAppIdSetting)
    inputs.property("desktopFlavor", flavorVal)
    inputs.property("gamejoltGameId", gjGameId)
    inputs.property("hasGamejoltKey", gjKeyEscaped.isNotEmpty())
    inputs.property("steamAppId", stAppId)
    // Read now: the configuration cache keeps values, not the build script.
    val versionName = parseAppVersionName()
    val versionCode = generateVersionCode()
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
                public static final String FLAVOR = "$flavorVal";
                public static final int VERSION_CODE = $versionCode;
                public static final String VERSION_NAME = "$versionName";
                public static final String DISCORD_APP_ID = "$appIdEscaped";
                public static final int GAMEJOLT_GAME_ID = $gjGameId;
                public static final String GAMEJOLT_PRIVATE_KEY = "$gjKeyEscaped";
                public static final int STEAM_APP_ID = $stAppId;
            }
            """.trimIndent() + "\n"
        )
    }
}

sourceSets {
    main {
        java {
            setSrcDirs(
                listOf(
                    "src/main/java",
                    "src/$desktopFlavor/java",
                    "../app/src/main/java",
                    generatedBuildConfigDir
                )
            )
            exclude("**/MainActivity.java")
            exclude("**/AndroidPads.java")
            exclude("**/PadStrip.java")
            exclude("**/AndroidDiscordSocial.java")
            exclude("**/NagAndroidStore.java")
            exclude("**/NagAndroidAvatar.java")
            exclude("**/AndroidModBackend.java")
            exclude("**/CrashReport.java")
        }
        resources {
            srcDir("src/main/resources")
            val flavorRes = file("src/$desktopFlavor/resources")
            if (flavorRes.isDirectory) {
                srcDir(flavorRes)
            }
        }
    }
    test {
        java {
            setSrcDirs(listOf("src/test/java", "../relay"))
        }
    }
}

dependencies {
    implementation("org.jcraft:jorbis:0.0.17")
    implementation("org.json:json:20240303")
    // PNG/JPEG/WebP ImageIO readers for account and social avatars.
    implementation("com.twelvemonkeys.imageio:imageio-webp:3.12.0")
    implementation("net.notaglitch.solarsim:solarsim-api:0.3.0-0.9.0")
    implementation("net.notaglitch.solarsim:solarsim-sandbox:0.3.0-0.9.0")
    if (desktopFlavor == "gamejolt") {
        implementation(files("libs-gamejolt/GJAPI.jar"))
    }
    testImplementation(libs.junit)
}

application {
    mainClass.set("net.notaglitch.SolarSim.DesktopMain")
    applicationDefaultJvmArgs = buildList {
        if (System.getProperty("os.name", "").lowercase().contains("win")) {
            add("-Dsun.java2d.d3d=true")
        }
        add("-Xmx1g")
        add("--enable-native-access=ALL-UNNAMED")
    }
}

tasks.named<JavaCompile>("compileJava") {
    dependsOn(generateBuildConfig)
}

tasks.named<ProcessResources>("processResources") {
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from("../app/src/main/assets") {
        into("assets")
    }
    from("../app/src/main/res/drawable/ic_launcher.png")
}

tasks.named<Jar>("jar") {
    manifest {
        attributes["Main-Class"] = "net.notaglitch.SolarSim.DesktopMain"
    }
}

tasks.withType<Test> {
    jvmArgs("-Xmx2g", "--enable-native-access=ALL-UNNAMED")
    testLogging {
        events("passed", "skipped", "failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showStandardStreams = true
    }
}

fun detectDesktopTarget(): String {
    providers.gradleProperty("solarSimTarget").orNull?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
    val os = System.getProperty("os.name", "").lowercase()
    val archRaw = System.getProperty("os.arch", "").lowercase()
    val arch = if (archRaw.contains("aarch64") || archRaw.contains("arm64")) "arm64" else "x64"
    return when {
        os.contains("win") -> "windows-$arch"
        os.contains("mac") || os.contains("darwin") -> "macos-$arch"
        File("/etc/alpine-release").isFile || File("/lib").listFiles()?.any { it.name.startsWith("ld-musl-") } == true -> "linux-musl-$arch"
        else -> "linux-$arch"
    }
}

fun findCmakeExecutable(): String? {
    val os = System.getProperty("os.name", "").lowercase()
    if (!os.contains("win")) {
        val candidates = listOf("/usr/bin/cmake", "/usr/local/bin/cmake", "/opt/homebrew/bin/cmake")
        candidates.map(::File).firstOrNull { it.isFile }?.let { return it.absolutePath }
        return System.getenv("PATH")
            ?.split(File.pathSeparatorChar)
            ?.map { File(it, "cmake") }
            ?.firstOrNull { it.isFile }
            ?.absolutePath
    }
    val candidates = mutableListOf<File>()
    val vsWhere = File("""C:\Program Files (x86)\Microsoft Visual Studio\Installer\vswhere.exe""")
    if (vsWhere.isFile) {
        runCatching {
            val p = ProcessBuilder(
                vsWhere.absolutePath,
                "-latest", "-products", "*",
                "-property", "installationPath"
            ).redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText().trim()
            if (p.waitFor() == 0 && out.isNotEmpty()) {
                candidates += File(out, """Common7\IDE\CommonExtensions\Microsoft\CMake\CMake\bin\cmake.exe""")
            }
        }
    }
    listOf("Community", "Professional", "Enterprise", "BuildTools").forEach { edition ->
        candidates += File("""C:\Program Files\Microsoft Visual Studio\2022\$edition\Common7\IDE\CommonExtensions\Microsoft\CMake\CMake\bin\cmake.exe""")
    }
    candidates += File("""C:\Program Files\CMake\bin\cmake.exe""")
    candidates.firstOrNull { it.isFile }?.let { return it.absolutePath }
    return System.getenv("PATH")
        ?.split(File.pathSeparatorChar)
        ?.map { File(it, "cmake.exe") }
        ?.firstOrNull { it.isFile && !it.absolutePath.contains("msys2", ignoreCase = true) }
        ?.absolutePath
}

val discordNativesDir = layout.buildDirectory.dir("discord-natives")

val buildDiscordNative = tasks.register("buildDiscordNative") {
    // reads the project while it runs: such builds skip the configuration cache (gradle.properties) instead of failing
    notCompatibleWithConfigurationCache("uses the project at execution time")
    group = "build"
    description = "Builds Discord Social SDK C++20 JNI shim native library if SDK is present"
    val nativeSrcDir = file("native/discord")
    val outDirProvider = discordNativesDir
    doLast {
        val outDir = outDirProvider.get().asFile
        outDir.deleteRecursively()

        val target = detectDesktopTarget()
        val requireSdk = providers.gradleProperty("requireDiscordSdk").orNull?.equals("true", ignoreCase = true) == true
        if (target.startsWith("linux-musl-")) {
            if (requireSdk) error("Discord Social SDK is unsupported on Alpine musl ($target)")
            logger.lifecycle("Skipping Discord native build on Alpine musl ($target); Local IPC will be used")
            return@doLast
        }

        val os = System.getProperty("os.name", "").lowercase()
        val isWin = os.contains("win")
        val isMac = os.contains("mac") || os.contains("darwin")
        val isArm64 = target.endsWith("-arm64")
        val targetArch = if (isArm64) "arm64" else "x64"
        val sdkRoot = file(discordSdkDirSetting)
        val hdr = File(sdkRoot, "include/discordpp.h")
        val partnerLib = when (target) {
            "windows-x64" -> File(sdkRoot, "lib/release/discord_partner_sdk.lib")
            "windows-arm64" -> File(sdkRoot, "lib/release/arm64/discord_partner_sdk.lib")
            "macos-arm64", "macos-x64" -> File(sdkRoot, "lib/release/libdiscord_partner_sdk.dylib")
            "linux-x64" -> File(sdkRoot, "lib/release/libdiscord_partner_sdk.so")
            "linux-arm64" -> File(sdkRoot, "lib/release/arm64/libdiscord_partner_sdk.so")
            else -> null
        }
        val partnerRuntime = when (target) {
            "windows-x64" -> File(sdkRoot, "bin/release/discord_partner_sdk.dll")
            "windows-arm64" -> File(sdkRoot, "bin/release/arm64/discord_partner_sdk.dll")
            else -> partnerLib
        }
        if (!hdr.isFile || partnerLib == null || !partnerLib.isFile || partnerRuntime == null || !partnerRuntime.isFile) {
            val msg = "Discord Social SDK binary not found at ${partnerLib?.absolutePath ?: sdkRoot.absolutePath} for $target"
            if (requireSdk) error(msg)
            logger.lifecycle("$msg; skipping native shim (app will use pure-Java IPC fallback)")
            return@doLast
        }
        val cmakeExe = findCmakeExecutable()
        if (cmakeExe == null) {
            val msg = "CMake not found for $target"
            if (requireSdk) error(msg)
            logger.lifecycle("$msg; skipping native shim (app will use pure-Java IPC fallback)")
            return@doLast
        }

        val cmakeBuildDir = layout.buildDirectory.dir("discord-cmake").get().asFile
        cmakeBuildDir.deleteRecursively()
        cmakeBuildDir.mkdirs()

        val javaHome = System.getProperty("java.home")
        val envSetup: (ProcessBuilder) -> Unit = { pb ->
            pb.environment()["JAVA_HOME"] = javaHome
            pb.redirectErrorStream(true)
        }

        // Built on a new Linux, the library only loads on ones as new. CI names an image with an old glibc to build in;
        // the paths are the same inside it.
        val buildImage = providers.gradleProperty("solarSimLinuxBuildImage").orNull?.trim().orEmpty()
        val cmake = if (isWin || isMac || buildImage.isEmpty()) listOf(cmakeExe) else {
            val owner = listOf("uid", "gid").joinToString(":") { Files.getAttribute(rootDir.toPath(), "unix:$it").toString() }
            listOf("docker", "run", "--rm", "--user", owner, "-e", "JAVA_HOME=$javaHome", "-v", "$javaHome:$javaHome:ro",
                "-v", "$rootDir:$rootDir", "-w", rootDir.absolutePath, buildImage, "cmake")
        }

        val cfgArgs = (cmake + listOf(
            "-S", nativeSrcDir.absolutePath,
            "-B", cmakeBuildDir.absolutePath,
            "-DDISCORD_SOCIAL_SDK_DIR=${sdkRoot.absolutePath.replace('\\', '/')}",
            "-DDISCORD_TARGET_ARCH=$targetArch"
        )).toMutableList()
        if (isWin) {
            cfgArgs += listOf("-A", if (target.endsWith("-arm64")) "ARM64" else "x64")
        } else if (isMac) {
            val osxArch = if (target.endsWith("-arm64")) "arm64" else "x86_64"
            // macOS 12 is the oldest Discord's own library runs on; unset, ours would need the build machine's macOS
            cfgArgs += listOf("-DCMAKE_BUILD_TYPE=Release", "-DCMAKE_OSX_ARCHITECTURES=$osxArch", "-DCMAKE_OSX_DEPLOYMENT_TARGET=12.0")
        } else {
            cfgArgs += listOf("-DCMAKE_BUILD_TYPE=Release")
        }

        val cfg = ProcessBuilder(cfgArgs).apply(envSetup).start()
        val cfgOut = cfg.inputStream.bufferedReader().readText()
        if (cfg.waitFor() != 0) error("CMake configure failed:\n$cfgOut")

        val bldArgs = (cmake + listOf("--build", cmakeBuildDir.absolutePath)).toMutableList()
        if (isWin) bldArgs += listOf("--config", "Release")
        val bld = ProcessBuilder(bldArgs).apply(envSetup).start()
        val bldOut = bld.inputStream.bufferedReader().readText()
        if (bld.waitFor() != 0) error("CMake build failed:\n$bldOut")

        val shimName = when {
            isWin -> "solarsim_discord.dll"
            isMac -> "libsolarsim_discord.dylib"
            else -> "libsolarsim_discord.so"
        }
        val shimBuilt = cmakeBuildDir.walkTopDown().firstOrNull { it.isFile && it.name == shimName }
            ?: error("Expected built shim library missing ($shimName) under ${cmakeBuildDir.absolutePath}")

        outDir.mkdirs()
        shimBuilt.copyTo(File(outDir, shimName), overwrite = true)
        partnerRuntime.copyTo(File(outDir, partnerRuntime.name), overwrite = true)
        logger.lifecycle("Built Discord Social SDK JNI shim for $target into ${outDir.absolutePath}")
    }
}

val gamepadNativesDir = layout.buildDirectory.dir("gamepad-natives")

val buildGamepadNative = tasks.register("buildGamepadNative") {
    notCompatibleWithConfigurationCache("uses the project at execution time")
    group = "build"
    description = "Builds the controller library (SDL 3, fetched by CMake and checked by hash)"
    val nativeSrcDir = file("native/gamepad")
    val target = detectDesktopTarget()
    val required = providers.gradleProperty("requireGamepad").orNull.toBoolean()
    inputs.dir(nativeSrcDir)
    inputs.property("target", target)
    outputs.dir(gamepadNativesDir)
    doLast {
        val os = System.getProperty("os.name", "").lowercase()
        val isWin = os.contains("win")
        val isMac = os.contains("mac") || os.contains("darwin")
        val outDir = gamepadNativesDir.get().asFile
        outDir.deleteRecursively()
        outDir.mkdirs()
        val cmakeExe = findCmakeExecutable()
        if (cmakeExe == null) {
            if (required) error("CMake not found: the controller library can't be built for $target")
            logger.lifecycle("CMake not found; building without controller support")
            return@doLast
        }
        val buildDir = layout.buildDirectory.dir("gamepad-cmake").get().asFile
        buildDir.deleteRecursively()
        fun run(vararg args: String) {
            val p = ProcessBuilder(*args).redirectErrorStream(true)
            p.environment()["JAVA_HOME"] = System.getProperty("java.home")
            val started = p.start()
            val out = started.inputStream.bufferedReader().readText()
            if (started.waitFor() != 0) error("The controller library failed to build:\n$out")
        }
        val arch = when {
            isWin -> listOf("-A", if (target.endsWith("-arm64")) "ARM64" else "x64")
            // the same oldest macOS as the Discord library and the app
            isMac -> listOf("-DCMAKE_OSX_ARCHITECTURES=" + if (target.endsWith("-arm64")) "arm64" else "x86_64", "-DCMAKE_OSX_DEPLOYMENT_TARGET=12.0")
            else -> emptyList()
        }
        // the same old-glibc image as the Discord library's. It has no udev header, so it borrows this system's: SDL only
        // takes declarations from it and loads the library itself while running
        val buildImage = providers.gradleProperty("solarSimLinuxBuildImage").orNull?.trim().orEmpty()
        val cmake = if (isWin || isMac || buildImage.isEmpty()) listOf(cmakeExe) else {
            val owner = listOf("uid", "gid").joinToString(":") { Files.getAttribute(rootDir.toPath(), "unix:$it").toString() }
            val javaHome = System.getProperty("java.home")
            val udev = "/usr/include/libudev.h"
            if (!File(udev).isFile) error("$udev is missing (install libudev-dev): controllers couldn't be noticed while playing")
            listOf("docker", "run", "--rm", "--user", owner, "-e", "JAVA_HOME=$javaHome", "-v", "$javaHome:$javaHome:ro",
                "-v", "$udev:$udev:ro", "-v", "$rootDir:$rootDir", "-w", rootDir.absolutePath, buildImage, "cmake")
        }
        run(*cmake.toTypedArray(), "-S", nativeSrcDir.absolutePath, "-B", buildDir.absolutePath, "-DCMAKE_BUILD_TYPE=Release", *arch.toTypedArray())
        run(*cmake.toTypedArray(), "--build", buildDir.absolutePath, "--config", "Release", "--parallel", (Runtime.getRuntime().availableProcessors() / 2).coerceAtLeast(4).toString())
        val name = if (isWin) "solarsim_gamepad.dll" else if (isMac) "libsolarsim_gamepad.dylib" else "libsolarsim_gamepad.so"
        val built = buildDir.walkTopDown().firstOrNull { it.isFile && it.name == name } ?: error("$name is missing under $buildDir")
        built.copyTo(outDir.resolve(name), overwrite = true)
        logger.lifecycle("Built the controller library for $target (${built.length() / 1024} KB)")
    }
}

tasks.named<Test>("test") {
    // never the player's own folder: tests make galaxies, and the oldest saves go when there are twelve
    val testData = layout.buildDirectory.dir("test-data").get().asFile
    systemProperty("solarsim.data.dir", testData.absolutePath)
    systemProperty("solarsim.nag.callback.port", "47895") // not that of a game the player has open
    doFirst { testData.deleteRecursively() }
    mustRunAfter(buildGamepadNative)
    // the library must work here, unless it was built for another processor than this Java's
    val here = if (System.getProperty("os.arch").let { it == "aarch64" || it == "arm64" }) "-arm64" else "-x64"
    if (providers.gradleProperty("requireGamepad").orNull.toBoolean() && detectDesktopTarget().endsWith(here)) {
        dependsOn(buildGamepadNative)
        systemProperty("solarsim.gamepad.required", "true")
    }
}

fun buildMacDesktopIcns(srcPng: File, outIcns: File, workDir: File) {
    val iconset = workDir.resolve("app.iconset")
    iconset.deleteRecursively()
    iconset.mkdirs()
    val sizes = listOf(16, 32, 64, 128, 256, 512)
    for (s in sizes) {
        val p1 = ProcessBuilder("sips", "-z", "$s", "$s", srcPng.absolutePath, "--out", iconset.resolve("icon_${s}x${s}.png").absolutePath)
            .redirectErrorStream(true).start()
        check(p1.waitFor() == 0) { "sips failed for ${s}x${s}: " + p1.inputStream.bufferedReader().readText() }
        val s2 = s * 2
        if (s2 <= 1024) {
            val p2 = ProcessBuilder("sips", "-z", "$s2", "$s2", srcPng.absolutePath, "--out", iconset.resolve("icon_${s}x${s}@2x.png").absolutePath)
                .redirectErrorStream(true).start()
            check(p2.waitFor() == 0) { "sips failed for ${s}x${s}@2x: " + p2.inputStream.bufferedReader().readText() }
        }
    }
    val ic = ProcessBuilder("iconutil", "-c", "icns", iconset.absolutePath, "-o", outIcns.absolutePath)
        .redirectErrorStream(true).start()
    val icOut = ic.inputStream.bufferedReader().readText()
    check(ic.waitFor() == 0 && outIcns.isFile) { "iconutil failed: $icOut" }
}

// The JDK whose jpackage builds the app and whose runtime ships in it: Gradle's own, unless solarSimPackagingJdk names
// another. An Intel Mac app built on Apple Silicon needs that, since Gradle always picks an arm64 JDK there.
fun packagingJdk(): File =
    File(providers.gradleProperty("solarSimPackagingJdk").orNull?.trim()?.takeIf { it.isNotEmpty() } ?: System.getProperty("java.home"))

fun findJpackageExecutable(): String? {
    val exeName = if (System.getProperty("os.name").lowercase().contains("win")) "jpackage.exe" else "jpackage"
    if (!providers.gradleProperty("solarSimPackagingJdk").orNull.isNullOrBlank()) {
        return packagingJdk().resolve("bin/$exeName").also { check(it.isFile) { "solarSimPackagingJdk has no $it" } }.absolutePath
    }
    val candidates = buildList {
        add(File(System.getProperty("java.home"), "bin/$exeName"))
        System.getenv("JAVA_HOME")?.let { add(File(it, "bin/$exeName")) }
        add(File("""C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot\bin\$exeName"""))
        File("""C:\Program Files\Eclipse Adoptium""").listFiles()?.sortedByDescending { it.name }?.forEach {
            add(File(it, "bin/$exeName"))
        }
    }
    return candidates.firstOrNull { it.isFile }?.absolutePath
}

fun writePngAsIco(srcPng: File, dstIco: File) {
    val srcImg = ImageIO.read(srcPng) ?: error("Could not read icon: $srcPng")
    val scaled = BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB)
    val g = scaled.createGraphics()
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
    g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
    g.drawImage(srcImg, 0, 0, 256, 256, null)
    g.dispose()

    val pngOut = ByteArrayOutputStream()
    ImageIO.write(scaled, "PNG", pngOut)
    val pngBytes = pngOut.toByteArray()

    dstIco.parentFile.mkdirs()
    DataOutputStream(dstIco.outputStream().buffered()).use { out ->
        fun writeShortLE(v: Int) {
            out.writeByte(v and 0xFF)
            out.writeByte((v ushr 8) and 0xFF)
        }
        fun writeIntLE(v: Int) {
            out.writeByte(v and 0xFF)
            out.writeByte((v ushr 8) and 0xFF)
            out.writeByte((v ushr 16) and 0xFF)
            out.writeByte((v ushr 24) and 0xFF)
        }
        writeShortLE(0)              // reserved
        writeShortLE(1)              // type = ICO
        writeShortLE(1)              // count = 1 image
        out.writeByte(0)             // width = 256 (0 byte in ICO spec)
        out.writeByte(0)             // height = 256
        out.writeByte(0)             // color count
        out.writeByte(0)             // reserved
        writeShortLE(1)              // planes
        writeShortLE(32)             // bits per pixel
        writeIntLE(pngBytes.size)    // bytes in res
        writeIntLE(6 + 16)           // image offset
        out.write(pngBytes)
    }
}

val steamNativesDir = layout.buildDirectory.dir("steam-natives")

val buildSteamNative = tasks.register("buildSteamNative") {
    notCompatibleWithConfigurationCache("uses the project at execution time")
    group = "build"
    description = "Builds Steamworks SDK 1.65 C++20 JNI shim when solarSimFlavor=steam"
    val nativeSrcDir = file("native/steam")
    val outDirProvider = steamNativesDir
    onlyIf { desktopFlavor == "steam" }
    doLast {
        val outDir = outDirProvider.get().asFile
        outDir.deleteRecursively()

        val target = detectDesktopTarget()
        val requireSdk = providers.gradleProperty("requireSteamSdk").orNull?.equals("true", ignoreCase = true) == true
        if (target.startsWith("linux-musl-") || target == "windows-arm64") {
            val msg = "Steamworks SDK 1.65 is unsupported on $target"
            if (requireSdk) error(msg)
            logger.lifecycle("Skipping Steamworks native build on $target")
            return@doLast
        }

        val os = System.getProperty("os.name", "").lowercase()
        val isWin = os.contains("win")
        val isMac = os.contains("mac") || os.contains("darwin")
        val isArm64 = target.endsWith("-arm64")
        val targetArch = if (isArm64) "arm64" else "x64"

        var sdkRoot = file(steamSdkDirSetting)
        if (!File(sdkRoot, "public/steam/steam_api.h").isFile && steamSdkZipSetting.isNotEmpty()) {
            val zipFile = file(steamSdkZipSetting)
            if (zipFile.isFile) {
                val extractDir = layout.buildDirectory.dir("steam-sdk").get().asFile
                val marker = File(extractDir, ".extracted-from")
                val key = "${zipFile.absolutePath}|${zipFile.length()}|${zipFile.lastModified()}"
                if (!marker.isFile || marker.readText().trim() != key) {
                    extractDir.deleteRecursively()
                    extractDir.mkdirs()
                    ZipFile(zipFile).use { zf ->
                        val canonicalDest = extractDir.canonicalPath + File.separator
                        val entries = zf.entries()
                        while (entries.hasMoreElements()) {
                            val entry = entries.nextElement()
                            val outFile = File(extractDir, entry.name)
                            check(outFile.canonicalPath.startsWith(canonicalDest)) {
                                "Unsafe Steamworks SDK zip entry: ${entry.name}"
                            }
                            if (entry.isDirectory) {
                                outFile.mkdirs()
                            } else {
                                outFile.parentFile.mkdirs()
                                zf.getInputStream(entry).use { input ->
                                    outFile.outputStream().use { output -> input.copyTo(output) }
                                }
                            }
                        }
                    }
                    marker.writeText(key)
                }
                val foundHdr = extractDir.walkTopDown().firstOrNull {
                    it.isFile && it.name == "steam_api.h" && it.parentFile.name == "steam"
                }
                if (foundHdr != null) {
                    sdkRoot = foundHdr.parentFile.parentFile.parentFile
                }
            }
        }

        val hdr = File(sdkRoot, "public/steam/steam_api.h")
        val steamLib = when (target) {
            "windows-x64" -> File(sdkRoot, "redistributable_bin/win64/steam_api64.lib")
            "macos-arm64", "macos-x64" -> File(sdkRoot, "redistributable_bin/osx/libsteam_api.dylib")
            "linux-x64" -> File(sdkRoot, "redistributable_bin/linux64/libsteam_api.so")
            "linux-arm64" -> File(sdkRoot, "redistributable_bin/linuxarm64/libsteam_api.so")
            else -> null
        }
        val steamRuntime = when (target) {
            "windows-x64" -> File(sdkRoot, "redistributable_bin/win64/steam_api64.dll")
            else -> steamLib
        }
        if (!hdr.isFile || steamLib == null || !steamLib.isFile || steamRuntime == null || !steamRuntime.isFile) {
            val msg = "Steamworks SDK 1.65 binary not found at ${steamLib?.absolutePath ?: sdkRoot.absolutePath} for $target"
            if (requireSdk) error(msg)
            logger.lifecycle("$msg; skipping Steamworks native shim")
            return@doLast
        }
        val cmakeExe = findCmakeExecutable()
        if (cmakeExe == null) {
            val msg = "CMake not found for Steamworks native build on $target"
            if (requireSdk) error(msg)
            logger.lifecycle("$msg; skipping Steamworks native shim")
            return@doLast
        }

        val cmakeBuildDir = layout.buildDirectory.dir("steam-cmake").get().asFile
        cmakeBuildDir.deleteRecursively()
        cmakeBuildDir.mkdirs()

        val javaHome = System.getProperty("java.home")
        val envSetup: (ProcessBuilder) -> Unit = { pb ->
            pb.environment()["JAVA_HOME"] = javaHome
            pb.redirectErrorStream(true)
        }
        val buildImage = providers.gradleProperty("solarSimLinuxBuildImage").orNull?.trim().orEmpty()
        val cmake = if (isWin || isMac || buildImage.isEmpty()) listOf(cmakeExe) else {
            val owner = listOf("uid", "gid").joinToString(":") { Files.getAttribute(rootDir.toPath(), "unix:$it").toString() }
            listOf("docker", "run", "--rm", "--user", owner, "-e", "JAVA_HOME=$javaHome", "-v", "$javaHome:$javaHome:ro",
                "-v", "$rootDir:$rootDir", "-w", rootDir.absolutePath, buildImage, "cmake")
        }

        val cfgArgs = (cmake + listOf(
            "-S", nativeSrcDir.absolutePath,
            "-B", cmakeBuildDir.absolutePath,
            "-DSTEAMWORKS_SDK_DIR=${sdkRoot.absolutePath.replace('\\', '/')}",
            "-DSTEAM_TARGET_ARCH=$targetArch"
        )).toMutableList()
        if (isWin) {
            cfgArgs += listOf("-A", "x64")
        } else if (isMac) {
            val osxArch = if (isArm64) "arm64" else "x86_64"
            cfgArgs += listOf("-DCMAKE_BUILD_TYPE=Release", "-DCMAKE_OSX_ARCHITECTURES=$osxArch", "-DCMAKE_OSX_DEPLOYMENT_TARGET=12.0")
        } else {
            cfgArgs += listOf("-DCMAKE_BUILD_TYPE=Release")
        }

        val cfg = ProcessBuilder(cfgArgs).apply(envSetup).start()
        val cfgOut = cfg.inputStream.bufferedReader().readText()
        if (cfg.waitFor() != 0) error("Steamworks CMake configure failed:\n$cfgOut")

        val bldArgs = (cmake + listOf("--build", cmakeBuildDir.absolutePath)).toMutableList()
        if (isWin) bldArgs += listOf("--config", "Release")
        val bld = ProcessBuilder(bldArgs).apply(envSetup).start()
        val bldOut = bld.inputStream.bufferedReader().readText()
        if (bld.waitFor() != 0) error("Steamworks CMake build failed:\n$bldOut")

        val shimName = when {
            isWin -> "solarsim_steam.dll"
            isMac -> "libsolarsim_steam.dylib"
            else -> "libsolarsim_steam.so"
        }
        val shimBuilt = cmakeBuildDir.walkTopDown().firstOrNull { it.isFile && it.name == shimName }
            ?: error("Expected built Steamworks shim missing ($shimName) under ${cmakeBuildDir.absolutePath}")

        outDir.mkdirs()
        shimBuilt.copyTo(File(outDir, shimName), overwrite = true)
        steamRuntime.copyTo(File(outDir, steamRuntime.name), overwrite = true)
        logger.lifecycle("Built Steamworks SDK 1.65 JNI shim for $target into ${outDir.absolutePath}")
    }
}

val packageDesktop = tasks.register("packageDesktop") {
    // reads the project while it runs: such builds skip the configuration cache (gradle.properties) instead of failing
    notCompatibleWithConfigurationCache("uses the project at execution time")
    group = "distribution"
    description = "Packages SolarSimCiv app-image ($desktopFlavor) using jpackage for Windows, macOS, or Linux"
    dependsOn(tasks.named("jar"), buildDiscordNative, buildGamepadNative)
    if (desktopFlavor == "steam") {
        dependsOn(buildSteamNative)
    }
    doLast {
        val osName = System.getProperty("os.name", "").lowercase()
        val isWin = osName.contains("win")
        val isMac = osName.contains("mac") || osName.contains("darwin")
        val target = detectDesktopTarget()

        val jpackageExe = findJpackageExecutable()
            ?: error("jpackage not found; set JAVA_HOME to JDK 17+ with jpackage (e.g., Temurin 25)")

        val inputDir = layout.buildDirectory.dir("jpackage-input").get().asFile
        val workDir = layout.buildDirectory.dir("jpackage-work").get().asFile
        val destFolderName = if (desktopFlavor == "standalone") "jpackage" else "jpackage-$desktopFlavor"
        val destDir = layout.buildDirectory.dir(destFolderName).get().asFile
        inputDir.deleteRecursively()
        inputDir.mkdirs()
        workDir.mkdirs()
        destDir.resolve("SolarSimCiv").deleteRecursively()
        destDir.resolve("SolarSimCiv.app").deleteRecursively()
        destDir.mkdirs()

        val mainJar = tasks.named<Jar>("jar").get().archiveFile.get().asFile
        mainJar.copyTo(inputDir.resolve(mainJar.name), overwrite = true)
        configurations.runtimeClasspath.get().files.forEach { dep ->
            if (dep.isFile) dep.copyTo(inputDir.resolve(dep.name), overwrite = true)
        }

        val srcPng = file("../app/src/main/res/drawable/ic_launcher.png")
        val iconFile = when {
            isWin -> workDir.resolve("app.ico").also { writePngAsIco(srcPng, it) }
            isMac -> workDir.resolve("app.icns").also { buildMacDesktopIcns(srcPng, it, workDir) }
            else -> srcPng
        }

        val versionRaw = parseAppVersionName()
        val versionParts = Regex("""\d+(?:\.\d+){0,2}""").find(versionRaw)?.value ?: "0.8.8"
        // jpackage on macOS refuses an app-version whose first number is 0, so it gets a stand-in there; the Info.plist
        // patch below then sets the version macOS shows ("Alpha 0.8.8c8.1") and the numeric build version (0.8.8)
        val jpackageVersion = if (isMac && versionParts.substringBefore('.') == "0") "1.0.0" else versionParts
        val displayVersion = "Alpha " + versionRaw.removePrefix("Alpha").trim()

        val cmd = mutableListOf(
            jpackageExe,
            "--type", "app-image",
            "--name", "SolarSimCiv",
            "--app-version", jpackageVersion,
            "--vendor", "Not a Glitch Games",
            "--input", inputDir.absolutePath,
            "--main-jar", mainJar.name,
            "--main-class", "net.notaglitch.SolarSim.DesktopMain",
            "--icon", iconFile.absolutePath,
            "--dest", destDir.absolutePath,
            "--java-options", "-Dsolarsim.target=$target",
            "--java-options", "-Dsolarsim.flavor=$desktopFlavor",
            "--java-options", "-Xmx1g",
            "--java-options", "--enable-native-access=ALL-UNNAMED",
            "--add-modules", "java.base,java.desktop,java.logging,java.prefs,java.management,java.net.http,jdk.crypto.ec"
        )
        if (isWin) {
            cmd += listOf("--java-options", "-Dsun.java2d.d3d=true")
        } else if (isMac) {
            cmd += listOf(
                "--java-options", "-Dsun.java2d.metal=true",
                "--java-options", "--add-exports=java.desktop/com.apple.eawt=ALL-UNNAMED", // MacFullscreen
                "--java-options", "\"-Dapple.awt.application.name=SolarSim Civ\"", // quoted: jpackage splits at spaces
                "--mac-package-identifier", "net.notaglitch.solarsim",
                "--mac-package-name", "SolarSim Civ"
            )
        }
        val proc = ProcessBuilder(cmd)
            .redirectErrorStream(true)
            .start()
        val output = proc.inputStream.bufferedReader().readText()
        val exit = proc.waitFor()
        if (exit != 0) {
            error("jpackage exited with $exit:\n$output")
        }
        // jpackage splits each --java-options value at spaces, and Java takes a stray word as the program to run
        val startup = destDir.listFiles()!!.first { it.name == "SolarSimCiv" || it.name == "SolarSimCiv.app" }.walkTopDown().first { it.name == "SolarSimCiv.cfg" }
        val stray = startup.readLines().filter { it.startsWith("java-options=") && !it.startsWith("java-options=-") }
        check(stray.isEmpty()) { "Java options split at a space in ${startup.name}: $stray" }

        val jimageName = if (isWin) "jimage.exe" else "jimage"
        val jimage = packagingJdk().resolve("bin/$jimageName")
        val modulesImage = when {
            isWin -> destDir.resolve("SolarSimCiv/runtime/lib/modules")
            isMac -> destDir.resolve("SolarSimCiv.app/Contents/runtime/Contents/Home/lib/modules")
            else -> destDir.resolve("SolarSimCiv/lib/runtime/lib/modules")
        }
        if (!jimage.isFile || !modulesImage.isFile)
            error("Cannot verify packaged TLS crypto module ($jimage / $modulesImage)")
        val imageProbe = ProcessBuilder(jimage.absolutePath, "list", modulesImage.absolutePath)
            .redirectErrorStream(true).start()
        val imageModules = imageProbe.inputStream.bufferedReader().readText()
        if (imageProbe.waitFor() != 0 || !imageModules.contains("Module: jdk.crypto.ec"))
            error("Packaged runtime is missing jdk.crypto.ec; NAG HTTPS would fail")
        if (!imageModules.contains("Module: java.net.http"))
            error("Packaged runtime is missing java.net.http; update check would fail")

        val exeFile = when {
            isWin -> destDir.resolve("SolarSimCiv/SolarSimCiv.exe")
            isMac -> destDir.resolve("SolarSimCiv.app/Contents/MacOS/SolarSimCiv")
            else -> destDir.resolve("SolarSimCiv/bin/SolarSimCiv")
        }
        if (!exeFile.isFile) {
            error("Expected output executable missing: $exeFile")
        }

        val natDir = discordNativesDir.get().asFile
        val copyTargets = when {
            isWin -> listOf(destDir.resolve("SolarSimCiv"), destDir.resolve("SolarSimCiv/app"))
            isMac -> listOf(destDir.resolve("SolarSimCiv.app/Contents/app"), destDir.resolve("SolarSimCiv.app/Contents/Frameworks"))
            else -> listOf(destDir.resolve("SolarSimCiv/lib/app"))
        }
        if (natDir.isDirectory) {
            val natFiles = natDir.listFiles()?.filter { it.isFile }.orEmpty()
            for (src in natFiles) {
                for (dstDir in copyTargets) {
                    dstDir.mkdirs()
                    src.copyTo(File(dstDir, src.name), overwrite = true)
                }
            }
        }
        if (desktopFlavor == "steam") {
            val stDir = steamNativesDir.get().asFile
            if (stDir.isDirectory) {
                val stFiles = stDir.listFiles()?.filter { it.isFile }.orEmpty()
                for (src in stFiles) {
                    for (dstDir in copyTargets) {
                        dstDir.mkdirs()
                        src.copyTo(File(dstDir, src.name), overwrite = true)
                    }
                }
            }
        }

        val appDir = destDir.resolve(if (isWin) "SolarSimCiv/app" else if (isMac) "SolarSimCiv.app/Contents/app" else "SolarSimCiv/lib/app")
        val gamepadFiles = gamepadNativesDir.get().asFile.listFiles().orEmpty()
        if (isWin && gamepadFiles.none { it.name.equals("solarsim_gamepad.dll", ignoreCase = true) }) {
            error("Windows package missing solarsim_gamepad.dll; refusing to ship with disabled controllers")
        }
        gamepadFiles.forEach { it.copyTo(appDir.resolve(it.name), overwrite = true) }

        if (isMac) {
            val appBundle = destDir.resolve("SolarSimCiv.app")
            val plist = appBundle.resolve("Contents/Info.plist")
            // jpackage writes 10.11 here; with the real minimum, an older Mac says so instead of failing to open the app
            val minimumMacos = Regex("(<key>LSMinimumSystemVersion</key>\\s*<string>)[^<]*(</string>)")
            val xml = plist.readText()
            check(minimumMacos.containsMatchIn(xml)) { "No minimum macOS version to correct in $plist" }
            val worldFiles = "<key>CFBundleDocumentTypes</key><array><dict><key>CFBundleTypeName</key><string>SolarSim world</string>" +
                "<key>CFBundleTypeRole</key><string>Editor</string><key>LSHandlerRank</key><string>Owner</string>" +
                "<key>LSItemContentTypes</key><array><string>net.notaglitch.solarsim.world</string></array></dict></array>" +
                "<key>UTExportedTypeDeclarations</key><array><dict><key>UTTypeIdentifier</key><string>net.notaglitch.solarsim.world</string>" +
                "<key>UTTypeDescription</key><string>SolarSim world</string>" +
                "<key>UTTypeConformsTo</key><array><string>public.data</string></array>" + // not as a zip: Finder would unpack it
                "<key>UTTypeTagSpecification</key><dict><key>public.filename-extension</key><array><string>ssworld</string></array>" +
                "<key>public.mime-type</key><string>application/x-solarsim-world</string></dict></dict></array>\n"
            val end = xml.lastIndexOf("</dict>")
            plist.writeText((xml.substring(0, end) + worldFiles + xml.substring(end))
                .replace(Regex("(<key>CFBundleShortVersionString</key>\\s*<string>)[^<]*(</string>)"), "$1$displayVersion$2")
                .replace(Regex("(<key>CFBundleVersion</key>\\s*<string>)[^<]*(</string>)"), "$1$versionParts$2")
                .replace(minimumMacos) { it.groupValues[1] + "12.0" + it.groupValues[2] })
            val sign = ProcessBuilder("codesign", "--force", "--deep", "--sign", "-", appBundle.absolutePath)
                .redirectErrorStream(true).start()
            val signOut = sign.inputStream.bufferedReader().readText()
            if (sign.waitFor() != 0) error("codesign failed: $signOut")
            val verify = ProcessBuilder("codesign", "--verify", "--deep", "--strict", appBundle.absolutePath)
                .redirectErrorStream(true).start()
            val verifyOut = verify.inputStream.bufferedReader().readText()
            if (verify.waitFor() != 0) error("codesign verify failed: $verifyOut")
        }
        logger.lifecycle("Packaged desktop app-image ($target): ${exeFile.absolutePath}")
    }
}

val packageWindows = tasks.register("packageWindows") {
    notCompatibleWithConfigurationCache("delegates to packageDesktop")
    group = "distribution"
    description = "Alias for packageDesktop (Windows compatibility)"
    dependsOn(packageDesktop)
}

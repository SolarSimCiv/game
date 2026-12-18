import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.util.Calendar
import java.util.Properties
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
    inputs.file(appBuildFile)
    inputs.property("discordAppId", discordAppIdSetting)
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
                public static final int VERSION_CODE = $versionCode;
                public static final String VERSION_NAME = "$versionName";
                public static final String DISCORD_APP_ID = "$appIdEscaped";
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
                    "../app/src/main/java",
                    generatedBuildConfigDir
                )
            )
            exclude("**/MainActivity.java")
            exclude("**/AndroidDiscordSocial.java")
            exclude("**/NagAndroidStore.java")
            exclude("**/NagAndroidAvatar.java")
            exclude("**/CrashReport.java")
        }
        resources {
            srcDir("src/main/resources")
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
    testImplementation(libs.junit)
}

application {
    mainClass.set("net.notaglitch.SolarSim.DesktopMain")
    applicationDefaultJvmArgs = listOf("-Dsun.java2d.d3d=true", "-Xmx1g", "--enable-native-access=ALL-UNNAMED")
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

fun findCmakeExecutable(): String? {
    if (!System.getProperty("os.name").lowercase().contains("win")) return null
    val candidates = mutableListOf<File>()
    val vsWhere = File("""C:\Program Files (x86)\Microsoft Visual Studio\Installer\vswhere.exe""")
    if (vsWhere.isFile) {
        runCatching {
            val p = ProcessBuilder(
                vsWhere.absolutePath,
                "-latest", "-products", "*",
                "-requires", "Microsoft.VisualStudio.Component.VC.Tools.x86.x64",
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
    description = "Builds optional Discord Social SDK C++20 JNI shim DLL if SDK is present"
    val nativeSrcDir = file("native/discord")
    val outDirProvider = discordNativesDir
    doLast {
        val outDir = outDirProvider.get().asFile
        outDir.deleteRecursively()

        if (!System.getProperty("os.name").lowercase().contains("win")) {
            logger.lifecycle("Skipping Discord native build (non-Windows host)")
            return@doLast
        }
        val sdkRoot = file(discordSdkDirSetting)
        val hdr = File(sdkRoot, "include/discordpp.h")
        val lib = File(sdkRoot, "lib/release/discord_partner_sdk.lib")
        val dll = File(sdkRoot, "bin/release/discord_partner_sdk.dll")
        if (!hdr.isFile || !lib.isFile || !dll.isFile) {
            logger.lifecycle("Discord Social SDK not found at ${sdkRoot.absolutePath}; skipping native shim (app will use pure-Java IPC fallback)")
            return@doLast
        }
        val cmakeExe = findCmakeExecutable()
        if (cmakeExe == null) {
            logger.lifecycle("Visual Studio / CMake not found; skipping Discord native shim (app will use pure-Java IPC fallback)")
            return@doLast
        }

        val cmakeBuildDir = layout.buildDirectory.dir("discord-cmake").get().asFile
        cmakeBuildDir.mkdirs()

        val javaHome = System.getProperty("java.home")
        val envSetup: (ProcessBuilder) -> Unit = { pb ->
            pb.environment()["JAVA_HOME"] = javaHome
            pb.redirectErrorStream(true)
        }

        val cfg = ProcessBuilder(
            cmakeExe,
            "-S", nativeSrcDir.absolutePath,
            "-B", cmakeBuildDir.absolutePath,
            // no -G: CMake picks the newest Visual Studio installed (2022 here, 2026 on GitHub's runners)
            "-A", "x64",
            "-DDISCORD_SOCIAL_SDK_DIR=${sdkRoot.absolutePath.replace('\\', '/')}"
        ).apply(envSetup).start()
        val cfgOut = cfg.inputStream.bufferedReader().readText()
        if (cfg.waitFor() != 0) error("CMake configure failed:\n$cfgOut")

        val bld = ProcessBuilder(
            cmakeExe,
            "--build", cmakeBuildDir.absolutePath,
            "--config", "Release"
        ).apply(envSetup).start()
        val bldOut = bld.inputStream.bufferedReader().readText()
        if (bld.waitFor() != 0) error("CMake build failed:\n$bldOut")

        val shimDll = File(cmakeBuildDir, "Release/solarsim_discord.dll")
        if (!shimDll.isFile) error("Expected built shim DLL missing: ${shimDll.absolutePath}")

        outDir.mkdirs()
        shimDll.copyTo(File(outDir, "solarsim_discord.dll"), overwrite = true)
        dll.copyTo(File(outDir, "discord_partner_sdk.dll"), overwrite = true)
        logger.lifecycle("Built Discord Social SDK JNI shim into ${outDir.absolutePath}")
    }
}

fun findJpackageExecutable(): String? {
    val exeName = if (System.getProperty("os.name").lowercase().contains("win")) "jpackage.exe" else "jpackage"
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

val packageWindows = tasks.register("packageWindows") {
    // reads the project while it runs: such builds skip the configuration cache (gradle.properties) instead of failing
    notCompatibleWithConfigurationCache("uses the project at execution time")
    group = "distribution"
    description = "Packages standalone SolarSimCiv.exe Windows app-image using jpackage"
    dependsOn(tasks.named("jar"), buildDiscordNative)
    doLast {
        val jpackageExe = findJpackageExecutable()
            ?: error("jpackage not found; set JAVA_HOME to JDK 17+ with jpackage (e.g., Temurin 25)")

        val inputDir = layout.buildDirectory.dir("jpackage-input").get().asFile
        val workDir = layout.buildDirectory.dir("jpackage-work").get().asFile
        val destDir = layout.buildDirectory.dir("jpackage").get().asFile
        inputDir.deleteRecursively()
        inputDir.mkdirs()
        workDir.mkdirs()
        destDir.resolve("SolarSimCiv").deleteRecursively()
        destDir.mkdirs()

        val mainJar = tasks.named<Jar>("jar").get().archiveFile.get().asFile
        mainJar.copyTo(inputDir.resolve(mainJar.name), overwrite = true)
        configurations.runtimeClasspath.get().files.forEach { dep ->
            if (dep.isFile) dep.copyTo(inputDir.resolve(dep.name), overwrite = true)
        }

        val icoFile = workDir.resolve("app.ico")
        writePngAsIco(file("../app/src/main/res/drawable/ic_launcher.png"), icoFile)

        val versionRaw = parseAppVersionName()
        val versionParts = Regex("""\d+(?:\.\d+){0,2}""").find(versionRaw)?.value ?: "0.8.8"

        val cmd = listOf(
            jpackageExe,
            "--type", "app-image",
            "--name", "SolarSimCiv",
            "--app-version", versionParts,
            "--vendor", "Not a Glitch Games",
            "--input", inputDir.absolutePath,
            "--main-jar", mainJar.name,
            "--main-class", "net.notaglitch.SolarSim.DesktopMain",
            "--icon", icoFile.absolutePath,
            "--dest", destDir.absolutePath,
            "--java-options", "-Dsun.java2d.d3d=true",
            "--java-options", "-Xmx1g",
            "--java-options", "--enable-native-access=ALL-UNNAMED",
            "--add-modules", "java.base,java.desktop,java.logging,java.prefs,java.management,java.net.http,jdk.crypto.ec"
        )
        val proc = ProcessBuilder(cmd)
            .redirectErrorStream(true)
            .start()
        val output = proc.inputStream.bufferedReader().readText()
        val exit = proc.waitFor()
        if (exit != 0) {
            error("jpackage exited with $exit:\n$output")
        }
        // The OAuth client requires HTTPS elliptic-curve crypto. Without SunEC,
        // the installed jlink runtime can fail TLS even though desktop tests
        // pass under a full development JDK.
        val jimage = File(System.getProperty("java.home"), "bin/jimage.exe")
        val modulesImage = destDir.resolve("SolarSimCiv/runtime/lib/modules")
        if (!jimage.isFile || !modulesImage.isFile)
            error("Cannot verify packaged TLS crypto module")
        val imageProbe = ProcessBuilder(jimage.absolutePath, "list", modulesImage.absolutePath)
            .redirectErrorStream(true).start()
        val imageModules = imageProbe.inputStream.bufferedReader().readText()
        if (imageProbe.waitFor() != 0 || !imageModules.contains("Module: jdk.crypto.ec"))
            error("Packaged runtime is missing jdk.crypto.ec; NAG HTTPS would fail")
        if (!imageModules.contains("Module: java.net.http"))
            error("Packaged runtime is missing java.net.http; launcher update check would fail")

        val exeFile = destDir.resolve("SolarSimCiv/SolarSimCiv.exe")
        if (!exeFile.isFile) {
            error("Expected output executable missing: $exeFile")
        }
        val natDir = discordNativesDir.get().asFile
        if (natDir.isDirectory) {
            val appSubdir = destDir.resolve("SolarSimCiv/app")
            listOf("solarsim_discord.dll", "discord_partner_sdk.dll").forEach { dllName ->
                val src = File(natDir, dllName)
                if (src.isFile) {
                    src.copyTo(destDir.resolve("SolarSimCiv/$dllName"), overwrite = true)
                    if (appSubdir.isDirectory) {
                        src.copyTo(File(appSubdir, dllName), overwrite = true)
                    }
                }
            }
        }
        logger.lifecycle("Packaged Windows app-image: ${exeFile.absolutePath}")
    }
}

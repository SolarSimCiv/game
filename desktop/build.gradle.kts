import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.util.Calendar
import java.util.Properties
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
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

// ---- Windows PCVR (xr-native/) ----
val xrDepsDirSetting = resolveSetting(
    "xrDepsDir",
    "xr.deps.dir",
    "SOLARSIM_XR_DEPS_DIR",
    rootProject.file("../xr-deps").absolutePath
)
val xrNativeSrcDir = rootProject.file("xr-native")
val generatedXrJavaDir = layout.buildDirectory.dir("generated/xr-java")
val xrNativesDir = layout.buildDirectory.dir("xr-natives")

// the shared XR Java, less XrHudSurface (it needs Android's Bitmap: the desktop has its own in src/xr/java)
val syncXrJava = tasks.register<Sync>("syncXrJava") {
    from(File(xrNativeSrcDir, "java")) {
        exclude("**/XrHudSurface.java")
    }
    into(generatedXrJavaDir)
}

val generateBuildConfig = tasks.register("generateBuildConfig") {
    val outDir = generatedBuildConfigDir
    val appBuildFile = file("../app/build.gradle.kts")
    val appIdEscaped = discordAppIdSetting.replace("\\", "\\\\").replace("\"", "\\\"")
    inputs.file(appBuildFile)
    inputs.property("discordAppId", discordAppIdSetting)
    outputs.dir(outDir)
    doLast {
        val versionName = parseAppVersionName()
        val versionCode = generateVersionCode()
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
                    "src/xr/java",
                    "../app/src/main/java",
                    generatedBuildConfigDir,
                    generatedXrJavaDir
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
    implementation("com.twelvemonkeys.imageio:imageio-webp:3.12.0")
    testImplementation(libs.junit)
}

application {
    mainClass.set("net.notaglitch.SolarSim.DesktopMain")
    applicationDefaultJvmArgs = listOf("-Dsun.java2d.d3d=true", "-Xmx1g", "--enable-native-access=ALL-UNNAMED")
}

tasks.named<JavaCompile>("compileJava") {
    dependsOn(generateBuildConfig, syncXrJava)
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
            "--add-modules", "java.base,java.desktop,java.logging,java.prefs,java.management,jdk.crypto.ec"
        )
        val proc = ProcessBuilder(cmd)
            .redirectErrorStream(true)
            .start()
        val output = proc.inputStream.bufferedReader().readText()
        val exit = proc.waitFor()
        if (exit != 0) {
            error("jpackage exited with $exit:\n$output")
        }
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

// ---- Windows PCVR: solarsim_xr.dll, a run task and the "SolarSimCiv VR" app-image ----

val buildXrNative = tasks.register("buildXrNative") {
    group = "build"
    description = "Builds solarsim_xr.dll (OpenXR + Filament, xr-native/) if the prebuilt deps are present"
    val outDirProvider = xrNativesDir
    inputs.dir(xrNativeSrcDir.resolve("src"))
    inputs.dir(xrNativeSrcDir.resolve("include"))
    inputs.dir(xrNativeSrcDir.resolve("materials"))
    inputs.file(xrNativeSrcDir.resolve("CMakeLists.txt"))
    inputs.property("deps", xrDepsDirSetting)
    outputs.dir(outDirProvider)
    doLast {
        val outDir = outDirProvider.get().asFile
        outDir.deleteRecursively()
        if (!System.getProperty("os.name").lowercase().contains("win")) {
            logger.lifecycle("Skipping solarsim_xr build (non-Windows host)")
            return@doLast
        }
        val deps = file(xrDepsDirSetting)
        if (!File(deps, "filament-windows/lib").isDirectory || !File(deps, "openxr-windows/x64/bin/openxr_loader.dll").isFile) {
            logger.warn("XR deps not found in ${deps.absolutePath} (filament-windows/, openxr-windows/): skipping solarsim_xr; the VR build will run the flat game")
            return@doLast
        }
        val cmakeExe = findCmakeExecutable() ?: run {
            logger.warn("Visual Studio / CMake not found: skipping solarsim_xr")
            return@doLast
        }
        val cmakeBuildDir = layout.buildDirectory.dir("xr-cmake").get().asFile
        cmakeBuildDir.mkdirs()
        val javaHome = System.getProperty("java.home")
        fun cmake(vararg args: String) {
            val p = ProcessBuilder(cmakeExe, *args).apply {
                environment()["JAVA_HOME"] = javaHome
                redirectErrorStream(true)
            }.start()
            val out = p.inputStream.bufferedReader().readText()
            if (p.waitFor() != 0) error("cmake ${args.first()} failed:\n${out.takeLast(8000)}")
        }
        cmake(
            "-S", xrNativeSrcDir.absolutePath,
            "-B", cmakeBuildDir.absolutePath,
            "-A", "x64", // no -G: the newest Visual Studio installed
            "-DSSXR_DEPS_DIR=${deps.absolutePath.replace('\\', '/')}",
            "-DSSXR_BUILD_TESTS=OFF"
        )
        cmake("--build", cmakeBuildDir.absolutePath, "--config", "Release", "--target", "solarsim_xr", "--", "-m")
        outDir.mkdirs()
        listOf("solarsim_xr.dll", "openxr_loader.dll").forEach { n ->
            val f = File(cmakeBuildDir, "Release/$n")
            if (!f.isFile) error("Expected ${f.absolutePath}")
            f.copyTo(File(outDir, n), overwrite = true)
        }
        logger.lifecycle("Built solarsim_xr into ${outDir.absolutePath}")
    }
}

tasks.register<JavaExec>("runXr") {
    group = "application"
    description = "Runs SolarSimCiv VR (Windows PCVR) against the current OpenXR runtime"
    dependsOn(buildXrNative, tasks.named("classes"))
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("net.notaglitch.SolarSim.XrDesktopMain")
    jvmArgs("-Xmx1g", "--enable-native-access=ALL-UNNAMED")
    systemProperty("solarsim.xr.dir", xrNativesDir.get().asFile.absolutePath)
    providers.gradleProperty("xrArgs").orNull?.let { args(it.split(" ").filter { a -> a.isNotBlank() }) }
}

val packageWindowsXr = tasks.register("packageWindowsXr") {
    group = "distribution"
    description = "Packages the SolarSimCiv VR (Windows PCVR) app-image and zip using jpackage"
    dependsOn(tasks.named("jar"), buildDiscordNative, buildXrNative)
    doLast {
        val appName = "SolarSimCiv VR"
        val jpackageExe = findJpackageExecutable()
            ?: error("jpackage not found; set JAVA_HOME to JDK 17+ with jpackage (e.g., Temurin 25)")
        val inputDir = layout.buildDirectory.dir("jpackage-xr-input").get().asFile
        val workDir = layout.buildDirectory.dir("jpackage-xr-work").get().asFile
        val destDir = layout.buildDirectory.dir("jpackage-xr").get().asFile
        inputDir.deleteRecursively()
        inputDir.mkdirs()
        workDir.mkdirs()
        destDir.resolve(appName).deleteRecursively()
        destDir.mkdirs()

        val mainJar = tasks.named<Jar>("jar").get().archiveFile.get().asFile
        mainJar.copyTo(inputDir.resolve(mainJar.name), overwrite = true)
        configurations.runtimeClasspath.get().files.forEach { dep ->
            if (dep.isFile) dep.copyTo(inputDir.resolve(dep.name), overwrite = true)
        }
        val icoFile = workDir.resolve("app.ico")
        writePngAsIco(file("../app/src/main/res/drawable/ic_launcher.png"), icoFile)
        val versionParts = Regex("""\d+(?:\.\d+){0,2}""").find(parseAppVersionName())?.value ?: "0.8.8"

        val cmd = listOf(
            jpackageExe,
            "--type", "app-image",
            "--name", appName,
            "--app-version", versionParts,
            "--vendor", "Not a Glitch Games",
            "--input", inputDir.absolutePath,
            "--main-jar", mainJar.name,
            "--main-class", "net.notaglitch.SolarSim.XrDesktopMain",
            "--icon", icoFile.absolutePath,
            "--dest", destDir.absolutePath,
            "--java-options", "-Dsun.java2d.d3d=true",
            "--java-options", "-Xmx1g",
            "--java-options", "--enable-native-access=ALL-UNNAMED",
            "--add-modules", "java.base,java.desktop,java.logging,java.prefs,java.management,jdk.crypto.ec"
        )
        val proc = ProcessBuilder(cmd).redirectErrorStream(true).start()
        val output = proc.inputStream.bufferedReader().readText()
        if (proc.waitFor() != 0) error("jpackage failed:\n$output")
        val imageDir = destDir.resolve(appName)
        if (!imageDir.resolve("$appName.exe").isFile) error("Expected $appName.exe in ${imageDir.absolutePath}")

        // natives beside the exe (Windows finds a DLL's own dependencies there) and in app/ (XrDesktopMain looks there)
        val natives = listOf(xrNativesDir.get().asFile, discordNativesDir.get().asFile)
            .filter { it.isDirectory }.flatMap { it.listFiles { f -> f.name.endsWith(".dll") }!!.toList() }
        natives.forEach { dll ->
            dll.copyTo(imageDir.resolve(dll.name), overwrite = true)
            dll.copyTo(imageDir.resolve("app/${dll.name}"), overwrite = true)
        }
        if (natives.none { it.name == "solarsim_xr.dll" }) {
            logger.warn("solarsim_xr.dll wasn't built: this package runs the flat game only")
        }

        val zip = layout.buildDirectory.file("distributions/SolarSimCiv-VR-Windows-x64.zip").get().asFile
        zip.parentFile.mkdirs()
        zip.delete()
        ZipOutputStream(zip.outputStream().buffered()).use { zos ->
            imageDir.walkTopDown().filter { it.isFile }.forEach { f ->
                zos.putNextEntry(ZipEntry("$appName/" + f.relativeTo(imageDir).invariantSeparatorsPath))
                f.inputStream().use { it.copyTo(zos) }
                zos.closeEntry()
            }
        }
        logger.lifecycle("Packaged $appName: ${imageDir.absolutePath} and ${zip.absolutePath}")
    }
}

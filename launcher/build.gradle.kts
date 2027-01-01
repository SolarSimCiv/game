import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

plugins {
    java
    application
}
java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}
tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}
dependencies {
    testImplementation(libs.junit)
    implementation("org.json:json:20240303")
}
application {
    mainClass.set("net.notaglitch.launcher.LauncherMain")
}

// Use existing game authentication, platform detection, and native Discord classes unchanged.
// Unique launcher Java package prevents case-insensitive Windows filesystem collisions.
sourceSets {
    main {
        java {
            srcDir("../app/src/main/java")
            srcDir("../desktop/src/main/java")
            include("net/notaglitch/launcher/**")
            include("net/notaglitch/SolarSim/DesktopPlatform.java")
            include("net/notaglitch/SolarSim/NagApi.java")
            include("net/notaglitch/SolarSim/NagController.java")
            include("net/notaglitch/SolarSim/NagSocial.java")
            include("net/notaglitch/SolarSim/SocialFriend.java")
            include("net/notaglitch/SolarSim/NagWindowsStore.java")
            include("net/notaglitch/SolarSim/NagWindowsCallback.java")
            include("net/notaglitch/SolarSim/WorldFileLink.java")
            include("net/notaglitch/SolarSim/discord/DiscordBackend.java")
            include("net/notaglitch/SolarSim/discord/SocialSdkBackend.java")
            include("net/notaglitch/SolarSim/discord/PresenceSnapshot.java")
        }
    }
}
val buildDate = DateTimeFormatter.ofPattern("MM/dd/yyyy HH:mm:ss")
    .withZone(ZoneOffset.UTC).format(Instant.now())
val buildInfoDir = layout.buildDirectory.dir("generated/launcherBuildInfo")
val generateBuildInfo = tasks.register("generateBuildInfo") {
    notCompatibleWithConfigurationCache("generates a fresh build timestamp")
    inputs.property("buildDate", buildDate)
    outputs.dir(buildInfoDir)
    doLast {
        buildInfoDir.get().file("launcher-build-date.txt").asFile.apply {
            parentFile.mkdirs()
            writeText(buildDate)
        }
    }
}
tasks.named<ProcessResources>("processResources") {
    from(generateBuildInfo)
}
tasks.named<Jar>("jar") {
    archiveFileName.set("solarsim-launcher.jar")
    manifest.attributes["Main-Class"] = "net.notaglitch.launcher.LauncherMain"
    manifest.attributes["SolarSim-Build"] = System.getenv("GITHUB_RUN_NUMBER") ?: "local"
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from({ configurations.runtimeClasspath.get().filter { it.extension == "jar" }.map { zipTree(it) } })
}
tasks.withType<Test>().configureEach {
    testLogging.events("failed", "passed")
    environment("_JPACKAGE_LAUNCHER", "1")
}

fun parseLauncherVersion(): String {
    providers.gradleProperty("solarSimLauncherVersion").orNull?.let { return it.trim() }
    val mainSrc = file("src/main/java/net/notaglitch/launcher/LauncherMain.java").readText()
    return Regex("""VERSION\s*=\s*"([^"]+)"""").find(mainSrc)?.groupValues?.get(1) ?: "0.8.8"
}

fun detectHostTarget(): String {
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

fun buildMacIcns(srcPng: File, outIcns: File, workDir: File) {
    val iconset = workDir.resolve("launcher.iconset")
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

val packageDesktop = tasks.register("packageDesktop") {
    notCompatibleWithConfigurationCache("uses the project at execution time")
    group = "distribution"
    description = "Build standalone CDN launcher app-image for Windows, macOS, or Linux"
    dependsOn(tasks.named("jar"))
    doLast {
        val osName = System.getProperty("os.name", "").lowercase()
        val isWin = osName.contains("win")
        val isMac = osName.contains("mac") || osName.contains("darwin")
        val exeName = if (isWin) "jpackage.exe" else "jpackage"
        val javaHome = javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(25)) }.get().metadata.installationPath.asFile
        // An Intel Mac app built on Apple Silicon names its x64 JDK here, since Gradle would pick an arm64 one
        val packagingJdk = providers.gradleProperty("solarSimPackagingJdk").orNull?.trim()?.takeIf { it.isNotEmpty() }
        val exe = packagingJdk?.let { File(it, "bin/$exeName").also { f -> check(f.isFile) { "solarSimPackagingJdk has no $f" } } } ?: listOf(
            javaHome.resolve("bin/$exeName"),
            File(System.getProperty("java.home"), "bin/$exeName"),
            File(System.getenv("JAVA_HOME") ?: "", "bin/$exeName"),
            File("C:/Program Files/Eclipse Adoptium/jdk-25.0.2.10-hotspot/bin/$exeName")
        ).firstOrNull { it.isFile } ?: error("$exeName (JDK 25) not found")

        val target = detectHostTarget()
        val launcherFlavor = (providers.gradleProperty("solarSimFlavor").orNull ?: System.getenv("SOLARSIM_FLAVOR") ?: "standalone")
            .trim().lowercase()
        require(launcherFlavor in setOf("standalone", "gamejolt", "steam")) {
            "Unsupported solarSimFlavor '$launcherFlavor' for launcher"
        }
        val pkgFormat = providers.gradleProperty("solarSimPackageFormat").orNull?.trim()?.takeIf { it.isNotEmpty() }
            ?: if (launcherFlavor != "standalone") launcherFlavor else if (isWin) "inno" else if (isMac) "dmg" else "dev"
        val versionRaw = parseLauncherVersion()
        val versionParts = Regex("""\d+(?:\.\d+){0,2}""").find(versionRaw)?.value ?: "0.8.8"
        // jpackage on macOS refuses an app-version whose first number is 0, so it gets a stand-in there; the Info.plist
        // patch below then sets the version macOS shows ("Alpha 0.8.8c8.1") and the numeric build version (0.8.8)
        val jpackageVersion = if (isMac && versionParts.substringBefore('.') == "0") "1.0.0" else versionParts
        val displayVersion = versionRaw

        val input = layout.buildDirectory.dir("jpackage-input").get().asFile
        val work = layout.buildDirectory.dir("jpackage-work").get().asFile
        val outFolder = if (launcherFlavor == "standalone") "jpackage" else "jpackage-$launcherFlavor"
        val output = layout.buildDirectory.dir(outFolder).get().asFile
        input.deleteRecursively()
        input.mkdirs()
        work.mkdirs()
        file("build/libs/solarsim-launcher.jar").copyTo(input.resolve("solarsim-launcher.jar"), overwrite = true)
        output.resolve("SolarSimCivLauncher").deleteRecursively()
        output.resolve("SolarSimCivLauncher.app").deleteRecursively()
        output.mkdirs()

        val icon = when {
            isWin -> file("../installer/assets/solarsim-launcher-icon.ico")
            isMac -> work.resolve("launcher.icns").also {
                buildMacIcns(file("../installer/assets/solarsim-launcher-icon.png"), it, work)
            }
            else -> file("../installer/assets/solarsim-launcher-icon.png")
        }

        val args = mutableListOf(
            exe.absolutePath, "--type", "app-image", "--name", "SolarSimCivLauncher",
            "--app-version", jpackageVersion, "--vendor", "Not a Glitch Studios",
            "--input", input.absolutePath,
            "--main-jar", "solarsim-launcher.jar",
            "--main-class", "net.notaglitch.launcher.LauncherMain",
            "--icon", icon.absolutePath,
            "--dest", output.absolutePath,
            "--java-options", "-Dfile.encoding=UTF-8",
            "--java-options", "-Dsolarsim.target=$target",
            "--java-options", "-Dsolarsim.flavor=$launcherFlavor",
            "--java-options", "-Dsolarsim.packageFormat=$pkgFormat",
            "--add-modules", "java.base,java.desktop,java.net.http,jdk.crypto.ec"
        )
        if (isWin) {
            args += listOf("--java-options", "-Dsun.java2d.uiScale=1.15")
        } else if (isMac) {
            args += listOf(
                "--java-options", "\"-Dapple.awt.application.name=SolarSim Civ Launcher\"", // quoted: jpackage splits at spaces
                "--mac-package-identifier", "net.notaglitch.solarsim.launcher",
                "--mac-package-name", "SolarSim Civ Launcher"
            )
        }

        val p = ProcessBuilder(args).redirectErrorStream(true).start()
        val log = p.inputStream.bufferedReader().readText()
        check(p.waitFor() == 0) { "jpackage failed: $log" }
        // jpackage splits each --java-options value at spaces, and Java takes a stray word as the program to run
        val startup = output.listFiles()!!.first { it.name == "SolarSimCivLauncher" || it.name == "SolarSimCivLauncher.app" }.walkTopDown().first { it.name == "SolarSimCivLauncher.cfg" }
        val stray = startup.readLines().filter { it.startsWith("java-options=") && !it.startsWith("java-options=-") }
        check(stray.isEmpty()) { "Java options split at a space in ${startup.name}: $stray" }

        if (isWin) {
            check(output.resolve("SolarSimCivLauncher/SolarSimCivLauncher.exe").isFile) {
                "Missing launcher exe after jpackage"
            }
        } else if (isMac) {
            val appBundle = output.resolve("SolarSimCivLauncher.app")
            check(appBundle.resolve("Contents/MacOS/SolarSimCivLauncher").isFile) {
                "Missing macOS launcher executable after jpackage"
            }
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
            check(sign.waitFor() == 0) { "codesign failed: $signOut" }
            val verify = ProcessBuilder("codesign", "--verify", "--deep", "--strict", appBundle.absolutePath)
                .redirectErrorStream(true).start()
            val verifyOut = verify.inputStream.bufferedReader().readText()
            check(verify.waitFor() == 0) { "codesign verify failed: $verifyOut" }
        } else {
            check(output.resolve("SolarSimCivLauncher/bin/SolarSimCivLauncher").isFile) {
                "Missing Linux launcher executable after jpackage"
            }
        }
        logger.lifecycle("CDN launcher app image ($target, $pkgFormat): ${output.absolutePath}")
    }
}

tasks.register("packageWindows") {
    notCompatibleWithConfigurationCache("delegates to packageDesktop")
    group = "distribution"
    description = "Alias for packageDesktop (Windows compatibility)"
    dependsOn(packageDesktop)
}

import java.io.File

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

// Use existing game authentication and native Discord classes unchanged.
// Unique launcher Java package prevents case-insensitive Windows filesystem collisions.
sourceSets {
    main {
        java {
            srcDir("../app/src/main/java")
            srcDir("../desktop/src/main/java")
            include("net/notaglitch/launcher/**")
            include("net/notaglitch/SolarSim/NagApi.java")
            include("net/notaglitch/SolarSim/NagController.java")
            include("net/notaglitch/SolarSim/NagSocial.java")
            include("net/notaglitch/SolarSim/SocialFriend.java")
            include("net/notaglitch/SolarSim/NagWindowsStore.java")
            include("net/notaglitch/SolarSim/NagWindowsCallback.java")
            include("net/notaglitch/SolarSim/discord/DiscordBackend.java")
            include("net/notaglitch/SolarSim/discord/SocialSdkBackend.java")
            include("net/notaglitch/SolarSim/discord/PresenceSnapshot.java")
        }
    }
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
}

tasks.register("packageWindows") {
    // reads the project while it runs: such builds skip the configuration cache (gradle.properties) instead of failing
    notCompatibleWithConfigurationCache("uses the project at execution time")
    group = "distribution"
    description = "Build standalone Windows CDN installer/patcher (game files are not bundled)"
    dependsOn(tasks.named("jar"))
    doLast {
        val javaHome = javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(25)) }.get().metadata.installationPath.asFile
        val exe = listOf(
            javaHome.resolve("bin/jpackage.exe"),
            File(System.getenv("JAVA_HOME") ?: "", "bin/jpackage.exe"),
            File("C:/Program Files/Eclipse Adoptium/jdk-25.0.2.10-hotspot/bin/jpackage.exe")
        ).firstOrNull { it.isFile } ?: error("jpackage.exe (JDK 25) not found")
        val input = layout.buildDirectory.dir("jpackage-input").get().asFile
        val output = layout.buildDirectory.dir("jpackage").get().asFile
        input.deleteRecursively()
        input.mkdirs()
        file("build/libs/solarsim-launcher.jar").copyTo(input.resolve("solarsim-launcher.jar"), overwrite = true)
        output.resolve("SolarSimCivLauncher").deleteRecursively()
        output.mkdirs()
        val icon = file("../installer/assets/solarsim-launcher-icon.ico")
        val args = listOf(
            exe.absolutePath, "--type", "app-image", "--name", "SolarSimCivLauncher",
            "--app-version", "0.8.8", "--vendor", "Not a Glitch Studios",
            "--input", input.absolutePath,
            "--main-jar", "solarsim-launcher.jar",
            "--main-class", "net.notaglitch.launcher.LauncherMain",
            "--icon", icon.absolutePath,
            "--dest", output.absolutePath,
            "--java-options", "-Dfile.encoding=UTF-8",
            "--java-options", "-Dsun.java2d.uiScale=1.15",
            "--add-modules", "java.base,java.desktop,java.net.http,jdk.crypto.ec"
        )
        val p = ProcessBuilder(args).redirectErrorStream(true).start()
        val log = p.inputStream.bufferedReader().readText()
        check(p.waitFor() == 0) { "jpackage failed: " + log }
        check(output.resolve("SolarSimCivLauncher/SolarSimCivLauncher.exe").isFile) {
            "Missing launcher exe after jpackage"
        }
        logger.lifecycle("CDN launcher app image: " + output.absolutePath)
    }
}

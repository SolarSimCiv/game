// The dedicated server: the relay plus a co-op host with no screen. Plain JVM, no Android SDK: it compiles the
// game's shared code (app/src/main/java) against small Android shims (src/shims/java, silent and headless).
plugins {
    java
    application
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

fun parseAppVersionName(): String {
    val m = Regex("""versionName\s*=\s*"([^"]+)"""").find(file("../app/build.gradle.kts").readText())
    return m?.groupValues?.get(1) ?: "0"
}

val generatedBuildConfigDir = layout.buildDirectory.dir("generated/buildconfig/java")

val generateBuildConfig = tasks.register("generateBuildConfig") {
    val outDir = generatedBuildConfigDir
    val versionName = parseAppVersionName() // read now: the configuration cache keeps values, not the build script
    inputs.file(file("../app/build.gradle.kts"))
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
                public static final int VERSION_CODE = 1;
                public static final String VERSION_NAME = "$versionName";
                public static final String DISCORD_APP_ID = "";
            }
            """.trimIndent() + "\n"
        )
    }
}

sourceSets {
    main {
        java {
            setSrcDirs(listOf("src/main/java", "src/shims/java", "../app/src/main/java", "../jvm-mods/src/main/java", "../relay", generatedBuildConfigDir))
            exclude("**/MainActivity.java")
            exclude("**/AndroidPads.java")
            exclude("**/PadStrip.java")
            exclude("**/AndroidDiscordSocial.java")
            exclude("**/NagAndroidStore.java")
            exclude("**/DiscordAndroidTokenStore.java")
            exclude("**/NagAndroidAvatar.java")
            exclude("**/CrashReport.java")
        }
    }
    test {
        java {
            setSrcDirs(listOf("src/test/java", "../console/nettest/parity/java"))
        }
    }
}

dependencies {
    implementation("org.jcraft:jorbis:0.0.17")
    implementation("org.json:json:20240303")
    implementation("net.notaglitch.solarsim:solarsim-api:0.2.0-0.8.8c8.7-snapshot4")
    implementation("net.notaglitch.solarsim:solarsim-sandbox:0.2.0-0.8.8c8.7-snapshot4")
    testImplementation(libs.junit)
}

application {
    mainClass.set("SolarSimServer")
    applicationDefaultJvmArgs = listOf("-Djava.awt.headless=true", "-Xmx1g")
}

tasks.named<JavaCompile>("compileJava") {
    dependsOn(generateBuildConfig)
}

tasks.named<ProcessResources>("processResources") {
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from("../app/src/main/assets") {
        into("assets")
        exclude("prompts/**") // button symbols: only players see them
    }
}

// one runnable jar: java -jar SolarSimServer.jar
tasks.named<Jar>("jar") {
    archiveFileName.set("SolarSimServer.jar")
    manifest {
        attributes["Main-Class"] = "SolarSimServer"
    }
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(configurations.runtimeClasspath.get().map { if (it.isDirectory) it else zipTree(it) })
}

tasks.withType<Test> {
    jvmArgs("-Xmx2g", "-Djava.awt.headless=true")
    testLogging {
        events("skipped", "failed") // passing tests are in build/reports, the console only shows trouble
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showStandardStreams = false
    }
}

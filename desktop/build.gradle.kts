import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.util.Calendar
import javax.imageio.ImageIO

plugins {
    java
    application
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

fun parseAppVersionName(): String {
    val appBuild = file("../app/build.gradle.kts").readText()
    val m = Regex("""versionName\s*=\s*"([^"]+)"""").find(appBuild)
    return m?.groupValues?.get(1) ?: "8.6.2"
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
    inputs.file(appBuildFile)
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
    testImplementation(libs.junit)
}

application {
    mainClass.set("net.notaglitch.SolarSim.DesktopMain")
    applicationDefaultJvmArgs = listOf("-Dsun.java2d.d3d=true", "-Xmx1g")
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
    jvmArgs("-Xmx2g")
    testLogging {
        events("passed", "skipped", "failed")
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
    dependsOn(tasks.named("jar"))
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
        val versionParts = Regex("""\d+(?:\.\d+){0,2}""").find(versionRaw)?.value ?: "8.6.2"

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
            "--add-modules", "java.base,java.desktop,java.logging,java.prefs,java.management"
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
        logger.lifecycle("Packaged Windows app-image: ${exeFile.absolutePath}")
    }
}

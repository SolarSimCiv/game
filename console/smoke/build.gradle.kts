plugins {
    java
    id("org.teavm") version "0.17.1"
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    implementation(teavm.libs.interop)
}

teavm {
    c {
        mainClass.set("net.notaglitch.SolarSim.ConsoleSmoke")
        minHeapSize.set(16)
        maxHeapSize.set(26)
        optimization.set(org.teavm.gradle.api.OptimizationLevel.BALANCED)
        obfuscated.set(false)
        shortFileNames.set(true)
    }
}

val smokeBuildDir = layout.buildDirectory.dir("smoke")
val teavmCDir = layout.buildDirectory.dir("generated/teavm/c")
val teavmRtOverlay = rootProject.file("console/hal/teavm_rt")

val overlayTeaVmRuntime = tasks.register("overlayTeaVmRuntime") {
    dependsOn("generateC")
    doLast {
        val out = teavmCDir.get().asFile
        teavmRtOverlay.listFiles()?.filter { it.isFile }?.forEach { src ->
            val dst = out.resolve(src.name)
            if (dst.exists() || src.name == "definitions.h" || src.name == "memory.c" ||
                src.name == "time.c" || src.name == "date.c" || src.name == "fiber.c" ||
                src.name == "file.c" || src.name == "log.c" || src.name == "uchar.h" ||
                src.name == "exceptions.h" || src.name == "core.c") {
                src.copyTo(dst, overwrite = true)
            }
        }
    }
}

tasks.register<Exec>("buildSmokeWii") {
    dependsOn(overlayTeaVmRuntime)
    doFirst { smokeBuildDir.get().asFile.resolve("wii").mkdirs() }
    val cDir = teavmCDir.get().asFile.absolutePath.replace('\\', '/')
    val outDir = smokeBuildDir.get().asFile.resolve("wii").absolutePath.replace('\\', '/')
    val nativeDir = project.file("native").absolutePath.replace('\\', '/')
    commandLine(
        "C:/devkitPro/msys2/usr/bin/bash.exe", "-lc",
        """
        set -e
        export DEVKITPRO=/opt/devkitpro
        export DEVKITPPC=/opt/devkitpro/devkitPPC
        export PATH="/opt/devkitpro/devkitPPC/bin:/opt/devkitpro/tools/bin:/opt/devkitpro/portlibs/ppc/bin:${'$'}PATH"
        SRC_C="$(cygpath -u '$cDir')"
        NAT_C="$(cygpath -u '$nativeDir')"
        OUT_D="$(cygpath -u '$outDir')"
        cd "${'$'}OUT_D"
        FLAGS="-DGEKKO -D__wii__ -mrvl -mcpu=750 -meabi -mhard-float -Os -ffunction-sections -fdata-sections -Wall -Wno-unused-variable -Wno-unused-function -Wno-unused-but-set-variable -I${'$'}SRC_C -I/opt/devkitpro/libogc/include"
        powerpc-eabi-gcc ${'$'}FLAGS -c "${'$'}SRC_C/all.c" -o all.o
        powerpc-eabi-gcc ${'$'}FLAGS -c "${'$'}NAT_C/smoke_wii.c" -o smoke_wii.o
        powerpc-eabi-gcc -DGEKKO -mrvl -mcpu=750 -meabi -mhard-float -Wl,--gc-sections -Wl,-Map,smoke.map all.o smoke_wii.o -L/opt/devkitpro/libogc/lib/wii -lwiiuse -lbte -lfat -logc -lm -o smoke.elf
        elf2dol smoke.elf smoke.dol
        powerpc-eabi-size smoke.elf
        ls -lh smoke.dol
        """.trimIndent()
    )
}

tasks.register<Exec>("buildSmokeVita") {
    dependsOn(overlayTeaVmRuntime)
    doFirst { smokeBuildDir.get().asFile.resolve("vita").mkdirs() }
    val cDir = teavmCDir.get().asFile.absolutePath.replace('\\', '/')
    val outDir = smokeBuildDir.get().asFile.resolve("vita").absolutePath.replace('\\', '/')
    val nativeDir = project.file("native").absolutePath.replace('\\', '/')
    commandLine(
        "wsl", "-d", "Ubuntu", "-e", "bash", "-lc",
        """
        set -e
        export VITASDK=/usr/local/vitasdk
        export PATH="${'$'}VITASDK/bin:${'$'}PATH"
        SRC_C="$(wslpath -u '$cDir')"
        NAT_C="$(wslpath -u '$nativeDir')"
        OUT_D="$(wslpath -u '$outDir')"
        mkdir -p "${'$'}OUT_D"
        cd "${'$'}OUT_D"
        FLAGS="-D__vita__ -O2 -ffunction-sections -fdata-sections -Wall -Wno-unused-variable -Wno-unused-function -Wno-unused-but-set-variable -I${'$'}SRC_C"
        arm-vita-eabi-gcc ${'$'}FLAGS -c "${'$'}SRC_C/all.c" -o all.o
        arm-vita-eabi-gcc ${'$'}FLAGS -c "${'$'}NAT_C/smoke_vita.c" -o smoke_vita.o
        arm-vita-eabi-gcc -Wl,--gc-sections -Wl,-q all.o smoke_vita.o -lSceDisplay_stub -lSceGxm_stub -lSceCtrl_stub -lSceSysmodule_stub -lSceKernelThreadMgr_stub -lSceIofilemgr_stub -lSceRtc_stub -lSceCommonDialog_stub -lm -o smoke.elf
        vita-elf-create smoke.elf smoke.velf
        vita-make-fself -s smoke.velf eboot.bin
        vita-mksfoex -s TITLE_ID=SSCV00099 "SolarSim Smoke" param.sfo
        vita-pack-vpk -s param.sfo -b eboot.bin smoke.vpk
        arm-vita-eabi-size smoke.elf
        ls -lh smoke.vpk
        """.trimIndent()
    )
}

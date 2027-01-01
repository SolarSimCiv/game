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
    return m?.groupValues?.get(1) ?: "0.8.8c8.7"
}

fun parseAppVersionCode(): Int {
    val appBuild = file("../app/build.gradle.kts").readText()
    val m = Regex("""versionCode\s*=\s*(\d+)""").find(appBuild)
    return m?.groupValues?.get(1)?.toIntOrNull() ?: 261223200
}

val generateBuildConfig = tasks.register("generateBuildConfig") {
    val outDir = generatedBuildConfigDir
    val versionName = parseAppVersionName()
    val versionCode = parseAppVersionCode()
    inputs.property("versionName", versionName)
    inputs.property("versionCode", versionCode)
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
        exclude("**/CloudHttp.java")
        exclude("**/NagController.java")
        exclude("**/RelayDirectory.java")
        exclude("**/MultiplayerAccountCrypto.java")
        exclude("**/CivName.java")
        exclude("**/NagIdentity.java")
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

// -PnetCheck: the game played from a script on Linux, to try online play (console/nettest)
val netCheck = providers.gradleProperty("netCheck").isPresent

sourceSets {
    main {
        java {
            setSrcDirs(
                listOfNotNull(
                    "core/src/main/java",
                    if (netCheck) "nettest/java" else null,
                    if (netCheck) "nettest/parity/java" else null,
                    sharedJavaDir,
                    generatedBuildConfigDir
                )
            )
        }
    }
}

dependencies {
    implementation(teavm.libs.interop)
    implementation("net.notaglitch.solarsim:solarsim-api:0.3.0-0.9.0")
}

tasks.named<JavaCompile>("compileJava") {
    dependsOn(generateBuildConfig, syncSharedJava)
}

teavm {
    c {
        mainClass.set(if (netCheck) "net.notaglitch.SolarSim.ConsoleNetCheck" else "net.notaglitch.SolarSim.ConsoleMain")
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
        // Two of TeaVM 0.17.1's own functions corrupt memory, because a collection while they allocate moves or frees the
        // object they're working on. Object.clone() doesn't hold on to the original, and also takes the items of every
        // primitive array for pointers, so it writes past the copy. new x[a][b] doesn't hold on to the outer array
        fun mend(file: String, ret: String, function: String, firstArg: String, body: String) {
            val source = out.resolve(file)
            val code = source.readText().replace("\r\n", "\n")
            val start = code.indexOf("\n$ret $function($firstArg")
            if (start < 0 && "\n$ret $function(" in code) return // mended already
            val end = code.indexOf("\n}\n", start + 1)
            check(start >= 0 && end > start) { "TeaVM's $function isn't where it was" }
            source.writeText(code.substring(0, start + 1) + body.trimIndent() + code.substring(end + 2))
        }
        mend("c/j/l/Object.c", "void*", "meth_jl_Object_cloneLowLevel", "void* teavm_local_1", """
            void* meth_jl_Object_cloneLowLevel(void* self) {
                TEAVM_ALLOC_STACK(1);
                TEAVM_GC_ROOT(0, self);
                TeaVM_Class* cls = (TeaVM_Class*) meth_otr_RuntimeClass_getClass(self);
                void* copy;
                size_t size, skip = sizeof(TeaVM_Object);
                if (cls->itemType != NULL) {
                    int32_t count = ((TeaVM_Array*) self)->size;
                    size_t item = meth_otr_RuntimeClass_isPrimitive(cls->itemType) ? (size_t) cls->itemType->size : sizeof(void*);
                    copy = TEAVM_WITH_CALL_SITE_ID(0, meth_otr_Allocator_allocateArray(cls, count));
                    size = (sizeof(TeaVM_Array) + item - 1) / item * item + item * (size_t) count;
                } else {
                    copy = TEAVM_WITH_CALL_SITE_ID(0, meth_otr_Allocator_allocate(cls));
                    size = (size_t) cls->size;
                }
                if (size > skip) memcpy((char*) copy + skip, (char*) self + skip, size - skip);
                TEAVM_RELEASE_STACK;
                return copy;
            }""")
        mend("c/o/t/r/Allocator.c", "void*", "meth_otr_Allocator_allocateMultiArray", "void* teavm_local_1", """
            void* meth_otr_Allocator_allocateMultiArray(void* cls, void* dimensions, int32_t count) {
                int32_t size = *(int32_t*) dimensions;
                void* array = meth_otr_Allocator_allocateArray(cls, size);
                if (count > 1) {
                    TEAVM_ALLOC_STACK(1);
                    TEAVM_GC_ROOT(0, array);
                    void** rows = (void**) TEAVM_ALIGN((char*) array + sizeof(TeaVM_Array), sizeof(void*));
                    for (int32_t i = 0; i < size; i++) {
                        void* row = TEAVM_WITH_CALL_SITE_ID(0, meth_otr_Allocator_allocateMultiArray(
                            ((TeaVM_Class*) cls)->itemType, (char*) dimensions + 4, count - 1));
                        teavm_gc_writeBarrier(array);
                        rows[i] = row;
                    }
                    TEAVM_RELEASE_STACK;
                }
                return array;
            }""")
        // TeaVM 0.17.1's java.util.Random inherits RandomGenerator.nextInt(bound) (bitmask rejection on next(32))
        // instead of JDK's next(31) algorithm and leaves haveStoredGaussian set on setSeed, causing console/Apple
        // clients to generate different galaxies and star/planet names than JVM/Android hosts.
        // Overload names move when TeaVM emits extra constructors, so the no-arg IAE init is taken from the header.
        val iaeHeader = out.resolve("c/j/l/IllegalArgumentException.h").readText()
        val iaeInit = Regex("""extern void (meth_jl_IllegalArgumentException__init_\w*)\(void\*\);""")
            .find(iaeHeader)?.groupValues?.get(1)
            ?: error("TeaVM's IllegalArgumentException no-arg constructor isn't where it was")
        mend("c/j/u/r/RandomGenerator.c", "int32_t", "meth_jur_RandomGenerator_nextInt", "void* teavm_this_", """
            int32_t meth_jur_RandomGenerator_nextInt(void* self, int32_t bound) {
                TEAVM_ALLOC_STACK(1);
                if (bound > INT32_C(0)) {
                    TEAVM_GC_ROOT(0, self);
                    self = TEAVM_WITH_CALL_SITE_ID(0, teavm_nullCheck(self));
                    int32_t r = meth_ju_Random_next(self, INT32_C(31));
                    int32_t m = bound - INT32_C(1);
                    if ((bound & m) == INT32_C(0)) {
                        r = (int32_t) (((int64_t) bound * (int64_t) r) >> 31);
                    } else {
                        int32_t u = r;
                        while ((int32_t) ((uint32_t) (u - (r = u % bound)) + (uint32_t) m) < INT32_C(0)) {
                            u = meth_ju_Random_next(self, INT32_C(31));
                        }
                    }
                    TEAVM_RELEASE_STACK;
                    return r;
                }
                TEAVM_GC_ROOT_RELEASE(0);
                void* ex = TEAVM_WITH_CALL_SITE_ID(0, meth_otr_Allocator_allocate(&jl_IllegalArgumentException_Cls));
                TEAVM_GC_ROOT(0, ex);
                TEAVM_WITH_CALL_SITE_ID(0, $iaeInit(ex));
                TEAVM_WITH_CALL_SITE_ID(0, meth_otr_ExceptionHandling_throwException(ex));
                TEAVM_UNREACHABLE
            }""")
        mend("c/j/u/Random.c", "void", "meth_ju_Random_setSeed", "void* teavm_this_", """
            void meth_ju_Random_setSeed(void* self, int64_t seed) {
                TEAVM_FIELD(self, cls_ju_Random, fld_seed) = ((seed ^ INT64_C(25214903917)) & INT64_C(281474976710655));
                TEAVM_FIELD(self, cls_ju_Random, fld_haveStoredGaussian) = INT32_C(0);
            }""")
        // TeaVM 0.17.1 implements Math.IEEEremainder using truncation toward zero instead of IEEE 754 round-to-nearest-even,
        // which breaks Galaxy.offBand() on spiral/barred galaxies and turns arm stars into hazard stars.
        mend("c/j/l/Math.c", "double", "meth_jl_Math_IEEEremainder", "double teavm_local_1", """
            double meth_jl_Math_IEEEremainder(double x, double y) {
                return remainder(x, y);
            }""")
        // On the Wii and Vita a full path starts with its device ("sd:/", "ux0:"), which Java takes for a name in the game's
        // folder: "sd:/game/sd:/game/prefs". Nothing the game wrote reached the card
        val files = out.resolve("c/j/i/File.c")
        val absolute = "int32_t meth_ji_File_isAbsolutePath(void* teavm_this_, void* teavm_local_1) {\n"
        val device = "#if TEAVM_WII || TEAVM_VITA\n    if (teavm_local_1 && meth_jl_String_indexOf_0(teavm_local_1, ':') > 0) return 1;\n#endif\n"
        val fileCode = files.readText().replace("\r\n", "\n")
        check(absolute in fileCode) { "TeaVM's isAbsolutePath isn't where it was" }
        if (absolute + device !in fileCode) files.writeText(fileCode.replace(absolute, absolute + device))
        // System.gc() marks the rest of the current chunk as free, and with none left wipes the object after it
        val gc = out.resolve("c/o/t/r/GC.c")
        val fixHeap = "void teavm_gc_fixHeap() {\n    void* teavm_local_1;\n    if ((sfld_otr_GC_freeChunks > INT32_C(0)"
        val full = " && sfld_otr_GC_currentChunk != sfld_otr_GC_currentChunkLimit"
        val gcCode = gc.readText().replace("\r\n", "\n")
        check(fixHeap in gcCode) { "TeaVM's fixHeap isn't where it was" }
        if (fixHeap + full !in gcCode) gc.writeText(gcCode.replace(fixHeap, fixHeap + full))
        // Its collector must hear of every change to an older object (the write barrier), but the compiler leaves a barrier out
        // when one came before on the way, even if a branch in between called something that collected. So here each
        // change that may lack one gets it, right after the change
        val marked = "/* every store has its write barrier */"
        val references = HashSet<String>() // the fields that hold objects
        out.resolve("c").walk().filter { it.extension == "h" }.forEach { h ->
            var cls = ""
            h.forEachLine { l ->
                Regex("typedef struct (cls_\\w+)").find(l)?.let { cls = it.groupValues[1] }
                Regex("^ +(?:void|TeaVM_\\w+)\\* (fld_\\w+);").find(l)?.let { references.add(cls + "." + it.groupValues[1]) }
            }
        }
        check(references.size > 500) { "TeaVM's fields aren't where they were" }
        val store = Regex("^\\s*(?:TEAVM_ARRAY_AT\\((\\w+), void\\*, .*?\\)|TEAVM_FIELD\\((\\w+), (cls_\\w+), (fld_\\w+)\\)) = (.*);$")
        val barrier = Regex("^\\s*teavm_gc_writeBarrier\\((\\w+)\\);$")
        out.resolve("c").walk().filter { it.extension == "c" && it != gc }.forEach { f ->
            val code = f.readText().replace("\r\n", "\n")
            if (marked in code) return@forEach
            var fresh = "" // the object whose barrier nothing has come after
            val lines = code.split("\n").map { l ->
                barrier.find(l)?.let { fresh = it.groupValues[1]; return@map l }
                val m = store.find(l)
                val to = if (m == null) "" else m.groupValues[1] + m.groupValues[2]
                val calls = "CALL_SITE" in l || "meth_" in l || "Allocator" in l
                if (m == null || m.groupValues[2] != "" && m.groupValues[3] + "." + m.groupValues[4] !in references) {
                    if (m == null || calls) fresh = ""
                    return@map l
                }
                if (to == fresh && !calls) return@map l
                fresh = to
                "$l teavm_gc_writeBarrierChecked($to);"
            }
            f.writeText(lines.joinToString("\n") + "\n" + marked + "\n")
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

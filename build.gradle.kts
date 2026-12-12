plugins {
    alias(libs.plugins.android.application) apply false
}


// Build all release distribution APKs with one command: gradlew assembleAllRelease.
tasks.register("assembleAllRelease") {
    group = "build"
    description = "Compile all release APK variants."
    dependsOn(":app:assembleStandaloneRelease", ":app:assembleQuestRelease", ":app:assembleAndroidXrRelease")
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

// Apps to check and package. Add new apps here (and in settings.gradle.kts).
val apps = listOf(":apps:pd", ":apps:tryon")

// Everyday check: core tests + compile every module and app (resources, manifests, Kotlin),
// but no dexing and no APK packaging. Run: ./gradlew checkCode
tasks.register("checkCode") {
    group = "oyoon"
    description = "Runs :shared:core tests and compiles every app without making APKs."
    dependsOn(":shared:core:test", ":harness:classes")
    dependsOn(apps.flatMap { listOf("$it:compileDebugSources", "$it:processDebugMainManifest") })
    // Instrumented tests need a device, so CI only compiles them.
    dependsOn(":shared:feature-measure:compileDebugAndroidTestSources")
}

// On demand: build the debug APKs. Run: ./gradlew apks
tasks.register("apks") {
    group = "oyoon"
    description = "Builds a debug APK for every app."
    dependsOn(apps.map { "$it:assembleDebug" })
}

// Android library: front camera frames -> MediaPipe Face Landmarker -> :core FrameSample.
// Shared by every app that tracks a face (measure and try-on).
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "oyoon.tracking"
    compileSdk = 37

    defaultConfig {
        minSdk = 24
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    androidResources {
        // The .task model is loaded by MediaPipe straight from assets; keep it uncompressed.
        noCompress += "task"
    }
}

dependencies {
    // Exposed in public signatures (FrameSample, FaceLandmarkerResult, ImageProxy).
    api(project(":shared:core"))
    api(libs.mediapipe.tasks.vision)
    api(libs.camerax.camera2)
    // FrontCamera takes a PreviewView and binds to a lifecycle.
    api(libs.camerax.lifecycle)
    api(libs.camerax.view)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
}

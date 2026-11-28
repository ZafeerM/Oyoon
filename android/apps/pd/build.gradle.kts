// App 1: PD measurement. Thin shell: its screens come from :shared:feature-measure.
plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "oyoon.pd"
    compileSdk = 37

    defaultConfig {
        // Different from every other app in apps/, so all of them install side by side.
        applicationId = "oyoon.pd"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    androidResources {
        // The face model (from :shared:tracking) is loaded straight from assets; keep it uncompressed.
        noCompress += "task"
    }
}

dependencies {
    implementation(project(":shared:feature-measure"))
}

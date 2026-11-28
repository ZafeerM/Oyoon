pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "oyoon"

// Layout: shared/ holds code every app uses, apps/ holds the thin installable apps.
// An app may depend on shared modules; shared modules never depend on an app,
// and apps never depend on each other. See README.md in this folder.
include(
    // Shared
    ":shared:core",
    ":shared:tracking",
    ":shared:feature-measure",
    ":shared:feature-tryon",
    // Apps (one APK each)
    ":apps:pd",
    ":apps:tryon",
    // Laptop tool
    ":harness",
)

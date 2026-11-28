# android/

Gradle project for everything that runs on the JVM. **Open this folder in Android Studio.**

## Layout: shared code, thin apps

```
android/
  shared/                ← code used by every app (real logic lives here)
    core/                ← pure Kotlin maths: model, gate, measure, filter, fit. No Android.
    tracking/            ← front camera frames -> MediaPipe -> FrameSample, face model, mesh overlay
    feature-measure/     ← PD measurement screens (MeasureActivity)
    feature-tryon/       ← virtual try-on screens (TryOnActivity)
  apps/                  ← thin shells, one installable APK each
    pd/                  ← App 1 "Oyoon PD":     launches feature-measure
    tryon/               ← App 2 "Oyoon Try-on": launches feature-tryon
    oyoon/               ← final app (not a Gradle module yet; README only until Sprint 5)
  harness/               ← laptop command-line tool, runs shared/core on recorded snapshots
```

| Gradle path | Kind | Depends on |
|---|---|---|
| `:shared:core` | Kotlin/JVM library | Kotlin only |
| `:shared:tracking` | Android library | `:shared:core`, MediaPipe, CameraX |
| `:shared:feature-measure` | Android library | `:shared:core`, `:shared:tracking` |
| `:shared:feature-tryon` | Android library | `:shared:core`, `:shared:tracking` |
| `:apps:pd` | Android app (`oyoon.pd`) | `:shared:feature-measure` |
| `:apps:tryon` | Android app (`oyoon.tryon`) | `:shared:feature-tryon` |
| `:harness` | Kotlin/JVM app | `:shared:core` |

### Rules (people and agents)

1. **Logic goes in `shared/`.** Maths goes in `shared/core`. Camera and face tracking go in `shared/tracking`.
   Screens go in the matching `shared/feature-*` module.
2. **Apps stay thin.** An app folder holds only its manifest (which declares the launcher Activity
   from a feature module), app name, theme and `build.gradle.kts`. No Kotlin logic in `apps/`.
3. **Dependencies point one way only:** `apps` -> `shared/feature-*` -> `shared/tracking` -> `shared/core`.
   Shared modules never depend on an app, and apps never depend on each other.
4. **Every app has its own `applicationId`**, so all apps install side by side on one phone.
5. **Apps pass data through `:shared:core` types**, for example `Measurements`, never through their own types.
   For now the try-on app takes the PD as typed input. In the final app, the measure screen hands it
   over in-app.
6. **New app:** add `apps/<name>/` with a manifest, `strings.xml` (app name), `themes.xml` and
   `build.gradle.kts` (copy `apps/pd`), give it a new `applicationId`, and add it to
   `settings.gradle.kts` and to the `apps` list in `build.gradle.kts`.
7. **New feature module:** add `shared/feature-<name>/` (copy `shared/feature-tryon`) and add it to
   `settings.gradle.kts`.

The apps and the harness run the exact same `:shared:core` code, so the published numbers come
from the code the apps run.

## Build and run

Needs Android Studio (2026.2 or newer, for AGP 9.4). No other setup is needed: the Gradle wrapper,
pinned versions (`gradle/libs.versions.toml`) and the face model are all in the repo.

1. Open this `android/` folder in Android Studio and let Gradle sync. Studio creates `local.properties`
   (not committed) and offers to install SDK Platform 37 if it is missing.
2. Turn on USB debugging on the phone and plug it in.
3. Pick the app in the run-configuration dropdown (`apps.pd` or `apps.tryon`), pick the phone, press Run.

Command line (needs `JAVA_HOME` set to JDK 17 or newer, for example Android Studio's `jbr` folder).

Everyday check while coding: core tests + compile everything, **no APKs**:

```bash
./gradlew checkCode
```

APKs only when you want them (to install or share):

```bash
./gradlew apks
```

This builds two APKs:

- `apps/pd/build/outputs/apk/debug/pd-debug.apk`
- `apps/tryon/build/outputs/apk/debug/tryon-debug.apk`

One app only: `./gradlew :apps:pd:assembleDebug`. To install straight onto a plugged-in phone:

```bash
./gradlew :apps:pd:installDebug :apps:tryon:installDebug
```

## Folder convention

Kotlin sources live in `src/main/kotlin/` without the root package folders (the Kotlin style guide's
"omit the common root package" rule). Each module has one root package, and subfolders below it
match the rest of the package name:

| Module | Root package | Example |
|---|---|---|
| `:shared:core` | `oyoon.core` | `shared/core/src/main/kotlin/model/…` is `oyoon.core.model` |
| `:shared:tracking` | `oyoon.tracking` | `shared/tracking/src/main/kotlin/landmarker/FrameSampler.kt` is `oyoon.tracking.landmarker` |
| `:shared:feature-measure` | `oyoon.feature.measure` | `shared/feature-measure/src/main/kotlin/MeasureActivity.kt` is `oyoon.feature.measure` |
| `:shared:feature-tryon` | `oyoon.feature.tryon` | `shared/feature-tryon/src/main/kotlin/TryOnActivity.kt` is `oyoon.feature.tryon` |
| `:harness` | `oyoon.harness` | `harness/src/main/kotlin/Main.kt` |

## Tests and harness

Run from this `android/` folder:

```bash
./gradlew checkCode
```

```bash
./gradlew :harness:run
```

`:shared:core` tests use JUnit 5 with `kotlin.test` assertions, in `shared/core/src/test/kotlin/`
(same folder convention as `src/main/kotlin/`). Test reports:
`shared/core/build/reports/tests/test/index.html`.

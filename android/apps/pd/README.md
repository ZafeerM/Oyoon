# :apps:pd (App 1: "Oyoon PD")

Installable app for **PD measurement only**. Application ID `oyoon.pd`.

This is a thin shell. It has no Kotlin code of its own. Its manifest declares
`oyoon.feature.measure.MeasureActivity` from [`:shared:feature-measure`](../../shared/feature-measure)
as the launcher screen. Everything it shows comes from that module. Keep it that way: put new
measurement screens and logic in `shared/`, not here.

Files:

- `build.gradle.kts`: `applicationId`, version, depends on `:shared:feature-measure`.
- `src/main/AndroidManifest.xml`: launcher Activity.
- `src/main/res/values/strings.xml`: app name. `themes.xml`: window theme.

Build and install from `android/`:

```bash
./gradlew :apps:pd:installDebug
```

APK: `apps/pd/build/outputs/apk/debug/pd-debug.apk`.

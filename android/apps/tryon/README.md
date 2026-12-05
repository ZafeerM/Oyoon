# :apps:tryon (App 2: "Oyoon Try-on")

Installable app for **virtual try-on**. Application ID `oyoon.tryon`.

This is a thin shell. It has no Kotlin code of its own. Its manifest declares
`oyoon.feature.tryon.TryOnActivity` from [`:shared:feature-tryon`](../../shared/feature-tryon)
as the launcher screen. Put new try-on screens and logic in `shared/`, not here.

Until the final app exists, the user types in the PD measured by App 1 (`apps/pd`). The app reads
frames and sprites from the server; see
[`shared/feature-tryon/README.md`](../../shared/feature-tryon/README.md) for running it against a
local server. `src/debug/AndroidManifest.xml` allows plain `http` in debug builds only.

Build and install from `android/`:

```bash
./gradlew :apps:tryon:installDebug
```

APK: `apps/tryon/build/outputs/apk/debug/tryon-debug.apk`.

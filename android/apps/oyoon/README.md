# apps/oyoon (final app, not started)

The final shopper app: Measure, then Results, then Recommended frames, then Try-on, plus the
catalogue and account UI (guide S5-AND-1).

**Not a Gradle module yet.** It is not in `settings.gradle.kts`, so nothing here is built. Create it
in Sprint 5 (integration) by copying `apps/pd`:

1. Add `build.gradle.kts` with `applicationId = "oyoon.app"` and dependencies on
   `:shared:feature-measure` and `:shared:feature-tryon`.
2. Add the manifest, `strings.xml` and `themes.xml`. Navigation between the feature screens goes in
   a feature module (for example `shared/feature-flow`), not here.
3. Add `":apps:oyoon"` to `settings.gradle.kts` and to the `apps` list in
   `android/build.gradle.kts` (so `checkCode`, `apks` and CI cover it).

It must not depend on `apps/pd` or `apps/tryon`. It reuses the same `shared/` modules they use.

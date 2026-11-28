# workflows/

GitHub Actions CI.

- `android.yml`: runs `:shared:core:test` and builds both apps (`:apps:pd:assembleDebug`, `:apps:tryon:assembleDebug`) when `android/**` changes
- `server.yml`: runs only when `server/**` changes

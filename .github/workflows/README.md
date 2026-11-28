# workflows/

GitHub Actions CI.

- `android.yml`: runs `./gradlew checkCode` (core tests + compile every app, no APKs) when `android/**` changes
- `server.yml`: runs only when `server/**` changes

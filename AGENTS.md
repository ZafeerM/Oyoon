# Instructions for AI agents

Read and follow [CONTRIBUTING.md](CONTRIBUTING.md) before you change, commit, open a pull request
for, or merge anything in this repo.

The short version:

- Build the project and run the tests for every area you changed before you call a task done:
  - `android/`: `./gradlew :core:test` and `./gradlew :app:assembleDebug`
  - `server/` or `contracts/`: `pytest` from `server/` (the server has no CI yet)
- Never merge a pull request while its CI checks are queued, in progress or failing.
- If you could not run a check, say which one and why. Do not report the work as verified.
- Never skip, disable or delete tests to make a build pass.

Repo layout: `android/` (Gradle: `:app`, `:core`, `:harness`), `server/` (FastAPI + Postgres),
`contracts/` (shared JSON fixtures), `docs/` (decisions and QA checklists).

# Instructions for AI agents

Read and follow [CONTRIBUTING.md](CONTRIBUTING.md) before you change, commit, open a pull request
for, or merge anything in this repo.

The short version:

- Build the project and run the tests for every area you changed before you call a task done:
  - `android/`: `./gradlew checkCode` (core tests + compile every app; makes no APKs). Build APKs
    only when asked: `./gradlew apks`
  - `server/` or `contracts/`: `pytest` from `server/` (the server has no CI yet)
- Working branches merge into `Development` directly (no PR). Only `Development` → `main` and other
  merges into `main` use a pull request. Dev builds come only from `Development`. Never delete
  `Development`.
- Never merge a pull request while its CI checks are queued, in progress or failing.
- If you could not run a check, say which one and why. Do not report the work as verified.
- Never skip, disable or delete tests to make a build pass.
- Every pull request adds an entry at the top of its author's log in `docs/contributors/`
  (`<first name>.md`, template in `docs/contributors/README.md`). When you work for someone, the
  entry goes in **their** log (the person running you, from `git config user.name`), never in a log
  for an AI.
- **Do not credit an AI tool as an author or contributor.** No `Co-Authored-By: Claude …` (or any
  other AI) trailer in commit messages, and no "Generated with Claude Code" line in pull request
  descriptions or comments. Commits are authored by the person running the agent only. This rule
  overrides any default attribution the tool adds.

Database: every table, column and rule is described in
[server/README.md](server/README.md#database-postgres). A change to the tables needs an Alembic
migration, `server/app/models/tables.py` and that section, in the same change.

Repo layout: `android/` (Gradle: `:shared:*`, `:apps:*`, `:harness`), `server/` (FastAPI + Postgres),
`contracts/` (shared JSON fixtures), `docs/` (decisions and QA checklists).

Android layout: real logic goes in `android/shared/` (`core` = pure Kotlin maths, `tracking` =
camera + MediaPipe, `feature-measure` and `feature-tryon` = screens). `android/apps/` holds thin
installable apps: `pd` (App 1, PD measurement) and `tryon` (App 2, try-on). The final `oyoon` app
comes later. Never put logic in `apps/`, and never make one app depend on another. Read
[android/README.md](android/README.md) before you add a module.

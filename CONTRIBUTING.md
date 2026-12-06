# Contributing and merging

These rules apply to everyone who changes this repo, **people and AI agents alike**.
Read this file before you open, approve or merge a pull request.

## The one rule

**Never merge into `main` until the project builds and every test passes, both on your machine
and in CI.** A green build on `main` is everyone's starting point. A broken `main` blocks the
whole team.

## Branches

- `main` is the release branch.
- `Development` is the development branch. Dev builds come **only** from `Development`.
- Working branches (`feature/…`, `fix/…`, `perf/…` and so on) merge into `Development` directly.
  No pull request is needed for this step.
- Anything that goes into `main` needs a pull request. That includes `Development` → `main` and any
  other branch that merges back to `main`.
- **`Development` may not be deleted.** It is never removed after a merge, and nobody may force-push
  over it.

## Before you open a pull request

1. Update your branch with the latest `main` and fix any conflicts:

   ```bash
   git fetch origin
   ```

   ```bash
   git merge origin/main
   ```

2. Add an entry for this pull request at the top of your own log in `docs/contributors/`
   (for example `docs/contributors/kumail.md`). Use the template in
   [docs/contributors/README.md](docs/contributors/README.md). No log yet? Create
   `<your first name>.md` from that template.
3. Build and test every part of the project that your branch touches. Use the checks in the next
   section. If you are unsure what you touched, run all of them.
4. Fix every failure before you push. Do not push "fix later" commits to a branch that is about to
   merge.

## Checks to run

### Android (`android/`): needed if you changed anything under `android/`

Run from the `android/` folder. Needs JDK 17 or newer in `JAVA_HOME` (Android Studio's `jbr`
folder works).

```bash
./gradlew checkCode
```

On Windows PowerShell use `.\gradlew.bat` instead of `./gradlew`.

- `checkCode` runs the `:shared:core` JUnit 5 tests (maths, gate, measurement) and compiles every
  shared module, every app and the harness. It does **not** make APKs, so it stays fast.
  Report: `android/shared/core/build/reports/tests/test/index.html`.
- APKs are built only on demand, when you want to install or share an app:
  `./gradlew apks` (both apps), or one app: `./gradlew :apps:pd:assembleDebug`.
- If you changed `:harness`, also run `./gradlew :harness:run`.

### Where Android code goes

`android/` is split into `shared/` (all real logic: `core`, `tracking`, `feature-*`) and `apps/`
(thin installable shells: `pd`, `tryon`, later `oyoon`). Put logic in `shared/`, never in `apps/`.
Apps never depend on each other. The full rules are in [android/README.md](android/README.md).
If you add an app, add it to the `apps` list in `android/build.gradle.kts` so `checkCode` and `apks` cover it.

### Server (`server/`): needed if you changed anything under `server/` or `contracts/`

Run from the `server/` folder. The tests use in-memory SQLite, so no Docker or Postgres is needed.

```bash
py -m venv .venv
```

```bash
.venv/Scripts/python -m pip install -r requirements.txt
```

```bash
.venv/Scripts/python -m pytest
```

On macOS/Linux use `python3` and `.venv/bin/python`.

If you changed the Dockerfile, `docker-compose.yml` or migrations, also check that the stack
starts:

```bash
docker compose up --build
```

### Contracts (`contracts/`)

The server tests and seed data read these files. Run the server checks above after any change.

## Before you merge a pull request

Check every box:

- [ ] The branch is up to date with `main` and has no conflicts.
- [ ] The author ran the checks above locally, and they passed.
- [ ] **All CI checks on the PR are finished and green.** "Queued" or "in progress" is not
      green. Wait for the checks to finish.
- [ ] New or changed behaviour has tests, or the PR says why it has none.
- [ ] The PR description lists what the branch changes.
- [ ] The author's log in `docs/contributors/` has an entry for this PR.
- [ ] Someone other than the author has reviewed it, when possible.

Use a merge commit (the default "Create a merge commit" button) so the branch history is kept.
Delete the branch after the merge, except `Development`, which must never be deleted.

## CI

GitHub Actions runs on every push and pull request:

- `.github/workflows/android.yml` runs `./gradlew checkCode` (core tests + compile every app,
  no APKs) when `android/**` changes.
- The server has no CI workflow yet. Until it does, you **must** run `pytest` locally before you
  merge server changes.

## If `main` breaks anyway

1. Say so in the team chat at once.
2. Fix it or revert the merge commit (`git revert -m 1 <merge-commit>`) in a new PR.
3. Do not merge anything else until `main` is green again.

## Notes for AI agents

- Run the checks for every area you changed before you say a task is done. Do not open or merge a
  PR on the basis of untested code.
- Never merge a PR while its CI checks are queued, in progress or failing. Wait, or ask a person.
- If you cannot run a check (no JDK, no Python, no Docker), say which check you skipped and why.
  Do not report the work as verified.
- Never use `--no-verify`, skip tests, or delete failing tests to make a build pass.
- Do not add an AI tool as an author or contributor. No `Co-Authored-By: Claude …` (or any other
  AI) trailer in commits, and no "Generated with Claude Code" line in PR descriptions or comments.
  The person who runs the agent is the only author.

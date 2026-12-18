# Git workflow: `dev`, branches, tags, and PRs

**Audience:** contributors and maintainers of Seriee. This complements
[CONTRIBUTING](../CONTRIBUTING.md) and [docs/RELEASING.md](RELEASING.md).

The current repository has a protected `main`, a `dev` integration branch on
`origin`, short-lived feature branches, `v*` release tags, and pull requests
into `main`. If your fork/team does not use `dev`, use trunk-based development:
short-lived branches → PR → `main`.

---

## 1. Branch model

| Branch | Purpose | Who writes | Merge into |
|---|---|---|---|
| `main` | stable, releasable trunk; default branch; protected by CI and review | maintainers via PR only | tagged for releases |
| `dev` | optional integration branch for ongoing work before release | maintainers/collaborators via PR; no direct pushes | `main` by release PR |
| `feature/<short-name>` | one feature or refactor | you, on a fork or branch | `dev` (or `main` if no `dev`) |
| `fix/<short-name>` | bug fix | you | `dev` (or `main`) |
| `docs/<short-name>` | docs only | you | `dev` (or `main`) |
| `ci/<short-name>` | workflow changes | you | `main` after maintainer review |
| `release/vX.Y.Z` | release preparation if needed | maintainers | `main`, then tag |
| `hotfix/vX.Y.Z-<short-name>` | urgent fix on a release | maintainers | `main`, back-merge to `dev` |

**Good `dev` use:**

1. Keep `dev` synchronized with `main`. Fast-forward when possible; do not rewrite
   shared history.
   ```bash
   git fetch origin
   git checkout dev
   git merge --ff-only origin/main   # if local dev has no unpushed commits
   # or, before starting work:
   git rebase origin/main            # only if your local dev is yours alone
   ```
2. Create feature branches from `dev`, not from another feature branch.
   ```bash
   git checkout -b feature/backup-staging dev
   ```
3. Keep branches short-lived. Rebase your **unpublished** branch onto `dev`
   before opening/updating the PR; do not force-push `main`, `dev`, or a branch
   other people use. If a PR is already open, prefer merge-from-`dev` or ask
   maintainers before rebasing shared history.
4. Feature PRs target `dev`. Release PRs target `main` from `dev`. Do not commit
   directly to `main` or `dev`.
5. `hotfix` branches are cut from `main` (or a release tag), PRed to `main`, and
   then merged back to `dev`.

### Current CI note

`.github/workflows/ci.yml` currently runs **Lint, test, and build** on pushes
and PRs to `main`, plus `workflow_dispatch`. `build-apk.yml` publishes releases
from `v*` tags. A PR to `dev` may not run main CI; always open a PR to `main`
for final CI, or add `dev` to `ci.yml` `on.push.branches` and
`on.pull_request.branches`. CodeQL and dependency review also target `main`.
Do not treat a green `dev` branch as sufficient if `main` CI has not run.

---

## 2. Naming and commits

- **Branch names:** lowercase, kebab-case, short. `feature/...`, `fix/...`,
  `docs/...`, `ci/...`, `release/v...`, `hotfix/v...`. Avoid spaces, `WIP`, or
  personal scratch names on shared remotes.
- **Commits:** one logical change per commit; conventional prefixes are
  appreciated (`feat:`, `fix:`, `docs:`, `ci:`, `test:`, `refactor:`, `chore:`).
  Use imperative mood and a short subject. Example:
  `fix: reject duplicate backup destinations`.
- **Sign off:** `git commit -s` to certify the Developer Certificate of Origin
  (DCO), per `CONTRIBUTING.md`. Signing off is not the same as cryptographic
  GPG/SSH signing.
- **No secrets:** never commit API keys, keystores, `local.properties`, or
  personal data. Release secrets live in GitHub environment secrets; see
  `docs/RELEASING.md`.
- **AI assistance:** if AI wrote a substantial part of a change, say so in the
  PR. You remain responsible for review and testing.

---

## 3. Pull request workflow

1. **Start clean.** Sync your base (`dev` or `main`) first.
2. **Branch.** `git checkout -b fix/short-name origin/dev` (or `origin/main`).
3. **Change small.** One purpose per PR. Localization changes need both
   `values/strings.xml` and `values-in/strings.xml`. User-visible changes need
   changelog entries (`changelog_*` in both languages) and `CHANGELOG.md` for
   releases; version numbers live only in `app/build.gradle.kts`.
4. **Test before pushing.** With JDK 17 and Android SDK Platform 36:
   ```bash
   ./gradlew lintDebug testDebugUnitTest assembleDebug
   ```
   Add regression tests. See `CONTRIBUTING.md` for style. Do not disable R8 to
   work around crashes; use targeted ProGuard rules.
5. **Open a draft PR** while work is in progress; mark ready for review when
   done. Target `dev` for integration or `main` for release/trunk work.
6. **Fill the PR body.** Include:
   - **What** changed and **why**.
   - **How tested:** commands run; on-device/emulator testing for Android
     10+/API 26+, orientation, and relevant backup/theme/localization behavior.
   - **Risk / rollout** and any known limitations.
   - Linked issue/PR; screenshots/recording for UI changes.
   - DCO/AI-assistance notes.
7. **Keep CI green.** Required checks include `Lint, test, and build`,
   `Dependency review`, `CodeQL`, and `Analyze Kotlin`. A job name `Lint, test,
   and build` is wired to branch protection; do not rename it.
8. **Review before merge.** At least maintainer approval; no force-push to
   `main`/`dev`; no history rewriting after others have based work on the PR.
   Conventional squash/rebase/merge strategy follows maintainer repo settings;
   the goal is a focused history on `main`.
9. **Release PR `dev` → `main`.** Verify version/changelog, CI on `main`, then
   tag from `main`.

A useful PR title mirrors the conventional commit: `fix: ...`, `feat: ...`,
`docs: ...`, `test: ...`, `ci: ...`.

---

## 4. Tags

Tags mark **releases**, not every commit. Prefer **annotated** tags so the tag
has its own message and points at a fixed commit. Lightweight tags are not
sufficient for releases.

### Release tag format

```text
vMAJOR.MINOR.PATCH
```

Historical examples in this repo include `v0.6.0-stable` and `v0.5.0-alpha`.
The release workflow triggers on any `v*` tag, but a tag with **any** suffix
(`-stable`, `-alpha`, `-preview.N`, ...) is published as a pre-release and
never becomes the "Latest" release; only a plain `vMAJOR.MINOR.PATCH` does.
The workflow also refuses a tag whose version does not match `versionName` in
the APK. Do not publish `0.6.1`, `release-0.6.1`, or `stable` without the `v*`
prefix for the release workflow.

### Release checklist (summary; see docs/RELEASING.md)

1. On `main`, bump `versionCode` / `versionName` in `app/build.gradle.kts`.
2. Update `changelog_*` strings in both languages and `CHANGELOG.md`.
3. Run `./gradlew lintDebug testDebugUnitTest assembleRelease`.
4. Ensure release signing `keystore.properties` is **not** committed and CI
   secrets are on the `release` environment, not repo-wide.
5. Tag the merged release commit:
   ```bash
   git checkout main
   git pull --ff-only origin main
   git tag -a vX.Y.Z -m "Seriee X.Y.Z"
   git push origin vX.Y.Z
   ```
   For a stable release use the plain `vX.Y.Z` tag: any suffix marks the
   release as a pre-release. Reserve suffixes (`-alpha`, `-preview.N`) for
   pre-release tracks.
6. Wait for `build-apk.yml`; approve the `release` environment. Published
   artifacts include per-ABI APKs (`Seriee-v<version>-<abi>.apk`) plus a
   universal APK, `SHA256SUMS.txt`, and
   `signing-certificate.txt`; verify `sha256sum -c SHA256SUMS.txt`.
7. Do not move or delete `v*` tags. The repo hardening script protects `v*`
   tags from update and deletion; if a tag was pushed by mistake, supersede it
   with a new version rather than rewriting history.
8. **Hotfix:** branch `hotfix/vX.Y.Z-short-name` from `main`/the release tag,
   PR to `main`, tag a new patch version, then merge/back-merge to `dev`.

### Tag hygiene

- Tag only protected `main`, not unreviewed feature branches.
- Use `git fetch --tags` / `git push origin <tag>`, not `git push --tags`.
- Never `git push --force` a tag or `git tag -d` a published `v*` tag.
- Annotated tags preserve message and tagger; use `git show vX.Y.Z`.

---

## 5. Common commands

```bash
# Sync
git fetch origin --prune

# Create feature branch from dev (or origin/main)
git checkout -b feature/short-name origin/dev

# Inspect branch state
git status
git log --oneline --decorate --graph --all -20
git tag --list 'v*' --sort=-v:refname

# Verify before PR
./gradlew lintDebug testDebugUnitTest assembleDebug

# Push feature branch (not main/dev)
git push -u origin feature/short-name

# Open draft PR with GitHub CLI
gh pr create --draft --base dev --head feature/short-name \
  --title 'feat: short summary' \
  --body 'What changed. Why. How tested. Risk.'
```

For PRs targeting `main`, use `--base main`. For releases, create PR `dev` →
`main`, wait for CI, then tag `main` as `vX.Y.Z`.

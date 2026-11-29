# L04B-G6 Final Merge & Closure Report (`LOC-001` rev `1.3.0`, Task 6)

- **Gate Verdict:** **`L04B_MERGED_AWAITING_L05_HUMAN_HIL_AUTHORIZATION`**
- **Current Execution Owner (`ANTIGRAVITY_CONVERSATION_ID`):** `041729aa-4dcf-45d9-a2c5-3346335f367a`
- **Revoked Previous Owner:** `a44e3eda-2eea-4e0d-bb7d-b0d43958765e` *(verified `RUN_STATE_IDLE` with all 4 child conversations `RUN_STATE_IDLE` and zero worktree-modifying background processes)*
- **Hardware Acceptance (`TEST-LOCAL-523` / `AC-510.2`):** **`NOT_RUN`** *(hard stop before L05)*

---

## 1. Human Authorization & Safe Ownership Transfer

1. Dynamic environment check confirmed `ANTIGRAVITY_CONVERSATION_ID=041729aa-4dcf-45d9-a2c5-3346335f367a` (a distinct session from revoked `a44e3eda-2eea-4e0d-bb7d-b0d43958765e`).
2. `ConversationService/GetConversation` confirmed `a44e3eda-2eea-4e0d-bb7d-b0d43958765e` is in `RUN_STATE_IDLE` (`updateTime: 2026-11-29T01:38:42.454632079Z`).
3. `ConversationService/ListConversations` confirmed all 4 child subagents of `a44e3eda-2eea-4e0d-bb7d-b0d43958765e` (`75d5ce05...`, `da443915...`, `cecd8011...`, `9c9cc951...`) are in `RUN_STATE_IDLE`.
4. Process tree inspection confirmed PID `705726` (`agy --conversation=a44e3eda-2eea-4e0d-bb7d-b0d43958765e`) holds only idle MCP helpers (`chrome-devtools-mcp`, `playwright-mcp`, `rea-agents`) and zero `gradle`, `java`, `python`, `git`, `gh`, or `adb` child tasks.
5. All prior artifacts in `/home/quan/.gemini/antigravity-cli/brain/a44e3eda-2eea-4e0d-bb7d-b0d43958765e/` and `scratch/post-merge-ci-46211068027/` were preserved untouched.

---

## 2. Landed PR #23 & Canonical `origin/main` Provenance

| Coordinate | Verified Value |
| :--- | :--- |
| **Repository** | `QuanCters/weback-android` (`/home/quan/workspace/project/weback-android`) |
| **Worktree** | `/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b` (clean) |
| **PR #23** | [QuanCters/weback-android#23](https://github.com/QuanCters/weback-android/pull/23) — `MERGED` (`2026-11-29T01:24:49Z` by `QuanCters`, `SQUASH`) |
| **Accepted R2 Candidate** | `0eef66be8545064279766e0cef7642c44f698a9b` |
| **Landed Canonical `origin/main`** | `68d2aea811b554a3a9dff4f9b02fe88394fd4c80` |
| **Sole Parent (`git cat-file -p`)** | `d52d685de768cf187d7156a925e825f17ea91111` (1 parent only) |
| **Candidate & Landed Tree SHA** | `cb7dbf916d2cb759f5f39b977852264ae6489d9b` (`git diff 0eef66be..68d2aea8` = `0` changes) |
| **Diff Scope (`d52d685d..68d2aea8`)** | Exact `18` allowed Task 6 files (`9` main/local Kotlin, `8` `testLocal`, `specs/changes/LOC-001/traceability.json`) |
| **Protected / Excluded Paths Diff** | `0` changes (`policies/`, `verification/`, `.github/`, `app/build.gradle.kts`, `AndroidManifest.xml`, `strings.xml`, `MainActivity.kt`, `OfflineAppContainer.kt`, `AppContainer.kt`, `SecretRedactor.kt`) |
| **Approved Policy SHA-256 (`origin/main:policies/checks.json`)** | `84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24` |
| **GitHub Repository Variables** | `APPROVED_POLICY_SHA256 = 84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24`, `TRANSITION_AUTHORIZATION` = unset |
| **Preserved Historical Worktrees** | Root checkout: `51bdd70d0314a1bdf3a13a670ec5d418fc74879b`; `.worktrees/loc-001-l04a`: `0a732564935a7828712ce91db5c1f2315c090107` |

---

## 3. Post-Merge Authoritative CI Closure (`46211068027`)

- **Run:** [`46211068027`](https://github.com/QuanCters/weback-android/actions/runs/46211068027), Attempt `1`, Job `141184666486` (`Verification Harness CI`, `event: push`, `headBranch: main`, `headSha: 68d2aea811b554a3a9dff4f9b02fe88394fd4c80`).
- **Resolved CI Context (`job.log`):**
  - `is_transition = False`
  - `policy_file = policies/checks.json` (`expected_policy_sha256 = 84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24`)
  - `base_sha = d52d685de768cf187d7156a925e825f17ea91111`, `tree_sha = cb7dbf916d2cb759f5f39b977852264ae6489d9b`
  - `15` required checks (`spec-hygiene`, `harness-selftests`, `gradle-wrapper-validation`, `android-lint`, `android-unit-tests`, `android-build`, `apk-validation`, `pilot-android-lint`, `pilot-android-unit-tests`, `pilot-android-build`, `pilot-apk-validation`, `local-android-lint`, `local-android-unit-tests`, `local-android-build`, `local-apk-validation`)
- **Check Results:**
  - `15 / 15` required checks **`PASS`** (`verdict: PASS`)
  - `harness-selftests`: `203 / 203` passed (`0` failures, `0` errors, `0` skipped)
  - `android-unit-tests` (debug): `243 / 243` passed (`0` failures, `0` errors, `0` skipped)
  - `pilot-android-unit-tests`: `243 / 243` passed (`0` failures, `0` errors, `0` skipped)
  - `local-android-unit-tests`: `180 / 180` passed (`0` failures, `0` errors, `0` skipped)
  - `apk-validation`, `pilot-apk-validation`, `local-apk-validation`: all `PASS`
- **Downloaded Authoritative Reports & Local Re-Audit (`041729aa...`):**
  - Authoritative candidate report (`ci-46211068027-1/report.json`): SHA-256 `5f5a8eeffc08d357e4d8851e14edea7e7030c3bb75d3eaa948954208b2a20856` — **`Evidence Audit PASSED`** remotely (`job.log`) and locally via `verification/checks/evidence.py --require-candidate` (`exit 0`).
  - Diagnostic report (`ci-46211068027-1-diagnostic/report.json`, `lane: fast`): SHA-256 `3d2e385ba5f6c3b71fb10d4600b5d4d79db4e3242bcb79a65291a471fc817ff4` — `15/15 PASS`, **`Evidence Audit PASSED`** remotely and locally (`exit 0`).

---

## 4. Phase A Deadline-Precedence Reconciliation

Audited and confirmed against `LocalMapRepository.kt:796-887`, `design.md` §3.3, and `LocalTimeoutAndEofTest.kt:515-732` (`Subcases A–E`):
1. **Committed `Error` wins:** `evaluateDueDeadlinesLocked` and `transitionToSessionCapReachedLocked` exit immediately if `!current.connectionState.isActiveSessionState()` (including `ERROR`), guaranteeing an already-committed `Error` is never overwritten (`Subcase D2`).
2. **Active session event-boundary enforcement:** `handleStreamEvent` calls `evaluateDueDeadlinesLocked` before dispatching any incoming event, so an expired `180_000 ms` session cap emits `DISCONNECTED(SESSION_LIMIT_REACHED)` before a concurrent late `BytesChunk`, `bad_checksum.bin`, `StreamFailure`, or `EndOfStream` (`Subcases C, D1, D3`).
3. **Multiple overdue deadlines after a clock jump:** `consider(kind, deadlineMs)` selects the chronologically earliest expired deadline (`deadlineMs < earliestDeadlineMs`) and resolves exact-millisecond ties (`deadlineMs == earliestDeadlineMs`) in favor of `SESSION_CAP` (`tiePrefersSessionCap`). No contradiction with `design.md` §3.3 exists.

---

## 5. Verified Local APK Identity vs. GitHub CI APK Identity

| Artifact | Path / Source | Size (bytes) | SHA-256 | Validator |
| :--- | :--- | ---: | :--- | :---: |
| **Verified Local `local` APK (L05 Target)** | `/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/build/outputs/apk/local/app-local.apk` | `25,157,705` | `f490a36451650d1f1cd2812cfb0336d7619eb60b6b274f6e940785c84096e0c9` | **`PASS`** |
| **Verified Local `debug` APK (Offline Control)** | `/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/build/outputs/apk/debug/app-debug.apk` | `26,009,731` | `6e59e63a97507e2a71d1c7c199ba5fe933d570bd54e26898c07fe94218ab93c5` | **`PASS`** |
| **Verified Local `pilot` APK (Control)** | `/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/build/outputs/apk/pilot/app-pilot.apk` | `26,009,787` | `f0c7b9f954a59250201e59a9cbaa7380123cab8de1b88150ad98df50c9b621dc` | **`PASS`** |
| **GitHub CI Run `46211068027` `local` APK** | CI log `local-apk-validation.log` *(binary not uploaded)* | `24,870,195` | `232d8e8420dc9c2f3da1b92a275558ff40a5bc8414e237fc8f7f33cf83ea9176` | **`PASS`** |
| **GitHub CI Run `46211068027` `debug` APK** | CI log `apk-validation.log` *(binary not uploaded)* | `25,738,605` | `58cbdba0e6dd9504dcde0570d131842b12ddc24fa2430c7f06f67087966a04e8` | **`PASS`** |
| **GitHub CI Run `46211068027` `pilot` APK** | CI log `pilot-apk-validation.log` *(binary not uploaded)* | `25,738,661` | `e4c7b9f954a59250201e59a9cbaa7380123cab8de1b88150ad98df50c9b621dc` | **`PASS`** |

- **Local `app-local.apk` Details:** `com.weback.robot.local`, `versionCode=1`, `versionName="0.1.0-alpha"`, `minSdk=31`, `targetSdk=35`, `compileSdk=35`, `usesCleartextTraffic=false`, `allowBackup=false`, `debuggable=true`, `networkSecurityConfig` present, external permissions strictly `android.permission.INTERNET` only, APK Signature Scheme v2 verified (`C=US, O=Android, CN=Android Debug`, cert SHA-256 `18c66cc394a5453a60eb8fabfa02a9975c32ee7208e84c33ff590f741d6df0d0`), built on `0eef66be` whose Git tree (`cb7dbf916d2cb759f5f39b977852264ae6489d9b`) matches landed `origin/main` (`68d2aea8`) with `0` diff lines.
- **APK Hash Distinction:** Local `app-local.apk` (`25,157,705` B, `f490a364...`) differs from GitHub CI `app-local.apk` (`24,870,195` B, `232d8e84...`). Source-tree equivalence does **not** establish APK byte equivalence, and because GitHub CI `46211068027` uploaded only `verification-evidence` (logs/JSON, not APKs), the cause of the `287,510`-byte difference is not attributed without direct APK artifact comparison.

---

## 6. Truthful Preserved `NOT_RUN` Status & L05 Limitations

- **`TEST-LOCAL-523` / `AC-510.2` (`HIL-01`..`HIL-05`, Task 7):** Strictly **`NOT_RUN`** (awaiting explicit human authorization; zero ADB, device, LAN, or robot actions executed).
- **`AC-510.3` (`HIL-06` device WAN isolation & `U01`..`U12`, Task 8 / L06+):** Strictly **`NOT_RUN`** and **UNAUTHORIZED** during both L04B and L05.
- **`TEST-LOCAL-509` (Owner private capture):** `NOT_RUN` in CI (owner-local verification only).
- **Identified `app-local.apk` L05 HIL Measurement Limitations (documented in [L05_OWNER_HIL_EXECUTION_GUIDE.md](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_OWNER_HIL_EXECUTION_GUIDE.md)):**
  1. `rasterSha256` is not displayed in UI or logged to `logcat` (must be computed offline from the owner's private LAN packet capture to verify `>= 2` distinct raster hashes).
  2. No in-app diagnostic log viewer screen exists (`LocalDiagnosticLogger` is memory-only and does not write to `logcat`/disk; device privacy checks inspect `adb logcat` and app sandbox files via `run-as`).
  3. No socket teardown millisecond timer exists in UI or `logcat` (`<= 1,000 ms` teardown timing requires external correlation with router-side TCP `FIN`/`RST` timestamps).

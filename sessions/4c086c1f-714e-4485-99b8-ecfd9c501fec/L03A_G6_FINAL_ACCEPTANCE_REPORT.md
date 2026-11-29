# Stage L03A-G6 Final Acceptance Audit Report (`LOC-001` Task 4 / PR #20)

- **Repository:** `QuanCters/weback-android` (`origin/main` = `f36eece7a19a4d3d1017fd88c29756f534d1e74a`, tree `70af6aba3fb34a9b24626b7b1a91acab05976f2c`)
- **Evaluated PR / Worktree:** Draft PR [#20](https://github.com/QuanCters/weback-android/pull/20) (`feature/loc-001-l03a-map-viewer`, `.worktrees/loc-001-l03a`)
- **Candidate Head / Tree:** `54df3dd685a0913f3343bf37ea60285449486cee` / `0bf90b30308ad6a39dc35b87f9385ec5a4d8fc60` (sole parent `f36eece7a19a4d3d1017fd88c29756f534d1e74a`)
- **Machine-Generated Evidence Manifest:** [l03a_g6_evidence_manifest.json](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/l03a_g6_evidence_manifest.json) (SHA-256 `ea429944cb524a1d40c23111435209ab2c0e737b67869520585c0c15fc1e7c68`, generated directly from committed Git objects, local/remote JSON reports, JUnit XMLs, and built APKs)
- **P2 Carry-Forward Register:** [l03a_p2_carry_forward_register.json](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/l03a_p2_carry_forward_register.json)
- **Merge Execution Status:** **NOT MERGED** (Phases 4 and 5 halted per fail-closed preflight stop rules)
- **Final Verdict:** **`BLOCKED`**

---

## 1. Stop Conditions Preventing Gate G6 Merge on `54df3dd`

Two concrete governance/oracle conditions require resolution before PR #20 may merge (`Phases 2.A, 2.C, and 3` prohibit modifying `54df3dd` in-place during G6 without separate remediation authorization):

1. **`AC-501.3` / `TEST-LOCAL-513` Mandatory Provider/Factory Invocation Oracle Gap (`Phase 2.C` + `Phase 3`):**
   - **Normative Specification:** `specs/changes/LOC-001/requirements.md` `AC-501.3` mandates zero automatic fallback *"verified via provider/factory invocation oracles"*, and `specs/changes/LOC-001/validation.md` `TEST-LOCAL-513` mandates *"uses spy `RobotTransport` & auth/cloud gateway providers asserting `0` fallback invocations until explicit user navigation."*
   - **Observed Implementation on `54df3dd`:**
     - [LocalMapActivityNavigationTest.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l03a/app/src/test/java/com/weback/robot/ui/map/LocalMapActivityNavigationTest.kt) injects pre-constructed spy objects (`SpyRobotTransport`, `SpyAuthGateway`, `SpyInventoryGateway`, `SpyRealtimeTransport`) into `DefaultAppContainer(...)` (`AppContainer.kt`) and asserts **operation-call counters** (`sendCommandCount`, `signInCount`, `fetchThingsCount`, `connectCount`, `sendOutboundCount`) rather than **provider/factory invocation counters** (note `DefaultAppContainer` does not accept provider/factory lambdas for those dependencies, and `MainActivity` accesses `app.container.robotTransport` eagerly for `DashboardViewModel` at launch; `LocalMapRepository` & `MapViewModel` themselves hold zero transport/gateway provider references).
     - Within the zero-map `emptyContainer` sub-scenario (`LocalMapActivityNavigationTest.kt:169-192`), per-step assertions on `spyRobot`/`spyAuth`/`spyInventory`/`spyRealtime` are omitted prior to back navigation (relying on cumulative shared counters later asserted at lines `227-231` after the corrupt-stream sub-scenario; `signIn`/`fetchThings`/`connect` also throw `error(...)`, whereas `sendCommand`/`sendOutbound` do not throw).
     - `specs/changes/LOC-001/traceability.json` (`AC-501.3`) cites *"LocalMapActivityNavigationTest.kt & LocalMapRepositoryTest.kt provider/gateway spy counters = 0"*, whereas `LocalMapRepositoryTest.kt` contains zero gateway spy counters and `LocalMapActivityNavigationTest.kt` checks operation counters rather than provider/factory invocations.
   - **Governance Consequence:** Under Phase 3 (*"If mandatory evidence is missing, obtain only the necessary focused verification or stop for separate remediation authorization. Do not modify the accepted candidate during this stage"*), candidate `54df3dd` cannot be edited unprompted during G6 and requires a focused remediation authorization to add explicit provider/factory invocation spy oracles (across valid replay, zero-map EOF, and codec errors) and synchronize `AC-501.3` traceability accurately.

2. **Unapproved P2 Carry-Forward Dispositions (`Phase 2.A`):**
   - Raw Independent G5 Review output (`fa4fe4cb-8f1f-4762-99b8-9bbbc6d12c7c`, captured in session transcript line 469) reported 3 un-ID'd `P2` items without persistent finding IDs and without explicit human PO/Lead acceptance recorded for each carry-forward disposition.
   - Per Phase 2.A (*"Require explicit human acceptance of the actual carry-forward items where governance requires it. If their identities or approved dispositions cannot be established, stop before merge"*), explicit PO/Lead disposition sign-off on the 3 items below is required prior to merge.

---

## 2. Phase 1 — Candidate Identity & Scope Audit (`PASS`)

Verified directly against committed Git objects and GitHub API (`l03a_g6_evidence_manifest.json` -> `git_identity`, `protected_assets`, `changed_files`):
- Authorizations on record: Human G3 + conditional G6 authorization (subject to successful acceptance/preflight), Independent G3 Verification Agent acceptance (`7630a117-4c71-4c60-a41a-091c3f4b7112`, `G3_PREFLIGHT_ACCEPTED`), Independent G5 Review approval (`fa4fe4cb-8f1f-4762-99b8-9bbbc6d12c7c`, `G5_REVIEW_APPROVED`).
- Exact Git & PR #20 state: `state = OPEN`, `isDraft = true`, `mergeable = MERGEABLE`, `headRefOid = remote_head = 54df3dd685a0913f3343bf37ea60285449486cee`, `head_tree_sha = 0bf90b30308ad6a39dc35b87f9385ec5a4d8fc60`, `sole_parent_sha = origin/main = f36eece7a19a4d3d1017fd88c29756f534d1e74a` (`tree 70af6aba3fb34a9b24626b7b1a91acab05976f2c`), clean working tree (`working_tree_dirty = []`), branch protection on `main` returns HTTP 404 (not configured).
- Diff scope: `21` files changed/added strictly within the 11 authorized `specs/changes/LOC-001/tasks.md` Task 4 / `L02B_G6_MERGE_AND_L03A_HANDOFF.md` §7.2 paths (`16` added, `5` modified). Zero edits to `policies/`, `verification/`, `.github/`, `app/build.gradle.kts`, `gradle/`, `AndroidManifest.xml`, `domain/map/`, `protocol/local/codec/`, `security/` (`SecretRedactor*`), or Task 3 traceability. Protected policy digests verified (`policies/checks.json` = `fd870ee6...`, `policies/checks.baseline.json` = `e688b6fe...`).

---

## 3. Phase 2 — Focused Verification Audit

### 3.1 Three P2 Carry-Forward Findings Register (`Phase 2.A`)

*(Original G5 report `fa4fe4cb` used numeric bullets `1.`–`3.` without formal IDs; labeled `G5-P2-1`..`G5-P2-3` for register traceability without altering substance. Full structured machine record in [l03a_p2_carry_forward_register.json](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/l03a_p2_carry_forward_register.json).)*

| Finding ID | Exact Source Location | Confirmed Behavior | Risk & Impact | Existing Mitigation | Non-Blocking Rationale (`L03A`) | Future Stage & Closure Criteria | Required Regression Challenge |
|---|---|---|---|---|---|---|---|
| `G5-P2-1` *(G5 bullet #1)* | [LocalMapRepository.kt#L524-L544](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l03a/app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt#L524-L544) | `disconnectAndClearSnapshotLocked` resets snapshot/age/acceptance but keeps `codecError` & `codecErrorCode`. | Stale `codec=` field in `SESSION_DISCONNECTED` diagnostic entry if `L04B` backgrounds after `ERROR`. | Unreachable for `SYNTHETIC_REPLAY`; `startSession()` resets both fields. | Does not affect `SYNTHETIC_REPLAY` or Task 4 ACs. | **`L04B` (`Task 6`):** clear `codecError = null`, `codecErrorCode = NONE` in `disconnectAndClearSnapshotLocked`. | `LocalLifecycleTeardownTest`: `CODEC_ERROR` -> background/config-change -> assert cleared codec fields & diagnostic log. |
| `G5-P2-2` *(G5 bullet #2)* | [MainActivity.kt#L87](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l03a/app/src/main/java/com/weback/robot/MainActivity.kt#L87), [L182-L194](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l03a/app/src/main/java/com/weback/robot/MainActivity.kt#L182-L194) | Unused `val mapUiState` collected on line 87; `BackHandler`/`onNavigateBack` hide `MapScreen` without calling `onStopSession()`. | Leaves replay running in `L03A` background; in `L04B`, leaving TCP socket open across `ScreenExit` violates `AC-508.1`. | Zero sockets/robot commands in `L03A`; explicit return preserves offline replay. | Task 4 requires synthetic replay preservation and explicit navigation (`AC-501.3`, `AC-505.2`); `ScreenExit -> Idle` socket teardown is `L04B` (`AC-508.1`). | **`L04B` (`Task 6`):** remove unused `mapUiState` binding and invoke `onStopSession()` on `ScreenExit` for live LAN. | `LocalLifecycleTeardownTest` / Activity `ScreenExit` test verifying `socket.close()` `<= 1_000 ms` & `IDLE`. |
| `G5-P2-3` *(G5 bullet #3)* | [LocalMapRepository.kt#L277-L280](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l03a/app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt#L277-L280), [L348-L378](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l03a/app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt#L348-L378) | `STREAMING -> STALE` transitions rely on `monitorStaleness` `delay()` wakeup or explicit `refreshClock()`, updating `mapAgeMs` only inline. | Deep-sleep `elapsedRealtime()` jumps in `L04B` could delay `STALE` label on incoming `Aux`/`Traj` until coroutine wakes. | `refreshClock()` + `monitorStaleness` cover normal & test-clock execution; synthetic replay finishes offline. | Synthetic `L03A` replay has no live deep-sleep SLA and passes fixed-clock `STALE` tests. | **`L04B` (`Task 6`):** transition `STREAMING -> STALE` inline whenever `mapAge > 10_000 ms` on chunk/`Aux`/`Traj`/`onResume`. | `LocalTimeoutAndEofTest`: clock jump `> 10_000 ms` without scheduler advance + `Aux`/`Traj` -> assert immediate `STALE`. |

**Disposition Status:** `UNAPPROVED` (deferred for explicit human PO & Lead Maintainer disposition confirmation prior to merge). Deferring these three items does **not** leave `AC-505.1`, `AC-505.2`, or `AC-510.1` unmet; `AC-501.3` has the separate provider/factory oracle gap identified in §1.

### 3.2 Baseline Test Identity Preservation (`Phase 2.B` — `PASS`)

Verified by direct JUnit XML parsing (`l03a_g6_evidence_manifest.json` -> `test_identity_preservation`):
- Baseline test source equality: `git diff --stat 2aa0661..f36eece7a19a4d3d1017fd88c29756f534d1e74a -- app/src/` is empty (`l02b-delivery` JUnit XML `217` IDs match `f36eece`, backed by `l03a-g3-baseline-v2` running `217/217` on exact `f36eece`).
- `testDebugUnitTest`: `217` baseline IDs -> `237` candidate IDs (`missing = []`, `20` added Task 4 IDs, `0` failures, `0` errors, `0` skipped).
- `testPilotUnitTest`: `217` baseline IDs -> `237` candidate IDs (`missing = []`, `20` added Task 4 IDs identical to Debug, `0` failures, `0` errors, `0` skipped).

### 3.3 `TEST-LOCAL-512` & `TEST-LOCAL-513` Verification Audit (`Phase 2.C` — `PARTIAL / BLOCKED ON AC-501.3`)

- **Verified Automated Evidence (`LocalReplayViewerTest`, `LocalMapTruthfulnessUiTest`, `LocalMapActivityNavigationTest`, `LocalMapRepositoryTest`):**
  - Synthetic `valid_mixed.bin` replay (`220` B), `4` MAP frames / `1` AUX / `1` TRAJECTORY, `Play` / `Pause` / `Restart`, visual `Zoom In` (`1.5x`) / `Pan (24, 0)` / `Reset View (1.0x | (0, 0))` (`btn_map_zoom_out` rendered in `MapCanvas`, not clicked in UI test), unsigned ARGB `(v, v, v, 255)` conversion (`toArgbPixels()`; row-major `(x, y)` orientation verified in `L02B` `HoslamRawRasterDecoderTest`), `remember(frameGeneration)` `1` bitmap cached across zoom/pan (`listOf(1L)`; second-generation swap `1L -> 2L` verified at state level `frameGeneration >= 8L`), zero-map clean EOF rejection (`EOF_BEFORE_FIRST_MAP`, `mapViewAccepted = false`, `"Map View Not Accepted (0 valid maps received)"`), malformed `bad_checksum.bin` rejection without partial render, trailing error retention of prior valid map only (`ERROR / STALE` without `LIVE`), accessible `local_map_a11y_summary` semantics (`map_canvas` also sets `contentDescription`, asserted via unit inspection rather than UI selector), `ActivityScenario.recreate()` preservation post-EOF, and disabled/visibly labeled `UNSUPPORTED` controls & rows (`LF-010`..`LF-013`, `LF-015`).
- **Missing Mandatory Oracle Gap:** `AC-501.3` / `TEST-LOCAL-513` **provider/factory invocation oracle gap** detailed in §1. *(UI truthfulness tests also did not directly render `CONNECTING`, `SESSION_LIMIT_REACHED`, `BACKGROUNDED`, or `CONFIG_CHANGE_RECONNECT_REQUIRED` strings in Compose beyond `MapViewModel`/`LocalMapRepositoryTest`, and `recreate()` ran post-EOF rather than mid-stream.)*
- Zero physical Samsung/robot hardware UAT claimed (`NOT_RUN`).

### 3.4 `M11b` Mutation Verification Audit (`Phase 2.D` — `PASS`)

Audited directly from [run_m11b_mutation_check.py](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/run_m11b_mutation_check.py), [m11b_mutation_evidence.json](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/m11b_mutation_evidence.json), and independent G5 re-execution:
- **Unmodified Control:** `./gradlew testDebugUnitTest --tests "com.weback.robot.app.local.LocalMapRepositoryTest" --no-daemon` -> `exit_code = 0`, `0` failures.
- **Applicable Mandatory `M11b` Freshness Obligations (`2/2 KILLED`):**
  1. `M11b-AUX` (`Aux` branch resets `lastValidMapElapsedMs = nowMs` & `STREAMING`): compiled (`True`), `exit_code = 1`, killed by `auxAndTrajectoryNeverResetMapFreshnessOrRecoverFromStale_killsM11b` (`java.lang.AssertionError: expected:<1000> but was:<5000>`).
  2. `M11b-TRAJ` (`Trajectory` branch resets `lastValidMapElapsedMs = nowMs` & `STREAMING`): compiled (`True`), `exit_code = 1`, killed by `auxAndTrajectoryNeverResetMapFreshnessOrRecoverFromStale_killsM11b` (`java.lang.AssertionError: expected:<1000> but was:<9000>`).
- **Supplemental Acceptance Probe (`1/1 KILLED`, reported separately from mandatory M11b freshness score):**
  - `M11b-ZERO-MAP-ACCEPT` (`hasAcceptedMap = true` on `EndOfStream` even with `mapCount == 0`): compiled (`True`), `exit_code = 1`, killed by `zeroMapCleanEofRejectsMapViewAcceptanceEvenWithAuxAndTrajectoryFrames` (`java.lang.AssertionError: expected:<EOF_BEFORE_FIRST_MAP> but was:<REMOTE_EOF>`).
- PR #18 `M05` equivalence disposition and L02B mutation evidence remain completely untouched (`M11a` + 9 codec mutants killed + `M05` equivalent + `M05-GUARD` killed).

### 3.5 Owner `TEST-LOCAL-509` & Four-Tier Evidence Separation (`Phase 2.E` — `PASS`)

- [L03A_G3_PREFLIGHT_AND_BASELINE_EVIDENCE.md](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/L03A_G3_PREFLIGHT_AND_BASELINE_EVIDENCE.md) preserves exact owner-executed runner v2 `PASS` on `f36eece` referencing `/home/quan/playground/temp/rapido-research/private/test_local_509_v2_sanitized_summary.json` (SHA-256 `a38619dd...`). No private BIN/PCAP accessed or re-run.
- **Four-Tier Separation Preserved:** Owner-executed `TEST-LOCAL-509` = `PASS`; CI `TEST-LOCAL-509` without private BIN = `NOT_RUN`; Physical `TEST-LOCAL-523` (`HIL-01`..`06`) = `NOT_RUN`; Task 3 traceability entries (`AC-503.1`..`AC-504.2`) completely untouched.

---

## 4. Phase 3 — Local & Remote Candidate Reports (`PASS`, Merge Stopped at §1)

- Both local (`l03a-candidate-01`, `artifacts/verification/l03a-candidate-01/report.json`) and remote CI (`ci-46101339930-1`, run [`46101339930`](https://github.com/QuanCters/weback-android/actions/runs/46101339930) / job `140844235365`) passed `evidence.py --require-candidate` bound to `54df3dd6...`, base `f36eece7...`, tree `0bf90b30...`, active policy `fd870ee6...`, `11/11` checks (`195/195` selftests, `237/237` debug, `237/237` pilot, `INTERNET`-free `com.weback.robot` APK validated).
- Because of the §1 stop conditions, **Phase 4 (PR #20 merge) and Phase 5 (post-merge verification) were NOT executed.**

---

## 5. Phase 6 — Offline Debug APK Handoff for Optional Owner UAT

*(No ADB installation, phone access, or physical hardware execution was performed by the agent; physical UAT remains `NOT_RUN`.)*

- **Artifact Path:** `/home/quan/workspace/project/weback-android/.worktrees/loc-001-l03a/app/build/outputs/apk/debug/app-debug.apk`
- **APK Size / SHA-256 (local `l03a-candidate-01` build):** `26,486,675` bytes / `952f3e97e3e624aecb61152ae5e8f1c668bbb6a7020dc2cebc8587f5d683b8c2`
- **Application ID / SDKs / Version:** `com.weback.robot` / `minSdk = 31` / `targetSdk = 35` / `versionName = 0.1.0-alpha`
- **Build Provenance / Candidate Tree:** Built from clean candidate commit `54df3dd685a0913f3343bf37ea60285449486cee` (`tree 0bf90b30308ad6a39dc35b87f9385ec5a4d8fc60`; PR #20 unmerged)
- **Manifest & Assets Validation:** `apk-validation` `PASS` (`INTERNET`-free; `usesCleartextTraffic="false"`; `allowBackup="false"`), containing `assets/synthetic_fixtures/valid_mixed.bin` (`220` bytes, SHA-256 `631aa7fabc331da5b9245a193a4f00c0a242096e487db96dfca2707835a46fe5`) and `manifest.json` (`2,140` bytes, SHA-256 `a7adc22e4a639f9e6a3f5e2b0c4e97b2e39821fd47e9ae86ab7e5f73ec5bec93`).

### Owner ADB Install & Offline Verification Procedure
1. Verify local artifact digest before install:
   ```bash
   sha256sum /home/quan/workspace/project/weback-android/.worktrees/loc-001-l03a/app/build/outputs/apk/debug/app-debug.apk
   # Expected: 952f3e97e3e624aecb61152ae5e8f1c668bbb6a7020dc2cebc8587f5d683b8c2
   ```
2. Install onto an authorized test Android >= 12 phone over USB ADB:
   ```bash
   adb install -r /home/quan/workspace/project/weback-android/.worktrees/loc-001-l03a/app/build/outputs/apk/debug/app-debug.apk
   adb shell dumpsys package com.weback.robot | grep -i permission
   ```
   *(Confirm `android.permission.INTERNET` is absent.)*
3. Launch `WeBack Robot Control`, confirm the offline simulator dashboard loads cleanly, tap **`Local Map Replay Viewer (Offline)`**, and tap **`Play Replay`**:
   - Confirm **`SYNTHETIC REPLAY`** badge, `Maps: 4 | Aux: 1 | Trajectory (opaque counts only): 1`, and terminal state **`DISCONNECTED / STALE`**.
   - **Expected Visual Raster:** `valid_mixed.bin` contains four authored synthetic rasters (`2x2`, `3x1`, `2x1`, `1x1`); the final raster retained at EOF is a **`1x1` white pixel (`0xFF`)**, **not** a household floor plan.
   - Exercise `Pause Replay`, `Restart Replay`, `Zoom +`, `Zoom -`, `Pan +`, `Reset View`, verify `UNSUPPORTED` capability labels/disabled buttons, rotate device to confirm synthetic replay survives recreation, and tap **`Back to Simulator`** cleanly.

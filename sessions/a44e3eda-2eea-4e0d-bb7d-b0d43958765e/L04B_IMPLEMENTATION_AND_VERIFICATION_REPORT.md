# Stage L04B Implementation and Verification Report (`LOC-001` rev `1.3.0`, Task 6)

> **Final Verified Candidate Report (`G5_ENDORSED`):** Remediation of Independent G5 #1 (`cecd8011-e6eb-44b7-9004-529a0f4191fa` on `f06dbf1` / `46164183703`) findings `P1-1`, `P1-2`, `P2-1`, `P2-2`, and `P2-3` completed via clean forward commit `4d0c8205` on Draft PR `#23`, verified by Remote CI Run `46170059240-3` (`15/15 PASS`) and endorsed (`G5_ENDORSED`, `0 P0 / 0 P1 / 0 P2 open`) by Independent G5 Re-Reviewer `da443915-b52f-4552-8730-39237eb9e3c9` (`L04B_FINAL_G5_REVIEW.md`).

---

## 1. Execution Ownership & Exact Repository Coordinates

| Field | Value |
| :--- | :--- |
| **Resolved Session / Execution Owner (`ANTIGRAVITY_CONVERSATION_ID`)** | `a44e3eda-2eea-4e0d-bb7d-b0d43958765e` |
| **Isolated L04B Worktree** | `/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b` |
| **Branch / Draft PR** | `feature/loc-001-l04b-live-lan-map` -> Draft PR `#23` (`https://github.com/QuanCters/weback-android/pull/23`, `isDraft: true`) |
| **Canonical `origin/main` Base SHA** | `d52d685de768cf187d7156a925e825f17ea91111` |
| **Initial L04B Commit (Parent `HEAD^`)** | `f06dbf13593e25554f3bae39dee5465bb5ab19c5` (`feat(local): implement LOC-001 L04B live LAN read-only HOSLAM streaming`) |
| **Final Candidate Commit (`HEAD`)** | `4d0c8205e625d670bc933013d65a2993ecdbc8d6` (`fix(local): resolve L04B G5 P1/P2 partial-frame, connect-close, and consent findings`) |
| **Final Candidate Tree SHA** | `979049872a53787d21bc425a6d88e877e97f78c7` |
| **Active Policy SHA-256 (`policies/checks.json`)** | `84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24` |
| **Repository Variable State** | `APPROVED_POLICY_SHA256 = 84b500ca...`, `TRANSITION_AUTHORIZATION = unset` (`is_transition = false`, `policy_modified_from_base = false`) |
| **Authoritative Remote CI Run 2** | `46170059240`, Attempt `3`, Job `141057650309` (`15/15 PASS`, `14m51s`) |
| **Preserved Root / L04A Worktrees** | Root: `51bdd70d0314a1bdf3a13a670ec5d418fc74879b` (`1` local untracked/status item preserved untouched); `.worktrees/loc-001-l04a`: `0a732564935a7828712ce91db5c1f2315c090107` (clean `0`) |

---

## 2. Independent G5 Finding Remediation Summary (`f06dbf1` -> `4d0c820`)

All five findings flagged in Independent G5 Review #1 (`cecd8011-e6eb-44b7-9004-529a0f4191fa`, `G5_BLOCKED` on `f06dbf1`) were addressed via TDD RED-first regression tests and minimal forward fixes in commit `4d0c8205e625d670bc933013d65a2993ecdbc8d6` (`8 files changed, 347 insertions(+), 29 deletions(-)`), preserving `f06dbf1` without rebase, amend, force-push, or duplicate PR creation:

1. **`P1-1` (`L03A-R1-OBS-PARTIAL-FRAME` coalesced `AUX` / `TRAJECTORY` partial-frame deadline bug):**
   - **Root Cause:** `LocalMapRepository.kt` previously cleared `partialFrameStartedElapsedMs` and `inFrameJob` only inside the `is HoslamFrame.Map ->` branch of `handleBytesChunkLocked`, leaving an old partial-frame timestamp armed across completed coalesced `HoslamFrame.Aux` or `HoslamFrame.Trajectory` frames.
   - **Fix:** Moved `partialFrameStartedElapsedMs = null`, `inFrameJob?.cancel()`, and `inFrameJob = null` to the top of `is HoslamDecodeResult.Decoded ->` ([LocalMapRepository.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt)) so every completed decoded frame (`Map`, `Aux`, or `Trajectory`) clears the prior partial-frame deadline before trailing partial bytes re-arm it.
   - **Regression & Mutation Lock:** `LocalTimeoutAndEofTest#coalescedAuxAndTrajectoryCompletionResetsInFrameDeadlineForTrailingPartialBytes` (authentic TDD RED captured before fix; killed in `M-L04B-16`).

2. **`P1-2` (`CONNECTING` blocked-connect teardown > `1,000 ms` + exception socket leak):**
   - **Root Cause:** `ReceiveOnlyTcpSource.kt` previously assigned `session.socket` only *after* `socketOpener(...)` / `connect(...)` returned, preventing active cancellation (`awaitClose` / `closeSessionSocket`) from interrupting a blocking `Socket.connect(...)` within `<= 1,000 ms` and potentially leaking the unconnected/connecting `Socket` on `connect()` failure.
   - **Fix:** Added `unconnectedSocketFactory: () -> Socket = { Socket(Proxy.NO_PROXY) }` and nullable `socketOpener` on `ReceiveOnlyTcpSource` and `VariantStreamSource` ([ReceiveOnlyTcpSource.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/local/java/com/weback/robot/protocol/local/ReceiveOnlyTcpSource.kt)). The default connect path creates `rawSocket`, registers `session.socket.compareAndSet(null, rawSocket)` *before* calling `rawSocket.connect(endpoint.toSocketAddress(), connectTimeoutMs)`, re-checks cancellation, and calls `closeQuietly(rawSocket)` if `connect()` throws.
   - **Regression & Mutation Lock:** `ReceiveOnlyTcpBoundaryTest#connectingBlockedSocketClosesWithin1000msOnCancellationAndFailingConnectClosesSocket` and `LocalLifecycleTeardownTest#connectingTeardownWithin1000msConsentResetsOnIdleOrDisconnectedTransitionsAndReplayPlayDisabledWhilePlaying` (killed in `M-L04B-17`).

3. **`P2-1` (Stale `isTargetConfirmed` consent across `DISCONNECTED->DISCONNECTED`, `IDLE` background/rotation, and UI exit transitions):**
   - **Fix:** Tracked `previousConnectionState`, `previousTerminalReason`, and `previousSessionGeneration` in `MapViewModel` `combine` so live session exit / backgrounding / `DISCONNECTED` reason transitions and `ON_STOP` lifecycle events ([MapViewModel.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/ui/map/MapViewModel.kt), [MapScreen.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/ui/map/MapScreen.kt)) reset `isTargetConfirmed = false` cleanly via `clearTargetConfirmation()`.

4. **`P2-2` (`btn_replay_play` enabled while `SYNTHETIC_REPLAY` is already `PLAYING`, plus spurious `IDLE` log on reconnect):**
   - **Fix:** Scoped `canStartReplayInLocalVariant` in `MapViewModel.kt` to `repoState.supportsLiveLan && isLiveSource && !isActiveLive && repoState.connectionState != LocalMapConnectionState.CONNECTING` where `isLiveSource = (repoState.sourceKind == LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY)` ([MapViewModel.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/ui/map/MapViewModel.kt#L190-L212)), and parameterized `LocalMapRepository.startLiveSession(targetHost: String? = null)` ([LocalMapRepository.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt#L101)) so `onStartLiveSession()` updates `liveCapability?.setTargetHost(host)` directly without calling `updateTargetHost()`'s spurious `IDLE (USER_STOPPED)` / `SESSION_STOPPED` transition.

5. **`P2-3` (Mutation evidence SHA binding & `P1-1`/`P1-2` mutant coverage):**
   - **Fix:** Upgraded `scratch/run_l04b_mutations.py` to emit `schema_version = "l04b-mutation-evidence-v2"` with explicit `tested_sha`, `tested_tree_sha`, and `base_sha` metadata plus new mutants `M-L04B-16` (`P1-1`) and `M-L04B-17` (`P1-2`), and executed all `17` mutants sequentially against clean committed `4d0c8205`.

---

## 3. Scope & Untouched Exclusion Integrity (`d52d685d..4d0c8205`)

Total diff against canonical `origin/main` (`d52d685de768cf187d7156a925e825f17ea91111..4d0c8205e625d670bc933013d65a2993ecdbc8d6`): **18 files changed, 3,268 insertions(+), 167 deletions(-)** — strictly within allowed `L04B` paths:

- **Live `local` flavor source (`4` files):** `VariantAppContainerFactory.kt`, `ReceiveOnlyTcpSource.kt`, `LocalDiagnosticSanitizer.kt`, `LocalLanTrustPolicy.kt`
- **Common `main` repository & UI (`5` files):** `LocalLiveLanCapability.kt`, `LocalMapModels.kt`, `LocalMapRepository.kt`, `MapScreen.kt`, `MapViewModel.kt`
- **Flavor-isolated `testLocal` verification (`8` files):** `LocalBackpressureBoundsTest.kt`, `LocalLifecycleTeardownTest.kt`, `LocalTimeoutAndEofTest.kt`, `LocalBuildSeparationTest.kt`, `ReceiveOnlyTcpBoundaryTest.kt`, `LocalLanTrustPolicyTest.kt`, `LocalPrivacyRedactionTest.kt`, `LocalSourceSecurityScanTest.kt`
- **Spec traceability (`1` file):** `specs/changes/LOC-001/traceability.json`

**Verified Untouched (`0` diff lines):** `policies/`, `verification/`, `.github/`, `app/build.gradle.kts`, `AndroidManifest.xml`, `strings.xml`, `MainActivity.kt`, `OfflineAppContainer.kt`, `AppContainer.kt`, `LocalTelemetryStreamSource.kt`, `HoslamStreamFramer.kt`, `HoslamFrameDecoder.kt`, `SecretRedactor.kt`, `SecretRedactorTest.kt`, `LocalAppContainerTest.kt`, `app/src/cloudPilot/`, `app/src/{debug,pilot,release}/`, `app/src/test/`, `app/src/testCloudPilot/`.

---

## 4. Authoritative Remote CI Verification (`46170059240` Attempt 3)

*(Note: CI Run 2 attempts 1 and 2 failed inside the workflow `Pre-warm Gradle Dependencies` step due to transient upstream Robolectric `MavenArtifactFetcher` `HttpURLConnection.java:2034` fetch errors affecting 58 and 2 tests respectively; Attempt 3 completed cleanly end-to-end with zero code changes.)*

- **Report Path:** `/home/quan/.gemini/antigravity-cli/brain/a44e3eda-2eea-4e0d-bb7d-b0d43958765e/scratch/ci-46170059240/verification-evidence/ci-46170059240-3/report.json` (`sha256: 1df871e335babf668165215322680ca692b0fcff3b52ab93e0392ffb23b18c1d`)
- **Diagnostic Report:** `ci-46170059240-3-diagnostic/report.json` (`sha256: 5ce2ee6951ad841381efaa9e8946e88c3f5ff725cf20f67e87750d98e631181c`, `verdict: PASS`, `15/15 PASS`, `Evidence Audit PASSED`)
- **Local `evidence.py --require-candidate` Audit:** **`Evidence Audit PASSED`** bound to `--expected-run-id ci-46170059240-3`, `--expected-sha 4d0c8205e625d670bc933013d65a2993ecdbc8d6`, `--expected-tree-sha 979049872a53787d21bc425a6d88e877e97f78c7`, `--parent-shas f06dbf13593e25554f3bae39dee5465bb5ab19c5`, `--expected-base-sha d52d685de768cf187d7156a925e825f17ea91111`, `--expected-policy-sha256 84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24`.

| Check ID | Status | Duration (s) | Count / Detail |
| :--- | :--- | ---: | :--- |
| `spec-hygiene` | `PASS` | `0.1411` | `100%` links valid, requirements traced |
| `harness-selftests` | `PASS` | `15.3975` | `203 / 203` PASS (`0` fail/error/skip) |
| `gradle-wrapper-validation` | `PASS` | `0.0408` | Wrapper integrity verified |
| `android-lint` | `PASS` | `53.5691` | Clean |
| `android-unit-tests` | `PASS` | `74.1449` | `243 / 243` PASS (`0` fail/error/skip) |
| `android-build` | `PASS` | `21.3941` | Clean |
| `apk-validation` (`offline`) | `PASS` | `5.5169` | `app-debug.apk` (`com.weback.robot`, remote sha `171a9907...`) |
| `pilot-android-lint` | `PASS` | `81.1511` | Clean |
| `pilot-android-unit-tests` | `PASS` | `81.0201` | `243 / 243` PASS (`0` fail/error/skip) |
| `pilot-android-build` | `PASS` | `20.3906` | Clean |
| `pilot-apk-validation` (`pilot`) | `PASS` | `4.1082` | `app-pilot.apk` (`com.weback.robot.pilot`, remote sha `f280ea5b...`) |
| `local-android-lint` | `PASS` | `57.4955` | Clean |
| `local-android-unit-tests` | `PASS` | `46.8207` | `178 / 178` PASS (`0` fail/error/skip) |
| `local-android-build` | `PASS` | `18.1900` | Clean |
| `local-apk-validation` (`local`) | `PASS` | `4.1348` | `app-local.apk` (`com.weback.robot.local`, remote sha `8c9bddbe...`) |

---

## 5. Local Verification, JUnit Identity Audit & 4-APK Multi-DEX Inventory

### 5.1 Local Gradle Verification & Spec/Selftests
- **Full Gradle Run (`--no-daemon --console=plain`, `BUILD SUCCESSFUL in 6m 47s`):** `testLocalUnitTest` (`178/178`), `testDebugUnitTest` (`243/243`), `testPilotUnitTest` (`243/243`), `assembleDebug`, `assemblePilot`, `assembleLocal`, `assembleRelease`, `assemblePilotAndroidTest`, `lintDebug`, `lintLocal`.
- **Harness Selftests:** `203` tests in `20.522s` (`OK`).
- **Spec Validator:** `Spec Hygiene Validation PASSED: 100% links valid, requirements traced.`

### 5.2 JUnit XML Identity Audit (`scratch/l04b_junit_identity_audit.json`)
Audited against `docs/engineering/L04A_S_JUNIT_IDENTITY_MAPPING.json`:
- `debug`: **`243 / 243` PASS** (`241 / 241` baseline cases present & PASS; `0` missing/fail).
- `pilot`: **`243 / 243` PASS** (`241 / 241` baseline cases present & PASS; `0` missing/fail).
- `local`: **`178 / 178` PASS** (`148 / 148` baseline local-eligible cases present & PASS; `0` missing/fail; `30` new/evolved cases including the `3` new `P1-1`/`P1-2`/`P2-1`/`P2-2` regression cases).

### 5.3 Local 4-APK Validation & Multi-DEX Inventory (`scratch/l04b_dex_inventory.json`)
All three policy APKs passed `python3 verification/checks/apk_validator.py --connectivity-policy {offline,pilot,local}` cleanly (`app-release-unsigned.apk` is intentionally unsigned and verified via DEX inventory + Release build):

| Build | Local APK SHA-256 | Size (bytes) | DEX Files | `com.weback.robot` DEX Classes | Live-LAN Classes (`LOCAL_LIVE_DEX_RULES`) | `*Kt` Live/Sec Facades | Cloud Classes (`CLOUD_PILOT_DEX_RULES`) |
| :--- | :--- | ---: | ---: | ---: | ---: | ---: | ---: |
| `debug` (`offline`) | `8fbed24020526381ef47382c7761841fa4297098201514b2d6f5e042f8c8bcde` | `26009767` | `12` | `853` | `0` | `0` | `427` |
| `pilot` | `4430e2ae45694f93bbcfca8d8eace34720fb3ec111ef7e2b1dfc4dafe11cf2f2` | `26009827` | `12` | `853` | `0` | `0` | `427` |
| `local` | `dacb2659d8661d779d214d37c3c437a6aed9f73dbeb28584351f64bbf3882226` | `25157741` | `10` | `449` | `20` | `0` | `0` |
| `release` (unsigned) | `cf239bd921768682145b28df4eab99ee675fcf4a0eabd264e99cb24464d0402b` | `20028598` | `2` | `426` | `0` | `0` | `0` |

*(Zero `Lcom/weback/robot/protocol/local/*Kt;` or `Lcom/weback/robot/security/Local*Kt;` facades exist in any APK; all `20` live-local DEX classes in `app-local.apk` sit cleanly under `ReceiveOnlyTcpSource*`, `LocalLanTrustPolicy*`, and `LocalDiagnosticSanitizer`.)*

---

## 6. Isolated Single-Fault Behavioral Mutation Verification (`L04B_MUTATION_EVIDENCE.json`)

Executed against clean committed candidate `4d0c8205e625d670bc933013d65a2993ecdbc8d6` (`tree: 979049872a53787d21bc425a6d88e877e97f78c7`, `parent: f06dbf13593e25554f3bae39dee5465bb5ab19c5`) inside an ephemeral `/tmp/l04b_mutation_*` copy, with temporary directories verified deleted (`No such file or directory`):

- **Summary:** **`17 / 17` killed behaviorally** (`compiled_cleanly: true`, `exit_code: 1`, `killed_behaviorally: true` on all 17 mutants):
  - `M-L04B-01`: Allow public/non-RFC1918 IPv4 in `LocalLanTrustPolicy` (`LocalLanTrustPolicyTest`) — **KILLED**
  - `M-L04B-02`: Allow `.0`/`.255` last octets in `LocalLanTrustPolicy` (`LocalLanTrustPolicyTest`) — **KILLED**
  - `M-L04B-03`: Bypass required port `9999` check (`LocalLanTrustPolicyTest`) — **KILLED**
  - `M-L04B-04`: Bypass post-connect peer IP/port check in `verifyConnectedPeer` (`LocalLanTrustPolicyTest`) — **KILLED**
  - `M-L04B-05`: Leak raw literal IP in `ValidatedEndpoint.toString()` (`LocalLanTrustPolicyTest`) — **KILLED**
  - `M-L04B-06`: Write 1 outbound byte (`write(0)`) on socket (`ReceiveOnlyTcpBoundaryTest`) — **KILLED**
  - `M-L04B-07`: Bypass pre-connect trust validation check for `8.8.8.8` (`ReceiveOnlyTcpBoundaryTest`) — **KILLED**
  - `M-L04B-08`: Close all generations on `awaitClose` instead of cancelled generation (`ReceiveOnlyTcpBoundaryTest`) — **KILLED**
  - `M-L04B-09`: Collapse `SocketTimeoutException` to `IO_FAILURE` in `LocalDiagnosticSanitizer` (`LocalPrivacyRedactionTest`) — **KILLED**
  - `M-L04B-10`: Skip inline `STALE` promotion in `handleBytesChunkLocked` (`LocalTimeoutAndEofTest`) — **KILLED**
  - `M-L04B-11`: Omit `codecError`/`codecErrorCode` reset in `disconnectAndClearSnapshotLocked` (`LocalLifecycleTeardownTest`) — **KILLED**
  - `M-L04B-12`: Omit inline overdue `IN_FRAME_TIMEOUT` check (`LocalTimeoutAndEofTest`) — **KILLED**
  - `M-L04B-13`: Retain household snapshot across live disconnect (`LocalLifecycleTeardownTest`) — **KILLED**
  - `M-L04B-14`: Remove `viewModel.onScreenExit()` in `MapScreen BackHandler` (`LocalLifecycleTeardownTest`) — **KILLED**
  - `M-L04B-15`: Fail to clear manual confirmation checkbox on target IP edit (`LocalLifecycleTeardownTest`) — **KILLED**
  - `M-L04B-16`: Reintroduce `P1-1` coalesced `AUX`/`TRAJ` partial-frame deadline bug (`LocalTimeoutAndEofTest`) — **KILLED**
  - `M-L04B-17`: Reintroduce `P1-2` blocked-connect registration gap (`ReceiveOnlyTcpBoundaryTest`) — **KILLED**

---

## 7. Security, Privacy & Execution Boundaries Summary

- **Zero Outbound Application Traffic:** Verified both structurally (`ReceiveOnlyTcpBoundaryTest` reflection + `LocalSourceSecurityScanTest`) and dynamically against loopback `ServerSocket` (`0` outbound bytes across valid stream, EOF, codec error, and blocked connect/read cancellation).
- **Zero Cleartext/Hostname/DNS Exposure & Strict Fail-Closed LAN Policy:** Literal RFC-1918 IPv4 only, last octet `1..254`, port `9999`, verified both pre-connect (`validate`) and post-connect (`verifyConnectedPeer`) with zero DNS lookup and `Proxy.NO_PROXY`.
- **Zero Household/Secret Leakage:** `LocalDiagnosticEvent` and `LocalDiagnosticSanitizer` structurally forbid strings/throwables/byte arrays and strip raw IPs/ports/exception messages; `200`-entry ring buffer and `<=512`-char cap enforced; zero disk persistence of household HOSLAM maps; shared `SecretRedactor` untouched.
- **L04B Boundaries Honored:** Zero PR merge, zero GitHub repository variable changes, zero live LAN discovery, zero real robot or ADB/device contact, zero private capture access, and zero L05 execution.

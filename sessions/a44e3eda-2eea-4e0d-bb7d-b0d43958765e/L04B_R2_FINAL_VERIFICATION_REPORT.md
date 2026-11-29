# Stage L04B-R2 Final Verification Report (`LOC-001` rev `1.3.0`, Task 6)

> **Baseline Preserved:** Candidate `4d0c8205e625d670bc933013d65a2993ecdbc8d6` (`f06dbf1` -> `4d0c8205`, CI `46170059240-3`, Independent G5 #2 `da443915-b52f-4552-8730-39237eb9e3c9`) remains intact in git history and prior evidence artifacts.
>
> **R2 Closure:** All three narrowly scoped pre-merge G6 challenges (`R2-P1-01`, `R2-P1-02`, `R2-V01`) were reproduced against `4d0c8205`, closed cleanly via narrow forward commit `0eef66be8545064279766e0cef7642c44f698a9b` on Draft PR `#23`, verified locally (`15/15` candidate lane + `Evidence Audit PASSED` + `23/23` effective mutation coverage), and verified remotely on GitHub Actions (`46176357568` Attempt `1`, `15/15 PASS`).

---

## 1. Execution Ownership & Exact Repository Coordinates

| Field | Value |
| :--- | :--- |
| **Resolved Session / Execution Owner (`ANTIGRAVITY_CONVERSATION_ID`)** | `a44e3eda-2eea-4e0d-bb7d-b0d43958765e` |
| **Isolated L04B Worktree** | `/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b` (clean) |
| **Branch / Draft PR** | `feature/loc-001-l04b-live-lan-map` -> Draft PR `#23` (`https://github.com/QuanCters/weback-android/pull/23`, `state: OPEN`, `isDraft: true`) |
| **Canonical `origin/main` Base SHA** | `d52d685de768cf187d7156a925e825f17ea91111` |
| **Baseline L04B History (`HEAD^^` -> `HEAD^`)** | `f06dbf13593e25554f3bae39dee5465bb5ab19c5` -> `4d0c8205e625d670bc933013d65a2993ecdbc8d6` |
| **Final R2 Candidate Commit (`HEAD`)** | `0eef66be8545064279766e0cef7642c44f698a9b` (`fix(local): close L04B-R2 socket race, inline deadlines, and backpressure oracle`) |
| **Final R2 Candidate Tree SHA** | `cb7dbf916d2cb759f5f39b977852264ae6489d9b` |
| **Active Policy SHA-256 (`policies/checks.json`)** | `84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24` |
| **Repository Variable State** | `APPROVED_POLICY_SHA256 = 84b500ca...`, `TRANSITION_AUTHORIZATION` unset (`is_transition = false`, `policy_modified_from_base = false`) |
| **Authoritative Remote CI Run 3** | `46176357568` Attempt `1`, Job `141075862539` (`ci-46176357568-1`, `15/15 PASS`, `18m26s`) |
| **Authoritative Local Candidate Lane** | `l04b-r2-local` (`15/15 PASS`, `Evidence Audit PASSED`) |
| **Preserved Worktrees** | Root checkout: `51bdd70d0314a1bdf3a13a670ec5d418fc74879b`; `.worktrees/loc-001-l04a`: `0a732564935a7828712ce91db5c1f2315c090107` |

---

## 2. R2 Challenge Reproduction, Fixes & Disposition Summary

Full machine-readable register: [L04B_R2_FOCUSED_FINDINGS_REGISTER.json](file:///home/quan/.gemini/antigravity-cli/brain/a44e3eda-2eea-4e0d-bb7d-b0d43958765e/L04B_R2_FOCUSED_FINDINGS_REGISTER.json).

1. **`R2-P1-01` (`ReceiveOnlyTcpSource.kt` Socket & Generation Ownership Race) — CONFIRMED & CLOSED:**
   - **RED Reproduction on `4d0c8205`:** Barrier-controlled `unconnectedSocketFactory` racing with `source.close()` left `lateSocket.isClosed == false` (`ReceiveOnlyTcpBoundaryTest.kt:419` `AssertionError`, saved in `scratch/l04b_r2_red_details.txt`).
   - **Minimal Corrective Patch ([ReceiveOnlyTcpSource.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/local/java/com/weback/robot/protocol/local/ReceiveOnlyTcpSource.kt)):**
     - Synchronized active session tracking via `sessionsLock` and replaced split `AtomicReference`/`AtomicBoolean` with monitor-guarded `TrackedSession` (`attachSocketIfOpen`, `detachSocket`, `closeAndDetach`, and `closeSession(sessionGeneration, session)` which always closes `session.closeAndDetach()` even if already removed from `activeSessions`). Also fixed organic `rawSocket.connect()` `catch` to use `detachSocket(rawSocket)` + `closeQuietly` so organic I/O errors still emit `StreamFailure` without leaking sockets.
     - Replaced `VariantStreamSource` `@Volatile activeSource` check-then-clear with `ownershipLock` + `ActiveStreamHandle`, preventing old-generation `onCompletion` from clearing newer delegates and preventing late collection after `VariantStreamSource.close()`.
   - **Verification:** `ReceiveOnlyTcpBoundaryTest#closeRacingWithBlockedUnconnectedFactoryClosesLateSocketAndVariantStreamSourcePreservesNewerGeneration` + `M-L04B-06..08`, `M-L04B-17..19` all KILLED.

2. **`R2-P1-02` (`LocalMapRepository.kt` Inline Event-Boundary Deadline Enforcement) — CONFIRMED & CLOSED:**
   - **RED Reproduction on `4d0c8205`:** Delivering `Connected(peerVerified = true)` at `sessionStarted + 5_000 ms` without advancing `connectTimeoutJob` erroneously transitioned `CONNECTING -> WAITING_FOR_MAP` instead of `ERROR(CONNECT_TIMEOUT)` (`LocalTimeoutAndEofTest.kt:532` `AssertionError: expected:<ERROR> but was:<WAITING_FOR_MAP>`).
   - **Minimal Corrective Patch ([LocalMapRepository.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt)):**
     - Recorded explicit `connectDeadlineStartedElapsedMs` and `connectedElapsedMs` anchors alongside `partialFrameStartedElapsedMs`, cleared uniformly via `clearDeadlineAnchorsLocked()`.
     - Introduced unified `evaluateDueDeadlinesLocked(expectedGen, nowMs)` enforcing chronological earliest-deadline expiry (`CONNECT_TIMEOUT` `5s`, `FIRST_MAP_TIMEOUT` `30s`, `IN_FRAME_TIMEOUT` `15s`, `SESSION_LIMIT_REACHED` `180s`) with `design.md` §3.3 Error precedence (already-committed `Error` wins; otherwise expired `SESSION_LIMIT_REACHED` wins over concurrent events/ties), invoked identically from `handleStreamEvent()`, `refreshClock()`, and all four watchdog coroutines (and removed the redundant duplicate `handleBytesChunkLocked` partial-frame check).
   - **Verification:** `LocalTimeoutAndEofTest#enforcesAbsoluteDeadlinesAtStreamEventBoundariesBeforeWatchdogCoroutinesResume` (covering Subcases `A`, `B`, `C`, `D1`, `D2`, `D3`/`E` boundaries, positive controls, stale-gen isolation, clock jumps, and preserved `15s` partial + synthetic replay) + `M-L04B-10..13`, `M-L04B-16`, `M-L04B-20..22` all KILLED.

3. **`R2-V01` (`LocalBackpressureBoundsTest.kt:122` Strengthened Conflation & Latest-Gen Oracle) — ORACLE GAP CLOSED / PRODUCTION BOUNDEDNESS CONFIRMED:**
   - **Audit:** `ReceiveOnlyTcpSource` uses `callbackFlow` default `Channel.Factory.BUFFERED` (`64` slots of `<= 8_192`-byte transient chunks = `<= 512 KiB` inflight); `HoslamStreamFramer` buffers `12` header bytes + max `1` in-progress frame (`<= 2_097_152` bytes); `LocalMapRepository.state` is a conflating `StateFlow` retaining `1` latest `RasterSnapshot` (`<= 1 MiB`); `MapCanvas` caches `1` `ImageBitmap` per generation. Production buffering is strictly bounded.
   - **Strengthened Verification ([LocalBackpressureBoundsTest.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/testLocal/java/com/weback/robot/app/local/LocalBackpressureBoundsTest.kt)):**
     - Added negative control (`MutableSharedFlow(extraBufferCapacity = 32)`) proving non-conflated delivery produces `20` observations and is rejected by `< 20` (whereas old `<= 20L` passed).
     - Used deterministic `CompletableDeferred` collector barriers (`firstGenObserved`, `releaseBlockedCollector`, `finalGenObservedByCollector`) to hold collector at generation `1L` while frames `2..20` burst to `DISCONNECTED(REMOTE_EOF)`, then release and assert `finalObserved.first() == 1L`, `finalObserved.last() == 20L`, `finalObserved.size < 20`, exact `1024x1024` final SHA, `mapCount == 20L`, `0` main-thread socket I/O, and `<= 200` ring entries, plus new mutant `M-L04B-23` KILLED.

---

## 3. Scope, Untouched Exclusions & Mutation Reuse Rationale

- **R2 Diff (`4d0c8205..0eef66be`):** Strictly **6 allowed files** (`763` insertions, `131` deletions): `ReceiveOnlyTcpSource.kt`, `LocalMapRepository.kt`, `ReceiveOnlyTcpBoundaryTest.kt`, `LocalTimeoutAndEofTest.kt`, `LocalBackpressureBoundsTest.kt`, `specs/changes/LOC-001/traceability.json`.
- **Total Task 6 Diff (`d52d685d..0eef66be`):** Strictly **18 allowed files** (`3,946` insertions, `213` deletions); **0 diff lines** across `policies/`, `verification/`, `.github/`, `app/build.gradle.kts`, `AndroidManifest.xml`, `strings.xml`, `MainActivity.kt`, `OfflineAppContainer.kt`, `AppContainer.kt`, `LocalTelemetryStreamSource.kt`, `HoslamStreamFramer.kt`, `HoslamFrameDecoder.kt`, `SecretRedactor*.kt`, `LocalAppContainerTest.kt`, `app/src/cloudPilot/`, `app/src/{debug,pilot,release}/`, `app/src/test/`, `app/src/testCloudPilot/`.
- **Mutation Evidence (`L04B_R2_REGRESSION_AND_MUTATION_EVIDENCE.json`):**
  - **`15 / 15` Executed on `0eef66be` (`all_killed = true`, `compiled_cleanly = true`):** All `9` prior changed-file/oracle mutants (`M-L04B-06..08`, `10..13`, `16`, `17`) revalidated + `6` new R2 mutants (`M-L04B-18..23`) killed cleanly in ephemeral `/tmp/l04b_r2_*` workspaces (verified deleted).
  - **`8 / 8` Unaffected Reused (`M-L04B-01..05`, `09`, `14`, `15`):** Target source files (`LocalLanTrustPolicy.kt`, `LocalDiagnosticSanitizer.kt`, `MapScreen.kt`, `MapViewModel.kt`) and test files (`LocalLanTrustPolicyTest.kt`, `LocalPrivacyRedactionTest.kt`, `LocalLifecycleTeardownTest.kt`) had zero edits in `4d0c8205..0eef66be`, keeping `L04B_MUTATION_EVIDENCE.json` kills valid (**`23 / 23` combined effective coverage**).

---

## 4. Authoritative 15-Check Verification (Local & Remote CI) + APKs

| Environment & Run | Checks | Verdict | `selftests` | `debug` | `pilot` | `local` | Evidence Audit Mode & Result | Report SHA-256 |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :--- | :--- |
| **Local (`l04b-r2-local`)** | `15/15` | **`PASS`** | `203/203` (`18.57s`) | `243/243` (`121.58s`) | `243/243` (`130.40s`) | `180/180` (`84.50s`) | `--require-candidate`: **`Evidence Audit PASSED`** | `d301c357a082d6bc7d050484f64276e6042737cc45e517e112f58405d17cd348` |
| **Remote CI (`46176357568-1`, Job `141075862539`)** | `15/15` | **`PASS`** | `203/203` (`15.53s`) | `243/243` (`89.70s`) | `243/243` (`99.42s`) | `180/180` (`63.45s`) | `--require-candidate`: **`Evidence Audit PASSED`** (remote + local) | `7a462090c20b4894c0ff09066cea8aad0723402dfc1eb9b91e635b6d411011ba` |
| **Remote CI Diagnostic (`ci-46176357568-1-diagnostic`, `lane: fast`)** | `15/15` | **`PASS`** | `203/203` | `243/243` | `243/243` | `180/180` | Non-candidate `evidence.py`: **`Evidence Audit PASSED`** | `e0dac1031d585c0614d723d03a8f5efc5d52f198648c85e04766bc89dbd66763` |

- **JUnit Identity Continuity (`scratch/l04b_r2_junit_identity_audit.json`):** `243/243` debug (`241/241` L04A-S baseline), `243/243` pilot (`241/241` L04A-S baseline), `180/180` local (`148/148` L04A-S baseline + **`178/178` prior `4d0c8205` cases preserved** + `2` new R2 regression cases, `0` missing/fail).
- **Local APKs, Release, Instrumentation & Multi-DEX Isolation (`scratch/l04b_r2_dex_inventory.json`):**
  - `debug` (`offline`, `apk_validator` PASS; remote CI `a214ce47...`, local `6e59e63a97507e2a71d1c7c199ba5fe933d570bd54e26898c07fe94218ab93c5`): `12` DEX, `854` classes, `0` live, `0` `*Kt` live/sec facades, `427` cloud.
  - `pilot` (`apk_validator` PASS; remote CI `ca365879...`, local `f0c7b9f954a59250201e59a9cbaa7380123cab8de1b88150ad98df50c9b621dc`): `12` DEX, `854` classes, `0` live, `0` `*Kt` live/sec facades, `427` cloud.
  - `local` (`apk_validator` PASS; remote CI `8d0a592c...`, local `f490a36451650d1f1cd2812cfb0336d7619eb60b6b274f6e940785c84096e0c9`): `10` DEX, `452` classes, **`22` live classes**, **`0` `*Kt` live/sec facades**, `0` cloud.
  - `release` (unsigned, built cleanly on `0eef66be`, local `5d79d56fbcafaeca2a1cc1cb65491e1d658301045a6138c6fb6ebe699bc5aa7f`): `2` DEX, `427` classes, `0` live, `0` `*Kt`, `0` cloud.
  - `pilotAndroidTest` (built cleanly, local `0f2b6e40ddc4e8eb5a7144bd49f4f991ffdee1b8bed433e972c2ba0dd337928b`): `5` DEX, `18` classes, `0` live, `0` `*Kt`, `0` cloud.
- **Independent Focused G5 Delta Review (`75d5ce05-905f-4296-b5c5-5177c76dac0c`):** **`G5_ENDORSED`** (`P0: 0`, `P1: 0`, `P2: 0`; `L04B_R2_G5_DELTA_REVIEW.md`).
- **L05 Hardware Acceptance Status:** **`NOT_RUN` / `BLOCKED / PENDING_APPROVAL`** (`TEST-LOCAL-523`; zero ADB, device, physical LAN discovery, or robot contact executed; refreshed handoff at `L05_HARDWARE_ACCEPTANCE_HANDOFF_R2.md`).

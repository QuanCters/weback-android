# LOC-001 Stage L04A (`Task 5`) T4 Implementation Readiness Handoff

- **Change ID:** `LOC-001` (`Revision 1.3.0`, `Task 5` / `L04A`)
- **Risk Tier:** **`T4 (Critical Risk)`** per [policies/risk-tiers.md](file:///home/quan/workspace/project/weback-android/policies/risk-tiers.md) (`POL-RISK-01`)
- **Governance Status:** **`READY_FOR_G3_T4_AUTHORIZATION_DECISION`** *(Read-only handoff; zero `L04A` implementation, policy edits, or `TRANSITION_AUTHORIZATION` created).*

---

## 1. New Canonical Baseline Identity
- **Canonical `origin/main` SHA:** `6f67aff9e04faa88a01f83eaf5d960802e14665a` (PR `#21` squash-merge)
- **Canonical `origin/main` Tree SHA:** `28a074248ac52487a51647f81ad2dfa103f12120`
- **Sole Parent SHA:** `948c0b23a70a73a83bf2d8cb02e88e071618e2d4`
- **Active Policy (`policies/checks.json`, `11` checks):** `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4`
- **Current Baseline Policy (`policies/checks.baseline.json`, `7` checks):** `e688b6fef22290281facf91d26f42ae53ff527ca7f6b599a750d24d66873985e`
- **Repository CI Variables:** `vars.APPROVED_POLICY_SHA256 = fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4`; `vars.TRANSITION_AUTHORIZATION` unset.
- **Post-Merge `main` CI (`push`, [Run 46128346023](https://github.com/QuanCters/weback-android/actions/runs/46128346023) `attempt 2`):** `success` (`ci-46128346023-2`, `11/11` checks `PASS`, `195/195` selftests, `241/241` debug, `241/241` pilot, both APKs `PASS`, `Evidence Audit PASSED`, `is_transition = False`; supersedes transient Maven HTTP `attempt 1` `Pre-warm` failure).

---

## 2. Approved `Task 5` (`L04A`) Allowed Paths ([tasks.md](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04a-spec/specs/changes/LOC-001/tasks.md#L66-L79))
1. `app/build.gradle.kts` (`local` buildType, `localImplementation` Compose BOM + `ui-test-manifest`, additive `src/cloudPilot/` & `src/testCloudPilot/` on `debug`/`pilot`, zero `setSrcDirs` replacement, `testBuildType = "pilot"` preserved).
2. `app/src/main/java/com/weback/robot/{WeBackApplication.kt, MainActivity.kt, core/AppContainer.kt, core/PilotCapabilityBridge.kt, core/OfflineAppContainer.kt}`.
3. `app/src/cloudPilot/java/...` (`DefaultPilotContainer`, `PilotAppContainer`, `PilotCapabilityBridgeImpl` owning `PilotUiWorkflow`, `PilotContainerTestHooks`, `PilotSessionController`, `SessionCoordinator`, `DeviceInventoryRepository`, `protocol/{auth,inventory,pilot,ws}/*`, `security/{AuthorizedPilotEndpointTrustPolicy,EndpointTrustPolicy,ExternalPilotAuthorization,KeystoreAeadTokenStore,PasswordDigestStrategy,PilotSanitizedExporter,TokenStore,UriValidator}.kt`, `ui/pilot/PilotReadinessSheet.kt`).
4. `app/src/{debug,pilot,release,local}/java/com/weback/robot/core/VariantAppContainerFactory.kt`.
5. `app/src/local/AndroidManifest.xml` (`INTERNET` only), `app/src/local/res/values/strings.xml`.
6. `app/src/test/java/` (moving strictly the `45` legacy + `2` `L03A` cloud-dependent files out to `app/src/testCloudPilot/java/`; leaving `148` eligible existing tests + `app/src/test/resources/hoslam/` untouched; adding `OfflineLocalMapActivityNavigationTest.kt`).
7. `app/src/testCloudPilot/java/...` (`32` untouched + `13` legacy container/UI-pilot adapted + `2` `L03A` cloud-dependent adapted).
8. `app/src/androidTest/java/com/weback/robot/pilot/PilotDeviceAcceptanceInstrumentationTest.kt` (`DefaultPilotContainer` / `PilotAppContainer` adaptation only).
9. `app/src/testLocal/java/com/weback/robot/...` (`LocalAppContainerTest`, `LocalBuildSeparationTest`, `LocalSourceSecurityScanTest`).
10. `verification/checks/apk_validator.py`, `verification/selftests/test_apk_validator.py`, `verification/checks/spec_validator.py` *(optional if separately authorized)*.
11. `policies/checks.json` (`11 -> 15`), `policies/checks.baseline.json` (`e688b6... -> fd870ee6...`), `specs/changes/LOC-001/traceability.json`.
12. *(Post-merge maintainer action before `L04B`)*: update `vars.APPROVED_POLICY_SHA256` and clear `vars.TRANSITION_AUTHORIZATION`.

---

## 3. Production Ownership, Composition-Root & `PilotCapabilityBridge` Contract
- **Authoritative Mapping:** [L04A_S_SOURCE_OWNERSHIP_INVENTORY.json](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04a-spec/docs/engineering/L04A_S_SOURCE_OWNERSHIP_INVENTORY.json) (`75` main `.kt` files: `24` files + `PilotUiWorkflow` + `DefaultPilotContainer` moved to `src/cloudPilot/`; `51` shared files retained in `src/main/` incl. `domain/**`, `core/BootSessionTimeProvider.kt`, `security/SecretRedactor.kt`, `security/DiagnosticLogger.kt`, `app/local/*`, `protocol/local/*`, `ui/map/*`).
- **`AppContainer` & `PilotCapabilityBridge`:**
  - `AppContainer` (`src/main/core/AppContainer.kt`) exposes `robotTransport`, `dispatcherProvider`, `clock`, `diagnosticLogger`, `localMapRepository`, `pilotCapabilityBridge: PilotCapabilityBridge?`, plus pure enum `AppContainerDependency`.
  - `OfflineAppContainer` (`src/main/core/OfflineAppContainer.kt`) sets `pilotCapabilityBridge = null` and supports `robotTransportProvider`, `localStreamSourceProvider`, and `dependencyResolutionObserver` R1 seams with zero cloud imports/stubs.
  - `PilotAppContainer : AppContainer`, `DefaultPilotContainer`, and `PilotCapabilityBridgeImpl` (owning `PilotUiWorkflow`) reside in `src/cloudPilot/core/PilotAppContainer.kt`.
  - `WeBackApplication` calls `VariantAppContainerFactory.create(applicationContext)` (`debug`/`pilot` -> `DefaultPilotContainer`; `release`/`local` -> `OfflineAppContainer`).
  - `MainActivity` delegates all Pilot UI/resume lifecycle solely through `app.container.pilotCapabilityBridge` when non-null.
  - `app/build.gradle.kts` preserves `testBuildType = "pilot"`, adds `localImplementation` Compose BOM + `ui-test-manifest`, and adds `src/cloudPilot/java` & `src/testCloudPilot/java` exclusively to `debug` and `pilot`.

---

## 4. Test Migration (`47` Files), Identity Preservation (`241`), Local Baseline (`148+`) & New Suites
- **47-File Migration Inventory:** `45` legacy files (`90` tests) + `2` `L03A` cloud-dependent files (`LocalAppContainerNonFallbackTest.kt` `1` test & `LocalMapActivityNavigationTest.kt` `2` tests) -> `app/src/testCloudPilot/java/` (`93` tests), plus `EndpointTrustAndRedirectTest` scanning `src/main/java` and `src/cloudPilot/java`.
- **`241`-Test Preservation Contract:** Every `classname#name` identity in [L04A_S_JUNIT_IDENTITY_MAPPING.json](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04a-spec/docs/engineering/L04A_S_JUNIT_IDENTITY_MAPPING.json) (`241/241` `testDebugUnitTest` & `testPilotUnitTest`, plus `3` `androidTest` methods) MUST execute and pass with zero silent drops, verified via `verification/checks/gradle_test_adapter.py` XML inspection.
- **`148`-Test Existing Cloud-Independent Eligibility:** Exact `35` retained files (`33` test classes + `2` helpers = `67` legacy common + `81` `L02A`–`L03A` cloud-independent) stay in `app/src/test/{java,resources}` and execute automatically in `testLocalUnitTest`.
- **Required New Suites:**
  - `OfflineLocalMapActivityNavigationTest.kt` (`2` tests in common `app/src/test/java/`) verifying all `4` replay/EOF/error/recreate scenarios, explicit navigation, zero simulator fallback, truthful labels, and `OfflineAppContainer` constructor-seam anti-vacuity.
  - `LocalAppContainerTest.kt`, `LocalBuildSeparationTest.kt`, `LocalSourceSecurityScanTest.kt` in `app/src/testLocal/java/` (no hidden cloud stubs, no `testCloudPilot` classpath in `testLocalUnitTest`).

---

## 5. DEX Rule Inventory, Required Selftests & Mandatory Second Audit
- **Hybrid `CLOUD_PILOT_DEX_RULES`:** `7` pure-cloud prefixes (`app/pilot/`, `app/session/`, `protocol/auth/`, `protocol/inventory/`, `protocol/pilot/`, `protocol/ws/`, `ui/pilot/`) + `52` exact `$`-aware stems ([L04A_S_DEX_RULE_COVERAGE_REPORT.json](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04a-spec/docs/engineering/L04A_S_DEX_RULE_COVERAGE_REPORT.json)).
- **`LOCAL_LIVE_DEX_RULES`:** `ReceiveOnlyTcpSource`, `LocalLanTrustPolicy`, `LocalDiagnosticSanitizer` (forbidden in `offline` and `pilot`).
- **3-Way `apk_validator.py` & `test_apk_validator.py` Oracles (`TEST-LOCAL-521`):** Exact top-level match (`PilotSessionController`, `PilotUiWorkflow`), `$Companion` & nested (`OkHttpAuthGateway$Companion`, `TokenSaveResult$Failure`), coroutine `$1`, secondary `classes2.dex`, `protocol/{auth,inventory,ws}/` prefix coverage, `TokenStore`/`TokenSaveResult`/`TokenLoadResult`/`TokenClearResult`, newly identified security families (`InstalledApkVerifier`, `EncryptedPayload`, `KeyDeletionResult`, `ConsumeAuthorizationResult`), legitimate shared/similar acceptance (`SecretRedactor`, `DiagnosticLogger`, `LocalMapRepository`, `SyntheticReplayTelemetrySource`, `OfflineAppContainer`), 3-way substitution rejection (line 370 3-way tuple), `INTERNET` & `com.weback.robot.local` enforcement.
- **Mandatory Second Reconciliation Gate:** Before `L04A` `G5`/`G6`, re-audit all source declarations and actual compiled DEX descriptors across built `L04A` `app-debug.apk`, `app-pilot.apk`, and `app-local.apk`.

---

## 6. Policy Transition, `TRANSITION_AUTHORIZATION`, CI & Post-Merge Sync
- **Four Additive Checks (`11 -> 15`):** `local-android-lint`, `local-android-unit-tests`, `local-android-build`, `local-apk-validation` ([t4-transition-proposal.md](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04a-spec/specs/changes/LOC-001/t4-transition-proposal.md#L128-L134)).
- **Retiring Baseline Handling:** Copy `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4` (`11` checks) verbatim into `policies/checks.baseline.json` (replacing `e688b6...`). Do **not** fabricate the future `15`-check `canonical_policy_sha256` before the `L04A` candidate commit exists (`TO_BE_COMPUTED_IN_L04A_PR`).
- **Traceability Promotion:** Atomically promote `AC-506.1` -> `local-apk-validation` and `AC-506.2`, `AC-507.1`, `AC-507.2`, `AC-508.1`, `AC-508.2` -> `local-android-unit-tests` in `specs/changes/LOC-001/traceability.json`, leaving `L04B` ACs `PLANNED`, `L02A`–`L03A` `VERIFIED`, and `TEST-LOCAL-509` / `TEST-LOCAL-523` / physical Android UAT strictly `NOT_RUN`.
- **Two Separate Human Approvals Required (`POL-GATE-01` / `POL-RISK-01`):**
  1. **Authorization to Implement (`G3`):** Dual PO + Lead Maintainer approval to create an isolated `L04A` branch/worktree from `6f67aff9e04faa88a01f83eaf5d960802e14665a` and author the `L04A` candidate commit.
  2. **Authorization to Activate `T4` Transition (`TRANSITION_AUTHORIZATION`):** Issued **only after** the exact `L04A` candidate commit exists, binding `candidate_sha`, `target_base_sha` (`6f67aff9...` or current `main` HEAD), `candidate_tree_sha`, computed `canonical_policy_sha256` (`15`-check `policies/checks.json`), `retired_policies = ["e688b6fef22290281facf91d26f42ae53ff527ca7f6b599a750d24d66873985e", "fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4"]`, `policy_file = "policies/checks.json"`, and all `15` `required_checks`.
- **Verification Agent & CI Safeguards (`transition.py`, `ci.yml`):**
  - Independent Verification Agent must pass `harness-selftests`, JUnit XML `241`/`148+` identity match, multi-DEX `apk_validator.py` selftests, second DEX audit on built APKs, and `evidence.py --require-candidate` (`15` checks).
  - **CRITICAL:** Never assume a `SUCCESS` CI workflow ran `15` checks (`transition.py:271-287` silently falls back to `BASELINE_POLICY_PATH` if `vars.APPROVED_POLICY_SHA256` matches `checks.baseline.json` and `TRANSITION_AUTHORIZATION` is empty/unapplied). Always inspect `Compute CI Verification Context` outputs (`is_transition`, `policy_file`, `expected_policy_sha256`, `expected_required_checks`) and the `15`-check `report.json`.
  - Clean single-parent squash-merge (`parent_shas == [target_base_sha]`, `tree_sha == candidate_tree_sha`), verify post-merge `push` CI on `main`, then immediately sync `vars.APPROVED_POLICY_SHA256` to the landed `15`-check digest and clear `vars.TRANSITION_AUTHORIZATION` before `L04B`.

---

## 7. `L03A` Carry-Forward P2 Findings & Partial-Frame Observation (Strictly Assigned to `L04B`)

All four items remain deferred from `L03A` (PR `#20`) to **`Stage L04B`** (`NOT` classified fixed):

| Item | Canonical Source Location | Observed Behavior & Deferred `L04B` Verification Obligation | Target Oracle |
|---|---|---|---|
| **`G5-P2-1`** | `LocalMapRepository.kt:531-541` | `disconnectAndClearSnapshotLocked` clears `currentSnapshot`, `lastValidMapElapsedMs`, `mapAgeMs`, `mapViewAccepted`, and updates `sessionGeneration` on `BACKGROUNDED` / `CONFIG_CHANGE_RECONNECT_REQUIRED`; live socket teardown `<= 1_000 ms`, background/rotation clearing vs `REMOTE_EOF`/`SESSION_LIMIT_REACHED` map retention must be verified under live TCP. | `TEST-LOCAL-519` |
| **`G5-P2-2`** | `MainActivity.kt:87, 182-194` | `BackHandler` / `MapScreen(..., onNavigateBack = { showLocalMapViewer = false })` toggles visibility without stopping active `LocalMapRepository` sessions on screen exit (`mapUiState` collected at line `87`); `UserStop`/`TargetChange`/`ScreenExit` -> `Idle` (`<= 1_000 ms` close & snapshot wipe) must be wired and verified in `L04B`. | `TEST-LOCAL-519` |
| **`G5-P2-3`** | `LocalMapRepository.kt:277-280, 348-378` | Inline `mapAgeMs` calculation during chunk/aux/trajectory processing (`SystemMonotonicClock` in `L03A`); live `SystemClock.elapsedRealtime()` monotonic deep-sleep clock and inline `STALE_THRESHOLD_MS` (`10_000 ms`) / deadline evaluation across deep sleep must be verified in `L04B`. | `TEST-LOCAL-518` |
| **Partial-Frame Boundary Observation** | `LocalMapRepository.kt:385-404` | `evaluatePartialFrameDeadlineLocked` launches/retains absolute `15_000 ms` `inFrameJob` without resetting `partialFrameStartedElapsedMs` on trickle chunks; boundary behavior across live socket chunks (including chunk boundaries closing one frame and starting trailing partial bytes of the next) must be verified in `L04B`. | `TEST-LOCAL-518` |

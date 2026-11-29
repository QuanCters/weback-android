# Stage L04A (`Task 5`) — Read-Only T4 Readiness Handoff

- **Advisory Governance Mode:** **READ-ONLY HANDOFF ONLY** (Zero L04A implementation, zero Gradle/manifest/source-set/policy/CI edits, and zero `TRANSITION_AUTHORIZATION` activation performed in Stage L03A).
- **Effective Specification:** `LOC-001` revision `1.2.0` plus approved PR #18 (`M05`) amendment (`requirements.md`, `design.md`, `tasks.md`, `validation.md`, `risk-assessment.md`, `t4-transition-proposal.md`, `policies/verification-integrity.md`, `policies/quality-gates.md`).

---

## 1. New Canonical Baseline (`origin/main` Post-PR #20)

- **Canonical `main` HEAD:** `948c0b23a70a73a83bf2d8cb02e88e071618e2d4`
- **Sole Parent (Prior Base):** `f36eece7a19a4d3d1017fd88c29756f534d1e74a`
- **Verified Tree SHA:** `397db62c2a865c25390e3dd4fb6ec3901257502d` (byte-identical to accepted R2 PR #20 candidate `10bba30269a93d87f6a8ef38b57a734449f67c49`)
- **Active Approved Policy (`policies/checks.json`):** `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4` (`11` checks, matching current repository variable `vars.APPROVED_POLICY_SHA256`)
- **Baseline Policy (`policies/checks.baseline.json`):** `e688b6fef22290281facf91d26f42ae53ff527ca7f6b599a750d24d66873985e` (`7` checks)
- **Preserved Reference Branches (Untouched):** rejected `51bdd70d0314a1bdf3a13a670ec5d418fc74879b`, deferred `perf/opt-a-ci-diagnostic-cache` (`00a258d8...`), deferred `perf/opt-b-gradle-harness-tests` (`c1d08046...`), PR #20 branch `origin/feature/loc-001-l03a-map-viewer` (`10bba302...`).

---

## 2. Exact `T4` (`L04A`) Authorization Prerequisites

Before starting `Task 5 / L04A`, ALL prerequisites in `tasks.md`, `design.md` §1.1, and `t4-transition-proposal.md` MUST be satisfied:
1. `Task 4` (`L03A`) merged cleanly on `main` (`948c0b23a70a73a83bf2d8cb02e88e071618e2d4`) with post-merge `main` CI `PASS`.
2. Explicit **dual human Product Owner + Lead Maintainer `T4` review & written authorization** (`Risk Tier T4`).
3. Explicitly approved **Test Migration Inventory** (frozen `45`-file legacy table + separately approved `L04A` handling for `LocalMapActivityNavigationTest` & `LocalAppContainerNonFallbackTest`).
4. Re-verified **complete `$`-aware DEX class-family exclusion inventory** against `948c0b23...` declarations (covering any new symbols added in `L03A` such as `DefaultAppContainer` provider bridges/enums when moved/split).
5. Candidate-bound external `vars.TRANSITION_AUTHORIZATION` prepared by maintainers ONLY after the L04A PR candidate SHA/tree/policy digest are finalized.

---

## 3. Complete Updated Test Inventory (`241` Unit Tests Across `80` Classes / `82` Files) & Frozen `45`-File Migration Rule

Machine-extracted from `app/build/test-results/testDebugUnitTest` & `testPilotUnitTest` ([l03a_g6_final_241_test_inventory.json](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/l03a_g6_final_241_test_inventory.json)):
- **Total Executed Unit Tests (`debug` == `pilot`):** `241` tests (`0` failures, `0` errors, `0` skipped; identical test ID sets across `testDebugUnitTest` and `testPilotUnitTest`):
  1. **Pre-L02A Legacy Baseline (`157` tests across `64` XML classes / `65` `.kt` files incl. `TestDispatcherProvider.kt`):**
     - **Frozen `45`-file `testCloudPilot` inventory (`90` tests, `design.md` §1.1):** Relocates cleanly to `app/src/testCloudPilot/java/` (wired additively via `testDebug.java.srcDir(...)` & `testPilot.java.srcDir(...)` ONLY; `32` gateway/Keystore/session tests unchanged + `13` container/UI-pilot test files adapted solely on container factory/bridge references with 100% assertions preserved; `AppContainerTest` [`3` tests] & `PilotBuildSeparationTest` [`1` test] retain `testLocal` counterparts `LocalAppContainerTest` & `LocalBuildSeparationTest`). Do **NOT** silently expand this frozen `45`-file list.
     - **`20` Common Pure-Offline/Domain Baseline Files (`67` tests):** Remain in shared `app/src/test/java/` (`DomainPurityTest`, `DashboardScreenControlTest`, `DashboardViewModel*Test`, `SimulatorRobotTransportTest`, `DiagnosticLoggerTest`, `SecretRedactorTest`, `ReadOnlyPilotGuardTest`, `PilotAuthorizationGateTest`, pure `domain/` tests, `TestDispatcherProvider.kt`), executing across `testDebugUnitTest`, `testPilotUnitTest`, **and `testLocalUnitTest`**.
  2. **`L02A` + `L02B` Pure-JVM HOSLAM Codec Suites (`60` tests across `9` XML classes / `10` `.kt` files incl. `HoslamTestFixtures.kt` + `app/src/test/resources/hoslam/*`):**
     - `HoslamFramerMagicChecksumTest` (`6`), `HoslamFramerChunkingTest` (`8`), `HoslamFramerEofTest` (`7`), `HoslamFramerNegativeTest` (`5`), `RawHoslamFrameContractTest` (`6`), `HoslamMapLayoutValidationTest` (`9`), `HoslamRawRasterDecoderTest` (`7`), `HoslamAuxAndTrajectoryTest` (`6`), `HoslamPropertyStressTest` (`6`).
     - Remain in shared `app/src/test/{java,resources}/` and MUST compile and pass in `testDebugUnitTest`, `testPilotUnitTest`, AND `testLocalUnitTest` (zero `setSrcDirs` overriding default `src/test/`).
  3. **`L03A` / `R1` / `R2` Offline Replay & Truthfulness Suites (`24` tests across `7` XML classes in `app/local` & `ui/map`):**
     - **Zero-cloud-import common files (`18` tests, ready as-is in `testLocalUnitTest`):**
       - `SyntheticReplayTelemetrySourceTest` (`4`)
       - `LocalDiagnosticLoggerTest` (`2`)
       - `LocalMapRepositoryTest` (`6`, including `R1` `repositoryInvokesInjectedCodecFactoriesPerSessionWithoutTransportFallbackDependencies`)
       - `LocalReplayViewerTest` (`4`)
       - `LocalMapTruthfulnessUiTest` (`5`, including corrected `fixedClockTruthfullyDisplays...` & `R2` `syntheticReplaySourceAndFreshnessStayTruthfulAcrossPausedStaleEofErrorAndClockJump`)
     - **Cloud/pilot-container-importing `L03A`/`R1` files (`2` files / `3` tests — see §4 below!):**
       - `LocalMapActivityNavigationTest` (`2` tests)
       - `LocalAppContainerNonFallbackTest` (`1` test, relocated from `AppContainerTest.kt` under `L03A-R2`)
  4. **Instrumentation (`androidTest`, `testBuildType = "pilot"` pinned):**
     - `PilotDeviceAcceptanceInstrumentationTest` (`2`), `KeystoreHardwareSecurityLevelTest` (`1`) remain in `app/src/androidTest/java/`.

---

## 4. Explicit `L04A` Compatibility Treatment for `LocalMapActivityNavigationTest` & `LocalAppContainerNonFallbackTest`

*(Expands upon [L03A_R1_L04A_TEST_MIGRATION_COMPATIBILITY_NOTE.md](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/L03A_R1_L04A_TEST_MIGRATION_COMPATIBILITY_NOTE.md) to cover `LocalAppContainerNonFallbackTest.kt` added in `L03A-R2`.)*

Because `L04A` relocates `DefaultAppContainer` -> `DefaultPilotContainer` and `AuthGateway` / `DeviceInventoryGateway` / `InventoryFetchResult` / `RealtimeSessionTransport` + `OfflineFixture{AuthGateway,InventoryGateway,RealtimeTransport}` out of `src/main/` into `app/src/cloudPilot/java/`, **BOTH** `LocalMapActivityNavigationTest.kt` (`2` tests) and `LocalAppContainerNonFallbackTest.kt` (`1` test) would fail compilation inside `testLocalUnitTest` if left unmodified in shared `app/src/test/java/`!

In the future `L04A` PR, obtain **explicit PO + Lead Maintainer approval** (do NOT alter the frozen `45`-file table silently) for the following non-weakening adaptation and 1-to-N JUnit XML mapping:

1. **Common Shared Suite Kept in `app/src/test/java/` (Executed across `testDebugUnitTest`, `testPilotUnitTest`, AND `testLocalUnitTest`):**
   - Preserve behavioral Activity non-fallback navigation & container provider/resolution oracles against common `AppContainer` (`VariantAppContainerFactory` / `OfflineAppContainer` test hooks accepting `robotTransportProvider`, `localStreamSourceProvider`, and `dependencyResolutionObserver` over offline/common dependencies):
     - Valid replay + `Activity.recreate()`, zero-map EOF checked before Back navigation, codec error before MAP, codec error after valid MAP, explicit Back / `btn_back_to_simulator` -> post-navigation `btn_clean`, and `app.container.pilotCapabilityBridge == null` (in `local`/`release`) or unauthorized/idle (in `debug`/`pilot`).
     - Container resolution & lazy creation oracle on `OfflineAppContainer` (`ROBOT_TRANSPORT`, `LOCAL_TELEMETRY_SOURCE`, `LOCAL_MAP_REPOSITORY` with `0` fallback invocation deltas).
   - Preserves `AC-501.3` behavioral Activity & container non-fallback coverage inside `testLocalUnitTest` directly (without relying solely on static DEX checks!).
2. **Cloud-Gateway Spy / `DefaultPilotContainer` Portion Approved Explicitly for `src/testCloudPilot/` (`testDebugUnitTest` & `testPilotUnitTest`):**
   - Preserve exact `SpyAuthGateway`, `SpyInventoryGateway`, `SpyRealtimeTransport`, `DefaultPilotContainer`, and `PilotModeState.OfflineDefault` provider/cached-resolution/operation assertions in `app/src/testCloudPilot/java/`.
3. **Explicit `local`-Variant Verification in `src/testLocal/` (`TEST-LOCAL-514`):**
   - `LocalAppContainerTest`, `LocalBuildSeparationTest`, and `LocalSourceSecurityScanTest` assert `pilotCapabilityBridge == null`, singleton/close behavior on `OfflineAppContainer`, zero cloud imports/classes on the `local` compile & runtime classpath, and clean `src/main + src/local` static security scan.

Every one of the `241` baseline + `L02A`–`L03A-R2` JUnit IDs must be verified 1-for-1 (or explicitly mapped under approved `L04A` governance) in `gradle_test_adapter.py` across `testDebugUnitTest`, `testPilotUnitTest`, and `testLocalUnitTest`.

---

## 5. Exact `$`-Aware Multi-DEX Isolation, 3-Way APK Contract & 15-Check Policy Transition (`t4-transition-proposal.md`)

1. **`local` Gradle BuildType (`app/build.gradle.kts`):**
   - `applicationIdSuffix = ".local"` -> `com.weback.robot.local`, `minSdk = 31`, `targetSdk = 35`, `PILOT_INTERNET_CAPABLE = false`, `LOCAL_LAN_CAPABLE = true`, `APP_CONNECTIVITY_MODE = "LOCAL_READ_ONLY"`, `localImplementation` Compose BOM + `ui-test-manifest`, `testBuildType = "pilot"` preserved, `src/local/AndroidManifest.xml` declaring **strictly** `<uses-permission android:name="android.permission.INTERNET" />` (`usesCleartextTraffic = "false"`, `allowBackup = "false"`).
2. **`$`-Aware Class-Family DEX Exclusions (`apk_validator.py`, ALL `*.dex` files):**
   - Matching rule: prefix `/` OR exact/nested `cls == f"{rule};" or cls.startswith(f"{rule}$")`.
   - `local` forbids `PROHIBITED_DEX_PACKAGES + CLOUD_PILOT_DEX_RULES`: `Lcom/weback/robot/app/{pilot,session}/`, `Lcom/weback/robot/protocol/pilot/`, `Lcom/weback/robot/ui/pilot/`, `DefaultPilotContainer`, `PilotAppContainer`, `PilotCapabilityBridgeImpl`, `PilotContainerTestHooks`, `InMemoryMockTokenStore`, `NonPersistentSessionStore`, `AuthGateway` / `OfflineFixtureAuthGateway` / `OkHttpAuthGateway` / `RegionEndpointRouter`, `DeviceInventoryGateway` / `OfflineFixtureInventoryGateway` / `OkHttpDeviceInventoryGateway`, `ConnectionConfig` / `OfflineFixtureRealtimeTransport` / `OkHttpWebSocketTransport` / `RealtimeSessionTransport*`, and cloud security classes (`AuthorizedPilotEndpointTrustPolicy*`, `KeystoreAeadTokenStore`, `AndroidKeystoreAeadCipherProvider`, `EndpointTrustPolicy*`, `ExternalPilotAuthorization*`, `PilotClientFactory`, `PilotActiveCallRegistry`, `PilotSanitizedExporter`, `UriValidator`, etc.). *(Verify `AppContainerDependency` enum entries in `src/main` vs `PilotAppContainer` before L04A freeze!)*
   - `offline` (`app-debug.apk`, `com.weback.robot`, 0 external perms) & `pilot` (`app-pilot.apk`, `com.weback.robot.pilot`, `INTERNET` only) forbid `PROHIBITED_DEX_PACKAGES + LOCAL_LIVE_DEX_RULES` (`ReceiveOnlyTcpSource`, `LocalLanTrustPolicy`, `LocalDiagnosticSanitizer`).
   - Fix line 370 variant-confusion tuple in `apk_validator.py` (`("app-debug.apk", "app-pilot.apk", "app-local.apk")`) + add `test_apk_validator.py` `$`-aware / secondary-`classes2.dex` / 3-way negative selftests.
3. **15-Check Additive `policies/checks.json` & Candidate-Bound `TRANSITION_AUTHORIZATION`:**
   - Preserve all `11` active checks (`fd870ee6...`), add `local-android-lint`, `local-android-unit-tests`, `local-android-build`, and `local-apk-validation` (`15` total), copy retiring `fd870ee6...` into `policies/checks.baseline.json`, promote `LOC-001/traceability.json` `AC-506.1`..`AC-508.2` `verification_check_id` atomically to `local-*` (keep `AC-506.2`..`AC-508.2` `status = "PLANNED"` until `L04B`), and execute under external candidate-bound `TRANSITION_AUTHORIZATION` (`retired_policies = ["e688b6...", "fd870ee6..."]`, `15` required checks, single-parent squash window).
4. **Mandatory Post-Merge CI Variable Sync (Before `L04B` Opens):**
   - Immediately after `L04A` merge push CI passes: synchronize GitHub `vars.APPROVED_POLICY_SHA256` to the newly landed 15-check `canonical_policy_sha256` and clear `vars.TRANSITION_AUTHORIZATION`. Verify `L04B` readiness against 15 checks (hard stop if silent fallback to 11-check `checks.baseline.json` occurs).

---

## 6. Preserved `L04B` Carry-Forward Obligations & Evidence Status Baseline

All four deferred `L04B` items in [L03A_R2_P2_DISPOSITION_REGISTER.json](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/L03A_R2_P2_DISPOSITION_REGISTER.json) remain **`OPEN_DEFERRED_NOT_TECHNICALLY_FIXED`**:
1. `G5-P2-1` (`LocalMapRepository.kt:531-541`) -> `L04B` `LocalLifecycleTeardownTest` (`TEST-LOCAL-519`).
2. `G5-P2-2` (`MainActivity.kt:87, 182-194`) -> `L04B` `LocalLifecycleTeardownTest` (`TEST-LOCAL-519`, both `BackHandler` & `onNavigateBack`, `ScreenExit -> Idle`, `<= 1_000 ms` close).
3. `G5-P2-3` (`LocalMapRepository.kt:277-280, 348-378` live deep-sleep inline `STALE` evaluation) -> `L04B` `LocalTimeoutAndEofTest` (`TEST-LOCAL-518`).
4. `L03A-R1-OBS-PARTIAL-FRAME` (`LocalMapRepository.kt:348-378, 385-404` chunk-boundary `Aux`/`Traj` -> partial frame deadline tracking) -> `L04B` `LocalTimeoutAndEofTest` (`TEST-LOCAL-518`).

**Evidence Tier Status at `L03A` Exit:**
- Owner `TEST-LOCAL-509`: `PASS` (`a38619dd...`) | CI `TEST-LOCAL-509` (no BIN): `NOT_RUN` | `M11b`: verified (`3/3` killed) | `AC-501.3` Anti-Vacuity (`AV-1..AV-4`): verified | `TEST-LOCAL-518`: `PLANNED` | `TEST-LOCAL-519`: `PLANNED` | `TEST-LOCAL-523`: `NOT_RUN` | Physical Android UAT: `NOT_RUN` | Live robot interaction: `NOT_AUTHORIZED`.

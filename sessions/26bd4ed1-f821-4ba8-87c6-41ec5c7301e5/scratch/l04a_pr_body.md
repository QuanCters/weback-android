## [HOLD — DO NOT MERGE] LOC-001 Stage L04A: T4 Variant Separation & 15-Check Policy Transition (`Task 5`)

> [!CAUTION]
> **Explicit No-Merge Hold:** Do **NOT** merge until authoritative remote 15/15 CI passes, formal G5 independent review endorses this candidate, and dual PO + Lead Maintainer G6 merge approval is granted. Immediately after squash-merge push CI passes, synchronize `vars.APPROVED_POLICY_SHA256` to `84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24` and clear `vars.TRANSITION_AUTHORIZATION` prior to starting `L04B`.

### 1. Candidate Identity & Specification Authority
- **Specification:** `LOC-001` revision `1.3.0` (`L04A-S` reconciled), Task 5 (`Stage L04A`), Risk Tier `T4`
- **Branch:** `feature/loc-001-l04a-t4-variant-separation`
- **Target Base (`main`):** `6f67aff9e04faa88a01f83eaf5d960802e14665a` (`tree: 28a074248ac52487a51647f81ad2dfa103f12120`)
- **Candidate Head (`candidate_sha`):** `0a732564935a7828712ce91db5c1f2315c090107` (`parent: e591f466f9efe3f81452348ce945d565c3410e76`)
- **Candidate Tree (`candidate_tree_sha`):** `7f31920ee61f43219b85da753febbe5b6ad2d8b1`

### 2. T4 Protected-File Authorization Scope
Protected changes strictly bounded to the approved Stage `L04A` allowlist:
- `policies/checks.baseline.json` (retiring 11-check policy `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4`)
- `policies/checks.json` (canonical 15-check policy `84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24`)
- `specs/changes/LOC-001/traceability.json`
- `verification/checks/apk_validator.py`
- `verification/selftests/test_apk_validator.py`

Zero edits to `.github/`, `verification/run.py`, `verification/checks/{transition,evidence,spec_validator,gradle_test_adapter,test_adapter}.py`, `docs/`, normative `specs/**/*.md`, `AGENTS.md`, or `gradle/`.

### 3. Source Ownership Reconciliation Summary
- **Shared `src/main/`:** `WeBackApplication.kt`, `MainActivity.kt`, `AppContainer.kt`, `OfflineAppContainer.kt`, `PilotCapabilityBridge.kt` decouple Pilot UI/session/cloud wiring behind nullable `PilotCapabilityBridge?` (`null` in `local`/`release`).
- **`src/cloudPilot/`:** 24 relocated cloud/OkHttp/WS/Keystore/`TokenStore`/pilot UI files plus `core/PilotAppContainer.kt` (`DefaultPilotContainer`, `PilotCapabilityBridgeImpl`, `PilotUiWorkflow`, `InMemoryMockTokenStore`, `NonPersistentSessionStore`), compiled solely into `debug` and `pilot`.
- **Per-Variant Factories & `local` Variant:** `VariantAppContainerFactory.kt` in `{debug,pilot,local,release}`; `app/src/local/AndroidManifest.xml` (`INTERNET` only for `com.weback.robot.local`); `app/src/local/res/values/strings.xml`; `app/build.gradle.kts` (`local` buildType, `localImplementation` Compose BOM/`ui-test-manifest`, pinned `testBuildType = "pilot"`).
- **Zero L04B Code:** `ReceiveOnlyTcpSource`, `LocalLanTrustPolicy`, `LocalDiagnosticSanitizer` remain absent from source and all APK DEX files.

### 4. Test Migration & JUnit XML Identity Preservation
- `testDebugUnitTest`: **`243/243 PASS`** (`241` baseline identities preserved + `2` `OfflineLocalMapActivityNavigationTest` methods; `0` missing/skipped).
- `testPilotUnitTest`: **`243/243 PASS`** (`241` baseline identities preserved + `2` `OfflineLocalMapActivityNavigationTest` methods; `0` missing/skipped).
- `testLocalUnitTest`: **`156/156 PASS`** (`148` eligible baseline identities preserved + `2` `OfflineLocalMapActivityNavigationTest` + `6` `src/testLocal/` methods in `LocalAppContainerTest`, `LocalBuildSeparationTest`, `LocalSourceSecurityScanTest`; `0` missing; `0/93` excluded cloud identities compiled or executed).
- `assembleRelease` & `assemblePilotAndroidTest`: **`BUILD SUCCESSFUL`** (`PilotDeviceAcceptanceInstrumentationTest.kt` adapted to `DefaultPilotContainer`).

### 5. Built APK Multi-DEX Isolation & `PilotUiWorkflow` Reconciliation
- `debug` & `pilot` APKs: `826` `Lcom/weback/robot/` descriptors across `classes2.dex`..`classes11.dex`, `427/427` cloud-only descriptors matched by `CLOUD_PILOT_DEX_RULES` (`0` uncovered), `0` `LOCAL_LIVE_DEX_RULES`, `0` `PROHIBITED_DEX_PACKAGES`.
- `local` & `release` APKs: identical `399` shared project descriptors (`local \ release = []`, `release \ local = []`), `0` `CLOUD_PILOT_DEX_RULES` matches (`0` false positives).
- **`PilotUiWorkflow` Governance:** Enforces `Lcom/weback/robot/core/PilotUiWorkflow` alongside preserved root `Lcom/weback/robot/PilotUiWorkflow` per `design.md:44`, `L04A_S_SOURCE_OWNERSHIP_INVENTORY.json:49,62-63`, `requirements.md:86`, and `t4-transition-proposal.md:117` (second DEX reconciliation complete; no normative amendment required).

### 6. Validator Selftest & Mutation Oracle Evidence
- `harness-selftests`: **`203/203 PASS`** (including `39/39` in `test_apk_validator.py`, with 3x3 `test_three_way_standalone_filename_substitution_matrix` across `/tmp/app-debug.apk`, `/tmp/app-pilot.apk`, `/tmp/app-local.apk`).
- Isolated single-fault mutation verification: `CONTROL_UNMUTATED` (`39/39` OK) and **`9/9` single-fault mutants killed**, including removal of `app-local.apk` (Mutant 3), `app-pilot.apk`, and `app-debug.apk` from `validate_apk_path_for_policy` plus DEX `$`-awareness, secondary DEX scan, `protocol/auth/`, `TokenStore`, and `LOCAL_LIVE_DEX_RULES` mutations.

### 7. Policy Transition, Human Authorization & Authoritative Local Verification
- **Policy Transition (`11 -> 15` checks):** `policies/checks.baseline.json` (`fd870ee6...`) preserves all 11 baseline checks; `policies/checks.json` (`84b500ca...`) preserves all 11 verbatim and appends `local-android-lint`, `local-android-unit-tests`, `local-android-build`, and `local-apk-validation`; historical 7-check digest (`e688b6fe...`) and 11-check digest (`fd870ee6...`) explicitly listed in `retired_policies`.
- **Human External V2 Authorization Provenance:** PO + Lead Maintainer approved candidate-bound V2 `TRANSITION_AUTHORIZATION` (`sha256: d57d1335a35a1a9bd07ac93264ac8939a68e49f7888e272e2d4b226a76594963`) replacing rejected V1 (`e06e279d...`); `vars.APPROVED_POLICY_SHA256` preserved at `fd870ee6...`.
- **Local Authoritative Candidate Run (`l04a-t-local-transition-15`):** `lane=candidate`, `is_transition=True`, **`15/15 PASS`**, `evidence.py --require-candidate` **`PASSED`** (`report.json` `sha256: d2d8d8baf242cbdd4d8356fae8b2107820847ea62eb0a66cea24d892c9903340`).

### 8. Minor Finding Dispositions (`APPROVED_FOR_TRANSITION_PROPOSAL`, Pre-Auth Review `3ea170ec`)
1. `MIN-L04A-01` (`traceability.json:203-204`): `AC-506.1` `VERIFIED` qualified with `[local candidate verified; CI G4 TRANSITION_AUTHORIZATION pending]`, preserving `AC-509.1` and L04B ACs `PLANNED`.
2. `MIN-L04A-02` (`app/build.gradle.kts:116`): Shared `implementation(libs.okhttp)` matches `t4-transition-proposal.md` §2.2; zero project cloud callers or DEX hits in `local`/`release`.
3. `MIN-L04A-03` (`t4-transition-proposal.md:94`): Frozen planning snapshot vs relocated `Lcom/weback/robot/core/PilotUiWorkflow`; closed in built-APK second DEX reconciliation and `apk_validator.py:75-76`.

### 9. Deferred Obligations (Preserved Untouched Beyond `L04A`)
- **Four deferred `L04B` obligations (`AC-506.2..AC-508.2`, `PLANNED`):** `ReceiveOnlyTcpSource` (0 outbound writes), `LocalLanTrustPolicy` (canonical RFC1918 + `9999`), normative `L04B` FSM + 15s/1000ms deadlines (`TEST-LOCAL-518`, `TEST-LOCAL-519`), and construction-time `LocalDiagnosticSanitizer` / bounded memory. *(Plus three `L04B` P2 / partial-frame obligations.)*
- `AC-509.1` transition completion (`PLANNED` until remote CI + merge + post-merge `APPROVED_POLICY_SHA256` sync); `TEST-LOCAL-509` owner `PASS`; private-capture `NOT_RUN`; `TEST-LOCAL-523` physical HIL `NOT_RUN`.

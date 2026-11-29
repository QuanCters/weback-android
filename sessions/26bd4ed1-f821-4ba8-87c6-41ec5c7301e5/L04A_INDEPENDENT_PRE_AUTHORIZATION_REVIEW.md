# Independent Read-Only Pre-Authorization Technical Review: LOC-001 Stage L04A

- **Reviewer Session:** `3ea170ec-07b8-4439-9cb7-4eae3944e2a6` (Read-Only `research` subagent)
- **Verdict:** `APPROVED_FOR_TRANSITION_PROPOSAL`
- **Worktree:** `/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04a` (clean `git status`)
- **Base (`origin/main`):** `6f67aff9e04faa88a01f83eaf5d960802e14665a` (tree `28a074248ac52487a51647f81ad2dfa103f12120`)
- **Candidate `HEAD`:** `0a732564935a7828712ce91db5c1f2315c090107` (tree `7f31920ee61f43219b85da753febbe5b6ad2d8b1`, parent `e591f466f9efe3f81452348ce945d565c3410e76`)
- **Policy SHA-256 (`policies/checks.json`):** `84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24`
- **Baseline Policy SHA-256 (`policies/checks.baseline.json`):** `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4`

---

## 1. Composition Root & Variant Isolation
- **Decoupled shared root (`app/src/main/`):**
  - `WeBackApplication.kt:13` delegates container construction to `VariantAppContainerFactory.create(applicationContext)`.
  - `AppContainer.kt:22-32` retains `AppContainerDependency` and exposes variant-neutral `robotTransport`, `dispatcherProvider`, `clock`, `diagnosticLogger`, `localMapRepository`, and `pilotCapabilityBridge: PilotCapabilityBridge? = null`.
  - `OfflineAppContainer.kt:18-81` sets `override val pilotCapabilityBridge: PilotCapabilityBridge? = null` (`:31`), preserves R1 lazy provider/resolution seams (`:26-28`), and has zero concrete cloud/OkHttp/WS/Keystore/`TokenStore` references.
  - `PilotCapabilityBridge.kt:10-24` and `MainActivity.kt:46-52,102-126` isolate Pilot resume deadlines and readiness UI behind `app.container.pilotCapabilityBridge`; when `null`, `MainActivity` renders `WeBackTheme` + `renderWorkspace(null, "", null, false)` with zero cloud/OkHttp/WS/Keystore/`TokenStore`/pilot UI references.
- **Per-variant wiring & source sets:**
  - `app/src/{debug,pilot}/.../VariantAppContainerFactory.kt:5-7` instantiate `DefaultPilotContainer(context = context)`.
  - `app/src/{local,release}/.../VariantAppContainerFactory.kt:5-7` instantiate `OfflineAppContainer(context = context)`.
  - `app/src/cloudPilot/` contains 24 clean (`R100`) relocated files plus `PilotAppContainer.kt` (`1-1044`).
  - `app/build.gradle.kts` adds `LOCAL_LAN_CAPABLE = false` to `defaultConfig` (`:24`), creates `local` build type (`:46-53`, `applicationIdSuffix = ".local"`, `matchingFallbacks += listOf("debug")`, `PILOT_INTERNET_CAPABLE = false`, `LOCAL_LAN_CAPABLE = true`, `APP_CONNECTIVITY_MODE = "LOCAL_READ_ONLY"`), preserves `testBuildType = "pilot"` (`:57`), wires additive `src/cloudPilot/java` / `src/testCloudPilot/java` solely to `debug`/`pilot` (`:59-64`, zero `setSrcDirs`), and adds Compose BOM + `ui-test-manifest` via `localImplementation` (`:134-135`).
- **Manifests, strings, `androidTest`, zero premature L04B:**
  - `app/src/local/AndroidManifest.xml:5` declares solely `<uses-permission android:name="android.permission.INTERNET" />`.
  - `app/src/local/res/values/strings.xml:3` sets `WeBack Robot Local Map (Read-Only)`.
  - `app/src/main/AndroidManifest.xml`, `app/src/pilot/AndroidManifest.xml`, and `app/src/main/res/xml/network_security_config.xml` are untouched.
  - `PilotDeviceAcceptanceInstrumentationTest.kt` adapts only container/accessor references (`DefaultPilotContainer` / `PilotAppContainer`) with intact assertions.
  - Built APK DEX & source scans confirm zero L04B classes (`ReceiveOnlyTcpSource`, `LocalLanTrustPolicy`, `LocalDiagnosticSanitizer`) in any variant (`debug`: 13,786 classes; `pilot`: 13,786 classes; `local`: 13,359 classes; `release`: 13,358 classes; `pilot - local = 427` descriptors all matched by `CLOUD_PILOT_DEX_RULES`; `local - pilot = []`; `local` and `release` contain 399 `Lcom/weback/` classes with `0` cloud rule hits and `0` false positives).

## 2. Governance of `Lcom/weback/robot/core/PilotUiWorkflow`
- **Permitted without a separate normative spec amendment:**
  - `specs/changes/LOC-001/design.md:37,44` and `specs/changes/LOC-001/tasks.md:69` explicitly place `PilotUiWorkflow` inside `app/src/cloudPilot/java/com/weback/robot/core/PilotAppContainer.kt` (`PilotCapabilityBridgeImpl`), relocating it from `MainActivity.kt` (`com.weback.robot`) into package `com.weback.robot.core` (`PilotAppContainer.kt:705-708`).
  - `docs/engineering/L04A_S_SOURCE_OWNERSHIP_INVENTORY.json:49,63` explicitly identifies `MainActivity_PilotUiWorkflow` with `proposed_destination`: `app/src/cloudPilot/java/com/weback/robot/core/PilotAppContainer.kt (inside PilotCapabilityBridgeImpl)` and `matching_rule_or_prefix`: `"Lcom/weback/robot/PilotUiWorkflow (plus target cloudPilot prefix/stem)"`.
  - `specs/changes/LOC-001/t4-transition-proposal.md:117` and `specs/changes/LOC-001/requirements.md:86` (`AC-509.1`) designate the `948c0b2` inventory as planning evidence and require a second DEX reconciliation on built `L04A` APKs before `G5`/`G6`.
  - `verification/checks/apk_validator.py:75-76` retains `"Lcom/weback/robot/PilotUiWorkflow"` and adds `"Lcom/weback/robot/core/PilotUiWorkflow"`, both tested in `verification/selftests/test_apk_validator.py:791-792`.

## 3. Protected Boundary & Policy Transition Integrity
- **Protected boundary diff (`6f67aff9..0a732564`):**
  - `git diff --name-only 6f67aff9..0a732564 -- .github verification docs specs AGENTS.md gradle policies` returns exclusively 5 authorized paths per `specs/changes/LOC-001/tasks.md:66-78`:
    1. `policies/checks.baseline.json`
    2. `policies/checks.json`
    3. `specs/changes/LOC-001/traceability.json`
    4. `verification/checks/apk_validator.py`
    5. `verification/selftests/test_apk_validator.py`
  - Zero edits to `.github/`, `verification/run.py`, `transition.py`, `evidence.py`, `spec_validator.py`, `gradle_test_adapter.py`, `test_adapter.py`, `docs/`, `specs/**/*.md`, `AGENTS.md`, or `gradle/`.
- **Exact policy delta:**
  - `policies/checks.baseline.json` (`fd870ee6...`, 11 checks) is byte-for-byte identical to `6f67aff9:policies/checks.json`.
  - `policies/checks.json` (`84b500ca...`, 15 checks) preserves all 11 baseline checks identically and appends solely `local-android-lint`, `local-android-unit-tests`, `local-android-build`, and `local-apk-validation`.

## 4. Test, Validator Oracle & Artifact Integrity
- **Validator & selftest oracles:**
  - `verification/selftests/test_apk_validator.py:710-745` (`test_three_way_standalone_filename_substitution_matrix`) tests all `3 x 3` `(offline, pilot, local) x (/tmp/app-debug.apk, /tmp/app-pilot.apk, /tmp/app-local.apk)` cases, verifying pass on exact match and `"artifact substitution rejected"` + `expected_path` on all 6 mismatches.
  - `L04A_VALIDATOR_NEGATIVE_ORACLE_EVIDENCE.json` verifies `9/9` single-fault mutant kills (`mutants_run: 9`, `mutants_killed: 9`, `all_expectations_met: true`), including `M3_DROP_APP_LOCAL_FROM_FILENAME_GUARD`, `M3B_DROP_APP_PILOT_FROM_FILENAME_GUARD`, and `M3C_DROP_APP_DEBUG_FROM_FILENAME_GUARD` killed by `test_three_way_standalone_filename_substitution_matrix`.
  - Independent read-only checks executed cleanly (`git status` empty afterward):
    - `python3 -B -m unittest discover -s verification/selftests`: **203/203 passed, 0 failures, 0 errors, 0 skipped** (including **39/39** in `test_apk_validator.py`).
    - `spec_validator.validate_all_change_specs` + markdown link check across 89 `.md` files: **0 errors**.
    - `evidence.verify_evidence_report` on `artifacts/verification/l04a-final-baseline-11/report.json` (`require_candidate=True`, `fd870ee6...`, `0a732564...`): `ok=True, errs=[]` (`11/11 PASS`; `android-unit-tests` 243/243, `pilot-android-unit-tests` 243/243, `harness-selftests` 203/203).
    - `evidence.verify_evidence_report` on `artifacts/verification/l04a-final-proposed-15-diag/report.json` (`require_candidate=False`, `84b500ca...`, `0a732564...`): `ok=True, errs=[]` (`15/15 PASS`, diagnostic `lane="fast"`; `local-android-unit-tests` 156/156, `local-android-build` PASS [all `app/` tasks `UP-TO-DATE` from `e591f46` with identical `app/` tree at `0a73256`], `local-apk-validation` PASS).
- **Android test suites & JUnit XML identity mapping:**
  - `OfflineLocalMapActivityNavigationTest.kt:160-413` (`src/test/`, 2 tests) exercises `OfflineAppContainer` (`pilotCapabilityBridge == null`, `btn_open_pilot_readiness` absent, `Activity.recreate()`, zero-map EOF, errors before/after MAP, and constructor reflection verifying zero cloud gateway/token seams).
  - `LocalAppContainerTest.kt:24-153`, `LocalBuildSeparationTest.kt:31-139`, `LocalSourceSecurityScanTest.kt:20-120` (`src/testLocal/`, 6 tests total) independently assert R1 provider ordering, variant BuildConfig/applicationId/INTERNET-only manifest, reflection/classloader absence of relocated `cloudPilot`/`testCloudPilot`/deferred `L04B` classes, and main/local static security/isolation scan.
  - All modified tests in `src/testCloudPilot/` contain only `DefaultPilotContainer`/`PilotAppContainer` type/cast adaptations with zero weakened assertions (`EndpointTrustAndRedirectTest.kt:92-129` expands its security token scan to include `src/cloudPilot/java`).
  - JUnit XML identities match reconciled targets with 0 missing/skipped: `debug` = 243, `pilot` = 243 (`241` + `2` `OfflineLocalMapActivityNavigationTest`), `local` = 156 (`148` eligible + `2` `OfflineLocalMapActivityNavigationTest` + `6` `testLocal`).
- **`traceability.json` accuracy:**
  - `AC-506.1` (`:193-204`) is promoted to `"verification_check_id": "local-apk-validation"` with `"status": "VERIFIED"`, `evidence_ref` qualified by `[local candidate verified; CI G4 TRANSITION_AUTHORIZATION pending]`.
  - `AC-506.2..AC-508.2` (`:207-288`, `L04B`) are promoted to `local-android-unit-tests` and remain `"status": "PLANNED"`.
  - `AC-509.1` (`:297-308`, `L04A` CI/policy/post-merge variable sync) remains `"status": "PLANNED"`; `AC-510.2..AC-510.3` remain `"NOT_RUN"`.

---

## Findings Classification

- **Critical:** None.
- **Important:** None.
- **Minor (3 non-blocking observations):**
  1. **`specs/changes/LOC-001/traceability.json:203-204` (`AC-506.1` pre-authorization status):** `AC-506.1` is marked `"status": "VERIFIED"` before live CI execution under `TRANSITION_AUTHORIZATION`, although transparently qualified in `evidence_ref` with `[local candidate verified; CI G4 TRANSITION_AUTHORIZATION pending]` (matching `L02A`/`L02B`/`L03A` candidate-prep precedent) while `AC-509.1` and `L04B` (`AC-506.2..AC-508.2`) remain `"PLANNED"`.
  2. **`app/build.gradle.kts:116` (shared third-party `implementation(libs.okhttp)`):** Leaving `implementation(libs.okhttp)` unchanged matches `specs/changes/LOC-001/t4-transition-proposal.md` §2.2, meaning unused third-party `Lokhttp3/` (319 classes) and `Lokio/` (107 classes) library classes still package into `app-local.apk` and `app-release-unsigned.apk` with zero project-owned callers/cloud classes and zero `CLOUD_PILOT_DEX_RULES` hits.
  3. **`specs/changes/LOC-001/t4-transition-proposal.md:94` (frozen planning snapshot stem):** Lists `Lcom/weback/robot/PilotUiWorkflow` without `Lcom/weback/robot/core/PilotUiWorkflow`; `.md` files are frozen under `L04A` Allowed Paths (`tasks.md:66-79`), and `t4-transition-proposal.md:117` / `AC-509.1` delegate final stem completeness to the built-APK DEX reconciliation (`apk_validator.py:75-76`).

---

## Verdict & Handoff

**`APPROVED_FOR_TRANSITION_PROPOSAL`** — Candidate `0a732564935a7828712ce91db5c1f2315c090107` satisfies all L04A composition-root, variant-isolation, protected-boundary, policy-delta, DEX/selftest/mutation-oracle, and baseline/proposed verification requirements with zero Critical or Important blockers.

Required downstream governance actions outside the candidate diff:
1. Obtain dual Product Owner + Lead Maintainer approval and external `TRANSITION_AUTHORIZATION` (`G4`).
2. Confirm full CI candidate PASS under 15-check `policies/checks.json` (`84b500ca...`) before merge (`G5`/`G6`).
3. Post-merge before `L04B`: synchronize `vars.APPROVED_POLICY_SHA256` to `84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24` and clear `vars.TRANSITION_AUTHORIZATION`.

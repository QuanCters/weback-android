# LOC-001 Stage `L04A` (`Task 5`) `G3`/`T4` Preflight & Authorization Record

- **Stage / Task:** `Stage L04A` — `LOC-001` rev `1.3.0` `Task 5` (Governed `T4` Variant Separation, Verification & Policy Transition Preparation)
- **Risk Tier:** **`T4 (Critical Risk)`** per [policies/risk-tiers.md](file:///home/quan/workspace/project/weback-android/policies/risk-tiers.md) (`POL-RISK-01`)
- **Dual Human Authorization:** Product Owner + Lead Maintainer approved `LOC-001` rev `1.3.0`, reconciled `L04A-S` inventories, `Gate G3` / `T4` `Task 5` implementation, narrowly scoped protected-file preparation, and proposed `15`-check verification; **external `TRANSITION_AUTHORIZATION`, merge, and `G6` remain strictly unauthorized and unexecuted.**
- **Independent Verification Agent `G3` Acceptance:** **`ACCEPT_G3_AND_PHASE_B_PLAN`** (`22dc36fd-2a36-4dba-9f38-de91ee0599ec`, `2026-11-28T11:10:38Z`)

---

## 1. Canonical Baseline & Provenance Identity (Verified Read-Only Prior to Implementation)

| Artifact / Field | Verified Canonical Value |
|---|---|
| Repository | `/home/quan/workspace/project/weback-android` |
| Canonical `origin/main` SHA | `6f67aff9e04faa88a01f83eaf5d960802e14665a` (PR `#21` squash-merge of `LOC-001` rev `1.3.0`) |
| Canonical `origin/main` Tree | `28a074248ac52487a51647f81ad2dfa103f12120` |
| Previous Canonical Implementation SHA | `948c0b23a70a73a83bf2d8cb02e88e071618e2d4` (`PR #20`, `L03A`) |
| Accepted Post-Merge CI Run | `46128346023` attempt `2`, job `140928697120` (`conclusion = success`) |
| Accepted Post-Merge Report SHA-256 | `5e7bddb96f01ea5e5c82e837e763db8f04a3f954603194ab7d614e798a7107f7` (`11/11` `PASS`, `195/195`, `241/241`, `241/241`) |
| Historical Pre-Merge `attempt 1` Failure | Preserved in provenance (`Pre-warm Gradle Dependencies` Maven HTTP `IOException` at `MavenArtifactFetcher.java:129`) |
| `L04A-S-G6` Manifest Raw / Canonical SHA-256 | `fcaa33b3b303b29969f78ab889a8f68611bb48b524b90479c1851dc54a822280` / `4b52628e24ce4f70721852ddef98612c5413fca7c7678ed456c9355fdacf1bc1` |
| Active Policy (`policies/checks.json`, `11` checks) | `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4` |
| Historical Baseline (`policies/checks.baseline.json`, `7` checks) | `e688b6fef22290281facf91d26f42ae53ff527ca7f6b599a750d24d66873985e` |
| GitHub Actions `vars.APPROVED_POLICY_SHA256` | `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4` |
| GitHub Actions `vars.TRANSITION_AUTHORIZATION` | Unset (empty) |
| Host System Python (`PATH="/usr/bin:$PATH"`) | `/usr/bin/python3` — `Python 3.12.3`, `PyYAML 6.0.3` |
| Isolated Target Worktree / Branch | `.worktrees/loc-001-l04a` / `feature/loc-001-l04a-t4-variant-separation` |

---

## 2. Governance Contract & Non-Conflict Determination

Per independent Verification Agent audit of `verification/checks/transition.py`, `verification/checks/evidence.py`, `verification/run.py`, `verification/checks/spec_validator.py`, and `.github/workflows/ci.yml`:
- **No conflict:** `validate_transition_authorization()` (`transition.py:110–185`) binds exact `candidate_sha`, `target_base_sha`, `candidate_tree_sha`, `canonical_policy_sha256`, and `required_checks`, which structurally requires authoring and locally verifying the immutable candidate commit prior to human PO + Lead Maintainer approval of `TRANSITION_AUTHORIZATION`.
- **Execution boundary:** During this stage, `vars.APPROVED_POLICY_SHA256` and `vars.TRANSITION_AUTHORIZATION` remain untouched. Local `11`-check baseline runs (`APPROVED_POLICY_SHA256=fd870ee6...`) + `15`-check `--lane fast --config policies/checks.json` diagnostic runs + independent pre-authorization review establish technical readiness only and are never misrepresented as authorized `G4` transition acceptance. No remote PR CI run is triggered prior to human `TRANSITION_AUTHORIZATION` review.

---

## 3. Baseline Protected-Asset Digests & Authorized `Task 5` Scope

### 3.1 Pre-Change Protected & Governance Blobs (`origin/main` `6f67aff9...`)
- `policies/checks.json`: `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4` *(authorized to update: `11 -> 15` checks)*
- `policies/checks.baseline.json`: `e688b6fef22290281facf91d26f42ae53ff527ca7f6b599a750d24d66873985e` *(authorized to update: exact copy of retiring `fd870ee6...`)*
- `verification/checks/apk_validator.py`: `ada34d5d3de80663322d196e2908bd10cc14438bcba30b2650f7c546a6db7237` *(authorized to extend: symmetric 3-way policy + `$`-aware multi-DEX rules)*
- `verification/selftests/test_apk_validator.py`: *(baseline blob preserved in pre-change audit; authorized to extend with positive/negative/substitution/mutation selftests)*
- **Protected Assets Strictly Unmodified in `L04A`:** `policies/risk-tiers.md` (`19480f37...`), `policies/quality-gates.md` (`47e21391...`), `policies/verification-integrity.md` (`fb21fe7b...`), `verification/run.py` (`4587209c...`), `verification/checks/transition.py` (`0746e297...`), `verification/checks/evidence.py` (`11a956e2...`), `verification/checks/spec_validator.py` (`b7414949...`), `verification/checks/gradle_test_adapter.py` (`88e70e67...`), `.github/workflows/ci.yml` (`3b759572...`).

### 3.2 Exact `Task 5` Allowed-Path Inventory ([tasks.md](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04a-spec/specs/changes/LOC-001/tasks.md#L66-L79))
1. `app/build.gradle.kts` (`local` buildType, `localImplementation` Compose BOM + `ui-test-manifest`, additive `src/cloudPilot/java` & `src/testCloudPilot/java` on `debug`/`pilot`, zero `setSrcDirs`, pinned `testBuildType = "pilot"`).
2. `app/src/main/java/com/weback/robot/{WeBackApplication.kt, MainActivity.kt, core/AppContainer.kt, core/PilotCapabilityBridge.kt, core/OfflineAppContainer.kt}`.
3. `app/src/cloudPilot/java/com/weback/robot/...` (`24` relocated files + `core/PilotAppContainer.kt`).
4. `app/src/{debug,pilot,release,local}/java/com/weback/robot/core/VariantAppContainerFactory.kt`.
5. `app/src/local/AndroidManifest.xml` (`INTERNET` only), `app/src/local/res/values/strings.xml` (`app_name`).
6. `app/src/test/java/`: relocate exact `45` legacy + `2` `L03A` cloud-dependent files (`93` tests) to `app/src/testCloudPilot/java/`, preserve `35` files (`148` tests + `2` helpers) + `app/src/test/resources/hoslam/`, and add `ui/map/OfflineLocalMapActivityNavigationTest.kt` (`2` tests).
7. `app/src/testCloudPilot/java/...`: `32` relocated untouched (scanning `src/main` + `src/cloudPilot` in `EndpointTrustAndRedirectTest`) + `13` legacy container/UI-pilot + `2` `L03A` container adaptations.
8. `app/src/androidTest/java/com/weback/robot/pilot/PilotDeviceAcceptanceInstrumentationTest.kt` (container adaptation only; `assemblePilotAndroidTest`).
9. `app/src/testLocal/java/com/weback/robot/...` (`LocalAppContainerTest`, `LocalBuildSeparationTest`, `LocalSourceSecurityScanTest`).
10. `verification/checks/apk_validator.py`, `verification/selftests/test_apk_validator.py`.
11. `policies/checks.json`, `policies/checks.baseline.json`, `specs/changes/LOC-001/traceability.json` (`AC-506.1..508.2` check-ID promotion; `AC-506.2..508.2` & `AC-509.1` kept `PLANNED`, `AC-510.2..510.3` kept `NOT_RUN`; `M05`/`M05-GUARD`/`M11b`/`TEST-LOCAL-509`/`L04B` preserved).

---

## 4. Phase B Verification-First Executable Contract

1. **`OfflineLocalMapActivityNavigationTest.kt` (`app/src/test/java/`):** Exercises `OfflineAppContainer` + `SpyRobotTransport` in `debug`, `pilot`, AND `local` across all 4 scenarios (`valid_mixed.bin` + `recreate()`, zero-map EOF before Back, codec error before MAP, codec error after MAP), verifies explicit navigation only, zero `simulator` fallback, `btn_open_pilot_readiness` absence when `pilotCapabilityBridge == null`, and constructor-seam anti-vacuity (`>= 3` Kotlin function seams on `OfflineAppContainer` with zero cloud gateway/transport seams).
2. **`LocalAppContainerTest.kt`, `LocalBuildSeparationTest.kt`, `LocalSourceSecurityScanTest.kt` (`app/src/testLocal/java/`):** Prove `pilotCapabilityBridge == null`, lazy R1 providers & cached singleton/close semantics, `com.weback.robot.local` / `LOCAL_READ_ONLY` / `LOCAL_LAN_CAPABLE = true` / `PILOT_INTERNET_CAPABLE = false`, `ClassNotFoundException` across all `cloudPilot` & `testCloudPilot` classes, zero hidden cloud stubs or SSL/Keystore/legacy violations in `src/main` + `src/local`, and `INTERNET`-only local manifest.
3. **JUnit XML Identity Preservation:** `testDebugUnitTest` (`>= 243`: `241` + `2`), `testPilotUnitTest` (`>= 243`: `241` + `2`), `testLocalUnitTest` (`148` + `2` + `testLocal/` suites), plus `assemblePilotAndroidTest` compilation (`3` `androidTest` methods).
4. **3-Way `$`-Aware `apk_validator.py` & Selftest Negative Oracles + Single-Fault Check-Removal Verification (`TEST-LOCAL-521`):** Enforces symmetric `offline`, `pilot`, `local` rules across all `*.dex` files (`7` prefixes + `52` stems + `3` `LOCAL_LIVE_DEX_RULES`) and line 370 3-way substitution rejection.
5. **Mandatory Second Source/DEX Reconciliation & `assembleRelease` Build:** Re-audits actual compiled `app-debug.apk`, `app-pilot.apk`, `app-local.apk` descriptors and verifies `assembleRelease` excludes `src/cloudPilot/` and `src/local/`.

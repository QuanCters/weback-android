# Stage L04A-S-G6 Inventory Acceptance Record (`LOC-001` rev `1.3.0`)

- **Stage:** `L04A-S-G6` — Controlled Specification Merge & Inventory Acceptance
- **Change ID:** `LOC-001` (`Revision 1.3.0`)
- **Accepted Candidate SHA / Tree:** `14b5dd0693d550bfaf3478a22851aa79ff42d76b` / `28a074248ac52487a51647f81ad2dfa103f12120`
- **Merged Canonical `main` SHA / Tree:** `6f67aff9e04faa88a01f83eaf5d960802e14665a` / `28a074248ac52487a51647f81ad2dfa103f12120` (PR `#21`, sole parent `948c0b23a70a73a83bf2d8cb02e88e071618e2d4`)
- **Governance Approvals:** Product Owner + Lead Maintainer specification acceptance (`L04A-S-G6`); Independent Reviewer endorsement (`b7857569-60bd-4cf0-af75-d121321acaab`, `PASS — FINAL_ENDORSEMENT_FOR_PR_21_SQUASH_MERGE`).
- **Scope Boundary:** Accepts specification & planning inventories **only**. Does **not** authorize `L04A` implementation, `T4` policy activation, or `TRANSITION_AUTHORIZATION`.

---

## 1. Accepted Test Migration Inventory (`948c0b2` Baseline)

Authoritative machine-readable records:
- [L04A_S_TEST_MIGRATION_INVENTORY.json](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04a-spec/docs/engineering/L04A_S_TEST_MIGRATION_INVENTORY.json)
- [L04A_S_JUNIT_IDENTITY_MAPPING.json](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04a-spec/docs/engineering/L04A_S_JUNIT_IDENTITY_MAPPING.json)

| Category | Source Files | Test Classes | Helper Files | JUnit XML Files | Executed Tests | Future `L04A` Destination & Disposition |
|---|---:|---:|---:|---:|---:|---|
| Legacy Common (`184175a`) | `20` | `19` | `1` (`TestDispatcherProvider.kt`) | `19` | `67` | Retained in shared `app/src/test/java/` (`debug`, `pilot`, `local`) |
| Legacy Cloud/Pilot (`184175a`) | `45` | `45` | `0` | `45` | `90` | Preserved historical inventory; relocated to `app/src/testCloudPilot/java/` (`debug`, `pilot`) |
| New `L02A`–`L03A` Cloud-Independent | `15` | `14` | `1` (`HoslamTestFixtures.kt`) | `14` | `81` | Retained in shared `app/src/test/java/` (`debug`, `pilot`, `local`) |
| New `L03A` Cloud-Dependent Delta | `2` | `2` | `0` | `2` | `3` | `LocalAppContainerNonFallbackTest.kt` (`1`) & `LocalMapActivityNavigationTest.kt` (`2`) relocated/adapted to `app/src/testCloudPilot/java/` (`DefaultPilotContainer`); paired with local/offline equivalents |
| **Total `948c0b2` Unit Tests (`debug` & `pilot`)** | **`82`** | **`80`** | **`2`** | **`80`** | **`241`** | **100% (`241/241`) JUnit `classname#name` identities preserved in `testDebugUnitTest` & `testPilotUnitTest`** |
| **Eligible Existing Cloud-Independent (`local`)** | **`35`** | **`33`** | **`2`** | **`33`** | **`148`** | **`67 + 81 = 148` existing tests inherited by `testLocalUnitTest` (plus new `L04A` equivalents/suites)** |
| Pilot Instrumentation (`src/androidTest/`) | `2` | `2` | `0` | N/A | `3` (`@Test`) | Retained in `app/src/androidTest/java/` (`testBuildType = "pilot"`); `PilotDeviceAcceptanceInstrumentationTest.kt` (`2`) adapted to `DefaultPilotContainer`; `KeystoreHardwareSecurityLevelTest.kt` (`1`) unchanged |

### Accepted `L04A` Local Non-Fallback & Isolation Behavioral Contract
1. `OfflineLocalMapActivityNavigationTest.kt` (`2` tests) in shared `app/src/test/java/` (`debug`, `pilot`, `local`) exercising `OfflineAppContainer` + `SpyRobotTransport`: valid synthetic replay + `Activity.recreate()`, zero-map clean `EOF`, codec error before first `MAP`, codec error after valid `MAP`, explicit navigation only, zero automatic simulator fallback, truthful labels, and constructor-seam anti-vacuity.
2. `LocalAppContainerTest.kt` in `app/src/testLocal/java/` exercising `OfflineAppContainer` lazy R1 provider/resolution seams, cached singletons, initial simulator state, `close()`, `pilotCapabilityBridge == null`, and structural absence of cloud properties/providers.
3. `LocalBuildSeparationTest.kt` and `LocalSourceSecurityScanTest.kt` in `app/src/testLocal/java/`.
4. Strict invariants: **zero** hidden cloud stubs in `src/main/` or `src/local/`, **zero** `src/testCloudPilot/` classpath in `testLocalUnitTest`, and exact 1-to-1 JUnit identity verification via `verification/checks/gradle_test_adapter.py`.

---

## 2. Accepted Source Ownership & DEX Class-Family Inventory

Authoritative machine-readable records:
- [L04A_S_SOURCE_OWNERSHIP_INVENTORY.json](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04a-spec/docs/engineering/L04A_S_SOURCE_OWNERSHIP_INVENTORY.json)
- [L04A_S_DEX_CLASS_FAMILY_INVENTORY.json](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04a-spec/docs/engineering/L04A_S_DEX_CLASS_FAMILY_INVENTORY.json)
- [L04A_S_DEX_RULE_COVERAGE_REPORT.json](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04a-spec/docs/engineering/L04A_S_DEX_RULE_COVERAGE_REPORT.json)

### Verified Canonical Baseline APK Metrics (`948c0b2` — Planning Evidence Only)
- **`app-debug.apk`:** SHA-256 `06a15a95d99884958f8e639bdbc3248f02526a106d60f43bd574e06dc6791b1e`, `12` `.dex` files, `810` `Lcom/weback/robot/` descriptors, `201` unique stems.
- **`app-pilot.apk`:** SHA-256 `91f732d762f009cbc0eea2222d2538a66541a432f266990e1cf62261e7907043`, `12` `.dex` files, `810` `Lcom/weback/robot/` descriptors, `201` unique stems.
- **Stem Breakdown:** `80` cloud-owned stems, `121` shared/generated stems (`21` stems reconciled against `L01F2` explicit list: `20` omitted auxiliary/result/workflow types + `DefaultAppContainer`).
- **Accepted Reconciled Ownership Decisions:**
  - `security/TokenStore.kt` (`TokenStore`, `TokenSaveResult`, `TokenLoadResult`, `TokenClearResult`) relocates to `app/src/cloudPilot/java/com/weback/robot/security/TokenStore.kt` (`0` offline/local references).
  - `PilotUiWorkflow` relocates out of `MainActivity.kt` into `app/src/cloudPilot/` behind `PilotCapabilityBridge?`.
  - `AppContainerDependency` remains in shared `app/src/main/java/com/weback/robot/core/AppContainer.kt` (`0` cloud imports), and `OfflineAppContainer` exposes R1 provider/resolution seams (`robotTransportProvider`, `localStreamSourceProvider`, `dependencyResolutionObserver`).
  - `core/BootSessionTimeProvider.kt` remains in shared `app/src/main/java/com/weback/robot/core/`.
- **Accepted Hybrid `CLOUD_PILOT_DEX_RULES` Coverage on `948c0b2` APKs:**
  - `7` pure-cloud package prefixes (`app/pilot/`, `app/session/`, `protocol/auth/`, `protocol/inventory/`, `protocol/pilot/`, `protocol/ws/`, `ui/pilot/`) + `52` exact `$`-aware class-family stems for mixed `core/`, `security/`, and root `PilotUiWorkflow`.
  - **`398/398`** cloud descriptors matched (`0` uncovered cloud descriptors, `0` false positives across `412` shared/generated descriptors).
  - **Mandatory Limitation Notice:** These results characterize the `948c0b2` baseline APKs only, **not** the future `L04A` `app-local.apk`. A **mandatory second source-ownership and DEX reconciliation** against actual built `L04A` `app-debug.apk`, `app-pilot.apk`, and `app-local.apk` is required prior to `L04A` `G5`/`G6`.

# Stage L04A Exact JUnit XML Identity Preservation Audit

- **Evaluated Candidate Commit:** `0a732564935a7828712ce91db5c1f2315c090107`
- **Canonical Inventory Reference:** `docs/engineering/L04A_S_JUNIT_IDENTITY_MAPPING.json` (`241` canonical unit test identities; `148` eligible common identities unchanged in `local`; `93` cloud/mapped identities excluded from `testLocalUnitTest`; `3` `androidTest` identities in `PilotDeviceAcceptanceInstrumentationTest.kt`)
- **Fresh Verification Sources:** `l04a-final-baseline-11` (`debug`, `pilot`) and `l04a-final-proposed-15-diag` (`debug`, `pilot`, `local`), audited directly from `app/build/test-results/test{Debug,Pilot,Local}UnitTest/TEST-*.xml` via `scratch/final_l04a_audit.json`.

## 1. Variant Execution Totals

| Suite Task | XML Files | Executed Tests | Passed | Failures | Errors | Skipped | Missing Baseline Identities |
| :--- | ---: | ---: | ---: | :---: | :---: | :---: | :---: |
| `testDebugUnitTest` | 81 | **243** | 243 | 0 | 0 | 0 | **0 / 241** |
| `testPilotUnitTest` | 81 | **243** | 243 | 0 | 0 | 0 | **0 / 241** |
| `testLocalUnitTest` | 37 | **156** | 156 | 0 | 0 | 0 | **0 / 148** |
| `assemblePilotAndroidTest` | — | compiled (`app-pilot-androidTest.apk`) | — | — | — | — | `PilotDeviceAcceptanceInstrumentationTest.kt` adapted to `DefaultPilotContainer` |

## 2. Exact Additive Test Identities Verified

1. **Additive in `debug` and `pilot` (`241 -> 243`, +2):**
   - `com.weback.robot.ui.map.OfflineLocalMapActivityNavigationTest#ac501_3_offlineContainerExposesNonFallbackProviderSeamsWithoutCloudCapabilities`
   - `com.weback.robot.ui.map.OfflineLocalMapActivityNavigationTest#offlineReplaySurvivesRecreateAndExplicitNavigationHasZeroFallbackOnEmptyAndErrorStreams`

2. **Additive in `local` (`148 -> 156`, +8):**
   - `com.weback.robot.core.LocalAppContainerTest#testInitialSimulatorTransportStateAndCloseStopsActiveJobs`
   - `com.weback.robot.core.LocalAppContainerTest#testLazyR1ProviderResolutionOrderAndStructuralAbsenceOfCloudMembers`
   - `com.weback.robot.core.LocalAppContainerTest#testOfflineContainerInstantiationSingletonScopingAndNullPilotBridge`
   - `com.weback.robot.core.LocalBuildSeparationTest#testCloudPilotClassesAndCloudTestSuitesAbsentFromLocalClasspath`
   - `com.weback.robot.core.LocalBuildSeparationTest#testLocalVariantIdentityManifestPermissionsAndCompositionRoot`
   - `com.weback.robot.security.LocalSourceSecurityScanTest#testMainAndLocalSourcesEnforceSecurityPrivacyAndCloudIsolation`
   - `com.weback.robot.ui.map.OfflineLocalMapActivityNavigationTest#ac501_3_offlineContainerExposesNonFallbackProviderSeamsWithoutCloudCapabilities`
   - `com.weback.robot.ui.map.OfflineLocalMapActivityNavigationTest#offlineReplaySurvivesRecreateAndExplicitNavigationHasZeroFallbackOnEmptyAndErrorStreams`

3. **Strict Exclusion Audit in `local`:**
   - `excluded_present_in_local = []` (`0 / 93` cloud/cloud-mapped baseline tests compiled or executed under `testLocalUnitTest`).

4. **Verification Harness Selftests (`harness-selftests`):**
   - `203 / 203` passed (`0` failures, `0` errors, `0` skipped), including `39 / 39` in `verification/selftests/test_apk_validator.py` (with new 3x3 `test_three_way_standalone_filename_substitution_matrix`).

# Stage L04B G3 Preflight & Stage-Aware Test Evolution Record

- **Change ID:** `LOC-001` (`Revision 1.3.0`, `Task 6` / `L04B`, Risk Tier `T4`)
- **Sole Execution Owner:** `a44e3eda-2eea-4e0d-bb7d-b0d43958765e`
- **Independent Verification Agent (G3 Gate):** `9c9cc951-cb07-43d9-8e79-a56274e81e1f` — Verdict **`G3_ACCEPTED`**
- **Canonical Anchor (`origin/main`):** `d52d685de768cf187d7156a925e825f17ea91111` (Tree `7f31920ee61f43219b85da753febbe5b6ad2d8b1`, Sole Parent `6f67aff9e04faa88a01f83eaf5d960802e14665a`)
- **Active Policy (`policies/checks.json`, 15 checks):** `84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24`
- **Repository Variables:** `APPROVED_POLICY_SHA256 = 84b500ca...`, `TRANSITION_AUTHORIZATION = <unset>`
- **Accepted Baseline CI:** Run `46149476856` Attempt `2` (Job `140995636982`, `is_transition=false`, `policy_file=policies/checks.json`, `15/15 PASS`)
- **L04A-G6 Final Manifest SHA-256:** `f91c71d40f464c20b2a8ab3854c98d2893f4d8606075444ee3b5c5fefffa7b96`

---

## 1. Exact Approved L04B Allowed-Path Inventory (`tasks.md` lines 86–93)

| Path | Action | Scope / Governance Notes |
|---|---|---|
| `app/src/local/java/com/weback/robot/protocol/local/ReceiveOnlyTcpSource.kt` | Create | `ReceiveOnlyTcpSource` + nested `VariantStreamSource` (`...ReceiveOnlyTcpSource$*` covered by `LOCAL_LIVE_DEX_RULES`; zero top-level classes/facades). |
| `app/src/local/java/com/weback/robot/security/LocalLanTrustPolicy.kt` | Create | `LocalLanTrustPolicy` + nested result/endpoint types (`...LocalLanTrustPolicy$*` covered by `LOCAL_LIVE_DEX_RULES`). |
| `app/src/local/java/com/weback/robot/security/LocalDiagnosticSanitizer.kt` | Create | `LocalDiagnosticSanitizer` (`...LocalDiagnosticSanitizer$*` covered by `LOCAL_LIVE_DEX_RULES`). |
| `app/src/local/java/com/weback/robot/core/VariantAppContainerFactory.kt` | Modify | Wires `SystemClock.elapsedRealtime()` monotonic clock and `localStreamSourceProvider` into `OfflineAppContainer` without altering `OfflineAppContainer.kt` or `AppContainer.kt`. |
| `app/src/main/java/com/weback/robot/app/local/` | Modify / Create | `LocalMapModels.kt`, `LocalMapRepository.kt`, `LocalDiagnosticLogger.kt`, plus clean abstract `LocalLiveLanCapability.kt` interface (zero `java.net.*` or `src/local/` references). |
| `app/src/main/java/com/weback/robot/ui/map/` | Modify | `MapViewModel.kt`, `MapScreen.kt` (live LAN input/consent/disclosures, `G5-P2-2` inner `BackHandler` + `onNavigateBack` `ScreenExit`, `ON_RESUME` clock refresh). |
| `app/src/testLocal/java/com/weback/robot/` | Modify / Create | Stage-aware evolution of `LocalBuildSeparationTest.kt` and `LocalSourceSecurityScanTest.kt`; new `LocalLanTrustPolicyTest.kt`, `ReceiveOnlyTcpBoundaryTest.kt`, `LocalPrivacyRedactionTest.kt`, `LocalTimeoutAndEofTest.kt`, `LocalLifecycleTeardownTest.kt`, `LocalBackpressureBoundsTest.kt`. |
| `specs/changes/LOC-001/traceability.json` | Modify | Governed `AC-506.1` `evidence_ref` + `AC-509.1` L04A closure (`MIN-L04A-01`) and verified `AC-506.2`..`AC-508.2` updates upon passing L04B evidence; `TEST-LOCAL-509`/`523`/UAT preserved. |

**Confirmed Untouched Exclusions:** `SecretRedactor.kt`, `SecretRedactorTest.kt`, `MainActivity.kt`, `HoslamStreamFramer.kt`, `HoslamFrameDecoder.kt`, `OfflineAppContainer.kt`, `AppContainer.kt`, `LocalTelemetryStreamSource.kt`, `app/src/main/res/values/strings.xml`, `app/src/local/res/values/strings.xml`, `app/build.gradle.kts`, `AndroidManifest.xml`, `src/cloudPilot/`, `src/{debug,pilot,release}/`, `app/src/test/`, `app/src/testCloudPilot/`, `app/src/testLocal/.../LocalAppContainerTest.kt`, `policies/`, `verification/`, `.github/`.

---

## 2. Section 5 Stage-Aware Test Evolution Mapping

| File & JUnit Method Identity | L04A Baseline Assertion | L04B Evolved Assertion & Negative Controls | Normative Justification |
|---|---|---|---|
| `LocalBuildSeparationTest.kt` (`testLocalVariantIdentityManifestPermissionsAndCompositionRoot`, `testCloudPilotClassesAndCloudTestSuitesAbsentFromLocalClasspath`) | Asserted `ReceiveOnlyTcpSource`, `LocalLanTrustPolicy`, `LocalDiagnosticSanitizer` absent from `local` classpath alongside 46 `cloudPilot`/`testCloudPilot` classes. | Preserves both JUnit method names verbatim and all 46 `cloudPilot`/`testCloudPilot` absence checks, `com.weback.robot.local`, `INTERNET`-only manifest, `OfflineAppContainer`, and `pilotCapabilityBridge == null`; moves the 3 live-LAN classes into **positive presence assertions** in `local` (`Class.forName(...)` succeeds), while `apk_validator.py` (`LOCAL_LIVE_DEX_RULES`) + `build.gradle.kts` enforce exclusion from `debug`/`pilot`/`release`. | Approved under Prompt §5 (`L04A` deferred `L04B` classes are now delivered in `src/local/` per `LOC-001` `AC-506.2`, `TEST-LOCAL-514`). |
| `LocalSourceSecurityScanTest.kt` (`testMainAndLocalSourcesEnforceSecurityPrivacyAndCloudIsolation`) | Prohibited `ReceiveOnlyTcpSource`, `LocalLanTrustPolicy`, `LocalDiagnosticSanitizer`, `java.net.Socket`, `java.net.ServerSocket`, `java.net.InetAddress` across both `src/main/java` and `src/local/java`. | Preserves method name verbatim; keeps ALL socket/live-LAN tokens strictly forbidden in `src/main/java` (and `src/{debug,pilot,release}/java`); keeps `ServerSocket`, `DatagramSocket`, `MulticastSocket`, `URLConnection`, `HttpURLConnection`, `okhttp3`, `InetAddress.getByName`/`getAllByName`, `getOutputStream`, `Socket()`, `Socket(String`, and all `cloudPilot` tokens strictly forbidden in `src/local/java`; allowlists `Socket(Proxy.NO_PROXY)` / `InetAddress.getByAddress` / live-LAN class references **only** in the exact approved `src/local/java` files (`ReceiveOnlyTcpSource.kt`, `LocalLanTrustPolicy.kt`, `LocalDiagnosticSanitizer.kt`, `VariantAppContainerFactory.kt` wiring only with zero `java.net.*`), plus dedicated negative-control tests proving unauthorized file/API tokens fail the scan. | Approved under Prompt §5 (`AC-506.2`, `AC-507.1`, `AC-507.2`, `POL-INT-01` §3.2). |

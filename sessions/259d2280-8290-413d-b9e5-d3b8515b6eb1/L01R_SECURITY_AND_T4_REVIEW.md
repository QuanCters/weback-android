# Stage L01R — Security, Trust Boundary & T4 Transition Review

- **Target Documents:** `specs/changes/LOC-001/requirements.md` (`REQ-LOCAL-506`..`510`), `design.md` (§1, §3, §4), `risk-assessment.md`, `t4-transition-proposal.md`, `tasks.md` (`Task 5`..`Task 8`)
- **Verified Codebase Baseline (`184175a`):** `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `app/src/pilot/AndroidManifest.xml`, `app/src/main/res/xml/network_security_config.xml`, `app/src/main/java/com/weback/robot/core/AppContainer.kt`, `MainActivity.kt`, `security/AuthorizedPilotEndpointTrustPolicy.kt`, `security/SecretRedactor.kt`, `verification/checks/apk_validator.py`, `verification/checks/transition.py`, `policies/checks.json`

---

## 1. Security & Trust-Boundary Verification Matrix

| Security Invariant | Codebase State (`184175a`) & `LOC-001` Assessment | Status / Finding |
|---|---|---|
| **Offline APK (`com.weback.robot`) zero permissions** | `app/src/main/AndroidManifest.xml` has zero permissions, `usesCleartextTraffic="false"`, `allowBackup="false"`, `networkSecurityConfig="@xml/network_security_config"` (`cleartextTrafficPermitted="false"`). Untouched in L01; preserved in `L04A`. | **VERIFIED** |
| **Cloud Pilot (`com.weback.robot.pilot`) preservation** | `AuthorizedPilotEndpointTrustPolicy`, `PilotClientFactory` (`Proxy.NO_PROXY`, `:443`, `IpAddressPolicy` RFC1918 block), `ExternalPilotAuthorizationLoader`, `KeystoreAeadTokenStore` intact and untouched. | **VERIFIED** |
| **Variant isolation (`local` vs `pilot` vs `offline`)** | `DefaultAppContainer.kt` (lines 140-351) and `MainActivity.kt` (lines 63-78) in `src/main/` unconditionally access `pilotSessionController` and instantiate `PilotClientFactory`, `OkHttpAuthGateway`, `OkHttpDeviceInventoryGateway`, `OkHttpWebSocketTransport`, and `KeystoreAeadTokenStore`. `isMinifyEnabled = false` keeps all classes in `app-local.apk` DEX. Contradicts `AC-506.2` & `t4-transition-proposal.md` §3.5. | **`FIND-L01R-03` (`P1`)** |
| **Receive-only boundary (zero command writes)** | `LocalTelemetryStreamSource` / `ReceiveOnlyTcpSource` expose zero `sendCommand`, zero `OutputStream` writes, zero probes/heartbeats, and `TEST-LOCAL-516` asserts `0` bytes received by fake TCP peer. | **VERIFIED** |
| **Explicit endpoint & `LocalLanTrustPolicy`** | Canonical dotted-decimal RFC1918 IPv4 + port `9999`, zero DNS (`InetAddress.getByAddress`), post-connect peer check, zero scanning/redirects/cloud fallback. **Defects:** unresolved `.0`/`.255` `?` in `design.md` line 107 and missing `Socket(Proxy.NO_PROXY)` in `design.md` line 111. | **`FIND-L01R-05` (`P1`)** |
| **Untrusted LAN & non-auth checksum** | Additive checksum explicitly documented as corruption detection only (never authentication); explicit unauthenticated/unencrypted UI banner required; `2 MiB` / `1024x1024` caps enforced pre-allocation; zero `Inflater` decompression bombs. | **VERIFIED** |
| **Lifecycle, teardown & resource exhaustion** | Single socket, `<= 1` latest + `<= 1` in-flight frame, `5s`/`30s`/`10s`/`15s`/`180s` budgets, manual reconnect only. **Defects:** missing `Stale -> Error` FSM edge, unquantified `"promptly"` close, and missing background (`ON_STOP` `!isChangingConfigurations` / `ProcessLifecycleOwner`) vs rotation (`Activity.recreate()`) distinction. | **`FIND-L01R-05` (`P1`)** |
| **Household privacy & log redaction** | Ephemeral memory only, zero auto-export, synthetic fixtures only in Git. **Defect:** `SecretRedactor.kt` has zero IPv4 redaction patterns and is omitted from `Task 6` `Allowed Paths`, risking IPv4 leaks in `DiagnosticLogger` / exception logs. | **`FIND-L01R-06` (`P1`)** |

---

## 2. `L04A` T4 Transition Proposal Audit (`t4-transition-proposal.md`)

1. **Governance Compliance (`transition.py`, `evidence.py`, `POL-INT-01`):**
   - `L04A` correctly avoids touching `policies/` or `verification/` during `L01`–`L03`, keeps `policies/checks.json` SHA `fd870ee6...` untouched, preserves all `11` baseline/pilot required checks, refuses to fabricate future `canonical_policy_sha256` (`TO_BE_COMPUTED_IN_L04A_PR`), and requires `TRANSITION_AUTHORIZATION` + dual PO & Lead Maintainer approval.
2. **Blocking Defects in `L04A` Design (`FIND-L01R-04`, `P1`):**
   - **Missing `localImplementation` `ui-test-manifest`:** `app/build.gradle.kts` lines 114-117 add `compose-bom` and `ui-test-manifest` to `debugImplementation` and `pilotImplementation`; `t4-transition-proposal.md` omits `localImplementation`, which breaks `createComposeRule()` Robolectric tests under `testLocalUnitTest` (`local-android-unit-tests`).
   - **Incomplete `apk_validator.py` cross-variant substitution hardening:** `verification/checks/apk_validator.py` line 370 hardcodes `("app-debug.apk", "app-pilot.apk")` and lines 31/38 only list the opposite of the 2 existing policies. `t4-transition-proposal.md` must explicitly mandate updating `"offline"`, `"pilot"`, and line 370 to reject `"local"` / `"app-local.apk"`.
   - **Tentative `testBuildType` and `checks.baseline.json` update:** `t4-transition-proposal.md` line 27 leaves `testBuildType = "pilot"` open, and line 81 makes updating `policies/checks.baseline.json` from `e688b6fe...` (7 checks) to `fd870ee6...` (11 checks) conditional (`if matching FCT-004B pattern`). Both must be explicit requirements in `L04A` so pre-transition fallback in `transition.py` lines 271-287 cannot fall back to the 7-check policy.
3. **Traceability Check-ID Binding (`FIND-L01R-06`, `P1`):**
   - `traceability.json` maps `AC-506.1`..`AC-508.2` `verification_check_id` to `apk-validation`/`pilot-apk-validation`/`android-unit-tests` with custom field `target_t4_check_id`, which `spec_validator.py` ignores. Before `AC-506.1`..`508.2` can ever transition out of `PLANNED` in `L04A`/`L04B`, `traceability.json` must bind `verification_check_id` directly to `local-apk-validation` and `local-android-unit-tests`.

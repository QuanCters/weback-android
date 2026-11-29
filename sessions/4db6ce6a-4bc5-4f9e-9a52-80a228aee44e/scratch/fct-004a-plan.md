# FCT-004A Bounded Offline Pilot Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans and superpowers:test-driven-development. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Implement the offline-testable bounded read-only pilot layer (`FCT-004A`) covering Tasks 1–4 (`SEC-401`..`SEC-406`) while keeping `INTERNET` permission disabled, production trust disabled, and the FCT-002 simulator isolated as default.

**Architecture:** Pure-Kotlin pilot domain (`domain/pilot`) defines the immutable authorization contract, gate, and structural command guard; `security` enforces exact endpoint/path/origin trust, quarantined dynamic origins, IPv4/IPv6 special-use CIDR & destination isolation, and sanitized export; `protocol/pilot` & `app/pilot` enforce capability-restricted HTTP/WS boundaries, cumulative budgets, and 9-step non-blocking Emergency Disconnect; `ui/pilot` & `core` expose the opt-in `PilotReadinessSheet` with `FLAG_SECURE` and `CharArray` cleanup.

**Tech Stack:** Kotlin 2.1.21, Coroutines 1.9.0, OkHttp 4.12.0 + MockWebServer, kotlinx.serialization 1.7.3, Jetpack Compose Material 3, JUnit4 + Robolectric.

**Spec:** `specs/changes/FCT-004/` (`proposal.md`, `requirements.md`, `design.md`, `risk-assessment.md`, `validation.md`, `tasks.md`, `traceability.json`)

## Global Constraints
- `minSdk = 31`, `compileSdk = 35`, `targetSdk = 35`, `applicationId = "com.weback.robot"`, `versionName = "0.1.0-alpha"`.
- Zero changes to `AndroidManifest.xml`, `app/build.gradle.kts`, `policies/`, `verification/`, or `.github/workflows/`.
- `com.weback.robot.domain` MUST have zero `android.`, `androidx.`, `kotlinx.`, `okhttp3.` tokens (`DomainPurityTest`).
- `app/src/main/java` MUST NOT contain `setDefaultSSLSocketFactory`, `SSLContext.setDefault`, `EncryptedSharedPreferences`, `MasterKey`, `FirebaseAnalytics`, `com.yugong`, `X509TrustManager`, `HostnameVerifier`, `SecretKeySpec`, or `getSharedPreferences` (`EndpointTrustAndRedirectTest`).
- Preserve all 100 existing Android tests (`R.string.app_version`, `DashboardScreenControlTest`, `AppContainerTest`, `T4SecurityRemediationRegressionTest`) and 186 Python selftests.
- Zero live cloud requests, zero real DNS lookups, zero real credentials, zero MD5 fallback, zero CAPTCHA automation.

## Review Focus
1. **IPv4-mapped IPv6 bypass (`::ffff:127.0.0.1`, `::ffff:10.0.0.1`, `::ffff:169.254.169.254`, `::ffff:100.64.0.1`):** Java `InetAddress.getByAddress` can hold 16-byte mapped IPv6 or unwrap to `Inet4Address`; `IpAddressPolicy` must explicitly inspect raw byte arrays and unwrap `::ffff:0:0/96` before applying IPv4 CIDR checks.
2. **Cumulative WS reconnect counter reset on `onOpen`:** Existing `OkHttpWebSocketTransport` resets `reconnectAttempt = 0` inside `onOpen`. Pilot mode must enforce a cumulative cap of 3 reconnect attempts across the *entire* pilot session without resetting on successful reconnect.
3. **Emergency Disconnect blocked by slow disk I/O:** Calling `TokenStore.clear()` synchronously before closing network sockets or revoking authorization would stall revocation; Emergency Disconnect must revoke gate/network admission, cancel active HTTP calls, cancel jobs, and close WS *before* awaiting `TokenStore.clear()`.
4. **Quarantined dynamic origin token leak:** When `api_url`/`wss_url` is unpinned/unconfirmed, `SessionCoordinator` must NOT enter `SessionState.Authenticated`, `TokenStore` must NOT save, and zero `"token"`/`"region"` headers may be forwarded to the unconfirmed origin.
5. **Credential buffer lifecycle leaks on Compose cancel/error/exit:** `CharArray` must be wiped not only on submit `finally`, but also on cancel, error, and `DisposableEffect.onDispose`, while `FLAG_SECURE` is restored when leaving credential entry.

---

### Task 1: Pure Kotlin Pilot Models, Authorization Gate & Read-Only Guard (`domain/pilot`)
**Files:**
- Create: `app/src/main/java/com/weback/robot/domain/pilot/PilotModels.kt`
- Create: `app/src/main/java/com/weback/robot/domain/pilot/PilotAuthorizationGate.kt`
- Create: `app/src/main/java/com/weback/robot/domain/pilot/ReadOnlyPilotGuard.kt`
- Test: `app/src/test/java/com/weback/robot/domain/pilot/PilotAuthorizationGateTest.kt`
- Test: `app/src/test/java/com/weback/robot/domain/pilot/ReadOnlyPilotGuardTest.kt`

**Interfaces:**
- `PilotRequestBudgets`, `PilotEndpointConfig`, `PilotAccountScope`, `PilotTargetDevice`, `PilotExternalApproval`, `ExpectedCandidateIdentity`, `PilotAuthorizationContext`
- `PilotOperation` (`LOGIN`, `USER_THING_LIST_GET`, `WS_TELEMETRY_OBSERVE`)
- `PilotModeState` (`OfflineDefault`, `AuthorizedReady`, `AwaitingOriginConfirmation`, `Observing`, `Aborted`)
- `PilotAbortReason`, `PilotEmergencyDisconnectResult`, `ReadOnlyTelemetrySnapshot`
- `PilotAuthorizationGate.activate(context, expectedIdentity, nowElapsedMs)`, `revoke(reason)`, `authorizeOperation(op, nowElapsedMs)`
- `ReadOnlyPilotGuard.guardLiveCommand(command)` -> `CommandResult.Rejected` + triggers abort callback

- [ ] **Step 1:** Write failing RED tests in `PilotAuthorizationGateTest.kt` and `ReadOnlyPilotGuardTest.kt`.
- [ ] **Step 2:** Run `./gradlew testDebugUnitTest --tests "com.weback.robot.domain.pilot.*"` to confirm compile/RED failure.
- [ ] **Step 3:** Implement `PilotModels.kt`, `PilotAuthorizationGate.kt`, `ReadOnlyPilotGuard.kt`.
- [ ] **Step 4:** Run tests + `DomainPurityTest` and verify GREEN.

---

### Task 2: Endpoint Trust Policy, IPv4/IPv6 Address Isolation & Sanitized Exporter (`security`)
**Files:**
- Create: `app/src/main/java/com/weback/robot/security/AuthorizedPilotEndpointTrustPolicy.kt`
- Create: `app/src/main/java/com/weback/robot/security/PilotSanitizedExporter.kt`
- Test: `app/src/test/java/com/weback/robot/security/AuthorizedPilotEndpointTrustPolicyTest.kt`
- Test: `app/src/test/java/com/weback/robot/security/PilotIpAddressIsolationTest.kt`
- Test: `app/src/test/java/com/weback/robot/security/PilotTlsHygieneTest.kt`
- Test: `app/src/test/java/com/weback/robot/security/PilotSanitizedExporterTest.kt`

**Interfaces:**
- `IpAddressPolicy.isGloballyRoutableUnicast(address: InetAddress): Boolean` + `validateAll(addresses: List<InetAddress>): Boolean`
- `OriginProvenanceRecord` / `OriginProvenanceVerifier`
- `AuthorizedPilotEndpointTrustPolicy`: `authorizeAuthEndpoint(url)`, `authorize(url)`, `validateResolvedAddresses(host, addresses)`, `validateSocketDestination(address)`, `evaluateDynamicOrigins(apiUrl, wssUrl, context)`
- `PilotClientFactory.buildPilotOkHttpClient(trustPolicy, dns, activeCallRegistry, onDestinationRejected)` (`15_000ms` callTimeout, `retryOnConnectionFailure(false)`, `followRedirects(false)`, `followSslRedirects(false)`, `Proxy.NO_PROXY`, `EventListener` destination check)
- `PilotSanitizedExporter.exportReport(...)`

- [ ] **Step 1:** Write failing RED tests for `AuthorizedPilotEndpointTrustPolicy`, `IpAddressPolicy` (all IPv4/IPv6 special-use ranges with injected DNS), TLS/redirect/retry/timeout hygiene, and `PilotSanitizedExporter`.
- [ ] **Step 2:** Run tests to confirm RED failure.
- [ ] **Step 3:** Implement `AuthorizedPilotEndpointTrustPolicy.kt` and `PilotSanitizedExporter.kt` (making sure zero forbidden tokens from `EndpointTrustAndRedirectTest` appear in `src/main/java`).
- [ ] **Step 4:** Run new tests + `EndpointTrustAndRedirectTest` and verify GREEN.

---

### Task 3: Capability-Restricted Pilot Transport Boundary & `PilotSessionController` (`protocol/pilot`, `app/pilot`)
**Files:**
- Create: `app/src/main/java/com/weback/robot/protocol/pilot/PilotReadOnlyTransportBoundary.kt`
- Create: `app/src/main/java/com/weback/robot/app/pilot/PilotSessionController.kt`
- Test: `app/src/test/java/com/weback/robot/protocol/pilot/PilotStructuralBoundaryTest.kt`
- Test: `app/src/test/java/com/weback/robot/app/pilot/PilotProtocolProbeTest.kt`
- Test: `app/src/test/java/com/weback/robot/app/pilot/PilotInventoryCapabilityTest.kt`
- Test: `app/src/test/java/com/weback/robot/app/pilot/PilotWebSocketBoundsTest.kt`
- Test: `app/src/test/java/com/weback/robot/app/pilot/PilotBudgetEnforcementTest.kt`
- Test: `app/src/test/java/com/weback/robot/app/pilot/PilotKillSwitchTest.kt`
- Test: `app/src/test/java/com/weback/robot/app/pilot/PilotEmergencyCancellationTest.kt`

**Interfaces:**
- `PilotHttpOperationGuard.validateOutboundHttpPayload(expectedOpt: String, rawJson: String): Boolean`
- `PilotReadOnlyWebSocketTransport(delegate: OkHttpWebSocketTransport, onUnexpectedOutboundAttempt: () -> Unit)` — implements `RealtimeSessionTransport` without exposing outbound app messaging; `sendOutbound` & `sendBinaryOutbound` return `false`, invoke `onUnexpectedOutboundAttempt()`, and never call `delegate.sendOutbound`.
- `PilotSessionController`: `activatePilot(...)`, `submitCredentials(...)`, `confirmQuarantinedOrigins(...)`, `refreshReadOnlyInventory()`, `connectReadOnlyTelemetry(thingName)`, `emergencyDisconnectAndWipe(reason)`, `exportSanitizedReport()`.

- [ ] **Step 1:** Write failing RED tests for structural HTTP/WS boundaries (`MockWebServer` capture), protocol probes (CAPTCHA, UTF-8 mismatch, no MD5, no refresh), inventory/capability (`LaserSlam` + target `thingName`), cumulative WS reconnect budget (no reset on `onOpen`), monotonic deadline expiry, and 9-step non-blocking Emergency Disconnect cancellation across all phases.
- [ ] **Step 2:** Run tests to confirm RED failure.
- [ ] **Step 3:** Implement `PilotReadOnlyTransportBoundary.kt` and `PilotSessionController.kt`.
- [ ] **Step 4:** Run all Task 1–3 tests and verify GREEN.

---

### Task 4: Opt-In Pilot UI (`PilotReadinessSheet`) & `AppContainer` Integration (`ui/pilot`, `core`)
**Files:**
- Create: `app/src/main/java/com/weback/robot/ui/pilot/PilotReadinessSheet.kt`
- Modify: `app/src/main/java/com/weback/robot/core/AppContainer.kt`
- Modify: `app/src/main/java/com/weback/robot/ui/screens/DashboardScreen.kt` (optional opt-in sheet entry button while keeping `DashboardScreen(uiState, onIntent)` default behavior & tags 100% preserved)
- Modify: `app/src/main/java/com/weback/robot/MainActivity.kt`
- Test: `app/src/test/java/com/weback/robot/ui/pilot/PilotSignInSheetTest.kt`
- Test: `app/src/test/java/com/weback/robot/ui/pilot/PilotDeviceIdentityCardTest.kt`

- [ ] **Step 1:** Write failing RED Robolectric Compose tests for `PilotReadinessSheet` (`FLAG_SECURE`, `CharArray` wipe on submit/cancel/error/dispose, auth summary, endpoint review, read-only device card, observation timer, Emergency Disconnect, offline/mock labels, and `DefaultAppContainer` default `OfflineDefault` isolation).
- [ ] **Step 2:** Run tests to confirm RED failure.
- [ ] **Step 3:** Implement `PilotReadinessSheet.kt` and wire `AppContainer.kt` + `DashboardScreen.kt` / `MainActivity.kt` cleanly without breaking any FCT-002 signatures or UI tests.
- [ ] **Step 4:** Run full verification suite (`verification/run.py --lane candidate`), inspect `traceability.json` update if needed (wait: check if `FCT-004/traceability.json` should stay `PLANNED` or update offline ACs to `VERIFIED` — let's check!), and request independent code/security review!

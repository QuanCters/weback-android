# FCT-004C Technical Design — Controlled Authentication & Single-Inventory Pilot

- **Change ID:** `FCT-004C`
- **Milestone:** `FCT-004C`
- **Document ID:** `SPEC-DSGN-FCT004C`
- **Risk Tier:** `T4 (Critical Risk — Live Network Admission & Credential Entry)`
- **Provenance & Governance:** [proposal.md](proposal.md) | [requirements.md](requirements.md) | [specs/constitution.md](../../constitution.md)

---

## 1. Architecture & Calibrated State Machine (`SEC-462`, `SEC-463`)

```mermaid
stateDiagram-v2
    [*] --> OFFLINE_DEFAULT
    OFFLINE_DEFAULT --> LIVE_AUTH_REVIEW: Explicit Entry (Pilot Build Only)
    LIVE_AUTH_REVIEW --> AUTHORIZED_READY: External Approval Context Validated
    LIVE_AUTH_REVIEW --> OFFLINE_DEFAULT: User Cancels / Rejected
    AUTHORIZED_READY --> AUTHENTICATING: Single Login Dispatched (Ticket Consumed)
    AUTHENTICATING --> INVENTORY_QUERYING: Login Success & Pre-Approved Origins
    AUTHENTICATING --> QUARANTINE_TERMINATED: Unknown Dynamic Origins (Sanitized Summary Only)
    AUTHENTICATING --> ABORTED_FAIL_CLOSED: Bad Credentials / Challenge / TLS / Timeout
    QUARANTINE_TERMINATED --> TEARDOWN_WIPE: Discard Session & Revoke Auth (No Retry / No Resume)
    INVENTORY_QUERYING --> INVENTORY_VERIFIED_READ_ONLY: Exact Target Robot Matches & Supported (Zero WS)
    INVENTORY_QUERYING --> ABORTED_FAIL_CLOSED: Target Missing / Mismatched / Unsupported / Malformed
    INVENTORY_VERIFIED_READ_ONLY --> TEARDOWN_WIPE: Emergency Disconnect or Deadline Expiry
    ABORTED_FAIL_CLOSED --> TEARDOWN_WIPE: Automatic Fail-Closed Purge
    TEARDOWN_WIPE --> OFFLINE_DEFAULT: Buffers/Store Wiped & Auth Revoked (Sanitized Observation/Result Retained)
```

---

## 2. Component Design & Responsibilities

### 2.1 `PilotAuthorizationGate` (`domain/pilot/`)
- Preserves existing FCT-004A/B admission ledger and single-use `PilotAdmissionTicket` binding.
- Extends `validateContext` minimally so `maxInitialWsConnections` accepts `0..1` (allowing strict zero-WS FCT-004C contexts with `maxInitialWsConnections = 0`, `maxWsReconnectAttempts = 0`, `permittedOperations = {LOGIN, USER_THING_LIST_GET}`, `observationWindowMs <= 900_000L`) without weakening existing FCT-004A/B checks (`> 1` rejected; `maxWsReconnectAttempts = 0..3`; `observationWindowMs <= 1_800_000L`).
- Enforces `RuntimeAppIdentity` (`pilotBuildEnabled == true` for `LIVE_PILOT`), countersigned `PilotExternalApproval`, `isUiCheckboxOnly == false`, `environment == LIVE_PILOT`, and monotonic `AuthMonotonicClock` deadline checks.

### 2.2 `EphemeralPasswordBuffer`, `FLAG_SECURE` & Live Pilot UI (`ui/pilot/`, `MainActivity.kt`)
- `MainActivity` continues wiring `offlineMockPilotController` for the preserved mock pilot workflow in both `debug` and `pilot` builds.
- In `pilot` builds (`BuildConfig.PILOT_INTERNET_CAPABLE == true`), `MainActivity` additionally exposes an explicit entry to the live pilot workflow wired to `pilotSessionController` (disabled and unactivatable in `debug`).
- Credential entry attaches `WindowManager.LayoutParams.FLAG_SECURE`, avoids `rememberSaveable` or persistent secret storage, clears `EphemeralPasswordBuffer` (`\u0000` fill) and UI input fields on submit/cancel/failure/exit/teardown, and avoids claiming complete JVM heap zeroization.

### 2.3 `PilotCapabilityRestrictedAuthGateway` (`protocol/pilot/`)
- Serializes `LoginRequestEnvelope` using `AuthEnvelopeConfig` (`api_version = "6.1.7"`, `app_name = "WeBack"`, `client_id = "yugong_app"`, `language = "en"`).
- Validates payload strictly via `PilotHttpOperationGuard.validateLoginEnvelopeAndExtractIdentity` (rejects extra keys, duplicate keys, wrong types, non-login ops).
- Uses `Utf8TlsDefault` exclusively (zero MD5 strategy/fallback); enforces `<= 15s` timeout, zero redirects, zero automatic retries.
- On challenge indicators (`"captcha": true` or CAPTCHA message), aborts immediately (`ChallengeRequired`).
- Evaluates response `IdentityProbe` (`api_url`, `wss_url`, `region_name`, `jwt_token`, `expired_time`):
  - If required origins are independently verified and pre-approved (`pinnedApiOrigin`/`pinnedWssOrigin` or approved trust policy), returns `PilotAuthProbeOutcome.Authenticated`.
  - Otherwise returns `PilotAuthProbeOutcome.QuarantinedDynamicOrigins(ObservedOriginSummary)` without publishing any `SessionCredentials` or writing to `TokenStore`.

### 2.4 `PilotSessionController` Conservative Quarantine & Single Inventory Validation (`app/pilot/`)
- **Conservative Quarantine (`SEC-462`):** When `WS_TELEMETRY_OBSERVE !in activeCtx.permittedOperations` (FCT-004C live mode) and `QuarantinedDynamicOrigins` is observed, `submitCredentials` retains ONLY the sanitized `ObservedOriginSummary` for display/export, discards any untrusted session, revokes authorization (`emergencyDisconnectAndWipe(PilotAbortReason.UntrustedOriginRejected, expectedGeneration = capturedGeneration)`), never repeats login, never resets budgets, never treats UI confirmation as provenance proof, and requires a separate newly approved authorization for any later run. Existing FCT-004A/B tests using `WS_TELEMETRY_OBSERVE` retain their `AwaitingOriginConfirmation` expectation without weakening assertions.
- **Separated Exact Target Inventory Validation (`SEC-463`):** Provides `fetchAndValidateTargetInventory()` (or equivalent FCT-004C method) that invokes `refreshReadOnlyInventory()` (at most 1 `USER_THING_LIST_GET` HTTP POST), validates that `expectedTargetThingName` is present and `LaserSlam`-compatible (`ControlCompatibility.MvpSupportedShadowWs.isMvpControlSupported`), exposes ONLY the target robot's minimum necessary read-only summary (`TargetInventorySummary`), NEVER calls `selectAndObserveDevice` or opens any WebSocket, and immediately runs fail-closed cleanup + safe termination on missing, mismatched, unsupported, or malformed inventory responses.

---

## 3. Wire Schema & Envelopes

### Login Request Envelope (`POST /prod/oauth`)
```json
{
  "header": {
    "api_version": "6.1.7",
    "app_name": "WeBack",
    "calling_code": "+1",
    "account": "user@test.invalid",
    "client_id": "yugong_app",
    "language": "en"
  },
  "payload": {
    "opt": "login",
    "pwd": "<UTF-8_PASSWORD_OVER_TLS>"
  }
}
```

### Device Inventory Request Envelope (`POST <pre-approved api_url>`)
Headers: `token: <jwt_token>`, `region: <region_name>`
```json
{
  "opt": "user_thing_list_get"
}
```

---

## 4. Generation-Fenced Teardown & Invalidation Sequence

1. Increment `pilotEpoch` / revoke `PilotAuthorizationGate` synchronously and cancel deadline/countdown jobs.
2. Cancel active OkHttp calls via `PilotActiveCallRegistry.revokeAndCancelAll(revokedGeneration)` immediately.
3. Clear `EphemeralPasswordBuffer` (`\u0000` fill) and any temporary mutable `CharArray` buffers.
4. Clear confirmed dynamic origins on `AuthorizedPilotEndpointTrustPolicy`.
5. Disconnect any transport boundary (`forceDisconnect`) and clear inventory/device selection caches.
6. Clear persisted tokens via `sessionCoordinator.signOutIfEpoch(sessionEpoch)` (`NonCancellable`), reporting `IncompleteStorageClear` explicitly if storage clear fails (and never claiming remote server-side bearer token revocation).
7. Preserve sanitized abort reason / sanitized `ObservedOriginSummary` / sanitized disconnect result for UI & export, and reset active mode state to `OFFLINE_DEFAULT`.

## Physical Internal Alpha 01 — approved G1/G2 delta (revision R)

Revision R: baseline 0c79320528fb5b3cc5496655573d7529a027b41e; B10 SHA-256 0600592b9412b4f4528e8adf10e2d8b8d6cbc86812ea02aeabb725c53feae9f1; final blocker-resolution message msg_0b2ae83c8e0440f6016b1256913ee487d284a2cb2ca0f3a882 in thread 01a23c57-dd2b-7693-91c2-e01b711b7f99.

QuanCters explicitly approved product scope and technical design as Product Owner and designated Lead Maintainer in the decision titled FINAL OWNER AND LEAD MAINTAINER DECISION. This appendix records that decision only. G3 independent Verification acceptance is PENDING; implementation, execution admission, live authorization, merge and distribution are NOT_GRANTED. Historical results above retain their original scope.

### Owner-account contract

Extend the existing external record with optional owner_account_selection_scope, absent by default: purpose=AUTH_INVENTORY_LOCAL_SELECTION, identity_evidence_ref, identity_evidence_sha256. Require existing exact account/target/candidate fields and genuine countersigned external approval. Carry the actual account class; never relabel PERSONAL_OR_PRODUCTION as isolated. Both loader and domain gate independently validate the complete owner branch. Dedicated isolated-account semantics and protected negatives remain unchanged.

Permit only {LOGIN} with inventory budget 0 or {LOGIN, USER_THING_LIST_GET} with budget 1; this first full increment uses the latter. One login, zero password retries, refresh, CAPTCHA automation, WS connections/reconnects/outbound messages and robot commands; HTTP timeout <=15,000 ms; authorization window <=900,000 ms. Authentication-only scope never enables selection. No metadata or digest proves authority or physical ownership; out-of-band provenance/human checks remain essential.

### Effective selection and synchronous commit

Preserve PilotModeState; add a separate local-selection value/presentation dimension in PilotModels.kt. Keep repository generic selection and telemetry paths independent. The controller owns only private intent and a notification revision; consumers use a freshly validated projection.

Receipt identity is repository instance + session epoch + refresh generation. Any refresh or epoch advance invalidates the old receipt key, even if values or timestamps compare equal. The repository must expose only purpose-specific synchronous receipt validation, not its lock or generic selection as trust.

Guard order, outermost first: controller stateLock -> gate lock -> repository lock -> session commitLock. Use bounded internal guards with fixed, reviewed continuation bodies. No I/O, Android Settings access, suspension, storage, transport calls, arbitrary callbacks, waiting for jobs, or observable-flow publication inside guards. Do not call authorizeActiveSessionForSend(): it invokes timeProvider.snapshot(), whose production implementation reads Android Settings.

At the innermost commit point, sample the existing AuthMonotonicClock and validate current authenticated session identity/epoch, exact authorization generation/scope, current receipt key, accepted target association and both lifetimes. Store only private controller intent. After all guards release, publish a revision notification. That notification is not authority. Every authoritative consumer obtains a guarded projection; cached intent/booleans cannot establish validity. Owner invalidation immediately makes the projection ineligible, regardless of asynchronous cleanup or Android render latency. Preserve existing lock/callback boundaries; no deadlock-freedom claim is made by documentation approval.

### Expiry and invalidation

Reuse TokenExpiryPolicy.remainingLifetimeMs(session, now), including priorElapsedMs and checked arithmetic. Effective remaining lifetime is the smaller of token remaining time and authorization remaining time. Nonpositive/invalid time, observed clock regression or overflow fails closed. After authentication and relevant authority/session changes, arm the existing controller job for that effective deadline. On wake, revalidate the captured epoch/generation before invalidating; obsolete jobs cannot affect replacements. Every authoritative read checks time. Activity resume revalidates before active presentation. UI countdown and inventory age are not authority. No network refresh extends lifetime; cleanup/session-invalidating side effects occur after guards release.

### Existing component boundaries and state presentation

SessionCoordinator owns authentication/session epoch and token lifetime; Gate owns operational authorization/generation/budgets; Repository owns receipt generation and inventory; Controller owns private selection intent/projection. UI only presents. OFFLINE -> AUTHORIZED_READY -> AUTHENTICATED -> INVENTORY_VALIDATED -> LOCAL_SELECTED are conceptual states, not additional PilotModeState cases. Any invalidation removes effective selection. Cleanup failure remains visible without restored authority. Historical inventory can remain sanitized but cannot imply selected, authenticated or physically connected state.

### Exact production and resource boundary

Required production paths:
- app/src/main/java/com/weback/robot/domain/pilot/PilotModels.kt
- app/src/main/java/com/weback/robot/domain/pilot/PilotAuthorizationGate.kt
- app/src/cloudPilot/java/com/weback/robot/security/ExternalPilotAuthorization.kt
- app/src/cloudPilot/java/com/weback/robot/app/session/SessionCoordinator.kt
- app/src/cloudPilot/java/com/weback/robot/app/session/DeviceInventoryRepository.kt
- app/src/cloudPilot/java/com/weback/robot/app/pilot/PilotSessionController.kt
- app/src/cloudPilot/java/com/weback/robot/core/PilotAppContainer.kt
- app/src/cloudPilot/java/com/weback/robot/ui/pilot/PilotReadinessSheet.kt

Preferred label paths are app/src/main/res/values/pilot_review.xml and app/src/main/res/values-vi/pilot_review.xml. Conditional wording/overlay paths are app/src/main/res/values/pilot_workflow.xml, app/src/main/res/values-vi/pilot_workflow.xml and app/src/debug/res/values-vi/pilot_workflow.xml. Existing localization safety/disclosures remain. PilotSanitizedExporter.kt and its additive test are conditional only if new metadata reaches export; expansion otherwise requires path review. No gateway, wire encoding, manifest, dependency, Gradle, harness, CI, LAN parser, generic command or MainActivity selection-routing modification is authorized by this boundary. These are design paths, not implementation admission.

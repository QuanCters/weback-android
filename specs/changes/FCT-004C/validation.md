# FCT-004C Validation Strategy & Verification Oracles

- **Change ID:** `FCT-004C`
- **Milestone:** `FCT-004C`
- **Document ID:** `SPEC-VAL-FCT004C`
- **Risk Tier:** `T4 (Critical Risk — Live Network Admission & Credential Entry)`
- **Provenance & Governance:** [proposal.md](proposal.md) | [requirements.md](requirements.md) | [design.md](design.md) | [specs/constitution.md](../../constitution.md)

---

## 1. Independent Test Oracles Catalog (`TEST-PILOT-461` .. `TEST-PILOT-469`)

| Oracle ID | Target ACs | Execution Mechanism | Independent Oracle & Expected Outcome | Policy Check ID |
| :--- | :--- | :--- | :--- | :--- |
| `TEST-PILOT-461` | `AC-461.1`, `AC-461.2` | `Fct004CPilotAdmissionTest` & `PilotBuildSeparationTest` | Validates countersigned `PilotExternalApproval`, exact candidate/APK/runtime identity, zero-WS budgets (`0` initial, `0` reconnect, `<= 15m` / `900_000L` ms), rejection of missing/placeholder/incomplete/checkbox-only/mock authorizations, zero restart persistence, and rejection of live activation in the offline build. | `pilot-android-unit-tests` |
| `TEST-PILOT-462` | `AC-462.1`, `AC-462.2` | `PilotSignInSheetTest` & `Fct004CLiveWorkflowActivityTest` | Asserts `FLAG_SECURE` window enforcement during credential entry, zero `rememberSaveable`/disk/log retention of secrets, and `EphemeralPasswordBuffer` / `CharArray` zeroization on submission, serialization completion, cancellation, failure, screen exit, and teardown. | `pilot-android-unit-tests` |
| `TEST-PILOT-463` | `AC-463.1`, `AC-463.2` | `Fct004CProtocolEnvelopeTest` (`MockWebServer`) | Captures outbound HTTP POST body independently on `MockWebServer`: asserts `api_version = "6.1.7"`, `app_name = "WeBack"`, `client_id = "yugong_app"`, `language = "en"`, `payload.opt = "login"`; asserts `PilotHttpOperationGuard` rejects extra/duplicate/wrong-type fields fail-closed. | `pilot-android-unit-tests` |
| `TEST-PILOT-464` | `AC-464.1`, `AC-464.2` | `Fct004CProtocolEnvelopeTest` (`MockWebServer`) | Asserts incorrect account/calling code makes `0` requests; at most `1` login request per run; `0` automatic retries after HTTP/timeout/challenge failure; `0` passwordless refresh calls; `0` MD5 fallback; immediate fail-closed abort on challenge response. | `pilot-android-unit-tests` |
| `TEST-PILOT-465` | `AC-465.1`, `AC-465.2` | `Fct004CQuarantineTerminationTest` (`MockWebServer`) | Asserts `/prod/oauth` routing & TLS hygiene; on unknown dynamic origins, proves `TokenStore` has `0` writes, inventory receives `0` requests, sanitized `ObservedOriginSummary` is retained, authorization is revoked, and subsequent login/inventory attempts fail without a new authorization. | `pilot-android-unit-tests` |
| `TEST-PILOT-466` | `AC-466.1`, `AC-466.2` | `Fct004CInventoryValidationTest` (`MockWebServer`) | With pre-approved origins, asserts at most `1` `user_thing_list_get` request, `0` WebSocket upgrade attempts, `0` robot-command frames, `selectAndObserveDevice` never invoked, exact `thing_name` + `LaserSlam` validation exposing only minimum target data, and safe termination on missing/mismatched/unsupported/malformed target. | `pilot-android-unit-tests` |
| `TEST-PILOT-467` | `AC-467.1` | `Fct004CLiveWorkflowActivityTest` (Robolectric `MainActivity` + `MockWebServer`) | Exercises full 11-step live workflow in `MainActivity` (pilot build) with injected synthetic gateways/`MockWebServer` AND verifies preserved offline mock workflow (`MainActivityMockPilotFlowTest`) in both `debug` and `pilot`. | `pilot-android-unit-tests` |
| `TEST-PILOT-468` | `AC-467.2` | `Fct004CExpiryAndTeardownTest` (Virtual Clock + `MockWebServer`) | Advances `AuthMonotonicClock` past 15-min deadline and verifies generation-fenced teardown, active call cancellation, token store clear, explicit storage failure reporting, late-callback rejection, and return to `OFFLINE_DEFAULT` without claiming remote revocation. | `pilot-android-unit-tests` |
| `TEST-PILOT-469` | `AC-467.2` | Physical-Device Pre-Live Acceptance Checklist (`NOT_RUN` in CI) | Mandatory offline physical-device `TEST-PILOT-460` + real `SystemClock.elapsedRealtime()` monotonic deadline expiry test on Android >= 12 prior to any live run (cold restart MUST NOT substitute for actual expiry). | `android-smoke-test` |

## Physical Internal Alpha 01 — approved G1/G2 delta (revision R)

Revision R: baseline 0c79320528fb5b3cc5496655573d7529a027b41e; B10 SHA-256 0600592b9412b4f4528e8adf10e2d8b8d6cbc86812ea02aeabb725c53feae9f1; final blocker-resolution message msg_0b2ae83c8e0440f6016b1256913ee487d284a2cb2ca0f3a882 in thread 01a23c57-dd2b-7693-91c2-e01b711b7f99.

QuanCters explicitly approved product scope and technical design as Product Owner and designated Lead Maintainer in the decision titled FINAL OWNER AND LEAD MAINTAINER DECISION. This appendix records that decision only. G3 independent Verification acceptance is PENDING; implementation, execution admission, live authorization, merge and distribution are NOT_GRANTED. Historical results above retain their original scope.

### Independent acceptance design (G3 PENDING)

Use reviewer-authored literals, fake clocks and deterministic event schedules. Never calculate expected results using production classifier, expiry or admission code. No test has been authored or executed for this delta; historical PASS labels remain historical.

B10-VAL-01..12 respectively trace B7-R01, R02, R03, R04, R05, R06, R06, R07, R08, R09, R10 and R10. Reuse TEST-PILOT-461..469 and WB-006/007/008 existing contracts. Each row's proposed traceability lists its independent expected outcome and test level.

Positive controls: a complete eligible isolated-account admission record; a populated-identifier non-isolated baseline negative; and a complete synthetic owner-selection record under the reviewed new contract, current exact target association, session, receipt and both lifetimes. Fixture approvals are test inputs, never genuine live authority. Establish selection eligibility before varying exactly one condition.

N01 isolated+identifier+otherwise-valid authority accepts; N02 non-isolated+identifier without owner exception rejects; N03 isolated+empty identifier rejects; N04 both invalid rejects; N05 approval absent rejects; N06 authorization expired rejects. Preserve the existing confounded non-isolated-account regression unchanged. N07 no session; N08 expired token; N09 expired authorization; N10 obsolete session epoch; N11 obsolete gate generation; N12 missing target; N13 duplicate target; N14 unknown/mismatched association; N15 obsolete receipt; N16 historical summary only; N17 restart without authority; N18 unresolved cleanup: each must produce unavailable effective selection and zero new network operations, with all unrelated preconditions otherwise valid.

Deterministic C01..C10: invalidation before request; invalidation before validation; invalidation between preliminary validation and attempted commit; commit then invalidation then guarded presentation; old completion after replacement; logout racing selection; receipt supersession; failed cleanup after revocation; Activity recreation after expiry; process recreation. Bind observations to guard entry, logical commit, owner invalidation and guarded projection. Wait only before entry/after exit. For an impossible in-lock C03 ordering, use nonblocking lock-held/linearization assertions and an early-release sensitivity control. No probabilistic sleeps or production-lock barriers.

Literal lifetime vectors: issue=10,000 ms, lifetime=5 s, priorElapsed=0, authorization deadline=20,000: 14,999 eligible, 15,000 expired. Authorization-first deadline=14,000: 13,999 eligible, 14,000 expired. priorElapsed=2,000 with original authorization deadline: 12,999 eligible, 13,000 expired. Include invalid/overflow values, observed clock regression, idle expiry, resume, stale jobs, replacement state and cleanup failure. Expected answers are literal, independent of TokenExpiryPolicy.

Observe actual synthetic HTTP endpoints, WS upgrade/frame boundaries and command dispatch, with a positive control proving observer attachment. Selection/repeated selection/invalidation adds zero traffic, no reconnect/refresh. Expected preselection login/inventory traffic is counted separately. UI explicitly separates authenticated, authorized, target validated, locally selected and connectivity NOT_ESTABLISHED; historical data never gets active styling. Retain privacy, variant isolation, no trust restoration, candidate/APK provenance and mandatory TEST-PILOT-469.

Proposed additive tests (not existing files, not execution permission):
- app/src/test/java/com/weback/robot/domain/pilot/OwnerAccountSelectionAdmissionTest.kt
- app/src/testCloudPilot/java/com/weback/robot/app/pilot/AuthenticatedInventorySelectionTest.kt
- app/src/testCloudPilot/java/com/weback/robot/ui/pilot/AuthenticatedInventorySelectionUiTest.kt
- app/src/androidTest/java/com/weback/robot/pilot/AuthenticatedInventorySelectionAcceptanceTest.kt

Reuse impacted existing Gate, FCT-004C admission/operation/consumption/inventory/expiry/UI, TokenExpiryPolicy, session isolation/logout/time, inventory refresh, generic-selection, navigation, build-isolation, Android and localized Pilot tests unchanged. Mandatory tests are not deferred by this proposal. Independent Verification must actually accept the complete controls, single-condition matrix, schedules/observation points, traceability and required test selection before G3. Source/digest checks here are document preparation only, not verification execution.

### Revision R independent oracle completion

The restored B10 bytes (31,475 bytes; SHA-256 above) were independently verified by `/root/verify_fct004c_revision_r`. B10 §5.3 supplies the approved C01–C10 event order and expected outcomes. The following clarification implements that reviewer's concrete requests; it changes no approved product/design scope. These are planned verification cases, not executed tests or live authorization.

Use these exact proposed test paths as aliases in the oracle matrix:

| Alias | Proposed additive test path | Execution/check boundary |
|---|---|---|
| A | `app/src/test/java/com/weback/robot/domain/pilot/OwnerAccountSelectionAdmissionTest.kt` | `android-unit-tests`, `pilot-android-unit-tests`, `local-android-unit-tests` for shared domain checks |
| B | `app/src/testCloudPilot/java/com/weback/robot/app/pilot/AuthenticatedInventorySelectionTest.kt` | `pilot-android-unit-tests` |
| U | `app/src/testCloudPilot/java/com/weback/robot/ui/pilot/AuthenticatedInventorySelectionUiTest.kt` | `pilot-android-unit-tests` |
| D | `app/src/androidTest/java/com/weback/robot/pilot/AuthenticatedInventorySelectionAcceptanceTest.kt` | Separate owner-authorized Android acceptance; not a registry check |

| Requirement | B10 oracle | Stable planned cases and independent expectations | Planned paths | Applicable registered checks / separate gate |
|---|---|---|---|---|
| B7-R01 | B10-VAL-01 | P01/P02 eligible controls; N01–N06 single-condition admission; missing/wrong exact candidate, APK, account, target, countersignatures or budgets rejects | A, B | `android-unit-tests`, `pilot-android-unit-tests`, `local-android-unit-tests` |
| B7-R02 | B10-VAL-02 | P03 proves attached observers; Z01 preserves one bounded login/inventory baseline, denies challenge/unknown origin, retries, refresh and encoding fallback | B | `pilot-android-unit-tests`; existing TEST-PILOT-463/464/465 |
| B7-R03 | B10-VAL-03 | N14 missing/mismatched/unsupported association rejects; identity metadata alone never creates Verified; P02's approved synthetic association proves gate behavior only | A, B, U | `android-unit-tests`, `pilot-android-unit-tests`, `local-android-unit-tests`; actual physical identity evidence needs separate independent acceptance |
| B7-R04 | B10-VAL-04 | N12/N13/N15 and C07 reject missing/duplicate/obsolete receipt; P02 uses exactly one current target | B | `pilot-android-unit-tests` |
| B7-R05 | B10-VAL-05 | P02 yields only process-local association; P03/Z01 attached transport observers prove selection, repetition and invalidation add zero HTTP/WS/dispatch | B, U | `pilot-android-unit-tests` |
| B7-R06 | B10-VAL-06 | N07–N11/N17/N18, T01–T17, L01/L02/L05, C01–C04/C06/C08–C10; dual expiry/revocation removes effective selection | A, B, U, D | `android-unit-tests`, `pilot-android-unit-tests`, `local-android-unit-tests`; Android expiry separately authorized |
| B7-R06 | B10-VAL-07 | N10/N11/N15, L03/L04, C03/C05/C07; old epoch/generation/receipt/expiry job/completion cannot revive or overwrite replacement | B, U | `pilot-android-unit-tests` |
| B7-R07 | B10-VAL-08 | N14/N16/N17, C04/C09/C10, L01/L02; separate status dimensions, no cached active styling, connectivity NOT_ESTABLISHED and controls unavailable even in P02 | U | `pilot-android-unit-tests` |
| B7-R08 | B10-VAL-09 | N17/N18, C08/C10, L05; no added password/selection-trust/raw-identity persistence; cleanup failure visible after logical revocation | B, U, D | `pilot-android-unit-tests`; Android credential/storage acceptance separately authorized |
| B7-R09 | B10-VAL-10 | P03/Z01 for attached zero-traffic observers; V01 preserves offline/local capability exclusion and pilot isolation | A, B, U | All 15 required checks remain mandatory, including unit/lint/build/APK checks for debug, pilot and local; no check waived |
| B7-R10 | B10-VAL-11 | E01 rejects stale/wrong commit, tree or APK evidence and historical PASS inheritance | A, B; candidate evidence review | `spec-hygiene`, `apk-validation`, `pilot-apk-validation`, `local-apk-validation` plus existing exact-candidate harness/audit and G4–G6 gates |
| B7-R10 | B10-VAL-12 | D01 retains TEST-PILOT-460/469, actual Android monotonic expiry and no cold-restart substitute | D and existing Android acceptance | Separately authorized physical-device pre-live checklist; NOT_RUN in CI. Historical label `android-smoke-test` in the original table is not an active check in `policies/checks.json` |

P01 = complete eligible isolated-account record. P02 = complete synthetic owner-selection record under the revision-R contract with current exact association, session, receipt and both lifetimes. P03 = observers demonstrate detection of one separately injected synthetic HTTP request, WS upgrade/frame and command dispatch before the zero-delta campaign; reset observations before exercising selection. The injected positive controls do not use any physical device, live service or genuine authority. Z01 observes actual synthetic server/transport boundaries, records authorized preselection baseline separately, then requires literal deltas HTTP=0, WS-upgrade=0, outbound-frame=0, command-dispatch=0 for selection/repeated selection/invalidation and rejects any reconnect/refresh. V01 and E01 are planned additive verification cases; no existing test method identity is invented.

The N01–N18 table above is normative. Begin from P01 or P02 as appropriate, change only the stated condition, and observe unavailable effective selection plus Z01's zero traffic for every rejected case. N01 is the eligible control; N02 has a populated identifier and no owner exception; retain the older confounded non-isolated regression unchanged.

### Literal lifetime and lifecycle outcomes

All times below are integer monotonic milliseconds; lifetimes are integer seconds. Unless varied, use issue=10000, lifetime=5, priorElapsed=0, authorizationDeadline=20000 and otherwise-valid P02. Expected values are literal independent-oracle inputs, never computed by calling production policy code. Eligibility means only local selection eligibility; it grants no connectivity or live operation.

| Case | Literal input / stimulus | Independent expected result |
|---|---|---|
| T01 | now=14999 | Eligible; effective deadline=15000 |
| T02 | now=15000 | Expired; effective selection unavailable |
| T03 | now=15001, then now=20000 | Expired at both observations; no revival |
| T04 | authorizationDeadline=14000; now=13999, then14000 | Eligible, then expired; effective deadline=14000 |
| T05 | priorElapsed=2000; now=12999, then13000 | Eligible, then expired; effective deadline=13000 |
| T06 | lifetime=0; now=10001 | Invalid lifetime; reject |
| T07 | lifetime=-1; now=10001 | Invalid lifetime; reject |
| T08 | priorElapsed=-1; now=10001 | Invalid elapsed value; reject |
| T09 | issue=-1; now=1 | Invalid issue clock; reject |
| T10 | now=-1 | Invalid observation clock; reject |
| T11 | issue=10000; now=9999 | Clock before issue; reject |
| T12 | issue=0; now=1; lifetime=9223372036854776 | Seconds-to-milliseconds overflow; reject |
| T13 | issue=100; now=200; lifetime=5; priorElapsed=9223372036854775757 | Elapsed-add overflow; reject |
| T14 | Observe now=12000, then11999 in the same epoch | First eligible, then observed rollback rejects even though nominal token deadline is15000; no revival |
| T15 | authorizationDeadline=15000; now=14999, then15000 | Equal token/authorization deadlines; eligible, then unavailable at equality |
| T16 | priorElapsed=5000; now=10000 | Lifetime already consumed; expired |
| T17 | authorizationDeadline=10000; now=10000 | Authorization expired at equality although token remains; unavailable |

| Case | Deterministic stimulus | Independent expected result / observation |
|---|---|---|
| L01 | Eligible at14999; no user action; clock reaches15000; expiry delivery followed by guarded state read | Effective selection unavailable at guarded read; Z01 traffic remains zero; scheduler delay cannot extend logical authority |
| L02 | Suspend at14999, resume at15001; observe guarded projection | No active selection rendered or restored; connectivity NOT_ESTABLISHED; zero added traffic |
| L03 | Replace epoch/generation1 with valid generation2; deliver generation1 expiry job | Generation2 state and deadline unchanged; old job cannot revoke or reactivate it |
| L04 | Replace session/receipt before generation1 completion; deliver old completion | Replacement unchanged; old receipt/result cannot publish effective selection (C05/C07) |
| L05 | Logically revoke selection; force credential-store cleanup failure | Effective selection unavailable before cleanup; visible incomplete-cleanup warning, no successful-cleanup claim, no new traffic (C08/N18) |

### Deterministic schedule outcomes and sensitivity controls

S=request, V=validity evaluation, C=logical selection commit, X=logical invalidation, P=guarded presentation. Read P only through the effective-state guard. The matrix copies B10's independent outcomes into the committed oracle, with the already-reviewed lock observations retained.

| Case | Ordered stimulus | Required observation |
|---|---|---|
| C01 | X→S | No effective selection |
| C02 | S→X→V | Validity fails; no effective selection |
| C03 | S→V→X→C, if schedulable outside the critical section | No stale publication; if X cannot interleave inside the reviewed lock, prove lock-held/linearization with nonblocking observation, then X→P unavailable |
| C04 | S→V→C→X→P | P is not actively selected |
| C05 | Old completion after replacement | Replacement not overwritten |
| C06 | Selection concurrently with logout | After logout commit, no effective selection |
| C07 | Inventory superseded before selection | Old receipt not used |
| C08 | Cleanup failure after revocation | Unavailable plus visible cleanup warning |
| C09 | Activity recreation after expiry | No active selection from cache |
| C10 | Process recreation | No automatic restoration of selection trust |

Wait/barrier only before guard entry or after guard exit. Never pause a thread while it holds a production lock. Planned deliberate controls: release guard early (C03/C04), omit epoch/generation/receipt match (C05/C07/L03/L04), use token-only deadline (T04), accept deadline equality (T02/T15/T17), ignore rollback (T14), restore cached selection (C09/C10), hide cleanup failure (L05), inject one unauthorized transport event (Z01). Each control must make its corresponding assertion reject; no executable mutation or implementation is authorized by this specification work.

Preserve these concrete existing regression sources unchanged: `app/src/test/java/com/weback/robot/domain/TokenExpiryPolicyTest.kt`, `app/src/test/java/com/weback/robot/domain/pilot/PilotAuthorizationGateTest.kt`, and under `app/src/testCloudPilot/java/com/weback/robot/`: `app/pilot/Fct004CPilotAdmissionTest.kt`, `app/pilot/Fct004CExternalApprovalTrustBoundaryTest.kt`, `app/pilot/Fct004CApprovedOperationScopeTest.kt`, `app/pilot/Fct004CInventoryValidationTest.kt`, `app/pilot/Fct004CProtocolEnvelopeTest.kt`, `app/pilot/Fct004CQuarantineTerminationTest.kt`, `app/pilot/Fct004CExpiryAndTeardownTest.kt`, `app/session/SessionTimeSemanticsTest.kt`, `app/session/CrossAccountIsolationTest.kt`, `app/session/SessionLogoutHttpTest.kt`, `app/session/InventorySelectionRefreshTest.kt`, `ui/pilot/Fct004CLiveWorkflowActivityTest.kt`, `ui/pilot/MainActivityMockPilotFlowTest.kt`, `core/PilotBuildSeparationTest.kt`, `protocol/ws/OfflineSelectionTelemetryTest.kt`; also `app/src/androidTest/java/com/weback/robot/pilot/PilotDeviceAcceptanceInstrumentationTest.kt`. These sources provide predecessor regression obligations, not proof that this proposed delta passed.

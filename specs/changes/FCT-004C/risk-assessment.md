# FCT-004C Risk Assessment & Threat Modeling

- **Change ID:** `FCT-004C`
- **Milestone:** `FCT-004C`
- **Document ID:** `SPEC-RISK-FCT004C`
- **Risk Tier:** `T4 (Critical Risk — Live Network Admission & Credential Entry)`
- **Provenance & Governance:** [proposal.md](proposal.md) | [requirements.md](requirements.md) | [specs/constitution.md](../../constitution.md)

---

## 1. Threat Modeling & Risk Ledger

| Threat ID | Threat Scenario | Severity | Inherent Risk | Mitigation Strategy | Residual Risk |
| :--- | :--- | :---: | :---: | :--- | :---: |
| **THREAT-01** | Account lockout via automated brute force or retry loops | Critical | High | Bound execution to at most ONE `LOGIN` attempt (`maxLoginAttempts = 1`, `maxPasswordRetries = 0`). Zero automatic retries on failure and zero passwordless refresh. | **Low (Eliminated)** |
| **THREAT-02** | Credential leakage via logcat, `rememberSaveable`, heap retention, or screen capture | Critical | High | `FLAG_SECURE` enforced during entry; no `rememberSaveable`/disk/log persistence; `EphemeralPasswordBuffer` and mutable `CharArray` buffers wiped on submit/serialization/cancel/error/exit/teardown; immutable `String`/request-body lifetimes minimized (without claiming complete JVM heap zeroization). | **Low** |
| **THREAT-03** | Malicious or unverified dynamic API/WebSocket origin redirection | High | High | Conservative quarantine termination (`SEC-462`): unapproved dynamic origins retain only sanitized `ObservedOriginSummary`, discard untrusted session/token, revoke authorization, and terminate without auto-retry, budget reset, or resumable tokens; UI confirmation is never accepted as provenance proof. | **Low** |
| **THREAT-04** | Inadvertent WebSocket connection or physical robot command leakage | Critical | High | FCT-004C enforces zero WS connections (`0` initial, `0` reconnects, `0` outbound frames), zero physical robot commands (`0`), `PilotHttpOperationGuard`, and omits `selectAndObserveDevice` from the live inventory workflow. | **Zero (Structural)** |
| **THREAT-05** | Legacy MD5 credential weakness or unverified password encoding | High | Medium | Prohibit MD5 strategy/fallback (`Utf8TlsDefault` over TLS 1.2/1.3 only); server UTF-8 acceptance remains explicitly `UNKNOWN` (`UNK-AUTH-05`). | **Low** |
| **THREAT-06** | Automated CAPTCHA bypass or challenge loop | Medium | Medium | Fail closed (`ChallengeRequired`) on `"captcha": true` or challenge indicators with zero automation and zero retry. | **Zero** |
| **THREAT-07** | Stale session revival, expired window continuation, or offline APK live-network activation | High | High | Offline APK (`PILOT_INTERNET_CAPABLE = false`) rejects live workflow; `AuthMonotonicClock` enforces `<= 15m` window with generation-fenced cleanup, explicit storage failure reporting, conservative restart reauthentication, no remote token revocation claim, and mandatory physical-device monotonic expiry check (`TEST-PILOT-469`) before any live run. | **Low** |

## Physical Internal Alpha 01 — approved G1/G2 delta (revision R)

Revision R: baseline 0c79320528fb5b3cc5496655573d7529a027b41e; B10 SHA-256 0600592b9412b4f4528e8adf10e2d8b8d6cbc86812ea02aeabb725c53feae9f1; final blocker-resolution message msg_0b2ae83c8e0440f6016b1256913ee487d284a2cb2ca0f3a882 in thread 01a23c57-dd2b-7693-91c2-e01b711b7f99.

QuanCters explicitly approved product scope and technical design as Product Owner and designated Lead Maintainer in the decision titled FINAL OWNER AND LEAD MAINTAINER DECISION. This appendix records that decision only. G3 independent Verification acceptance is PENDING; implementation, execution admission, live authorization, merge and distribution are NOT_GRANTED. Historical results above retain their original scope.

Owner-account use has greater consequences than an isolated test account. The existing threat ledger is reused; old residual-risk labels are not new proof. QuanCters accepted the disclosed design residual risks; actual live authorization remains separate.

| Threat | Retained/additional control | Residual limitation |
|---|---|---|
| Credential exposure | FLAG_SECURE, ephemeral entry, buffer clearing, redaction | Compromised OS/keyboard, privileged access and immutable JVM allocations |
| Lockout | One login per authorization; zero retries/refresh/challenge bypass | Even one attempt or repeated separately approved runs may trigger vendor restrictions |
| Token exposure | Existing opaque token, Keystore, expiry and cleanup | No remote revocation claim; privileged compromise remains relevant |
| Forged/stale authority | Exact record/APK/account/target binding, single-use ledger, independent checks | Digest is integrity only; no cryptographic approver authentication or privileged rollback resistance |
| Wrong unit | Independently reviewed physical-model/account/inventory association | Inventory alone does not prove physical presence or ownership |
| Privileged local access | Supervised operator/device; disclose debuggable Pilot and ADB boundary | App-private record/storage is not safe from sufficiently privileged actors |
| Race/stale publication | Synchronous guarded projection, receipt/session/generation fencing | Actual deterministic tests and independent verification remain pending |
| Endpoint substitution | Existing provenance/TLS/quarantine | Current service acceptance and required origins remain unestablished |
| Unintended traffic | Strict HTTP admission, no selection I/O or WS/command allowance | Changed-candidate transport observations remain mandatory |

Identity circularity remains unresolved if the inventory identifier is unknown until the not-yet-authorized workflow runs. Require existing independent evidence or keep real activation blocked; this delta grants no discovery workaround.

# FCT-004B — Final T4 Acceptance Record & Evidence Reconciliation

## 1. Governance & Dual Human Approval

- **Repository:** `QuanCters/weback-android`
- **Implementation PR:** [#11](https://github.com/QuanCters/weback-android/pull/11)
- **Approved Frozen Candidate Commit:** `eb11a081c4fe6d8345a8326582961ed7f04d4770`
- **Approved Tree SHA:** `5239750850cbd421d2f66578409f10b87b4a8046`
- **Expected Main Base:** `ed8b8c584fd45d9750be33945579ecbbbd93be20`
- **Approved Baseline Policy SHA-256 (7 checks):** `e688b6fef22290281facf91d26f42ae53ff527ca7f6b599a750d24d66873985e`
- **Approved Permanent Policy SHA-256 (11 checks):** `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4`
- **Product Owner Approval:** **APPROVED** (Personal human review and acceptance confirmed by human user)
- **Lead Maintainer Approval:** **APPROVED** (Personal human review and architecture sign-off confirmed by human user)
- **Conditional Scope:** Authorized for candidate-specific policy transition and exact-candidate squash merge. No live cloud access, production credentials, physical robot communication, or public release.

---

## 2. Evidence Reconciliation

### Reconciliation Item 1: Pilot Readiness Button & Mock Pilot on Offline APK
- **Initial Observation:** In `run_device_acceptance.py`, an initial check asserted that `find_button(xml, text_contains="Pilot Readiness")` returned `None` on the offline APK.
- **Root Cause & Source Truth:** In `MainActivity.kt` and `DashboardScreen.kt`, `btn_open_pilot_readiness` (`Pilot Readiness (Offline / Mock)`) is rendered inside the scrollable column below `CommandFeedbackCard`. On the Galaxy S23 (1080x2340), this button sits below the initial viewport fold.
- **Empirical Device Verification:** When scrolled down dynamically, `btn_open_pilot_readiness` is present on `com.weback.robot`. Tapping it launches the offline mock pilot workflow (`MOCK-OFFLINE-PILOT-1`) with the variant-specific label:
  `"OFFLINE / MOCK PILOT WORKFLOW — SYNTHETIC FIXTURES ONLY (NO NETWORK)"`
- **Architectural Boundary:**
  - `com.weback.robot` contains zero `INTERNET` permission in its manifest; all mock pilot actions run strictly against in-memory synthetic fixtures (`offline_laser_01`) with impossible loopback origin (`https://loopback.offline.invalid`).
  - `com.weback.robot.pilot` contains `INTERNET` permission in its manifest, but defaults to offline unauthenticated state and enforces runtime gating.
  - **Verdict:** Both APKs support the local synthetic mock pilot workflow. Both verified on physical device.

### Reconciliation Item 2: Monotonic Observation Deadline Expiry Analysis
- **Device Runtime Reality:** During physical device smoke testing on `RFCX90EZP3X`, the mock pilot session was terminated via user-initiated `Emergency Disconnect & Wipe` after ~10 seconds of observation. The default 30-minute monotonic window (`MAX_OBSERVATION_WINDOW_MS = 1_800_000L`) was **not** run to monotonic expiration on the physical hardware. Cold process restart stopped the process, which is structurally not equivalent to timer deadline expiry.
- **Virtual Monotonic Verification:** Automatic monotonic observation deadline expiry is exhaustively verified in JVM unit tests (`Fct004BPreInternetSecurityTest.kt`, `PilotBudgetEnforcementTest.kt`, `PilotWebSocketBoundsTest.kt`, `PilotAuthorizationGateTest.kt`) using virtual monotonic time advancement (`elapsedRealtimeMs = nowMs + windowMs`), confirming:
  - Transition to `PilotAbortReason.ObservationWindowExpired` (`OBSERVATION_WINDOW_EXPIRED`).
  - Immediate local purge of session tokens and in-flight admission records.
  - Automatic transition back to offline simulator mode.
- **Verdict:** Bounded physical testing validated immediate Emergency Disconnect & Wipe and cold restart; monotonic timer expiry is verified via deterministic virtual clock unit tests.

### Reconciliation Item 3: Dual Human Acceptance
- Recorded formal dual approval by Product Owner and Lead Maintainer for FCT-004B physical-device acceptance and G6 merge authorization.

---

## 3. Security & Network Telemetry Boundaries

### Strict Network Evidence Classification
- **Zero Observed Network Traffic:** Confirmed via OS-level UID accounting (`dumpsys netstats detail`): UID `10538` registered exactly `0` bytes transmitted, `0` bytes received.
- **Zero Observed Sockets:** Confirmed via `/proc/net/tcp`, `/proc/net/tcp6`, `/proc/net/udp`, `/proc/net/udp6`: exactly `0` sockets opened by UID `10538` across startup, lifecycle, mock observing, emergency disconnect, and cold restart.
- **Zero Observed Connection Attempts:** Zero loopback or external connection attempts initiated.
- **Measurement Limitations:** Passive kernel socket and netstats accounting prove zero sockets were opened in `/proc/net/` and zero IP traffic was accounted by the OS network stack. They do not substitute for a physical air-gap or hardware bus sniffer.
- **TEST-PILOT-414:** Strictly **NOT_RUN**. Zero production DNS queries, zero cloud endpoints contacted.

### Credential Cleanup Classification
- **In-Memory Mock Credential Cleanup:** Password entered into Compose UI utilizes `EphemeralPasswordBuffer` backed by char array; wiped on submit/disconnect.
- **Storage Store Cleanup:** `no_backup/auth_session_store` verified wiped and absent via `run-as com.weback.robot.pilot ls -la no_backup/auth_session_store` (`No such file or directory`). Live cloud token storage remains unexercised.

---

## 4. Comprehensive Test Suite & Oracle Results

| Verification Element | Scope / Component | Result | Notes |
| :--- | :--- | :---: | :--- |
| **Debug Android Unit Tests** | `testDebugUnitTest` | **133/133 PASS** | Offline APK unit suite |
| **Pilot Android Unit Tests** | `testPilotUnitTest` | **133/133 PASS** | Pilot APK unit suite |
| **Python Harness Selftests** | `verification/selftests/` | **195/195 PASS** | Complete harness tests |
| **Baseline Checks (Candidate Lane)** | 7 checks under `e688b6f...` | **7/7 PASS** | Run `e52bd6ee-04b0-4c02-b9ae-1301efbe2e4f` |
| **Diagnostic Proposed Checks (Fast Lane)** | 11 checks under `fd870ee...` | **11/11 PASS** | Complete pilot checks |
| **Offline Permission Boundary** | Manifest audit | **PASS** | Zero external permissions, no INTERNET |
| **Pilot Permission Boundary** | Manifest audit | **PASS** | Strictly INTERNET + internal receiver |
| **Side-by-Side Installation** | Physical Galaxy S23 | **PASS** | `com.weback.robot` & `com.weback.robot.pilot` |
| **UID & Storage Isolation** | Physical Galaxy S23 | **PASS** | UID 10536 vs 10538; private storage isolated |
| **Hardware Keystore Instrumentation** | `KeystoreHardwareSecurityLevelTest` | **1/1 PASS** | `OK (1 test)`, 0.453s |
| **Hardware Keystore Oracle Assertion** | TEE or StrongBox assertion | **PASS** | Asserts TEE/StrongBox backing; tier not assumed |
| **FLAG_SECURE Window Protection** | Credential entry window | **PASS** | Screenshot capture blocked by OS (0 bytes) |
| **Default-Offline Behavior** | Both APKs | **PASS** | Cold boot initializes in OFFLINE mode |
| **Emergency Disconnect & Wipe** | Both APKs | **PASS** | Immediate atomic local purge confirmed |
| **Physical Target Preflight** | Serial `RFCX90EZP3X`, Model `SM-S911B` | **PASS** | SDK 34 (Android 14) >= 31 |
| **TEST-PILOT-414 (Live Cloud)** | Grit Cloud Integration | **NOT_RUN** | Strictly prohibited in FCT-004B |

---

## 5. Transition Preflight Verification Summary

- [x] PR #11 remains **OPEN** and **MERGEABLE**.
- [x] HEAD matches exact approved candidate: `eb11a081c4fe6d8345a8326582961ed7f04d4770`.
- [x] Base matches expected main: `ed8b8c584fd45d9750be33945579ecbbbd93be20`.
- [x] Candidate tree matches approved tree: `5239750850cbd421d2f66578409f10b87b4a8046`.
- [x] Branch ruleset `main-protection` is active and enforced.
- [x] Repository variable `APPROVED_POLICY_SHA256` equals `e688b6fef22290281facf91d26f42ae53ff527ca7f6b599a750d24d66873985e`.
- [x] Repository variable `TRANSITION_AUTHORIZATION` is absent.
- [x] Raw policy digests:
  - `policies/checks.baseline.json`: `e688b6fef22290281facf91d26f42ae53ff527ca7f6b599a750d24d66873985e`
  - `policies/checks.json`: `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4`
- [x] Structured transition payload validated via `validate_transition_authorization()`.

# FCT-004B Physical-Device Acceptance & Handoff Report

## 1. Executive Summary & Governance Context

- **Repository:** `QuanCters/weback-android`
- **Implementation PR:** [#11](https://github.com/QuanCters/weback-android/pull/11)
- **Frozen Candidate Commit:** `eb11a081c4fe6d8345a8326582961ed7f04d4770`
- **Frozen Tree SHA:** `5239750850cbd421d2f66578409f10b87b4a8046`
- **Expected Main Base:** `ed8b8c584fd45d9750be33945579ecbbbd93be20`
- **Remote CI Run:** `45762458367` (attempt 2, SUCCESS)
- **Approved Baseline Policy Digest (7 checks):** `e688b6fef22290281facf91d26f42ae53ff527ca7f6b599a750d24d66873985e`
- **Proposed Fast Lane Policy Digest (11 checks):** `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4`
- **Governance Directives & Boundaries:**
  - `TEST-PILOT-414` (live network testing against Grit Cloud): **NOT_RUN**
  - PR #11 merge: **NOT_AUTHORIZED**
  - Policy digest promotion/activation: **NOT_AUTHORIZED**
  - Production DNS queries, external network probes, or physical robot execution: **STRICTLY ZERO**

---

## 2. Device Preflight & Physical Target Verification

Acceptance testing was conducted exclusively on the user-authorized Samsung Galaxy S23:

| Property | Authorized Target | Observed on Device | Status |
| :--- | :--- | :--- | :--- |
| **Serial** | `RFCX90EZP3X` | `RFCX90EZP3X` | **PASS** |
| **Model** | `SM-S911B` | `SM-S911B` | **PASS** |
| **Product** | Samsung dm1q | `dm1qxxx` | **PASS** |
| **Android API Level** | `>= 31` | `34` (Android 14, One UI 6.1) | **PASS** |
| **ABI Architecture** | `arm64-v8a` | `arm64-v8a` | **PASS** |

No secondary or unauthorized attached devices were accessed.

---

## 3. Verified Frozen Handoff Artifacts & Checksums

All frozen artifacts in `artifacts/verification/fct004b-handoff/` were programmatically verified against their SHA-256 sidecar records prior to device installation:

| Artifact File | Size | SHA-256 Digest | Status |
| :--- | :--- | :--- | :--- |
| `weback-fct004b-offline-debug.apk` | 25,239,247 B | `fe9f08656bf75be0ebec8833daf422e8203de2a29c44114a7c80429be78d9dab` | **VERIFIED** |
| `weback-fct004b-pilot.apk` | 25,239,295 B | `2909052704f8b4e08c10e16167d7add5cab0580ea3a78daa0370e335e8743097` | **VERIFIED** |
| `weback-fct004b-pilot-androidTest.apk` | 944,738 B | `5587a83b9aa639503701b2741ce0ae4ec9c099d071d3a6b11282930403594638` | **VERIFIED** |
| `fct004b-acceptance-evidence.zip` | 45,891 B | `590638b7db89f9539a4f48c7e2408786373f6eb0f6c61b3593f2ef48c8048776` | **VERIFIED** |
| `fct004b-device-acceptance-evidence.zip` | 2.8 MB | `db5b3d9887101222319780bb9475e84f760f9547182d56aec52612c987859624` | **VERIFIED** |

All 5 packages validated successfully via `sha256sum -c *.sha256`.

---

## 4. Application Sandbox & Permission Separation Audit

Data-preserving non-destructive installation succeeded without modifying existing device applications or data:

### Package Identity & OS Isolation
- **Offline Package:** `com.weback.robot`
  - **OS Assigned UID:** `10536` (`u0_a536`)
  - **Requested Permissions:** Strictly `com.weback.robot.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`
  - **INTERNET Permission:** **ABSENT** (`android.permission.INTERNET` not requested or granted)
  - **Launcher Identity:** `WeBack Robot Control`
- **Pilot Package:** `com.weback.robot.pilot`
  - **OS Assigned UID:** `10538` (`u0_a538`)
  - **Requested Permissions:** Strictly `android.permission.INTERNET` + `com.weback.robot.pilot.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`
  - **Unauthorized External Permissions:** **ZERO** (no location, Bluetooth, camera, audio, or external storage)
  - **Launcher Identity:** `WeBack Robot Pilot (Read-Only)`
- **Pilot Test Package:** `com.weback.robot.pilot.test`
  - **OS Assigned UID:** `10539` (`u0_a539`)
  - **Instrumentation Target:** `com.weback.robot.pilot` (not `com.weback.robot`)
  - **Runner:** `androidx.test.runner.AndroidJUnitRunner`

### Storage Isolation Verification
- Both packages run under distinct Android UIDs (`10536` != `10538`).
- Internal app storage isolation verified empirically via `run-as`: files generated in `com.weback.robot.pilot` private sandbox are unobservable from and isolated from `com.weback.robot`.

---

## 5. Pilot Hardware Keystore Verification (`TEST-PILOT-460`)

The hardware Keystore test suite was executed inside the actual pilot application package on the physical Galaxy S23:

```bash
adb -s RFCX90EZP3X shell am instrument -w -r \
  -e class com.weback.robot.security.KeystoreHardwareSecurityLevelTest \
  com.weback.robot.pilot.test/androidx.test.runner.AndroidJUnitRunner
```

### Raw Test Output
```
INSTRUMENTATION_STATUS: class=com.weback.robot.security.KeystoreHardwareSecurityLevelTest
INSTRUMENTATION_STATUS: current=1
INSTRUMENTATION_STATUS: id=AndroidJUnitRunner
INSTRUMENTATION_STATUS: numtests=1
INSTRUMENTATION_STATUS: stream=
com.weback.robot.security.KeystoreHardwareSecurityLevelTest:
INSTRUMENTATION_STATUS: test=hardwareKeystoreMeetsSecurityLevelContract
INSTRUMENTATION_STATUS_CODE: 1
INSTRUMENTATION_STATUS: class=com.weback.robot.security.KeystoreHardwareSecurityLevelTest
INSTRUMENTATION_STATUS: current=1
INSTRUMENTATION_STATUS: id=AndroidJUnitRunner
INSTRUMENTATION_STATUS: numtests=1
INSTRUMENTATION_STATUS: runName=AndroidJUnitRunner
INSTRUMENTATION_STATUS: test=hardwareKeystoreMeetsSecurityLevelContract
INSTRUMENTATION_STATUS_CODE: 0
INSTRUMENTATION_RESULT: stream=

Time: 0.453

OK (1 test)
```

### Verified Hardware Keystore Oracle Assertions
1. **Cipher Algorithm:** AES-256-GCM (`AES/GCM/NoPadding`)
2. **Provider:** `AndroidKeyStore`
3. **Key Non-Exportability:** Key material cannot be extracted from hardware memory.
4. **Hardware Security Level:** Asserts hardware backing (`SecurityLevel.TRUSTED_ENVIRONMENT` or `SecurityLevel.STRONGBOX`). Note: Verified to meet the TEE-or-StrongBox contractual assertion without assuming or overstating the exact level.
5. **Authenticated Round-Trip:** Encryption and decryption round-trip succeeds with authentication tag validation.
6. **Tamper Rejection:** Ciphertext or tag alteration is immediately rejected with cryptographic verification failure.
7. **Missing-Key Recovery:** Unset or removed key produces `MISSING_KEYSTORE_KEY` failure and recovers gracefully.
8. **Fresh Key Recreation:** Generating a fresh key succeeds and allows subsequent authenticated operations.
9. **Isolated Test Cleanup:** All test keys, aliases, and directories are verified completely deleted following execution.

---

## 6. Default-Denied Networking & Zero-Socket Evidence

UID network accounting and kernel socket state were actively monitored across every stage of the pilot lifecycle:

### Socket Auditing (`/proc/net/*`)
Monitored protocols: TCP (`/proc/net/tcp`), TCP6 (`/proc/net/tcp6`), UDP (`/proc/net/udp`), UDP6 (`/proc/net/udp6`).
- **Cold Boot & Startup:** `0` sockets opened for UID `10538`.
- **Background/Foreground Lifecycle (Home & Resume):** `0` sockets opened.
- **Pilot Readiness Sheet Opened:** `0` sockets opened.
- **Synthetic Credential Entry:** `0` sockets opened.
- **Mock Observing Mode Execution:** `0` sockets opened.
- **Post-Emergency Disconnect & Wipe:** `0` sockets opened.
- **Cold Process Restart:** `0` sockets opened.

### OS-Level Network Accounting (`dumpsys netstats detail`)
- **Initial Baseline:** `0` bytes (Zero stats)
- **Observing Mode:** UID `10538` network delta: `0` bytes transmitted, `0` bytes received.
- **Final Netstats Delta:** `0` bytes transmitted, `0` bytes received.
- **Verdict:** Strict default-denied networking confirmed. Zero outbound requests, zero external DNS queries, zero observed connection attempts.

---

## 7. Runtime Smoke Testing of Both APKs

Both applications were independently smoke-tested on the physical device:

### Offline Application (`com.weback.robot`)
1. **Startup:** Clean launch with `OFFLINE` badge and default `DOCK` state.
2. **Robot Simulator Control Transitions:**
   - Tap `Clean`: Successfully transitioned to `CLEAN` / `Cleaning`.
   - Tap `Pause`: Successfully transitioned to `PAUSED` / `Paused`.
   - Tap `Resume`: Successfully resumed to `CLEAN` / `Cleaning`.
   - Tap `Dock`: Successfully returned to `DOCK` / `Docked`.
3. **Mock Pilot Workflow (Synthetic Only / Zero Network):**
   - Opened `Pilot Readiness (Offline / Mock)` sheet.
   - Initialized `MOCK-OFFLINE-PILOT-1` offline mock pilot.
   - Entered synthetic test account (`mock-pilot@offline.invalid`) and submitted probe.
   - Verified mock observing mode with local synthetic fixture data.
   - Executed `Emergency Disconnect & Wipe`; confirmed on-screen report (`Network Revoked=true, Storage Cleared=true, Simulator Restored=true`).
   - Closed sheet and returned cleanly to `OFFLINE` default dashboard.

### Pilot Application (`com.weback.robot.pilot`)
1. **Startup:** Clean launch with `OFFLINE` badge and `WeBack Robot Pilot (Read-Only)` title.
2. **Lifecycle:** Interrupted with Home key, brought to foreground; no UI crashes, socket leaks, or state distortion.
3. **Readiness Sheet:** Displayed `Read-Only Pilot Readiness` header, specifying offline mock fixture mode `MOCK-OFFLINE-PILOT-1` (`OFFLINE_MOCK_FIXTURE_ONLY_NO_NETWORK`).
4. **FLAG_SECURE Verification:** Captured screenshot while password entry was visible:
   - File `09_pilot_credential_entry_flag_secure.png` produced exactly `0` bytes (`screencap` blocked by Android OS window manager).
   - Window flags confirmed hardware-enforced `FLAG_SECURE` (`0x00002000`).
5. **Synthetic Credential Submission:** Entered `mock-pilot@offline.invalid` and synthetic password; tapped `Submit Probe`.
6. **Mock Observing Mode:** Entered `OBSERVING_READ_ONLY` mode displaying synthetic robot inventory (`offline_laser_01`).
7. **Emergency Disconnect & Wipe:**
   - Tapped `Emergency Disconnect & Wipe`.
   - On-screen report confirmed: `Network Revoked=true, Storage Cleared=true, Incomplete=NONE, Simulator Restored=true, ServerRevocationClaimed=false`.
   - App returned to main dashboard with `OFFLINE` badge.
   - Filesystem verification via `run-as com.weback.robot.pilot ls -la no_backup/auth_session_store`: returned `No such file or directory` (atomic local purge confirmed).
8. **Cold Process Restart:** Killed process via `am force-stop` and relaunched; confirmed app boots into default unauthenticated `OFFLINE` state (`isAuthorized == false`).

---

## 8. Verification Harness Lanes

1. **Baseline Candidate Lane (7 checks under approved baseline policy `e688b6fef...`):**
   - Run ID: `e52bd6ee-04b0-4c02-b9ae-1301efbe2e4f`
   - `spec-hygiene`: PASS (0.14s)
   - `harness-selftests`: PASS (17.23s, 195/195 tests)
   - `gradle-wrapper-validation`: PASS (0.06s)
   - `android-lint`: PASS (16.39s)
   - `android-unit-tests`: PASS (88.72s)
   - `android-build`: PASS (17.58s)
   - `apk-validation`: PASS (5.74s)
   - **Verdict:** **PASS (7/7 checks)**
2. **Proposed Fast Lane (11 checks under proposed policy `fd870ee6b...`):**
   - 11/11 checks PASS including pilot lint, pilot unit tests, pilot build, and pilot APK validation.
   - **Verdict:** **PASS (11/11 checks)**

---

## 9. Non-Destructive Rollback Readiness

Both packages were installed without clearing existing device data or uninstalling pre-existing applications.

If rollback is requested by the Product Owner:
```bash
adb -s RFCX90EZP3X uninstall com.weback.robot.pilot
adb -s RFCX90EZP3X uninstall com.weback.robot.pilot.test
adb -s RFCX90EZP3X uninstall com.weback.robot
```
Per user instructions, no uninstalls or data deletions were executed during this verification session.

---

## 10. Human T4 UAT Checklist for Product Owner

The following checklist is prepared for final Product Owner acceptance and G5 sign-off:

| # | Acceptance Requirement | Evidence Collected | Result | PO Sign-off |
| :--- | :--- | :--- | :--- | :--- |
| **UAT-01** | Physical Device Identity matches authorized target (`RFCX90EZP3X`, `SM-S911B`, SDK >= 31) | System props verified: `RFCX90EZP3X`, `SM-S911B`, SDK 34 | PASS | [ ] |
| **UAT-02** | Frozen APK Checksums match signed candidate digests | Programmatic `sha256sum -c` passes for all APKs and evidence ZIPs | PASS | [ ] |
| **UAT-03** | Side-by-side APK installation succeeds without data loss | `com.weback.robot` (UID 10536) and `com.weback.robot.pilot` (UID 10538) co-exist | PASS | [ ] |
| **UAT-04** | Manifest Permission Separation strictly enforced | Offline package has 0 external permissions (no INTERNET); Pilot has INTERNET only | PASS | [ ] |
| **UAT-05** | Hardware Keystore Oracle passes inside pilot package | `am instrument` passes `KeystoreHardwareSecurityLevelTest` (0.453s, 1/1 test) | PASS | [ ] |
| **UAT-06** | Default-Denied Networking confirmed via OS netstats | UID 10538 generated 0 sockets and 0 bytes TX / 0 bytes RX across all states | PASS | [ ] |
| **UAT-07** | Offline Robot Simulator controls function normally | Clean -> Pause -> Resume -> Dock transitions verified on offline app | PASS | [ ] |
| **UAT-08** | FLAG_SECURE protects credential entry window | Screenshot capture rejected (0 bytes); window flags confirmed `FLAG_SECURE` | PASS | [ ] |
| **UAT-09** | Offline Mock Pilot workflow operates on both APKs without live cloud | Mock observing mode loads synthetic fixture `offline_laser_01` locally on both `com.weback.robot` and `com.weback.robot.pilot` | PASS | [ ] |
| **UAT-10** | Emergency Disconnect & Wipe purges session storage | On-screen report confirmed; `no_backup/auth_session_store` verified deleted | PASS | [ ] |
| **UAT-11** | Cold Process Restart boots in OFFLINE default | `am force-stop` followed by cold boot initializes in OFFLINE mode | PASS | [ ] |
| **UAT-12** | Live Cloud Networking (`TEST-PILOT-414`) remains NOT_RUN | Zero live cloud traffic, zero production DNS queries, PR #11 unmerged | PASS | [ ] |

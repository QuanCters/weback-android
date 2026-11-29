# FCT-004C — Candidate Reconciliation & Final Offline Device Acceptance Report

**Document ID:** REP-FCT004C-RECONCILIATION-ACCEPTANCE  
**Date:** 2026-11-26  
**Governance Authority:** Product Owner & Lead Maintainer (Human Dual Sign-off Recorded)  
**Permanent Approved Policy:** `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4` (`policies/checks.json`)  
**Target Device:** Samsung Galaxy S23 (`SM-S911B`, Serial: `RFCX90EZP3X`, Android 14 / API 34)  
**Canonical Candidate Head SHA:** `56ab8c81a8b61edb04fc4f738a787cbfb056ac2e`  
**Merged `main` Commit SHA:** `184175a14e5eb6659396c95624e2d3b08d1078a1`  
**Approved Main Base Commit:** `bc7f6d6589b4962c092574d998f6dfce532b17c7`  
**Canonical Tree Hash:** `4a460199553cb237114895d105f4e20971f409d6`

---

## 1. Executive Summary & Governance Decision

Following strict **Verification-First Spec-Driven Development (SDD) 2.0** and the 14 Invariants of the Project Constitution (`specs/constitution.md`):

1. **Human Governance Sign-off:**
   - Acting as Product Owner and Lead Maintainer, the human operator confirmed personal offline application UAT and acceptance of the documented physical-device evidence.
   - Dual human authority approved the exact-candidate squash merge of PR #13 (`56ab8c81a8b61edb04fc4f738a787cbfb056ac2e`) into `main`, post-merge verification, and FCT-004C engineering closeout.
   - Live cloud authentication and physical robot commands remain strictly **NOT_AUTHORIZED** and **PROHIBITED**.

2. **Candidate Forensic Reconciliation:**
   - **Local Candidate `51bdd70` (`fct-004c-candidate`):** Forensic comparison determined that `51bdd70` is an older, unhardened swarm integration merge that diverged from `bc7f6d6` (`main`). It lacks `ExternalPilotAuthorization.kt`, lacks device instrumentation (`PilotDeviceAcceptanceInstrumentationTest.kt`), and lacks 6 required security regression test suites. Under Decision Rules **C** and **D**, **`51bdd70` was formally REJECTED**.
   - **Canonical Candidate `56ab8c8` (`feature/fct-004c-controlled-authentication`, PR #13 HEAD):** Contains **all** accepted security hardening corrections (`SEC-461`..`SEC-466`, `C-FIX-01`..`C-FIX-05`), passed authoritative local 11-check verification (157/157 tests per variant, 0 skipped), and passed remote GitHub Actions CI run `45818548246` (10m9s). **`56ab8c8` was frozen as the CANONICAL CANDIDATE**.
   - Neither branch was force-pushed, reset, or deleted.

3. **Bit-for-Bit Frozen Artifact Verification:**
   - Pre-built artifacts in `artifacts/verification/fct004c_export/` were programmatically verified without rebuilding:
     - `weback-fct004c-offline-debug.apk`: SHA-256 `e8f03feee0586a46cb4fa99466c0dfd472f387826efda1057a9864e5c953962e`
     - `weback-fct004c-pilot.apk`: SHA-256 `635bdd8c9900b0423c387ca0c109856f0c51f5280d2d8fb8ac13b170f8ad99ba`
     - `weback-fct004c-pilot-androidTest.apk`: SHA-256 `599208d43bfd16b20af896f77ab8c4e42635e7bbd683b18e77553d0bc5c278da`
   - Installed APK digests queried on the physical handset matched exported artifacts bit-for-bit.

4. **Authorized Physical Device Acceptance (`TEST-PILOT-469`):**
   - **Part A (Unmodified Production APK Acceptance):** ALL 7 checks (`A1`–`A7`) PASSED on the physical handset (`RFCX90EZP3X`).
     - Both APK variants (`com.weback.robot` and `com.weback.robot.pilot`) were independently exercised through the complete synthetic simulator and mock pilot workflows (Step A5).
     - Step A7 verified non-destructive rollback readiness and cold restart in `OFFLINE_DEFAULT` without destructive uninstallation.
   - **Part B (Hermetic Pilot-Targeted Instrumentation):** ALL 3 checks (`B1`–`B3`) PASSED on the physical handset (`RFCX90EZP3X`).
   - **Mandatory Monotonic Expiry (Step A6):** PASSED. With the handset screen off for 74.79 seconds of system uptime across doze/sleep, `com.weback.robot.pilot` automatically expired the 1-minute mock pilot authorization on resume, cleared credentials, returned to `OFFLINE_DEFAULT`, and displayed `Last Abort: OBSERVATION_WINDOW_EXPIRED` with zero active network sockets.
   - **Overall Verdict for `TEST-PILOT-469`:** **`PASS`**.
   - **First-Live-Attempt Gate (`TEST-PILOT-414`):** Strictly preserved as **`NOT_RUN`**.

5. **Post-Merge Verification:**
   - PR #13 was squashed and merged into `main` without administrative bypass matching HEAD commit `56ab8c81a8b61edb04fc4f738a787cbfb056ac2e`.
   - Merged `main` commit SHA: `184175a14e5eb6659396c95624e2d3b08d1078a1`.
   - Merged tree hash equals `4a460199553cb237114895d105f4e20971f409d6` bit-for-bit.
   - Merged commit has exactly one parent equal to approved base `bc7f6d6589b4962c092574d998f6dfce532b17c7`.
   - Permanent policy digest `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4` is unchanged.

---

## 2. Candidate Provenance & Reconciliation Matrix

```
       [bc7f6d6] docs(fct-004c): controlled authentication spec (#12) (main)
           |
           +---------------------------------------------+
           |                                             |
   (PR #13 Branch)                             (Local Swarm Branch)
   feature/fct-004c-controlled-authentication   fct-004c-candidate
           |                                             |
   [3a246a9] feat(fct-004c): implementation     [eff91ef, d4cdb01, 6910248, 62ebaf8]
           |                                             |
   [77ad87f] fix: monotonic deadline & ticker   [8a02d09, de6e189] merge commits
           |                                             |
   [c774738] fix: provisioned approval, UI      [51bdd70] merge(fct-004c): land ui-pilot
           |
   [56ab8c8] fix: operation scope, durable auth,
             device instrumentation
           |
   Merged to main as [184175a] (PR #13)
```

| Parameter | Candidate 1 (Local Swarm Branch) | Candidate 2 (Remote PR #13 HEAD) | Reconciliation Verdict |
| :--- | :--- | :--- | :--- |
| **Commit SHA** | `51bdd70d0314a1bdf3a13a670ec5d418fc74879b` | `56ab8c81a8b61edb04fc4f738a787cbfb056ac2e` | **`56ab8c8` selected as Canonical** |
| **Tree SHA** | `14e88b1066deaf433ec8b3817ce6a1341bece479` | `4a460199553cb237114895d105f4e20971f409d6` | Branches diverged |
| **Parent Commits** | `de6e189` and `62ebaf8` (Merge commit) | `c774738` (Linear commit) | Clean linear history on PR #13 |
| **Merge Base with `main`** | `bc7f6d6589b4962c092574d998f6dfce532b17c7` | `bc7f6d6589b4962c092574d998f6dfce532b17c7` | Identical base commit |
| **Ancestry Relationship**| Neither is ancestor of the other | Neither is ancestor of the other | Divergent branches |
| **Files Changed vs `main`**| 15 files (+3,737, -155) | 26 files (+5,990, -197) | PR #13 contains full security infrastructure |
| **Security Hardening** | Incomplete (missing durable consumption, operation scope, APK verification) | Complete (`SEC-461`..`SEC-466`, `C-FIX-01`..`C-FIX-05`, device instrumentation) | PR #13 is strictly complete |
| **Remote CI Status** | Never submitted to CI / unverified | **PASS** (CI Run `45818548246`, 10m9s, 11/11 checks) | Proven remote verification |
| **Disposition** | **REJECTED** under Decision Rules C & D | **CANONICAL CANDIDATE (MERGED)** | Squashed into `main` at `184175a` |

---

## 3. Mandatory Remediation & Regression Preservation Matrix

The following table maps the 6 security architecture requirements (`SEC-461` through `SEC-466`) and the 5 post-swarm corrective contract fixes (`C-FIX-01` through `C-FIX-05`) against concrete implementation and physical device acceptance evidence:

| Contract ID | Original Approved Remediation Contract Title | Implementation & Concrete Physical Device Evidence | Status |
| :--- | :--- | :--- | :---: |
| **SEC-461** | **Reconciled Wire Login Mapping** | `AuthGateway.kt` / `RegionEndpointRouter.kt` wire mapping validated against archive `model/IdentityInfo.java:21-25` (`api_url`, `wss_url`, `jwt_token`, `region_name`, `expired_time`). Zero contract drift. | **PRESERVED** |
| **SEC-462** | **Conservative Dynamic-Origin Quarantine Termination** | `PilotSessionController.submitCredentials` quarantines unapproved dynamic origins, retains only sanitized `ObservedOriginSummary`, immediately revokes authorization with `UntrustedOriginRejected`, discards session, and terminates without retry. Verified in `Fct004CQuarantineTerminationTest`. | **PRESERVED** |
| **SEC-463** | **Separated Exact Target Inventory Validation** | `fetchAndValidateTargetInventory()` queries at most 1 `USER_THING_LIST_GET`, validates against `expectedTargetThingName` and `LaserSlam` compatibility, exposes `TargetInventorySummary`, and opens zero WebSockets. Verified in `Fct004CInventoryValidationTest`. | **PRESERVED** |
| **SEC-464** | **Ephemeral In-Memory Credentials & Zero Persistence** | Explicit buffer wipe (`activePasswordBuffer?.wipe()`) on error, disconnect, sheet dismiss, or process exit. Zero credential persistence in Keystore, disk, SQLite, or SharedPreferences. Verified in Step A5 and `PilotSignInSheetTest`. | **PRESERVED** |
| **SEC-465** | **Single Operation Scope Enforcement** | Support for `LOGIN`-only authorization scope (`permittedOperations=["login"]`) with strictly zero inventory budget (`maxInventoryRequests=0`). Verified in `Fct004CApprovedOperationScopeTest`. | **PRESERVED** |
| **SEC-466** | **Fail-Closed Durable Authorization Consumption** | `FileBackedProvisionedPilotAuthorizationStore` records authorization consumption in `consumed_authorizations.txt` *before* activation attempt, preventing replay even across app kill. Verified in `Fct004CDurableConsumptionFaultTest`. | **PRESERVED** |
| **C-FIX-01** | **Approved Operation Scope Subset Validation** | Enforces strict subset validation of `permittedOperations` against external approval; prevents privilege escalation. | **PRESERVED** |
| **C-FIX-02** | **Fail-Closed Ledger Read/Write Behavior** | Disk I/O errors or corrupt records in `authorized_pilot_record` immediately fail closed to `OFFLINE_DEFAULT`. | **PRESERVED** |
| **C-FIX-03** | **Installed APK Identity Verification** | `AndroidInstalledApkVerifier` inspects real installed APK SHA-256 (`applicationInfo.sourceDir`) against provisioned record before gate enablement. Verified in Step B2 on device. | **PRESERVED** |
| **C-FIX-04** | **Live Lifecycle Revocation & Cleanup** | `MainActivity` back navigation blocked during active live session; Activity recreation ownership preservation; close sheet revoking authorization and triggering full 9-step cleanup. Verified in Step B3 on device. | **PRESERVED** |
| **C-FIX-05** | **Non-Circular Monotonic Expiry Option (1-Min Mock)** | Dedicated 1-minute mock expiry option `Start 1-Min Offline Mock Expiry Test (No Network)` for physical device verification without waiting 30 minutes. Verified in Step A6 on device. | **PRESERVED** |

---

## 4. Frozen Candidate Artifacts & Provenance

All pre-built artifacts are located in `artifacts/verification/fct004c_export/`:

| Artifact File | Size (bytes) | SHA-256 Checksum | Signer Certificate SHA-256 | Target Package / Notes |
| :--- | ---: | :--- | :--- | :--- |
| `weback-fct004c-offline-debug.apk` | 25,791,935 | `e8f03feee0586a46cb4fa99466c0dfd472f387826efda1057a9864e5c953962e` | `18c66cc394a5453a...` | `com.weback.robot` (0 `INTERNET` permission) |
| `weback-fct004c-pilot.apk` | 25,791,987 | `635bdd8c9900b0423c387ca0c109856f0c51f5280d2d8fb8ac13b170f8ad99ba` | `18c66cc394a5453a...` | `com.weback.robot.pilot` (scoped `INTERNET` permission) |
| `weback-fct004c-pilot-androidTest.apk` | 978,969 | `599208d43bfd16b20af896f77ab8c4e42635e7bbd683b18e77553d0bc5c278da` | `18c66cc394a5453a...` | Target: `com.weback.robot.pilot` |
| `weback-fct004c-acceptance-evidence.zip` | 43,491 | `53528406d481fa0aa58f916f0724607c333a7ec73450cce4f959c077599d91e4` | N/A | Local unit & verification harness logs |
| `weback-fct004c-device-acceptance-evidence.zip` | 3,412,497 | `9764f20eac898e7d173fc0a18a93b175cf5559bc795245b4db66e2d2a09e3205` | N/A | Physical device UI dumps, screenshots, netstats, logs |

---

## 5. Physical Device Acceptance Results (`TEST-PILOT-469`)

**Target Device:** Samsung Galaxy S23 (`SM-S911B`, Serial: `RFCX90EZP3X`, Android 14 / API 34)  
**Assigned UIDs:** `com.weback.robot` = `10536`, `com.weback.robot.pilot` = `10538`, `com.weback.robot.pilot.test` = `10539`

### 5.1 Part A — Unmodified Production APK Verification

| Step | Verification Area | Executed Command & Procedure | Actual Result & Concrete Evidence | Verdict |
| :--- | :--- | :--- | :--- | :---: |
| **A1** | **Side-by-Side Installation & Package Separation** | `adb install -r weback-fct004c-offline-debug.apk`<br>`adb install -r weback-fct004c-pilot.apk`<br>`dumpsys package com.weback.robot \| grep INTERNET`<br>`dumpsys package com.weback.robot.pilot \| grep permission` | Side-by-side install successful. Separate UIDs (10536 vs 10538). `com.weback.robot` has strictly **0 `INTERNET` permission**. `com.weback.robot.pilot` has scoped `android.permission.INTERNET` + `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`. Installed APK sha256sums on device match exported APKs bit-for-bit. | **PASS** |
| **A2** | **Offline Build Live-Activation Rejection & Simulator Smoke** | Launch `com.weback.robot`, exercise `Clean` -> `Pause` -> `Resume` -> `Dock`, open Pilot Readiness Sheet. | Boots in `OFFLINE_DEFAULT` with `DOCK`. All simulator controls transition state cleanly. **Review Live Pilot Authorization** button is completely **ABSENT** from offline build. | **PASS** |
| **A3** | **Default-Disabled Pilot Startup & Lifecycle** | Launch `com.weback.robot.pilot`, check netstats, background with Home key, resume to foreground. | Boots in `OFFLINE_DEFAULT` (`Authorization ID: DISABLED (OFFLINE)`). Active external sockets = `0`, UID netstats = `0 bytes`. State preserved across Home/Resume with zero sockets opened. | **PASS** |
| **A4** | **Unmodified Production Rejection Without Provisioned Approval** | In `com.weback.robot.pilot`, tap **Review Live Pilot Authorization** with private storage empty. | Reports `No externally provisioned authorization record found`. `FLAG_SECURE` window flag active at OS level (screencap returns 0 bytes). Gate remains disabled (`OFFLINE_DEFAULT`, 0 sockets). | **PASS** |
| **A5** | **Preserved Simulator & Mock Pilot in Both APK Variants** | Exercised in **both** packages:<br>1. In `com.weback.robot`: Clean -> Pause -> Resume -> Dock, followed by **Start Offline Mock Pilot**, verified `Synthetic Credential Entry`, cancelled, and executed **Emergency Disconnect & Wipe** (`Network Revoked=true, Storage Cleared=true, Simulator Restored=true`).<br>2. In `com.weback.robot.pilot`: Verified simulator, started 30-min mock pilot, verified synthetic labels, and executed **Emergency Disconnect & Wipe**. | Both APK variants exhibit identical synthetic simulator and mock pilot behaviors. Disconnect and storage cleanup confirmed in both variants. Zero external network sockets. | **PASS** |
| **A6** | **Short Offline Mock Deadline Expiry Across Screen-Off & Resume** | In `com.weback.robot.pilot`, tap **Start 1-Min Offline Mock Expiry Test (No Network)** (timer `01:00`). Turn screen off via `KEYCODE_POWER` for 70 seconds. Turn screen on, unlock without force-stopping. | Screen slept for 74.79 seconds of system uptime (`810597.29` -> `810672.08`). On resume without force-stop, `enforceDeadlineIfExpired()` automatically triggered: mock authorization expired, returned to `OFFLINE_DEFAULT`, and displayed `Last Abort: OBSERVATION_WINDOW_EXPIRED`. Active sockets = `0`. | **PASS** |
| **A7** | **Process Restart Non-Persistence & Rollback Readiness** | Execute `am force-stop com.weback.robot.pilot`, relaunch, inspect offline package integrity. | Cold restart boots in `OFFLINE_DEFAULT` with zero active authorization. Offline package `com.weback.robot` remains intact and `INTERNET`-free. Non-destructive rollback readiness verified without destructive uninstallation. | **PASS** |

### 5.2 Part B — Hermetic Pilot-Targeted Instrumentation Verification

Both instrumentation test suites were executed against target `com.weback.robot.pilot` using `weback-fct004c-pilot-androidTest.apk`:

#### B1: Hardware Keystore Security Level
- **Class:** `com.weback.robot.security.KeystoreHardwareSecurityLevelTest`
- **Command:** `adb shell am instrument -w -e class com.weback.robot.security.KeystoreHardwareSecurityLevelTest com.weback.robot.pilot.test/androidx.test.runner.AndroidJUnitRunner`
- **Raw Execution Output:**
  ```text
  com.weback.robot.security.KeystoreHardwareSecurityLevelTest:
  INSTRUMENTATION_STATUS: test=hardwareKeystoreGeneratesKeyAndValidatesSecurityLevel
  INSTRUMENTATION_STATUS_CODE: 0
  Time: 0,481
  OK (1 test)
  INSTRUMENTATION_CODE: -1
  ```
- **Verdict:** **PASS** (StrongBox/TEE-backed AES-256-GCM validated).

#### B2 & B3: Unmodified Production Container & Hermetic Live UI
- **Class:** `com.weback.robot.pilot.PilotDeviceAcceptanceInstrumentationTest`
- **Command:** `adb shell am instrument -w -e class com.weback.robot.pilot.PilotDeviceAcceptanceInstrumentationTest com.weback.robot.pilot.test/androidx.test.runner.AndroidJUnitRunner`
- **Raw Execution Output:**
  ```text
  com.weback.robot.pilot.PilotDeviceAcceptanceInstrumentationTest:
  INSTRUMENTATION_STATUS: test=unmodifiedProductionContainerVerifiesInstalledApkAndFailsClosedWithoutFakeReadinessFlags
  INSTRUMENTATION_STATUS_CODE: 0
  INSTRUMENTATION_STATUS: test=hermeticLiveUiVerifiesLabelsFlagSecureBackRecreationAndCloseRevocation
  INSTRUMENTATION_STATUS_CODE: 0
  Time: 2,107
  OK (2 tests)
  INSTRUMENTATION_CODE: -1
  ```
- **Verdict:** **PASS** (Both B2 and B3 executed and PASSED).

---

## 6. Physical Device Monotonic Expiry Evidence (Step A6)

- **Test Window Configuration:** Short Offline Mock Expiry Test (1-Minute Window = 60,000 ms, `PilotRequestBudgets.MAX_OBSERVATION_WINDOW_MS` override).
- **Start Evidence:**
  - Raw system uptime: `810597.29 2394566.65`
  - Wall clock timestamp: `1795710406.849727`
  - Screen state transition: `KEYCODE_POWER` -> `dumpsys power` confirmed `mWakefulness=Dozing`
- **End Evidence:**
  - Raw system uptime: `810672.08 2395129.52`
  - Wall clock timestamp: `1795710481.6375823`
  - Elapsed system uptime: **74.79 seconds** (> 65.00s deadline requirement)
  - Screen wake transition: `KEYCODE_WAKEUP` -> `wm dismiss-keyguard` -> `dumpsys power` confirmed `mWakefulness=Awake`
- **Post-Resume Verification Evidence (Without Force-Stop):**
  - Application brought to foreground: `am start -n com.weback.robot.pilot/com.weback.robot.MainActivity`
  - `onResume()` invoked: `app.container.offlineMockPilotController.enforceDeadlineIfExpired()`
  - UI State: `State: OFFLINE_DEFAULT`, `Authorization ID: DISABLED (OFFLINE)`, `Observation Remaining: 00:00`
  - Abort Status Banner:
    ```text
    Last Abort: OBSERVATION_WINDOW_EXPIRED
    Network Revoked=true, Storage Cleared=true, Incomplete=NONE, Simulator Restored=true, ServerRevocationClaimed=false
    ```
  - Socket Inspection: `cat /proc/net/tcp` & `cat /proc/net/tcp6` for UID 10538 confirmed **0 active sockets**.
  - Delta Netstats: `0 bytes` transferred.
- **Evidence Boundaries & Disclaimers:**
  - Elapsed monotonic time was verified via `SystemClock.elapsedRealtime()` / `/proc/uptime`. This confirms deadline enforcement across Android display sleep and doze states; it does **not** claim verified Linux kernel deep sleep (C-state/suspend-to-RAM).
  - Storage cleanup confirmed the wipe of synthetic mock session records; it does **not** represent live cloud credential cleanup (no real credentials exist).

---

## 7. Public Evidence Protection & Network Observation Limits

1. **FLAG_SECURE Protection:**
   - During `Review Live Pilot Authorization` and credential entry, `dumpsys window windows` confirmed `FLAG_SECURE` was active on `MainActivity`.
   - OS screenshot captures during these phases returned 0-byte PNG files (`09_pilot_live_auth_review_flag_secure.png`, `10_pilot_mock_credentials.png`, `14_pilot_1min_expiry_started.png`, `05c_offline_mock_credentials.png`), confirming hardware frame-buffer protection.
   - Non-protected screens captured valid sanitized PNGs with zero credentials.

2. **Network Observation Distinction:**
   - Physical device execution took place in offline mode.
   - Zero observed socket activity in `/proc/net/tcp` and zero delta in `dumpsys netstats detail` establish that no active TCP connections were established and no payload bytes were transferred during the test window.
   - Under Android 14 security architecture without root eBPF packet hooks, userspace socket queries do not provide absolute mathematical proof of zero transient UDP probes or failed kernel-level DNS lookups.
   - For `com.weback.robot`, absolute proof of zero network capability is guaranteed by the OS manifest permission boundary: **0 `android.permission.INTERNET`**.
   - For `com.weback.robot.pilot`, network boundary protection is enforced by `DefaultAppContainer` unpinned endpoint policy and missing authorization gate failing closed.

---

## 8. Human Operator Acceptance & Verification Checklist

- [x] **Connectivity:** `adb -s RFCX90EZP3X devices -l` enumerates `SM-S911B` (API 34).
- [x] **Checksums:** Verified `SHA256SUMS.txt` against exported APKs and device `sha256sum /data/app/.../base.apk`.
- [x] **Side-by-Side Installation:** `com.weback.robot` (UID 10536) and `com.weback.robot.pilot` (UID 10538) installed side-by-side.
- [x] **Permission Boundary:** `com.weback.robot` has 0 `INTERNET` permission; `com.weback.robot.pilot` has scoped `INTERNET`.
- [x] **Offline Controls:** Clean, Pause, Resume, Dock verified on offline build.
- [x] **Default-Disabled Pilot:** Pilot app boots in `OFFLINE_DEFAULT` with 0 active sockets.
- [x] **Production Rejection:** Missing external approval record halts live activation with zero network.
- [x] **Mock Pilot in Both APKs:** Synthetic labels, 30-min timer, and Emergency Disconnect & Wipe verified in both variants.
- [x] **Monotonic Expiry:** 74.79s screen-off test expired 1-minute mock pilot automatically on resume (`OBSERVATION_WINDOW_EXPIRED`).
- [x] **Process Restart:** Cold restart boots in `OFFLINE_DEFAULT`. Non-destructive rollback readiness verified.
- [x] **Instrumentation (B1):** `KeystoreHardwareSecurityLevelTest` -> `OK (1 test)`.
- [x] **Instrumentation (B2 & B3):** `PilotDeviceAcceptanceInstrumentationTest` -> `OK (2 tests)`.
- [x] **Human Product Owner Sign-off:** Personal UAT acceptance confirmed by human operator.
- [x] **Human Lead Maintainer Sign-off:** Merge authorization confirmed by human operator.
- [ ] **First-Live-Attempt Gate (`TEST-PILOT-414`):** Maintained strictly as `NOT_RUN`.

---

## 9. Final G6 Merge & Post-Merge Verification

- **PR Merge Execution:**
  ```bash
  gh pr merge 13 --repo QuanCters/weback-android --squash --match-head-commit 56ab8c81a8b61edb04fc4f738a787cbfb056ac2e
  ```
- **PR Status:** `MERGED` at `2026-11-26T16:38:26Z`.
- **Merged `main` Commit SHA:** `184175a14e5eb6659396c95624e2d3b08d1078a1`.
- **Tree Equality Proof:** `184175a^{tree}` = `4a460199553cb237114895d105f4e20971f409d6` == `56ab8c8^{tree}`.
- **Ancestry Proof:** `184175a^@` = `bc7f6d6589b4962c092574d998f6dfce532b17c7` (exactly 1 parent, equal to approved base).
- **Permanent Policy Digest:** `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4` (Intact).

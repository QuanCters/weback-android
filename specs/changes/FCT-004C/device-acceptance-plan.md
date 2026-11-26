# FCT-004C Pre-Live Physical-Device Acceptance Plan (`NOT_RUN` — Human-Operated Gate)

- **Change ID:** `FCT-004C`
- **Milestone:** `FCT-004C`
- **Document ID:** `SPEC-DEV-ACCEPT-FCT004C`
- **Risk Tier:** `T4 (Critical Risk — Live Network Admission & Credential Entry)`
- **Acceptance Oracles Covered:** `TEST-PILOT-469` (includes unresolved `FCT-004B` `TEST-PILOT-460` physical-device checks; `NOT_RUN` in CI)
- **Provenance & Governance:** [proposal.md](proposal.md) | [requirements.md](requirements.md) | [validation.md](validation.md) | [external-pilot-authorization.md](external-pilot-authorization.md) | [FCT-004B device-acceptance-plan.md](../FCT-004B/device-acceptance-plan.md)

---

## 1. Remaining Limitation Carried Forward from FCT-004B

- **JVM vs Physical-Device Monotonic Expiry Gap:** In FCT-004B, deterministic JVM monotonic deadline expiry (`TEST-PILOT-455`) passed using virtual clocks, whereas physical-device offline acceptance (`TEST-PILOT-460`)—including physical-device `SystemClock.elapsedRealtime()` monotonic deadline expiry—remained `NOT_RUN`.
- **Mandatory FCT-004C Pre-Live Rule:** Before any authorized live Grit Cloud execution (`TEST-PILOT-414` or any FCT-004C live run), a human operator MUST execute this entire offline physical-device checklist (`TEST-PILOT-469`) on target Android >= 12 (`minSdk = 31`) hardware and record `offline_device_checklist_passed: true` and `physical_device_monotonic_expiry_verified: true` in the external authorization record.
- **Anti-Substitution Invariant (`AC-467.2`):** Cold process restart (`am force-stop` + relaunch) **MUST NOT** substitute for actual elapsed-realtime monotonic deadline expiry verification. Both behaviors must be verified independently.

---

## 2. Preconditions & Hard Stops

1. **Candidate Artifacts Verified Locally Before Transfer:**
   - Offline debug APK (`com.weback.robot`, validated with `python3 verification/checks/apk_validator.py --connectivity-policy offline`)
   - Isolated pilot APK (`com.weback.robot.pilot`, validated with `python3 verification/checks/apk_validator.py --connectivity-policy pilot`)
   - Pilot instrumentation APK (`com.weback.robot.pilot.test`, runner `androidx.test.runner.AndroidJUnitRunner`)
   - Matching `.sha256` checksums verified before `adb install`.
2. **Explicit Human Authorization:** Physical Android >= 12 (`API >= 31`) execution requires explicit human authorization.
3. **Zero Real Cloud Access Required for `TEST-PILOT-469`:** All steps below execute strictly offline (using `OFFLINE_MOCK_FIXTURE` or local loopback/test instrumentation) with **zero** real Grit Cloud credentials, **zero** production DNS queries, and **zero** physical robot connectivity.
4. **Hard Stops:**
   - Zero ADB or physical-device execution without explicit human authorization.
   - Do NOT rely on `logcat` alone as proof of zero network traffic; verify OS-level kernel/network accounting (`dumpsys netstats detail`, `/proc/net/*`).
   - Do NOT execute `adb uninstall` or destructive app-data wipes without separate rollback authorization.

---

## 3. `TEST-PILOT-469` — Mandatory Pre-Live Offline Physical-Device Checklist

| Step | Verification Area | Human-Operated Procedure & Commands | Independent Acceptance Oracle |
| :--- | :--- | :--- | :--- |
| **1** | **Side-by-Side APK Verification & Install** | `sha256sum -c <offline-apk>.sha256 <pilot-apk>.sha256`<br>`adb install <offline-apk>`<br>`adb install <pilot-apk>` | Both APKs install cleanly (`Success`) on the same Android >= 12 device without permission or provider collisions. |
| **2** | **Identity, Manifest & Permission Separation** | `adb shell pm list packages \| grep weback`<br>`adb shell dumpsys package com.weback.robot`<br>`adb shell dumpsys package com.weback.robot.pilot` | `com.weback.robot` declares **zero** `android.permission.INTERNET`; `com.weback.robot.pilot` declares strictly `android.permission.INTERNET` (zero Bluetooth/location/Wi-Fi permissions). Distinct launcher names (`WeBack Robot Control` vs `WeBack Robot Pilot (Read-Only)`) and distinct OS `userId`s. |
| **3** | **Default `OFFLINE_DEFAULT` Startup & Zero Production Network** | Record `$PILOT_UID`, capture baseline `adb shell dumpsys netstats detail \| grep -A 5 "uid=$PILOT_UID"`, launch `com.weback.robot.pilot/com.weback.robot.MainActivity`, wait 30s without activating pilot controls, then re-check `dumpsys netstats detail` and `adb shell cat /proc/net/tcp /proc/net/tcp6 /proc/net/udp /proc/net/udp6 \| grep " $PILOT_UID "`. | App boots in `OFFLINE_DEFAULT`. OS accounting shows `rb=0 rp=0 tb=0 tp=0` and zero sockets for `$PILOT_UID`. |
| **4** | **Isolated Storage & Hardware Keystore (`KeystoreHardwareSecurityLevelTest`)** | `adb install -t <pilot-androidTest-apk>`<br>`adb shell am instrument -w -e class com.weback.robot.security.KeystoreHardwareSecurityLevelTest com.weback.robot.pilot.test/androidx.test.runner.AndroidJUnitRunner` | `OK (1 test)`, exit code `0`. Confirms TEE/StrongBox AES-256-GCM key backing, non-exportability, tamper rejection, and isolated `no_backup/auth_session_store` separation from `com.weback.robot`. |
| **5** | **`FLAG_SECURE` Display Protection (`REQ-PILOT-462`)** | Enter active `AuthorizedReady` credential entry screen (via `OFFLINE_MOCK_FIXTURE` or local test harness). While password input is visible, run:<br>`adb shell screencap -p /sdcard/pilot_sec_test.png \|\| echo "SCREENCAP_BLOCKED"`<br>Then dismiss/cancel credential entry and repeat `screencap` on dashboard. | During credential entry (`AuthorizedReady`), OS blocks screen capture/mirroring (`FLAG_SECURE` active; `screencap` fails or yields protected/black capture). After exiting credential entry, `FLAG_SECURE` is cleared and normal dashboard capture succeeds. |
| **6** | **Preserved Offline Simulator & Mock Pilot Workflow** | Verify `Clean`, `Pause`, `Resume`, `Dock` on simulator dashboard in both `com.weback.robot` and `com.weback.robot.pilot`. In `PilotReadinessSheet`, run **Start Offline Mock Pilot** (`OFFLINE_MOCK_FIXTURE`) through synthetic sign-in, inventory refresh, and read-only fixture observation, then check `dumpsys netstats detail`. | Simulator controls work identically in both APKs; mock pilot workflow functions end-to-end with `OFFLINE_MOCK_FIXTURE_ONLY_NO_NETWORK` label and `0` OS network bytes/packets. Live pilot activation remains disabled in `com.weback.robot` (`PILOT_INTERNET_CAPABLE = false`). |
| **7** | **Mandatory Physical-Device `SystemClock.elapsedRealtime()` Monotonic Expiry (`TEST-PILOT-469`)** | Activate a bounded offline mock pilot (or isolated loopback/test-clock session) with a short finite monotonic observation window on the physical device (do **NOT** force-stop the app). Turn the device screen off / allow real device uptime (`SystemClock.elapsedRealtime()`, including deep sleep / Doze if applicable) to pass `observationDeadlineElapsedMs`. Unlock and inspect `PilotReadinessSheet`, `no_backup/auth_session_store`, and sanitized export.<br>*(Verify independently from Step 8; cold restart MUST NOT substitute for real elapsed-realtime expiry.)* | Session automatically expires at or immediately upon reaching `SystemClock.elapsedRealtime() >= observationDeadlineElapsedMs`, transitions to `OFFLINE_DEFAULT` with `Last Abort: OBSERVATION_WINDOW_EXPIRED`, clears active transports and token store (`storageCleared=true`), clears `EphemeralPasswordBuffer`, does **not** claim remote server-side bearer token revocation (`serverSideTokenRevocationClaimed=false`), and refuses further gated calls without new authorization. |
| **8** | **Cold Process Restart Non-Persistence (Separate Check)** | While a mock pilot session is active, run:<br>`adb shell am force-stop com.weback.robot.pilot`<br>`adb shell am start -n com.weback.robot.pilot/com.weback.robot.MainActivity` | App restarts cleanly in `OFFLINE_DEFAULT` (`isAuthorized == false`) and never restores prior pilot authorization across process termination. |
| **9** | **Emergency Disconnect & Wipe + Safe Rollback Readiness** | During an active session, tap **Emergency Disconnect & Wipe** and inspect `no_backup/auth_session_store` + sanitized report. Verify `com.weback.robot` remains `INTERNET`-free (`adb shell dumpsys package com.weback.robot \| grep INTERNET \|\| echo "NO_INTERNET_CONFIRMED"`). *(Only run `adb uninstall` under separate rollback authorization.)* | Immediate return to `OFFLINE_DEFAULT`, network revoked immediately, storage cleared, offline simulator restored, and zero secrets retained in logs/exports. |

---

## 4. Gate Separation from Live Cloud Execution (`NOT_RUN`)

- Passing `TEST-PILOT-469` (Steps 1–9 above) satisfies only the **offline physical-device readiness precondition** (`physical_device_monotonic_expiry_verified = true`, `offline_device_checklist_passed = true`).
- Live Grit Cloud execution against `https://user.grit-cloud.com/prod/oauth` or `https://user.grit-cloud.cn/prod/oauth` remains strictly **`NOT_RUN`** and unauthorized until:
  1. All FCT-004C automated policy checks pass (`policies/checks.json`);
  2. All 9 steps of `TEST-PILOT-469` pass on the designated Android >= 12 physical device; and
  3. Product Owner and Lead Maintainer countersign a populated [external-pilot-authorization.md](external-pilot-authorization.md) bound to the exact candidate commit SHA, verified pilot APK SHA-256, isolated test account, and target `LaserSlam` `thing_name` with zero-WebSocket budgets (`max_initial_ws_connections: 0`, `max_ws_reconnect_attempts: 0`, `max_observation_window_ms <= 900000`).

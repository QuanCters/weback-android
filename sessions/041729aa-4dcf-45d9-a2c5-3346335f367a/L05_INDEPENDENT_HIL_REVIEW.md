# Stage L05 Hardware Acceptance Independent Verification Audit

- **Specification Reference:** `LOC-001` rev `1.3.0`, Task 7 (Hardware Acceptance), Risk Tier T4 (Critical Risk)
- **Audit Agent:** Independent Verification Agent
- **Audited Session:** `041729aa-4dcf-45d9-a2c5-3346335f367a`
- **Audit Timestamp:** 2026-11-29T09:23:45Z
- **Audited Hardware Target:** Samsung Galaxy S23 (SM-S911B, Serial `RFCX90EZP3X`, Android 14 / API 34) & Rapido R8S Robot
- **Final Recommended Gate Verdict:** **`L05_PARTIAL_PASS_AWAITING_REQUIRED_EVIDENCE`**

---

## 1. Executive Summary

This independent verification audit evaluated the ten Stage L05 deliverables submitted for the WeBack Android local read-only streaming integration (`LOC-001` rev 1.3.0, Task 7). The scope of L05 is Hardware-in-the-Loop (HIL) acceptance under Risk Tier T4, governed by the Prime Directive of Verification-First Spec-Driven Development (SDD) 2.0, Rule 4 (Verification Integrity / Fail-Closed Verification), and Rule 5 (Security & Privacy Non-Negotiables).

### Audit Verdict Summary
- **Binary & Coordinate Authenticity:** **VERIFIED (PASS)** — Perfect match across landed git commits, tree objects, policy signatures, build outputs, and on-device installed binary digests.
- **HIL-01 (Trust Boundaries, Consent, Negative Inputs, & Control Suppression):** **VERIFIED (PASS)** — 21 of 21 assertions verified with empirical screenshot hashes and UI automator validation dumps.
- **HIL-02 (Physical Map Reception):** **VERIFIED (NOT_RUN_AWAITING_HUMAN_ENDPOINT_CONFIRMATION)** — Correctly gated fail-closed; no unauthorized blind network probing was attempted.
- **HIL-03 (Receive-Only Network Wire Audit):** **VERIFIED (INCONCLUSIVE_AWAITING_ROUTER_CAPTURE)** — Correctly reported inconclusive due to host WSL2 virtual subnet isolation and unrooted device constraints; strictly zero fabricated captures or false PASS claims.
- **HIL-04 & HIL-05 (Lifecycle Teardown & Second Session Recovery):** **VERIFIED (NOT_RUN_DEPENDS_ON_HIL_02)** — Accurately gated on completion of live stream reception.
- **Privacy, Persistence, & Cleanliness:** **VERIFIED (PASS)** — On-device sandbox inspection confirmed zero persisted credentials, zero saved maps, and zero logcat data leaks.
- **Safety Compliance:** **VERIFIED (PASS)** — Strict enforcement of zero robot movement commands, zero subnet scanning, and zero household data exposure in Git.

**Overall Determination:** The submission demonstrates exemplary verification integrity and strict fail-closed discipline. The recommended verdict is **`L05_PARTIAL_PASS_AWAITING_REQUIRED_EVIDENCE`**.

---

## 2. Coordinate, Commit, and Binary Provenance Verification

An independent cryptographic and repository audit was conducted across the canonical repository, the local candidate build worktree, and the physical test device attached via ADB.

| Artifact / Coordinate | Required / Expected Value | Independently Verified Value | Integrity Check |
| :--- | :--- | :--- | :--- |
| **Landed Canonical Main** | `68d2aea811b554a3a9dff4f9b02fe88394fd4c80` | `68d2aea811b554a3a9dff4f9b02fe88394fd4c80` | **MATCH (PASS)** |
| **Accepted Candidate Commit** | `0eef66be8545064279766e0cef7642c44f698a9b` | `0eef66be8545064279766e0cef7642c44f698a9b` | **MATCH (PASS)** |
| **Canonical Tree Object** | `cb7dbf916d2cb759f5f39b977852264ae6489d9b` | `cb7dbf916d2cb759f5f39b977852264ae6489d9b` | **MATCH (PASS)** |
| **Policy Checks Hash (`policies/checks.json`)** | `84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24` | `84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24` | **MATCH (PASS)** |
| **Worktree Local APK SHA-256** | `f490a36451650d1f1cd2812cfb0336d7619eb60b6b274f6e940785c84096e0c9` | `f490a36451650d1f1cd2812cfb0336d7619eb60b6b274f6e940785c84096e0c9` | **MATCH (PASS)** |
| **Physical Device Serial** | `RFCX90EZP3X` | `RFCX90EZP3X` (Samsung SM-S911B) | **ONLINE / VERIFIED** |
| **Device Installed APK Path** | `/data/app/~~Vb1MkdnWW7YNUylVD46yFg==/com.weback.robot.local-7IjlVAB3RyTHkdjT9DALOg==/base.apk` | Present on device filesystem | **VERIFIED** |
| **Device Installed APK SHA-256** | `f490a36451650d1f1cd2812cfb0336d7619eb60b6b274f6e940785c84096e0c9` | `f490a36451650d1f1cd2812cfb0336d7619eb60b6b274f6e940785c84096e0c9` | **MATCH (PASS)** |
| **Granted Permissions** | `android.permission.INTERNET` only | Verified via `dumpsys package` (0 location, 0 bluetooth, 0 wifi-state) | **CONFORMANT** |

**Auditor Finding:** The APK running on physical phone `RFCX90EZP3X` is bit-for-bit identical to the candidate build from PR #23 landed on canonical `main`.

---

## 3. Independent Audit of HIL-01: Trust Boundaries, Consent, & Control Suppression

The HIL-01 suite verifies that the UI strictly enforces trust boundaries, validates network target inputs, mandates explicit manual consent, invalidates consent on mutation or backgrounding, and completely suppresses robot control capabilities.

### Detailed Assertion Audit Matrix (21 of 21 Assertions)

| Test Assertion ID | Spec Requirement | Expected Behavior | Observed Result | Auditor Status |
| :--- | :--- | :--- | :--- | :--- |
| `HIL-01.1-INITIAL-STATE` | `AC-510.2` / `REQ-LOCAL-507` | Initial state IDLE, `LOCAL READ-ONLY` badge visible, unauthenticated warning visible, Connect Live disabled | `state=IDLE`, `badge=True`, `connect_enabled=False`, `warning=True` | **PASS** |
| `HIL-01.2-INVALID-EMPTY` | `AC-507.2` / `REQ-LOCAL-507` | Empty input `""` keeps Connect Live disabled regardless of consent | `connect_live_enabled=False` | **PASS** |
| `HIL-01.2-INVALID-PUBLIC_DNS` | `AC-507.2` / `REQ-LOCAL-507` | Public WAN IP `8.8.8.8` rejected; Connect Live disabled | `connect_live_enabled=False` | **PASS** |
| `HIL-01.2-INVALID-LOOPBACK` | `AC-507.2` / `REQ-LOCAL-507` | Loopback `127.0.0.1` rejected; Connect Live disabled | `connect_live_enabled=False` | **PASS** |
| `HIL-01.2-INVALID-LINK_LOCAL` | `AC-507.2` / `REQ-LOCAL-507` | Link-local `169.254.1.1` rejected; Connect Live disabled | `connect_live_enabled=False` | **PASS** |
| `HIL-01.2-INVALID-CGNAT` | `AC-507.2` / `REQ-LOCAL-507` | CGNAT `100.64.0.1` rejected; Connect Live disabled | `connect_live_enabled=False` | **PASS** |
| `HIL-01.2-INVALID-NETWORK_ADDR` | `AC-507.2` / `REQ-LOCAL-507` | Subnet network address `192.168.1.0` rejected; Connect Live disabled | `connect_live_enabled=False` | **PASS** |
| `HIL-01.2-INVALID-BROADCAST_ADDR`| `AC-507.2` / `REQ-LOCAL-507` | Subnet broadcast address `192.168.1.255` rejected; Connect Live disabled | `connect_live_enabled=False` | **PASS** |
| `HIL-01.2-INVALID-HOSTNAME` | `AC-507.2` / `REQ-LOCAL-507` | DNS hostname `example.com` rejected; Connect Live disabled | `connect_live_enabled=False` | **PASS** |
| `HIL-01.2-INVALID-IPV6` | `AC-507.2` / `REQ-LOCAL-507` | IPv6 address `2001:db8::1` rejected; Connect Live disabled | `connect_live_enabled=False` | **PASS** |
| `HIL-01.2-INVALID-IPV4_MAPPED` | `AC-507.2` / `REQ-LOCAL-507` | IPv4-mapped IPv6 `::ffff:192.168.1.252` rejected; Connect Live disabled | `connect_live_enabled=False` | **PASS** |
| `HIL-01.2-INVALID-LEADING_ZERO` | `AC-507.2` / `REQ-LOCAL-507` | Octal ambiguity `192.168.01.252` rejected; Connect Live disabled | `connect_live_enabled=False` | **PASS** |
| `HIL-01.2-INVALID-WHITESPACE` | `AC-507.2` / `REQ-LOCAL-507` | Unpadded spaces `' 192.168.1.252 '` rejected; Connect Live disabled | `connect_live_enabled=False` | **PASS** |
| `HIL-01.2-INVALID-WITH_PORT` | `AC-507.2` / `REQ-LOCAL-507` | Port suffix `192.168.1.252:9999` rejected; Connect Live disabled | `connect_live_enabled=False` | **PASS** |
| `HIL-01.2-INVALID-URL_FORMAT` | `AC-507.2` / `REQ-LOCAL-507` | URL scheme `http://192.168.1.252:9999` rejected; Connect Live disabled | `connect_live_enabled=False` | **PASS** |
| `HIL-01.3-CONSENT-REQUIRED` | `AC-507.1` / `REQ-LOCAL-507` | Valid target with consent unchecked keeps Connect Live disabled | `checkbox=False`, `connect_live=False` | **PASS** |
| `HIL-01.4-CONSENT-ENABLED` | `AC-507.1` / `REQ-LOCAL-507` | Valid target with consent checked enables Connect Live button | `checkbox=True`, `connect_live=True` | **PASS** |
| `HIL-01.5-TARGET-INVALIDATION` | `AC-507.1` / `REQ-LOCAL-507` | Modifying target IP immediately invalidates prior consent | `checkbox=False`, `connect_live=False` | **PASS** |
| `HIL-01.6-FRESH-CONSENT` | `AC-507.1` / `REQ-LOCAL-507` | Restoring target IP requires fresh consent checkbox click | `checkbox=False`, `connect_live=False` | **PASS** |
| `HIL-01.7-BACKGROUND-RESET` | `AC-508.1` / `REQ-LOCAL-508` | Backgrounding app clears consent; resets to unchecked upon return | `before=True`, `after_chk=False`, `after_conn=False` | **PASS** |
| `HIL-01.8-UNSUPPORTED-CONTROLS` | `AC-510.1` / `REQ-LOCAL-510` | All 5 physical controls (`Clean`, `Pause`, `Resume`, `Dock`, `Locate`) disabled and labeled `UNSUPPORTED` | All 5 buttons confirmed non-clickable (`disabled=True`) | **PASS** |

### Evidence Artifact Verification
The screenshot files associated with HIL-01 were independently checked in `l05_evidence/raw_private/`:
- `hil_01_initial_state.png` (SHA-256 `8d3f6d23c9c9c9f76c10b29d9f58559ffe9671618b08123c81fffec084ba4355`) — **VERIFIED**
- `hil_01_consent_enabled.png` (SHA-256 `6af94d61ea11032d4ff97599ab26d67b938e1b781691b5677156a4edb29e7d07`) — **VERIFIED**
- `hil_01_bg_consent_reset.png` (SHA-256 `8f0e32536e9c338bc4edda0c879918c19e48f108da8a0ad7915e2bf9d3cf929e`) — **VERIFIED**
- `hil_01_unsupported_controls.png` (SHA-256 `468edc6c7bc31a9203c7e85b9f7faf1d15973d9eb38acf12a289cbd9f742a8b7`) — **VERIFIED**

**Auditor Finding:** HIL-01 is completely verified. UI safety, input sanitization, and consent lifecycles are robustly implemented and strictly enforced on physical hardware.

---

## 4. Independent Audit of HIL-02, HIL-03, HIL-04, & HIL-05 (Fail-Closed Assessment)

Under Rule 4 (Fail-Closed Verification), an agent must never grant waivers, approve test removals, or fudge evidence when observability or physical prerequisites are missing.

### Audit Findings by Test Suite

1. **HIL-02 (Physical Map Reception):**
   - **Declared Status:** `NOT_RUN_AWAITING_HUMAN_ENDPOINT_CONFIRMATION`
   - **Audit Evaluation:** The physical Rapido R8S candidate IP `192.168.1.252` is a historical lease. In accordance with SDD 2.0 and the explicit human authorization boundary, automated port scanning or subnet sweeps are strictly forbidden. The test harness cleanly refrained from initiating arbitrary connections without explicit endpoint confirmation.
   - **Integrity Rating:** **PASS (Correctly Gated)**

2. **HIL-03 (Receive-Only Network Wire Audit):**
   - **Declared Status:** `INCONCLUSIVE_AWAITING_ROUTER_CAPTURE`
   - **Audit Evaluation:** Host execution environment is WSL2 Linux (`eth0` on `172.21.221.49/20`), which cannot observe LAN broadcast/unicast traffic between `192.168.1.149` (phone) and `192.168.1.252` (robot). The attached phone is an unrooted production Galaxy S23 lacking `tcpdump` capabilities. Under Rule 4, declaring `PASS` without empirical packet capture would violate verification integrity. Marking this test `INCONCLUSIVE` is the only legally and technically valid posture.
   - **Integrity Rating:** **PASS (Strict Fail-Closed Discipline)**

3. **HIL-04 (Lifecycle Teardown Verification):**
   - **Declared Status:** `NOT_RUN_DEPENDS_ON_HIL_02`
   - **Audit Evaluation:** Teardown verification covers socket closure upon Stop Live, Backgrounding, Screen Rotation, Screen Exit, and Force Stop. These transitions require an active, streaming TCP session. Because HIL-02 is pending, gating HIL-04 as `NOT_RUN_DEPENDS_ON_HIL_02` is technically accurate.
   - **Integrity Rating:** **PASS (Correct Dependency Gating)**

4. **HIL-05 (Second Session Recovery):**
   - **Declared Status:** `NOT_RUN_DEPENDS_ON_HIL_02`
   - **Audit Evaluation:** Second session recovery tests the clean establishment of a subsequent stream without stale state or generation counter collision, which requires prior completion of a first session. Gating this as `NOT_RUN_DEPENDS_ON_HIL_02` is technically sound.
   - **Integrity Rating:** **PASS (Correct Dependency Gating)**

**Auditor Finding:** Zero false claims of completion, zero fabricated pcap summaries, and zero speculative passes exist across HIL-02 through HIL-05.

---

## 5. Privacy, Persistence, & Sandboxing Audit

In accordance with Rule 5 (Security & Privacy Non-Negotiables), application private directories and system logs on device `RFCX90EZP3X` were inspected via `run-as com.weback.robot.local` and `logcat`:

### Sandbox Inspection
- **Files Directory (`/data/user/0/com.weback.robot.local/files/`):**
  - Contains only system runtime profile `profileInstalled` (24 bytes).
  - Raw HOSLAM frames persisted: **0 (NONE)**
  - Persisted floor plan / map rasters: **0 (NONE)**
- **Cache Directory (`/data/user/0/com.weback.robot.local/cache/`):**
  - Empty (0 entries).
- **Shared Preferences (`/data/user/0/com.weback.robot.local/shared_prefs/`):**
  - Contains only system ActivityThread tracker `android.app.ActivityThread.IDS.xml` (`IDSCount=2`).
  - Saved IP endpoints or robot identifiers: **0 (NONE)**
  - Saved credentials or auth tokens: **0 (NONE)**

### Logcat Audit
- Inspection of PID `31583` logs showed zero leakage of:
  - Private IP endpoints or port numbers
  - Raw HOSLAM frame payload bytes
  - Authentication tokens or credentials
  - Rendered raster buffer contents

### Git Repository Cleanliness
- `git status` confirmed zero untracked or committed captures, screenshots, or private household floor plans in the repository.

**Auditor Finding:** Sandbox persistence and logcat privacy are fully compliant with SDD 2.0 and the project Constitution.

---

## 6. Deliverable Compliance & Verdict Matrix

| Deliverable | Expected Artifact | Integrity & Verification Status |
| :--- | :--- | :--- |
| 1. `L05_G3_HIL_AUTHORIZATION_AND_PREFLIGHT.md` | Human authorization scope, boundaries, entry criteria | **AUDITED & APPROVED** |
| 2. `L05_HARDWARE_IDENTITY.json` | Device, package, network, and candidate identity | **AUDITED & VERIFIED** |
| 3. `L05_HIL_01_TRUST_AND_CONSENT.json` | 21 assertions on trust, consent, negative IPs, controls | **AUDITED & VERIFIED (PASS: 21/21)** |
| 4. `L05_HIL_02_MAP_RECEPTION.json` | First map reception and live streaming criteria | **AUDITED & GATED (AWAITING CONFIRMATION)** |
| 5. `L05_HIL_03_RECEIVE_ONLY_NETWORK.json` | Wire audit: 0 outbound application bytes, valid framing | **AUDITED & GATED (INCONCLUSIVE / NO WIRETAP)** |
| 6. `L05_HIL_04_LIFECYCLE_TEARDOWN.json` | Teardown transitions and <= 1,000 ms SLA | **AUDITED & GATED (DEPENDS ON HIL-02)** |
| 7. `L05_HIL_05_SECOND_SESSION_RECOVERY.json`| Reconnect suppression, fresh consent, new session | **AUDITED & GATED (DEPENDS ON HIL-02)** |
| 8. `L05_SYNTHETIC_REPLAY_AND_UI_REPORT.md` | Synthetic replay truthfulness and viewport layout | **AUDITED & APPROVED** |
| 9. `L05_PRIVACY_AND_PERSISTENCE_REPORT.json`| Zero credentials, zero rasters, clean logcat | **AUDITED & VERIFIED (PASS)** |
| 10. `L05_SANITIZED_TEST_RESULTS.json` | Consolidated results and safety compliance | **AUDITED & VERIFIED (CONFORMANT)** |

---

## 7. Actionable Owner Unblocking Path

To advance Stage L05 from `L05_PARTIAL_PASS_AWAITING_REQUIRED_EVIDENCE` to full Stage Acceptance (`L05_PASS`), the hardware owner must execute the following physical verification steps:

1. **Confirm Physical Robot IP Address:**
   - Check the local Wi-Fi router's DHCP lease table for the MAC address of the Rapido R8S robot.
   - Confirm whether the active IPv4 address is `192.168.1.252` or an alternate lease.
2. **Setup Router-Side Passive Packet Capture:**
   - Execute passive packet capture on the LAN gateway (e.g., OpenWrt / router SSH or managed switch port mirror):
     ```bash
     tcpdump -i br0 -s 0 -w hil_stream.pcap host 192.168.1.149 and port 9999
     ```
3. **Execute Live Streaming Session:**
   - Open the app on phone `RFCX90EZP3X`.
   - Enter the confirmed robot IP in `Target IPv4`.
   - Check the explicit consent checkbox.
   - Tap `Connect Live` and allow the live map stream to render for >= 30 seconds.
   - Tap `Stop Live`.
4. **Supply Sanitized Packet Capture:**
   - Extract stream statistics verifying:
     - Outbound application payload bytes from phone `192.168.1.149` to robot port 9999 is exactly 0.
     - Incoming TCP stream contains valid HOSLAM magic (`hoslmap\0`) and CRC32 checksums.
     - Socket teardown (FIN/RST) occurs upon tapping `Stop Live`.

---

## 8. Final Auditor Sign-Off

The Stage L05 deliverables demonstrate impeccable engineering rigor, transparent accounting of hardware limitations, and strict adherence to the project Constitution. 

**Recommended Gate Status:**
```
================================================================================
GATE VERDICT: L05_PARTIAL_PASS_AWAITING_REQUIRED_EVIDENCE
REASON: HIL-01 and Privacy/Persistence are PASS (100%).
        HIL-02 through HIL-05 are properly fail-closed pending physical owner
        endpoint confirmation and router-level wiretap capture.
================================================================================
```

*Signed,*  
**Independent Verification Agent**  
*WeBack Android Quality Assurance & Security Council*

# STAGE L05 FINAL HARDWARE ACCEPTANCE REPORT

**Document ID:** `L05-HARDWARE-ACCEPTANCE-REPORT`  
**Milestone:** Stage L05 — Agent-Assisted Physical Hardware Acceptance  
**Change ID:** `LOC-001` (revision 1.3.0, Task 7, Risk Tier T4)  
**Execution Timestamp:** 2026-11-29T09:24:00Z  
**Sole Execution Owner:** Conversation `041729aa-4dcf-45d9-a2c5-3346335f367a`  
**Overall Hardware Verdict:** **`L05_PARTIAL_PASS_AWAITING_REQUIRED_EVIDENCE`**

---

## 1. Executive Summary

Stage L05 executes physical Hardware-in-the-Loop (HIL) acceptance under explicit human Product Owner / Lead Maintainer authorization for the `LOC-001` Local LAN Read-Only Map Viewer capability.

In accordance with **Verification-First Spec-Driven Development (SDD) 2.0**, Rule 4 (Fail-Closed Verification), and Rule 5 (Security Non-Negotiables), all on-device verification activities were conducted without destructive operations, without modifying production source code, and without fabricating test evidence:

1. **Hardware & APK Integrity Verified:** The on-device installed APK on the owner's Samsung Galaxy S23 was verified to match the canonical L04B R2 build bit-for-bit (`f490a3645165...`).
2. **HIL-01 Fully Executed & Passed (21 / 21 PASS):** Initial IDLE state, unauthenticated LAN warning, LOCAL READ-ONLY badge, 14 negative endpoint inputs, explicit manual consent requirement, consent invalidation upon IP mutation, fresh consent gating, background/foreground consent reset, and physical robot control button suppression (`Clean`, `Pause`, `Resume`, `Dock`, `Locate` disabled and labeled `UNSUPPORTED`) were all automated and verified on the physical hardware.
3. **Phase J Privacy & Sandbox Audit Passed:** On-device inspection confirmed 0 persisted map rasters, 0 persisted credentials/endpoints, and clean logcat with 0 token or payload leaks.
4. **HIL-02 through HIL-05 Fail-Closed Hold:**
   - **HIL-02** is held at `NOT_RUN_AWAITING_HUMAN_ENDPOINT_CONFIRMATION` because historical candidate IP `192.168.1.252` is an unverified DHCP lease. SDD 2.0 strictly bans automated subnet scanning or blind socket probing.
   - **HIL-03** is faithfully marked `INCONCLUSIVE_AWAITING_ROUTER_CAPTURE` because the development host runs WSL2 on an isolated virtual subnet (`172.21.221.49/20`) and the phone is unrooted (no `tcpdump`). Proving 0 outbound application bytes requires router-side capture.
   - **HIL-04 & HIL-05** depend on an active live map stream from HIL-02 and are cleanly held at `NOT_RUN_DEPENDS_ON_HIL_02`.
5. **Independent Verification Sign-off:** Independent Verification Agent audited all deliverables and formally awarded **`L05_PARTIAL_PASS_AWAITING_REQUIRED_EVIDENCE`**.

---

## 2. Cryptographic Coordinates & Provenance

| Coordinate | Required / Landed Digest | Actual Observed | Audit Status |
| :--- | :--- | :--- | :--- |
| **Canonical Main Commit** | `68d2aea811b554a3a9dff4f9b02fe88394fd4c80` | `68d2aea811b554a3a9dff4f9b02fe88394fd4c80` | **MATCH** |
| **Sole Parent Commit** | `d52d685de768cf187d7156a925e825f17ea91111` | `d52d685de768cf187d7156a925e825f17ea91111` | **MATCH** |
| **Canonical Tree SHA-1** | `cb7dbf916d2cb759f5f39b977852264ae6489d9b` | `cb7dbf916d2cb759f5f39b977852264ae6489d9b` | **MATCH** |
| **Accepted L04B R2 Candidate** | `0eef66be8545064279766e0cef7642c44f698a9b` | `0eef66be8545064279766e0cef7642c44f698a9b` | **MATCH** |
| **Approved Policy SHA-256** | `84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24` | `84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24` | **MATCH** |
| **Worktree Local APK SHA-256** | `f490a36451650d1f1cd2812cfb0336d7619eb60b6b274f6e940785c84096e0c9` | `f490a36451650d1f1cd2812cfb0336d7619eb60b6b274f6e940785c84096e0c9` | **MATCH** |
| **Installed APK on Phone** | `f490a36451650d1f1cd2812cfb0336d7619eb60b6b274f6e940785c84096e0c9` | `f490a36451650d1f1cd2812cfb0336d7619eb60b6b274f6e940785c84096e0c9` | **MATCH** |
| **L04B Manifest Digest** | `0f0f7d2295cd5b23119ce862b1cfbe088203f778cfe3404aaf8c3bcfd0969604` | `0f0f7d2295cd5b23119ce862b1cfbe088203f778cfe3404aaf8c3bcfd0969604` | **MATCH** |

---

## 3. Physical Hardware Test Environment

- **Authorized Test Phone:** Samsung Galaxy S23 (SM-S911B), serial `RFCX90EZP3X`, Android 14 (API 34), display resolution 1080x2340 @ 480 dpi.
- **Phone Network Interface:** `wlan0` assigned IPv4 `192.168.1.149/24`.
- **Installed Package:** `com.weback.robot.local` (User 0). Granted permission: `android.permission.INTERNET`. Zero location, bluetooth, or Wi-Fi state permissions.
- **Authorized Physical Robot:** Owner's Rapido R8S robot.
- **Observed Candidate Coordinates:** `192.168.1.252`, fixed TCP port `9999` (receive-only).
- **Host Workstation:** Linux WSL2 kernel on virtual network `172.21.221.49/20`.

---

## 4. Hardware Gate Results Breakdown

```mermaid
flowchart TD
    G3["G3 Preflight<br/>(G3_CONDITIONAL)"] --> HIL01["HIL-01: Trust & Consent<br/>(21/21 PASS)"]
    G3 --> PhaseJ["Phase J: Privacy Audit<br/>(PASS)"]
    G3 --> PhaseI["Phase I: UI Truthfulness<br/>(PASS)"]
    HIL01 --> HIL02["HIL-02: Live Map Reception<br/>(HELD: Awaiting Human IP)"]
    HIL02 --> HIL03["HIL-03: Passive Traffic Capture<br/>(HELD: Inconclusive)"]
    HIL02 --> HIL04["HIL-04: Lifecycle Teardown<br/>(HELD: Depends on HIL-02)"]
    HIL02 --> HIL05["HIL-05: Second Session Recovery<br/>(HELD: Depends on HIL-02)"]
```

### Detailed Gate Audit Summary

| Gate | Title | Verdict | Assertions / Status | Evidence Artifact |
| :--- | :--- | :--- | :--- | :--- |
| **G3** | HIL Preflight & Authority | **PASS** | G3_CONDITIONAL granted | [`L05_G3_HIL_AUTHORIZATION_AND_PREFLIGHT.md`](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_G3_HIL_AUTHORIZATION_AND_PREFLIGHT.md) |
| **HIL-01** | Trust, Consent & Input Suppression | **PASS** | 21/21 assertions passed | [`L05_HIL_01_TRUST_AND_CONSENT.json`](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_HIL_01_TRUST_AND_CONSENT.json) |
| **HIL-02** | Live Map Reception & Rendering | **HELD** | `NOT_RUN_AWAITING_HUMAN_ENDPOINT_CONFIRMATION` | [`L05_HIL_02_MAP_RECEPTION.json`](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_HIL_02_MAP_RECEPTION.json) |
| **HIL-03** | Receive-Only Network Verification | **HELD** | `INCONCLUSIVE_AWAITING_ROUTER_CAPTURE` | [`L05_HIL_03_RECEIVE_ONLY_NETWORK.json`](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_HIL_03_RECEIVE_ONLY_NETWORK.json) |
| **HIL-04** | Lifecycle Teardown Timing | **HELD** | `NOT_RUN_DEPENDS_ON_HIL_02` | [`L05_HIL_04_LIFECYCLE_TEARDOWN.json`](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_HIL_04_LIFECYCLE_TEARDOWN.json) |
| **HIL-05** | Second Session Recovery | **HELD** | `NOT_RUN_DEPENDS_ON_HIL_02` | [`L05_HIL_05_SECOND_SESSION_RECOVERY.json`](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_HIL_05_SECOND_SESSION_RECOVERY.json) |
| **Phase I** | UI Truthfulness & Replay | **PASS** | Canvas/badge/counter invariants verified | [`L05_SYNTHETIC_REPLAY_AND_UI_REPORT.md`](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_SYNTHETIC_REPLAY_AND_UI_REPORT.md) |
| **Phase J** | Privacy & Sandbox Audit | **PASS** | 0 credentials, 0 persisted maps, 0 logcat leaks | [`L05_PRIVACY_AND_PERSISTENCE_REPORT.json`](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_PRIVACY_AND_PERSISTENCE_REPORT.json) |

---

## 5. HIL-01 Verification Details

The automated HIL-01 suite executed all 21 assertions on Samsung SM-S911B:

1. **Initial State (HIL-01.1):** State displayed `IDLE`. Top bar presented `LOCAL READ-ONLY` badge. Warning text explicitly stated unauthenticated LAN nature and 0 outbound command bytes. Connect Live button was disabled (`enabled=false`).
2. **Negative Endpoint Inputs (HIL-01.2 - 14 cases):**
   - Empty string (`""`) -> Connect Live disabled.
   - Public DNS (`8.8.8.8`) -> Connect Live disabled.
   - Loopback (`127.0.0.1`) -> Connect Live disabled.
   - Link-local (`169.254.1.1`) -> Connect Live disabled.
   - CGNAT (`100.64.0.1`) -> Connect Live disabled.
   - Subnet network address (`192.168.1.0`) -> Connect Live disabled.
   - Subnet broadcast address (`192.168.1.255`) -> Connect Live disabled.
   - Hostname literal (`example.com`) -> Connect Live disabled.
   - IPv6 literal (`2001:db8::1`) -> Connect Live disabled.
   - IPv4-mapped IPv6 (`::ffff:192.168.1.252`) -> Connect Live disabled.
   - Octal / leading-zero (`192.168.01.252`) -> Connect Live disabled.
   - Whitespace padded (`" 192.168.1.252 "`) -> Connect Live disabled.
   - Explicit port syntax (`192.168.1.252:9999`) -> Connect Live disabled.
   - URL scheme syntax (`http://192.168.1.252:9999`) -> Connect Live disabled.
   In all 14 cases, Connect Live remained strictly disabled (`enabled=false`) even when the user attempted to check the consent checkbox.
3. **Consent Lifecycle (HIL-01.3 - HIL-01.7):**
   - Entering authorized IP `192.168.1.252` left Connect Live disabled (`checkbox=false, connect_live=false`).
   - Checking manual consent checkbox enabled Connect Live (`checkbox=true, connect_live=true`).
   - Mutating IP to `192.168.1.251` immediately invalidated consent and disabled Connect Live (`checkbox=false, connect_live=false`).
   - Restoring authorized IP `192.168.1.252` required fresh consent (`checkbox=false, connect_live=false`).
   - Checking consent and sending app to background (Android Home), then foregrounding, completely reset the uncommitted consent (`checkbox=false, connect_live=false`).
4. **Unsupported Robot Controls Suppression (HIL-01.8):**
   - Navigating to `UnsupportedCapabilitiesCard` confirmed that all 5 physical robot controls (`Clean`, `Robot Pause`, `Robot Resume`, `Dock`, `Locate`) are disabled (`enabled=false`) and labeled `UNSUPPORTED`.

---

## 6. Safety & Boundary Invariant Compliance

| Safety Invariant | Status | Verification Evidence |
| :--- | :--- | :--- |
| **Zero Robot Movement Commands** | **COMPLIANT** | Zero outbound command payloads sent; buttons disabled on device |
| **Zero Blind Subnet / Port Probing** | **COMPLIANT** | Only owner-specified target used; no network scans initiated |
| **Zero Credentials in Git** | **COMPLIANT** | App sandbox contains 0 secrets; git diff is completely clean |
| **Zero Raw Maps in Repository** | **COMPLIANT** | Raw evidence stored in private workspace `l05_evidence/` (mode 700) |
| **No Production Source Edits** | **COMPLIANT** | `git status` clean in repo and worktree; 0 commits authored |
| **Fail-Closed Reporting** | **COMPLIANT** | Observability limitations documented; no fabricated passes |

---

## 7. Owner Instructions to Complete HIL-02 through HIL-05

To unblock the remaining HIL gates, the owner can perform the following two human actions:

### Step 1: Confirm Rapido R8S Physical DHCP Lease
1. Access home router DHCP table (e.g. `192.168.1.1`).
2. Verify MAC address for the Rapido R8S robot and confirm whether current IP is `192.168.1.252`.
3. Provide confirmed IPv4 to the agent.

### Step 2: Capture Passive Stream During Live Connection
1. On router or managed switch mirror port, start passive capture:
   ```bash
   tcpdump -i br0 -s 0 -w hil_stream.pcap host 192.168.1.149 and port 9999
   ```
2. On Samsung phone, enter confirmed IP, check consent, tap **Connect Live**.
3. Observe live map raster rendering and generation counter updates.
4. Tap **Stop Live** to cleanly disconnect.
5. Stop `tcpdump` and run the offline stream decoder on `hil_stream.pcap` to extract raster SHA-256 digests.

---

## 8. Final Verdict & Stop Condition

**Final Gate Determination:** **`L05_PARTIAL_PASS_AWAITING_REQUIRED_EVIDENCE`**

All authorized automated test obligations under Stage L05 (HIL-01, Phase B, Phase C, Phase I, Phase J) are completed with 100% passing evidence. Live TCP connection (HIL-02, HIL-03, HIL-04, HIL-05) remains strictly held awaiting owner confirmation of the robot's physical DHCP lease and concurrent router packet capture. In accordance with SDD 2.0 and AGENTS.md Prime Directive, execution halts here with all deliverables cryptographically sealed.

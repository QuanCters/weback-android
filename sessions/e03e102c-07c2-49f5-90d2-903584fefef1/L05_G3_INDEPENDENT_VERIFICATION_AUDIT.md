# Stage L05 Gate G3 Hardware Acceptance Preflight — Independent Verification Audit Report

- **Audited Subject:** Stage L05 Hardware-in-the-Loop (HIL) Acceptance Preflight (`LOC-001` rev `1.3.0`, Task 7)
- **Target Invariant / Gate:** Gate G3 (`Implementation Ready` / Hardware Preflight Acceptance)
- **Risk Tier:** T4 (Critical Risk)
- **Auditor Role:** Independent Verification Agent (`Verification-First SDD 2.0`)
- **Caller Agent ID:** `041729aa-4dcf-45d9-a2c5-3346335f367a`
- **Audit Timestamp:** 2026-11-29T02:07:30Z

---

## 1. Formal Gate Decision

### **Formal Evaluation: `G3_CONDITIONAL`**

Stage L05 is **AUTHORIZED TO PROCEED** with Phase B (ADB Device & Installed APK Verification), Phase C (Network Observability Readiness Assessment), and Phase D (`HIL-01` Target Validation, Consent Gate, and UI Accessibility Boundary Execution), subject to the following strict, binding operational conditions before any live network transmission:

1. **Condition 1 (Live TCP Gate):** Prior to initiating any live TCP connection to port 9999 (Phases E through H / `HIL-02` through `HIL-05`), the operator must explicitly verify and confirm that the physical Rapido R8S robot is powered on and active at candidate IPv4 `192.168.1.252` (or record the updated owner-confirmed DHCP lease via router ARP/DHCP table; subnet scanning remains strictly prohibited).
2. **Condition 2 (Concurrent Capture Requirement):** Live TCP connection must not be initiated until passive router-side packet capture is active, ensuring unredacted packet stream preservation for `HIL-03` zero-outbound-byte proof and offline `>= 2` distinct raster SHA-256 hash validation.
3. **Condition 3 (Strict Exclusion of HIL-06):** Device-scoped WAN isolation (`HIL-06`, `AC-510.3`, Task 8) remains strictly out of scope, unauthorized, and `NOT_RUN`.

---

## 2. Verification of Entry Prerequisites

Each required entry prerequisite has been independently audited against ground-truth system evidence:

| Prerequisite Item | Required Specification / Value | Ground-Truth Verified Evidence | Evaluation |
| :--- | :--- | :--- | :---: |
| **L04B PR #23 Merged** | Landed on canonical `main` | `gh pr view 23`: Status `Merged` into `main` at commit `68d2aea811b554a3a9dff4f9b02fe88394fd4c80` (tree `cb7dbf916d2cb759f5f39b977852264ae6489d9b`) | **PASS** |
| **Post-Merge CI Passed** | 15-check Candidate Verification on `main` | GitHub Actions Run ID `46211068027`, Job `141184666486` (Attempt 1): `conclusion = success`, 15/15 checks passed, Evidence Audit passed, `is_transition = false` | **PASS** |
| **Local APK Digest Match** | SHA-256 `f490a364...` | `/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/build/outputs/apk/local/app-local.apk`<br>SHA-256: `f490a36451650d1f1cd2812cfb0336d7619eb60b6b274f6e940785c84096e0c9` (25,157,705 bytes) | **PASS** |
| **L04B Manifest Digest Match** | SHA-256 `0f0f7d22...` | `/home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L04B_G6_FINAL_EVIDENCE_MANIFEST.json`<br>SHA-256: `0f0f7d2295cd5b23119ce862b1cfbe088203f778cfe3404aaf8c3bcfd0969604` | **PASS** |
| **Attached Hardware Phone** | Serial `RFCX90EZP3X` | `adb devices -l` output:<br>`RFCX90EZP3X device usb:1-1 product:dm1qxxx model:SM_S911B device:dm1q transport_id:14` (Samsung Galaxy S23, online, authorized) | **PASS** |

---

## 3. Scope Enforcement Audit (`HIL-01`..`HIL-05` vs Exclusions)

The execution boundary in `L05_G3_HIL_AUTHORIZATION_AND_PREFLIGHT.md` and `L05_OWNER_HIL_EXECUTION_GUIDE.md` complies with `LOC-001` Task 7 and Constitution Invariants:

### 3.1 Authorized Activities (`HIL-01` through `HIL-05`)
- **`HIL-01` (Target & Consent Gate):** ADB package verification (`com.weback.robot.local`, `INTERNET` permission only), UI manual IPv4 input validation, reject non-RFC1918 / broadcast / port-suffix strings, manual consent checkbox verification, zero auto-connect.
- **`HIL-02` (Physical Live Map Reception):** Live reception capped at `<= 180s`, `>= 1` valid map, rendered grayscale canvas, UI viewport controls, distinct from synthetic replay mode.
- **`HIL-03` (Receive-Only Proof):** Concurrent packet capture proving `0` outbound application bytes from phone to robot on port 9999.
- **`HIL-04` (Lifecycle Teardown):** Socket close upon Stop button, app backgrounding, screen rotation, back navigation, and force stop.
- **`HIL-05` (Manual Second Session & Privacy):** Reconnection after teardown, verify zero leaked LAN IPs/SSIDs/secrets in `adb logcat`, verify zero persisted maps/IPs in app sandbox.

### 3.2 Strictly Excluded & Prohibited Actions
- **`HIL-06` (Device-Scoped WAN Isolation):** Explicitly excluded from Stage L05; belongs strictly to Stage L06 (Task 8 / `AC-510.3`).
- **Research Unknowns `U01`..`U12`:** Strictly excluded from Stage L05; reserved for separate per-feature specification PRs in L06/L07+.
- **No Robot Commands:** Zero movement, cleaning, docking, suction, or pump commands. All control buttons in `app-local.apk` are structurally non-interactive and labeled `UNSUPPORTED`.
- **Receive-Only Port 9999:** Strict receive-only stream. Zero outbound application payload bytes.
- **No Probing or Injection:** Zero subnet scanning, zero port scanning, zero router disruption, zero MITM.
- **Privacy Non-Negotiables:** Zero raw floor plans, maps, LAN IP addresses, MACs, SSIDs, BSSIDs, or raw packet captures committed to Git or uploaded to public/external targets.

---

## 4. Robot IP Confirmation Requirement (`192.168.1.252`)

1. **Status of Candidate IP:** `192.168.1.252` is currently classified as a historical candidate pending physical network confirmation.
2. **Verification Mechanism:** In compliance with Constitution Invariants C-001 (Evidence-First) and C-010 (Security & Privacy), the operator must verify that the Rapido R8S robot has obtained this DHCP lease via the router management interface / ARP table before connecting. Automated subnet scanning or ARP probing by the agent is prohibited.
3. **Application Enforcement:** `app-local.apk` does not hardcode any IP address. The UI opens in `IDLE` with an empty IP field. The manual per-session confirmation checkbox is unchecked by default and automatically unchecks if the IP text field is edited. Connection cannot be triggered without explicit human input.

---

## 5. Verification Sign-Off Summary

- **Gate Status:** `G3_CONDITIONAL`
- **Authorized Next Steps:** Phase B (ADB Device & Installed APK Verification), Phase C (Network Observability Readiness Assessment), Phase D (`HIL-01` Target & Consent Gate Execution).
- **Hold Point:** Hold before tapping `Connect Live` (Phase E) until robot IP `192.168.1.252` is physically confirmed and concurrent packet capture is running.

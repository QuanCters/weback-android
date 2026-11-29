# Stage L05 G3 Hardware Acceptance Authorization and Preflight Audit

- **Gate:** Stage L05 G3 Hardware Acceptance Preflight (`LOC-001` rev `1.3.0`, Task 7)
- **Risk Tier:** T4 (Critical Risk)
- **Execution Owner:** `041729aa-4dcf-45d9-a2c5-3346335f367a`
- **Revoked Prior Session:** `a44e3eda-2eea-4e0d-bb7d-b0d43958765e` (verified idle, 0 child tasks)
- **Timestamp:** 2026-11-29T02:04:30Z

---

## 1. Explicit Human Authorization Scope & Boundary

The Product Owner, Lead Maintainer, and hardware owner granted explicit authorization for Stage L05 agent-assisted physical hardware acceptance on the owner's Samsung SM-S911B (`RFCX90EZP3X`) and Rapido R8S robot.

### Authorized Activities
- ADB inspection, package identity verification, and UI automation.
- Installation and launch of the verified local APK (`app-local.apk`, SHA-256 `f490a364...`).
- UI screenshots, view hierarchy dumps, and UI accessibility boundary verification.
- Manual-consent UI workflow execution (executing the actual UI consent checkbox and target IP input).
- Receive-only TCP connection to the owner-confirmed robot endpoint on fixed TCP port 9999.
- Passive packet capture and offline stream decoding.
- Lifecycle teardown verification (Stop, Background, Rotation, Exit, Force-stop).
- Sanitized evidence generation and independent HIL verification review.

### Explicitly Excluded / Prohibited Boundaries
- **No Robot Commands:** Zero movement, cleaning, docking, suction, or pump commands.
- **No Outbound Application Payloads:** Strict receive-only on TCP port 9999. Zero outbound bytes from phone to robot beyond standard TCP handshake/ACKs.
- **No Network Probing:** Zero port scanning, subnet scanning, or unauthorized IP targeting.
- **No Firmware / Rooting:** Zero robot firmware modification, zero Android rooting.
- **No Router Disruption:** No unauthorized router config changes, ARP spoofing, MITM, or packet injection.
- **No Cloud Communication:** Zero cloud authentication, token usage, or telemetry uploads.
- **No HIL-06 / WAN Isolation:** HIL-06 (`AC-510.3`, Task 8) is strictly out of scope for L05.
- **No Repository Commits:** Zero modifications to production source code or repository variables.
- **Privacy Non-Negotiables:** Zero raw floor plans, household maps, LAN IP addresses, SSIDs, BSSIDs, or packet captures committed to Git or uploaded externally.

---

## 2. Prerequisite Artifacts & Identity Verification

| Artifact / Coordinate | Expected | Verified Value / Status | Hash / Integrity Check |
| :--- | :--- | :--- | :--- |
| Merged PR #23 | Merged | Landed on canonical `main` (`68d2aea811b554a3a9dff4f9b02fe88394fd4c80`) | Verified |
| Canonical Tree | `cb7dbf91...` | `cb7dbf916d2cb759f5f39b977852264ae6489d9b` | Matches accepted candidate `0eef66be...` |
| Canonical Policy Hash | `84b500ca...` | `84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24` | Verified in `policies/checks.json` |
| Local APK Path | `.worktrees/loc-001-l04b/app/build/outputs/apk/local/app-local.apk` | Present (25,157,705 bytes) | Verified on disk |
| Local APK SHA-256 | `f490a36451650d1f1cd2812cfb0336d7619eb60b6b274f6e940785c84096e0c9` | `f490a36451650d1f1cd2812cfb0336d7619eb60b6b274f6e940785c84096e0c9` | Verified |
| L04B Evidence Manifest | `L04B_G6_FINAL_EVIDENCE_MANIFEST.json` | Present in session brain directory | `0f0f7d2295cd5b23119ce862b1cfbe088203f778cfe3404aaf8c3bcfd0969604` (MATCH) |
| Attached Test Phone | `RFCX90EZP3X` | Samsung SM-S911B online in `adb devices -l` | Verified |
| Authorized Robot | Rapido R8S | Prior IP 192.168.1.252 (candidate pending verification) | Candidate pending confirmation |

---

## 3. Independent Verification Audit & Recommendation

The entry criteria for Stage L05 Hardware Acceptance are fully met:
1. Candidate software verification and canonical landing are complete.
2. The exact local APK binary identity is verified on disk and matches the required digest.
3. The attached test phone serial matches the human authorization.
4. Physical robot endpoint verification and passive capture readiness must be validated prior to any live TCP connection.

Stage L05 is authorized to proceed to device inspection, APK verification, and HIL-01 UI boundary tests.

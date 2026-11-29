# Stage L05 Checkpoint — Hardware Acceptance (`HIL-01`..`HIL-05`)

- **R0 Timestamp:** `2026-11-29T09:25:00Z` (R0 Manifest SHA-256: `8f74379b7425896f4e228ab89ca942c05eea9a3190e5cd74604d2e910b49ef10`)
- **R1 Continuation Timestamp:** `2026-11-29T10:21:30Z`
- **Stage:** L05 (`LOC-001` rev `1.3.0`, Task 7, Risk Tier T4, `TEST-LOCAL-523`)
- **Active Execution Owner:** `041729aa-4dcf-45d9-a2c5-3346335f367a` *(session identity unchanged across continuation; verified via `ANTIGRAVITY_CONVERSATION_ID`, 0 concurrent tasks)*
- **Revoked Prior Session:** `a44e3eda-2eea-4e0d-bb7d-b0d43958765e` *(R0 prior session)*
- **Human R1 Authorization:** Explicit confirmation of owned Rapido R8S endpoint (`<OWNER_CONFIRMED_ROBOT_IP>:9999`) for receive-only observation
- **R0 Verdict:** `L05_PARTIAL_PASS_AWAITING_REQUIRED_EVIDENCE` *(preserved untouched in `L05_FINAL_HARDWARE_ACCEPTANCE_REPORT.md`)*
- **R1 Continuation Verdict:** **`L05_HIL_FAILED_REMEDIATION_REQUIRED`**

## 1. Verified Coordinates & Prerequisite Identity

| Item | Expected / Authorized | Verified on Disk / Device | Status |
| :--- | :--- | :--- | :---: |
| Landed Canonical Main | `68d2aea811b554a3a9dff4f9b02fe88394fd4c80` | `68d2aea811b554a3a9dff4f9b02fe88394fd4c80` | MATCH |
| Canonical Tree | `cb7dbf916d2cb759f5f39b977852264ae6489d9b` | `cb7dbf916d2cb759f5f39b977852264ae6489d9b` | MATCH |
| Accepted L04B Candidate | `0eef66be8545064279766e0cef7642c44f698a9b` | `0eef66be8545064279766e0cef7642c44f698a9b` | MATCH |
| Merged Prerequisite | PR #23 | Merged (`68d2aea8`) | MATCH |
| Approved Policy SHA-256 | `84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24` | `84b500ca...` in `policies/checks.json` | MATCH |
| Accepted Local APK SHA-256 | `f490a36451650d1f1cd2812cfb0336d7619eb60b6b274f6e940785c84096e0c9` | Exact match on disk and on `RFCX90EZP3X` | MATCH |
| R0 Evidence Manifest SHA-256 | `8f74379b7425896f4e228ab89ca942c05eea9a3190e5cd74604d2e910b49ef10` | Exact match before R1 modifications | MATCH |
| Attached Test Device | `RFCX90EZP3X` (Samsung `SM-S911B`, Android 14 / API 34) | Online via USB, `appId=10542`, rotation `0`/`0` unchanged | MATCH |

## 2. R0 & R1 Execution Checklist

- [x] R0 Preflight, Device/APK Identity, Phase I/J Baseline & `HIL-01` (`21/21 PASS`)
- [x] R1 Preflight, Session Ownership Resolution (`041729aa...`), & Passive Capture Assessment
- [x] `HIL-02` Single Non-Retried Physical Map Reception (`FAIL` — TCP `ESTABLISHED` at `491 ms`; `0` MAP/`0` AUX/`0` TRAJ received; `ERROR (FIRST_MAP_TIMEOUT)` at `30,506 ms`; terminal state preserved; socket closed cleanly -> `L05_R1_HIL_02_MAP_RECEPTION.json`)
- [x] `HIL-03` Wire Capture Assessment (`INCONCLUSIVE` — complete bidirectional capture unavailable; `L05_R1_HIL_03_NETWORK_EVIDENCE.json`)
- [ ] `HIL-04` Active-Session Lifecycle Teardown (`NOT_RUN_BLOCKED_BY_HIL_02` -> `L05_R1_HIL_04_LIFECYCLE_TEARDOWN.json`)
- [ ] `HIL-05` Second-Session Recovery & Post-Live Synthetic Replay (`NOT_RUN_BLOCKED_BY_HIL_02` / `NOT_RUN_PRESERVED_TERMINAL_STATE` -> `L05_R1_HIL_05_SECOND_SESSION_RECOVERY.json`)
- [x] R1 Post-Live-Attempt Sandbox & Scoped Logcat Privacy Audit (`PASS_FOR_LIVE_CONNECTION_ATTEMPT_POST_MAP_PENDING` -> `L05_R1_POST_LIVE_PRIVACY_REPORT.json`)
- [x] R1 Consolidated Matrix & Acceptance Report (`L05_R1_SANITIZED_TEST_RESULTS.json`, `L05_R1_FINAL_HARDWARE_ACCEPTANCE_REPORT.md`)
- [x] R1 Independent Delta Verification Audit (`L05_R1_INDEPENDENT_HIL_REVIEW.md` — `L05_HIL_FAILED_REMEDIATION_REQUIRED`)
- [x] R1 Sealed Evidence Manifest (`L05_R1_EVIDENCE_MANIFEST.json`)


---

## Stage L05-D1 — Physical HOSLAM Stream Root Cause Isolation (COMPLETED)

- **Timestamp (UTC):** 2026-11-29T10:37Z
- **Owner Session:** `041729aa-4dcf-45d9-a2c5-3346335f367a`
- **Final Verdict:** `L05_D1_WINDOWS_AND_ANDROID_STREAMING_CONFIRMED`
- **Preserved R1 Baseline:** `L05_R1_EVIDENCE_MANIFEST.json` SHA-256 `0fffcbf523b8309969ce7ac5e014c6824b2c74478dcfd49392da6ad1c2d4e13d` (untouched); APK SHA-256 `f490a36451650d1f1cd2812cfb0336d7619eb60b6b274f6e940785c84096e0c9` (unchanged); repo worktree clean.
- **Key Outcomes:**
  - `Phase C (Native Windows)`: `OUTCOME_A_VALID_MAP` (`19 ms` connect, `798 ms` TTFB/first MAP, `18,760` bytes, `2` MAP `89x103` / `2` AUX / `2` TRAJ, `verify_capture.py` PASS, `0` outbound writes, silent for remaining `~74 s`; Windows `FIN_WAIT_2` cleared by ~`84 s` post-close).
  - `Phase E (Matched Android)`: `PASS` (`3,309 ms` first MAP `103x82` gen `1`, continuous streaming to `Maps: 35` / `gen 35` / `104x84`, clean `Stop Live -> IDLE` teardown via outer `ScrollView` drag `x=120`, `[]` sockets).
- **Evidence Manifest:** `L05_D1_EVIDENCE_MANIFEST.json`


---

## Stage L05-R2 — Final Physical Hardware Acceptance (COMPLETED — AWAITING NETWORK CAPTURE)

- **Timestamp (UTC):** 2026-11-29T11:41Z
- **Owner Session:** `041729aa-4dcf-45d9-a2c5-3346335f367a`
- **Final Verdict:** **`L05_FUNCTIONAL_PASS_AWAITING_NETWORK_EVIDENCE`**
- **Preserved Anchors:**
  - `L05_EVIDENCE_MANIFEST.json` (R0): `8f74379b7425896f4e228ab89ca942c05eea9a3190e5cd74604d2e910b49ef10`
  - `L05_R1_EVIDENCE_MANIFEST.json` (R1): `0fffcbf523b8309969ce7ac5e014c6824b2c74478dcfd49392da6ad1c2d4e13d`
  - `L05_D1_EVIDENCE_MANIFEST.json` (D1): `a99ddcc9ac5e4c039072d42a032ecfd6f09d365e289f08ac10ec4137a4108cbc`
  - Accepted Local APK SHA-256: `f490a36451650d1f1cd2812cfb0336d7619eb60b6b274f6e940785c84096e0c9` (`com.weback.robot.local`)
- **Completed Functional Hardware Gates (`PASS`):**
  - `HIL-01` (Reused R0): `21/21 PASS`
  - `HIL-02` Core Map Reception (Reused D1): `PASS` (`3,309 ms <= 30 s`, `35` MAPs `103x82->104x84`, `~80 s <= 180 s`, `Stop Live -> IDLE`)
  - `HIL-04` Lifecycle Teardown (`6/6`): `PASS` (`Stop Live`, `Home/Background`, `Rotation`, `System Back`, `Back to Simulator`, `Force-Stop & Relaunch`)
  - `HIL-05` Second-Session Recovery: `PASS` (`6,152 ms`, counters reset `2->5`, generation `79->85->88`, `Stop Live -> IDLE`)
  - `Synthetic Replay Regression`: `PASS` (`SYNTHETIC REPLAY`, `PAUSED (SYNTHETIC REPLAY)`, `Resume`, `Zoom/Pan/Reset`, `Restart`, `5/5 UNSUPPORTED` disabled, `0` sockets)
  - `Post-Actual-MAP Privacy Audit`: `PASS` (`0` leaks across pre-force `1,454` lines, intermediate `1,888` lines, and post-relaunch `4,495` app log lines + sandbox)
- **Unresolved Wire-Dependent Criteria (`INCONCLUSIVE`):**
  - `HIL-03` bidirectional Android-to-robot wire capture (`0` outbound application bytes, `>0` inbound HOSLAM stream)
  - `HIL-02` formal `>= 2` distinct Android raster SHA-256 hash verification
  - `HIL-04` strict `<= 1,000 ms` wire/in-process socket-close SLA
- **Independent R2 Delta Review:** Signed off by `38bdde44-217d-4895-8dc2-bb92291409d9` (`L05_R2_INDEPENDENT_HIL_REVIEW.md`)
- **Evidence Manifest:** `L05_R2_EVIDENCE_MANIFEST.json`

---

## Stage L05-R3 Focused Network Observability & Residual Evidence Closure (2026-11-29T12:27:28Z)

- **Execution Owner (`ANTIGRAVITY_CONVERSATION_ID`):** `041729aa-4dcf-45d9-a2c5-3346335f367a` (continuous session verified clean)
- **Independent R3 Delta Reviewer:** `1aaaa0d1-4bdc-439e-8878-3cc627884c92` (`CHANGES_REQUIRED` -> fixed -> **`APPROVE`** at `2026-11-29T12:27:18Z`)
- **Canonical Baseline:** `68d2aea811b554a3a9dff4f9b02fe88394fd4c80` (tree `cb7dbf916d2cb759f5f39b977852264ae6489d9b`; clean worktree `.worktrees/loc-001-l04b` `0` edits)
- **Accepted Local APK SHA-256:** `f490a36451650d1f1cd2812cfb0336d7619eb60b6b274f6e940785c84096e0c9` (`app-local.apk`)
- **Preserved Prior Manifest Digests:**
  - `L05_EVIDENCE_MANIFEST.json` (`R0`): `8f74379b7425896f4e228ab89ca942c05eea9a3190e5cd74604d2e910b49ef10`
  - `L05_R1_EVIDENCE_MANIFEST.json` (`R1`): `0fffcbf5e7cb0a11181c36f5fb9ac93d2d3c474393b2dc94c8c97be4332d76b7`
  - `L05_D1_EVIDENCE_MANIFEST.json` (`D1`): `a99ddcc9ac5e4c039072d42a032ecfd6f09d365e289f08ac10ec4137a4108cbc`
  - `L05_R2_EVIDENCE_MANIFEST.json` (`R2`): `3b3181f87dbcf24cc3e6287da44c1875d1c5f564df17749a44238dfa420a080d`
- **Stage L05-R3 Verdict:** **`L05_AWAITING_OWNER_CAPTURE_PROVISIONING`** *(preserving `L05_FUNCTIONAL_PASS_AWAITING_NETWORK_EVIDENCE`: `HIL-01` `21/21`, `HIL-02` core, `HIL-04` `6/6`, `HIL-05`, Synthetic Replay, Post-MAP Privacy `0` leaks)*
- **Key Outcomes Recorded:**
  1. **Phase A Gate:** Assessed Windows (`PktMon` non-elevated access denied, `netsh` idle, `npcap` driver running without CLI/GUI capture consumer or Wi-Fi STA peer-unicast visibility, `npf`/`winpcap` absent, `icssvc` stopped), WSL2 (isolated Hyper-V NAT `/20`, `WSL_NO_PCAP_TOOLS`), Android (`SM-S911B` `uid=2000`, `NO_TCPDUMP`, unauthorized `VpnService`), and LAN router/switch mirror (`unprovisioned`). Zero suitable bidirectional capture points exist -> Phase B–F live sessions gated `NOT_RUN` / `INCONCLUSIVE` (`0` redundant live sessions).
  2. **Phase G Residual Reconciliation (`0` source edits):**
     - `R3-FIND-01` (`~160 ms` `"PLAYING (SYNTHETIC REPLAY — NOT LIVE)"` ADB dump race): timing artifact; covered by `LocalMapTruthfulnessUiTest` + hardware `PAUSED (SYNTHETIC REPLAY)`.
     - `R3-FIND-02` (`10 s STALE` watchdog on paused `SYNTHETIC_REPLAY`): real code/spec defect (`LocalMapRepository` pause entry points leave `staleJob`/`firstMapJob`/`sessionCapJob` and wall-clock deadline helpers active; `MapViewModel` overwrites `"PAUSED (SYNTHETIC REPLAY)"` with bare `"STALE"`); `0` impact on `LIVE_LAN_READ_ONLY`; documented with post-L05 spec/fix/regression proposal.
     - `R3-FIND-03` (`1080x2340 @ 480dpi` multi-column wrapping & scroll card height): non-blocking UI polish backlog.
  3. **Authoritative R3 Deliverables Sealed in:** `L05_R3_EVIDENCE_MANIFEST.json`

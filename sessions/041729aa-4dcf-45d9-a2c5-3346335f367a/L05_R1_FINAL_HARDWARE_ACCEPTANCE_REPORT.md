# STAGE L05 CONTINUATION (R1) — FINAL HARDWARE ACCEPTANCE REPORT

**Document ID:** `L05-R1-HARDWARE-ACCEPTANCE-REPORT`  
**Milestone:** Stage L05 Continuation — Physical Hardware Acceptance (`HIL-02` .. `HIL-05`)  
**Change ID:** `LOC-001` (revision `1.3.0`, Task 7, Risk Tier T4, `TEST-LOCAL-523`)  
**Execution Timestamp:** 2026-11-29T10:14:30Z  
**Execution Owner Session:** `041729aa-4dcf-45d9-a2c5-3346335f367a` (continuous ownership verified; `a44e3eda...` previously revoked)  
**R0 Manifest Anchor:** [`L05_EVIDENCE_MANIFEST.json`](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_EVIDENCE_MANIFEST.json) (`8f74379b7425896f4e228ab89ca942c05eea9a3190e5cd74604d2e910b49ef10`)  
**Overall Hardware Verdict:** **`L05_HIL_FAILED_REMEDIATION_REQUIRED`**

---

## 1. Physical MAP Reception Outcome (`HIL-02` Primary Finding)

With explicit human confirmation of the owned Rapido R8S endpoint (`<OWNER_CONFIRMED_ROBOT_IP>:9999`) and zero discovery/scanning/control transmissions, a single non-retried receive-only session was executed through the `com.weback.robot.local` UI on Samsung `SM-S911B` (`DUT-ANDROID-SM-S911B-01`):

1. **TCP Connection Established (`<= 491 ms`):** Within 491 ms of tapping **Connect Live** (after per-session checkbox confirmation), the UI transitioned to **`WAITING FOR FIRST MAP`**, and non-root kernel socket inspection (`/proc/net/tcp6`) confirmed an `ESTABLISHED` TCP socket (`state_hex=01`, `uid=10542`) to `<OWNER_CONFIRMED_ROBOT_IP>:9999`.
2. **Zero Recognized HOSLAM Frames Received Across 30s Window:** Over the entire 30,000 ms normative `FIRST_MAP_TIMEOUT` window, the TCP connection remained `ESTABLISHED` and **0 valid/recognized MAP, AUX, or TRAJECTORY frames arrived at the application boundary** (without triggering `CODEC_ERROR`; wire-level transmission cannot be independently verified without `HIL-03` packet capture).
3. **Normative Fail-Closed App Behavior (`30,506 ms`):** At `30,506 ms`, `LocalMapRepository` fired `FIRST_MAP_TIMEOUT`, transitioned cleanly to **`ERROR (FIRST_MAP_TIMEOUT)`** / **`Map View Failed (FIRST_MAP_TIMEOUT)`**, cleared the confirmation checkbox, kept **Connect Live** / **Reconnect** / **Stop Live** disabled, closed its TCP socket (`FIN_WAIT2` -> fully closed), and performed **zero automatic retries**.
4. **Functional Determination:** Physical MAP reception (`HIL-02`) **FAILED** (`0` valid MAP frames arrived). The exact terminal failure state was preserved on the device, and downstream dependent live tests (`HIL-04`, `HIL-05`) were immediately halted.

---

## 2. Complete Stage L05 R1 Acceptance Matrix

| Gate / Scope | Title | Status | Summary of Observed Evidence | Artifact |
| :--- | :--- | :--- | :--- | :--- |
| **HIL-01 (R0 Reused)** | Trust, Consent & Control Suppression | **PASS (21/21)** | Accepted R0 evidence reused; 14 negative targets, consent invalidation, background reset, 5 disabled `UNSUPPORTED` controls verified | [`L05_HIL_01_TRUST_AND_CONSENT.json`](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_HIL_01_TRUST_AND_CONSENT.json) |
| **HIL-02 (Functional)** | Physical Live Map Reception (`<= 180s`, `>= 1` MAP) | **FAIL** | TCP `ESTABLISHED` at `491 ms`; `WAITING FOR FIRST MAP` timed out at `30,506 ms` -> `ERROR (FIRST_MAP_TIMEOUT)`; `Maps: 0 \| Aux: 0 \| Trajectory: 0`; 0 retries | [`L05_R1_HIL_02_MAP_RECEPTION.json`](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_R1_HIL_02_MAP_RECEPTION.json) |
| **HIL-02 (Live Update)** | Multi-Frame Raster Update (`>= 2` SHA-256 hashes) | **NOT_RUN_BLOCKED_BY_ZERO_MAPS** | No MAP frames received and no bidirectional capture available | [`L05_R1_HIL_02_MAP_RECEPTION.json`](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_R1_HIL_02_MAP_RECEPTION.json) |
| **HIL-03 (Wire Audit)** | Bidirectional Capture & Zero Outbound Payload | **INCONCLUSIVE** | Complete capture unavailable (WSL2 NAT, unrooted phone without `tcpdump`, WPA2 station isolation, no router SSH/mirror) | [`L05_R1_HIL_03_NETWORK_EVIDENCE.json`](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_R1_HIL_03_NETWORK_EVIDENCE.json) |
| **HIL-04 (Functional)** | Active-Session Lifecycle Teardown (6 transitions) | **NOT_RUN_BLOCKED_BY_HIL_02** | Requires active live MAP stream from HIL-02 | [`L05_R1_HIL_04_LIFECYCLE_TEARDOWN.json`](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_R1_HIL_04_LIFECYCLE_TEARDOWN.json) |
| **HIL-04 (Network SLA)** | Measured Socket Close Timing (`<= 1,000 ms`) | **INCONCLUSIVE** | Requires time-aligned router/mirror capture | [`L05_R1_HIL_04_LIFECYCLE_TEARDOWN.json`](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_R1_HIL_04_LIFECYCLE_TEARDOWN.json) |
| **HIL-05** | Manual Second-Session Recovery | **NOT_RUN_BLOCKED_BY_HIL_02** | Requires completed HIL-02 and HIL-04 teardown | [`L05_R1_HIL_05_SECOND_SESSION_RECOVERY.json`](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_R1_HIL_05_SECOND_SESSION_RECOVERY.json) |
| **Post-Live Replay UI** | Play/Pause/Restart & Canvas Zoom/Pan/Reset | **NOT_RUN_PRESERVED_TERMINAL_STATE** | Deferred without overwriting `ERROR (FIRST_MAP_TIMEOUT)` on device (`R0` baseline retained in `L05_SYNTHETIC_REPLAY_AND_UI_REPORT.md`) | [`L05_R1_HIL_05_SECOND_SESSION_RECOVERY.json`](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_R1_HIL_05_SECOND_SESSION_RECOVERY.json) |
| **Privacy (R0 Pre-Live)** | Pre-Connection Sandbox & Logcat | **PASS** | `0` leaks before any live connect attempt | [`L05_PRIVACY_AND_PERSISTENCE_REPORT.json`](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_PRIVACY_AND_PERSISTENCE_REPORT.json) |
| **Privacy (R1 Attempt)** | Post-Live-Attempt Sandbox & Scoped Logcat (`PID 30648`) | **PASS_FOR_LIVE_CONNECTION_ATTEMPT_POST_MAP_PENDING** | `0` leaks of private IPs, `:9999`, SSID/BSSID, HOSLAM magics, raw exceptions, or tokens after 30s TCP attempt; post-MAP check remains pending | [`L05_R1_POST_LIVE_PRIVACY_REPORT.json`](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_R1_POST_LIVE_PRIVACY_REPORT.json) |

---

## 3. Separate UI Layout Observations (Non-Source-Modified)

- **Observation `LAY-L05-01` (Minor Cosmetic Wrapping):** In [`hil_02_terminal_failure_state.png`](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/l05_evidence/raw_private/hil_02_terminal_failure_state.png) (captured at `1080x2340` portrait, 480 dpi), the three equal-weight action buttons (`Connect Live`, `Reconnect`, `Stop Live`) inside `LiveLanControlsCard`'s `Row` wrap text across two lines (`Connec / t Live`, `Reconn / ect`, `Stop / Live`). Touch targets remain distinct and functional. Recorded purely as a UI layout finding without modifying source.

---

## 4. Remaining Blockers & Remediation Path

1. **Physical HOSLAM Stream Non-Reception (`HIL-02` Blocker):**
   - **Verified Observation:** Robot TCP port `9999` accepted TCP `ESTABLISHED` in `<= 491 ms`, proving LAN reachability and listener availability, yet 0 recognized HOSLAM frames arrived at the app boundary over 30s (`FIRST_MAP_TIMEOUT`, zero `CODEC_ERROR`), whereas the Android client enforced all `LOC-001` deadlines cleanly.
   - **Remediation Required:** Verify physical robot operational state during test (e.g., whether the Rapido R8S only streams `hoslmap\0` frames while actively cleaning / awake / SLAM-mapping rather than idle/docked, or whether another non-probing operational precondition applies per `U02` / `OOS-02`). Re-test only after owner confirmation that the robot is actively emitting frames on port `9999`.
2. **Router/AP-Side Passive Capture (`HIL-03`, Live-Update Hash Verification, Teardown SLA):**
   - **Verified Limitation:** Neither WSL2 (`eth0` NAT), separate Windows Wi-Fi station, nor non-root Android phone can capture unicast Wi-Fi frames between phone and robot.
   - **Remediation Required:** Provision an authorized router/AP or managed switch port mirror capture (`SYN` -> `DATA` -> `FIN`/`RST` with time-aligned host clock) before repeating `HIL-02`..`HIL-05`.
3. **Post-MAP Execution Gates Remaining:** Complete `HIL-02` (`>= 1` MAP + `>= 2` raster hashes), `HIL-03` wire audit, `HIL-04` 6-transition lifecycle teardown, `HIL-05` second-session recovery, post-live Synthetic Replay UI controls, and post-MAP privacy audit before Stage L05 can advance or Stage L06 (`HIL-06`) may be considered.

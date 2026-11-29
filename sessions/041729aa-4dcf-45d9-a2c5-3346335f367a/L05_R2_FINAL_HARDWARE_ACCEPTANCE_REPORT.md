# Stage L05-R2 Hardware Acceptance Report

**Final Verdict:** **`L05_FUNCTIONAL_PASS_AWAITING_NETWORK_EVIDENCE`**

---

## 1. Executive Summary

Stage `L05-R2` completed all human-authorized functional Hardware-in-the-Loop acceptance gates (`HIL-01`, `HIL-02` core map reception, all `6` `HIL-04` active-session teardown cases, `HIL-05` second-session recovery, post-live `Synthetic Replay` regression, and `Post-Actual-MAP Privacy Audit`) against the owner's Samsung `SM-S911B` (`RFCX90EZP3X`) and confirmed Rapido R8S (`<OWNER_CONFIRMED_ROBOT_IP>:9999`) running the unmodified accepted APK `com.weback.robot.local` (`f490a36451650d1f1cd2812cfb0336d7619eb60b6b274f6e940785c84096e0c9`).

In strict compliance with `LOC-001 AC-510.2` and `R2` verification integrity rules, **completed functional hardware tests (`PASS`) are reported cleanly separate from unresolved wire-level acceptance criteria (`INCONCLUSIVE`)**:

| Category | Scope | Verdict | Primary Evidence |
| :--- | :--- | :---: | :--- |
| **HIL-01 (Reused R0)** | Trust policy, invalid target rejection (`14` vectors), manual consent & reset, `5` `UNSUPPORTED` controls (`21/21`) | **`PASS`** | [L05_HIL_01_TRUST_AND_CONSENT.json](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_HIL_01_TRUST_AND_CONSENT.json) |
| **HIL-02 Core (Reused D1)** | Live `LOCAL READ-ONLY` MAP reception (`3,309 ms <= 30 s`), `~80 s <= 180 s` cap, `35` MAP frames (`103x82 -> 104x84`), clean `Stop Live -> IDLE` | **`PASS`** *(core)* | [L05_R2_HIL_02_MAP_RECEPTION.json](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_R2_HIL_02_MAP_RECEPTION.json) |
| **HIL-02 Formal Live-Update Hash Criterion** | Requirement for `>= 2` independently validated raster SHA-256 hashes from Android wire stream | **`INCONCLUSIVE`** | [L05_R2_HIL_02_MAP_RECEPTION.json](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_R2_HIL_02_MAP_RECEPTION.json) |
| **HIL-03 Network Wire Evidence** | Bidirectional Android-to-robot TCP `:9999` capture proving `>0` inbound & `0` outbound app payload bytes | **`INCONCLUSIVE`** | [L05_R2_HIL_03_NETWORK_EVIDENCE.json](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_R2_HIL_03_NETWORK_EVIDENCE.json) |
| **HIL-04 Functional Lifecycle (`6/6`)** | `Stop Live`, `Home/Background`, `Rotation`, `System Back`, `Back to Simulator`, `Force-Stop & Relaunch` (plus cleared raster, cleared consent, no auto-reconnect, fresh consent) | **`PASS`** *(functional)* | [L05_R2_HIL_04_LIFECYCLE_TEARDOWN.json](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_R2_HIL_04_LIFECYCLE_TEARDOWN.json) |
| **HIL-04 Teardown Timing SLA (`<= 1,000 ms`)** | Wire/app exact millisecond socket-close SLA | **`INCONCLUSIVE`** | [L05_R2_HIL_04_LIFECYCLE_TEARDOWN.json](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_R2_HIL_04_LIFECYCLE_TEARDOWN.json) |
| **HIL-05 Second-Session Recovery** | Sequential recovery after `HIL-04.1 Stop Live`, counter reset (`2 -> 5`), monotonic generation (`79 -> 85 -> 88`), `Stop Live -> IDLE` | **`PASS`** | [L05_R2_HIL_05_SECOND_SESSION_RECOVERY.json](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_R2_HIL_05_SECOND_SESSION_RECOVERY.json) |
| **Synthetic Replay Regression** | Offline `SYNTHETIC REPLAY`, `PAUSED (SYNTHETIC REPLAY)`, `Resume`, `Zoom+/Pan+/Reset`, `Restart`, `5` `UNSUPPORTED` disabled, `0` sockets | **`PASS`** | [L05_R2_SYNTHETIC_REPLAY_REPORT.md](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_R2_SYNTHETIC_REPLAY_REPORT.md) |
| **Post-Actual-MAP Privacy Audit** | Pre-force-stop (`PID 30648`, `1,454` app log lines) & post-relaunch (`PID 17152`, `4,495` app log lines) + sandbox files (`0` leaks) | **`PASS`** | [L05_R2_POST_MAP_PRIVACY_REPORT.json](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_R2_POST_MAP_PRIVACY_REPORT.json) |

---

## 2. Precise Evidence-Based Root Cause Classifications (L05-R2)

While preserving original `L05-D1` deliverables untouched ([L05_D1_ROOT_CAUSE_REPORT.md](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_D1_ROOT_CAUSE_REPORT.md)), `L05-R2` establishes the following strict classifications:

- **Physical Android HOSLAM compatibility:** `CONFIRMED` for all successfully observed physical streaming sessions (`D1` Phase E + `R2` `HIL-04.1..04.6`, `HIL-05` — eight physical live sessions streamed valid HOSLAM MAP frames at `3,309..6,174 ms` with evolving grid dimensions `103x82 -> 104x84 -> 227x175`). Note: `CONFIRMED` applies to observed streaming sessions and does not claim proof of absence of all hypothetical intermittent defects across uncaptured edge cases.
- **Receive-only streaming capability:** `CONFIRMED` under observed conditions (unmodified `com.weback.robot.local` received live frames repeatedly over clean UI consent without sending commands).
- **Robot emission-state/cadence dependency:** `STRONGLY_SUPPORTED`, not uniquely proven (`R1` received `0` recognized HOSLAM frames in `30,000 ms`, `D1` Windows received `2` static `89x103` frames then `~74 s` silence, `D1` Android received `35` growing `103x82->104x84` frames, and `R2` streamed `227x175` across all `7` physical sessions — strongly indicating state/cadence sensitivity without an independent robot-state log).
- **Exact cause of `R1 FIRST_MAP_TIMEOUT`:** `NOT_FULLY_ISOLATED` (R1 zero recognized frames at UI level is NOT equated with proven zero TCP bytes received because wire capture was unavailable).
- **Historical WSL failure cause:** `UNRESOLVED`.
- **Concurrent-client interference:** `UNRESOLVED`.
- **Robot single-client limitation:** `UNPROVEN`.
- **Android outbound wire payload count:** `INCONCLUSIVE` without bidirectional wire packet capture (Windows positive-control write counts, source inspection, loopback tests, and UI counters do NOT substitute).

---

## 3. Lifecycle & Recovery Verification Notes (`HIL-04`, `HIL-05`, `FIN_WAIT1` / `FIN_WAIT2`)

- **Bounds-Aware UI Automation ([L05_R2_AUTOMATION_RUNNER.py](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_R2_AUTOMATION_RUNNER.py)):** Derived scroll drag X/Y directly from live `ScrollView` and `MapCanvas` UI hierarchy bounds (e.g., `left_scrollview_margin_outside_canvas` `x=66` in portrait, `x=1138` in landscape) without hardcoded display coordinates, verifying element visibility and enabled state prior to every tap.
- **Transient Kernel TCP States (`FIN_WAIT1`):** In `HIL-04.2` (`Home/Background`, `port 40704`) and `HIL-04.6` (`Force-Stop`, `port 51060`), kernel `/proc/net/tcp6` immediately transitioned from `ESTABLISHED` (`uid=10542`) to `FIN_WAIT1` (`uid=0`, app-closed, awaiting remote `FIN/ACK` over Wi-Fi) and cleared completely to `[]` by the post-action wait. Earlier harness runs (`r2_hil04_2_background.json`, `r2_hil04_6_force_stop.json`, `r2_synthetic_replay.json`) are preserved alongside their verified re-executions (`r2_hil04_2_background_verified.json`, `r2_hil04_6_force_stop_verified.json`, `r2_synthetic_replay_verified.json`).
- **Teardown Timing Honesty:** UI verification latency and `~150 ms` ADB polling of `/proc/net/tcp6` cannot establish millisecond compliance with the `<= 1,000 ms` `AC-508.1` socket-close deadline; functional teardown (`IDLE` / `DISCONNECTED`, raster cleared, consent cleared, zero auto-reconnect, fresh consent required) passed `6/6`, while strict `<= 1,000 ms` close timing remains `INCONCLUSIVE`.

---

## 4. Network Observability Closure & Hard Stop Compliance

- Complete closure path for remaining `INCONCLUSIVE` wire items (`HIL-03` 0-write verification, `>= 2` distinct validated Android raster SHA-256 digests, and wire teardown timestamping) is documented in [L05_R2_NETWORK_OBSERVABILITY_CLOSURE_PLAN.md](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_R2_NETWORK_OBSERVABILITY_CLOSURE_PLAN.md).
- **Hard Stop Verified:** `0` production files edited, `0` APK rebuilds, `0` commits/PRs/traceability edits (`.worktrees/loc-001-l04b` git-clean), `0` router/root/interception actions, `0` robot commands, `0` WAN isolation/`HIL-06` actions, device rotation restored cleanly (`0 0`), and `0` Windows or Android `:9999` sockets open at closure.

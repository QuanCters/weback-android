# L05-D1 Root Cause Isolation Report — Physical HOSLAM Stream (`LOC-001 U02`)

**Final Verdict Token:** `L05_D1_WINDOWS_AND_ANDROID_STREAMING_CONFIRMED`

---

## 1. Executive Summary & Positive-Control Outcome

1. **Native Windows Receive-Only Positive Control (`Phase C`) — SUCCEEDED (`OUTCOME_A_VALID_MAP`):**
   - Native Windows PowerShell (`5.1.26100.9818`, `PID 20324`, `Microsoft Windows NT 10.0.26300.0`, interface `Wi-Fi`) connected over IPv4 literal only to `<OWNER_CONFIRMED_ROBOT_IP>:9999` in **`19 ms`**, issuing **`0` outbound application bytes** (`write_calls_issued = 0`).
   - Time-to-first-byte (`ttfb_ms`) and completion of the first valid `hoslmap\0` frame occurred at **`798 ms`**.
   - Total bytes received over the bounded `75 s` (`76,009 ms` observed) window: **`18,760` bytes** (`bytes_at_soft_window_30s = 18,760`, delivered in `3` chunks within the first ~1s, followed by `~74 s` with `0` additional bytes and no remote `FIN`).
   - Verified via `docs/rapido_spec_pack/tools/verify_capture.py`: **`PASS`** (`2` `map` [`89x103`, padding `1`, `1` unique raster], `2` `aux`, `2` `trajectory`, `0` checksum errors).

2. **Matched Android Physical Comparison (`Phase E`) — SUCCEEDED (`PASS`):**
   - Following clean clearance of the Windows `FIN_WAIT_2` socket (`WIN_SOCKETS=NONE`), a single consented UI session using the **exact unmodified accepted local APK** (`com.weback.robot.local`, SHA-256 `f490a36451650d1f1cd2812cfb0336d7619eb60b6b274f6e940785c84096e0c9`, `RFCX90EZP3X`) connected to `<OWNER_CONFIRMED_ROBOT_IP>:9999` (`tcp6` local port `45402`).
   - First valid HOSLAM MAP rendered at **`3,309 ms`** (`103x82`, generation `1`, `Maps: 1 | Aux: 1 | Trajectory: 1`, `Map Age: 199 ms`).
   - The stream continued updating actively across **`35` generations** with expanding SLAM occupancy grid dimensions (`103x82` -> `104x84` at `generation 35`, `Map Age: 8-13 ms`).
   - Tapping `Stop Live` returned the app to `IDLE` and closed `/proc/net/tcp6` cleanly (`[]` active port `9999` sockets).

3. **Root Cause Isolation Conclusion for `L05-R1 HIL-02 FIRST_MAP_TIMEOUT`:**
   - **Software & Android Stack Exonerated:** `L05-R1`'s `ERROR (FIRST_MAP_TIMEOUT)` (`0` frames over `30,000 ms` after `491 ms` TCP connect) was **NOT** caused by any bug in `com.weback.robot.local`, `ReceiveOnlyTcpSource.kt`, `LocalLanTrustPolicy`, `tcp6` IPv4-mapped sockets, HOSLAM wire parsing/checksum logic, or Samsung `wlan0` routing.
   - **Primary Root Cause (`H1` + `H3` burst-vs-active nuance):** Stream availability and frame cadence on robot port `:9999` are **robot-state / SLAM-emission dependent** even when the TCP listener accepts connections cleanly. Across three controlled sessions on the same day with identical client binaries:
     - `L05-R1` (`~10:11Z`): TCP accepted (`491 ms`) -> `0` bytes over `30 s` (`FIRST_MAP_TIMEOUT`).
     - `L05-D1 Phase C` (`10:31Z`): TCP accepted (`19 ms`) -> `2` identical `89x103` frames (`18,760` B) in `798 ms`, then `~74 s` silence.
     - `L05-D1 Phase E` (`10:34Z..10:36Z`): TCP accepted -> `35` continuous MAP/AUX/TRAJ cycles with growing grid dimensions (`103x82 -> 104x84`).

---

## 2. Phase-by-Phase Execution Evidence

### Phase A — Historical Positive-Control Reconstruction ([L05_D1_HISTORICAL_POSITIVE_CONTROL_AUDIT.md](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_D1_HISTORICAL_POSITIVE_CONTROL_AUDIT.md))
- Verified `E-002` (`/mnt/c/Users/ACER/rapido-research/hoslmap_20261127_075438.bin`, `4,602,152` bytes, SHA-256 `f31a89d74346ec7f9d5e74970d454cd69c3a66759dff907d6150cfaeeb41358a`) passes `verify_capture.py` (`77` map [`28` x `278x213`, `49` x `278x214`], `77` aux, `76` traj, `73` unique rasters) without opening raw pixel data.
- Verified `E-003` (`robot_2.pcap`), `E-004` (`rapido_hoslmap_decode.py`), historical Windows capture script, and historical WSL failure log are **absent** from disk; native Windows Python (`py.exe`) is also absent. All unrecorded historical parameters remain marked `UNKNOWN`.

### Phase B — Environment Inspection ([L05_D1_CURRENT_ENVIRONMENT.json](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_D1_CURRENT_ENVIRONMENT.json))
- Confirmed Windows `Wi-Fi` (`<WINDOWS_WIFI_IP>/24`), Android `wlan0` (`<PHONE_LAN_IP>/24`), and `<OWNER_CONFIRMED_ROBOT_IP>` share the same direct `/24` LAN subnet.
- Confirmed WSL2 `eth0` resides on a separate Hyper-V NAT `/20` subnet (`mtu 1280`) routed via `vEthernet (WSL)`, explaining why historical WSL connectivity differs architecturally from Windows/Android while having zero impact on Android `wlan0`.
- Verified R1 manifest SHA-256 `0fffcbf523b8309969ce7ac5e014c6824b2c74478dcfd49392da6ad1c2d4e13d` and on-device APK SHA-256 `f490a36451650d1f1cd2812cfb0336d7619eb60b6b274f6e940785c84096e0c9` preserved identically.

### Phase C & D — Windows Positive Control ([L05_D1_WINDOWS_POSITIVE_CONTROL.json](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_D1_WINDOWS_POSITIVE_CONTROL.json))
- Executed [L05_D1_WINDOWS_RECEIVE_ONLY_RUNNER.py](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_D1_WINDOWS_RECEIVE_ONLY_RUNNER.py) (first verified offline via `--self-test-only` + .NET `ReadTimeout` recovery test on loopback).
- Observed robot TCP half-close behavior: after `TcpClient.Close()` sent client `FIN`, the robot ACKed `FIN` so Windows entered `FIN_WAIT_2` (`State: 7`) without an immediate robot `FIN`; `FIN_WAIT_2` persisted >`54 s` and cleared naturally (`WIN_SOCKETS=NONE`) ~`84 s` post-close before Android was tested.
- Phase D selected **Outcome A** (`>= 1` valid `MAP` frame verified) -> authorized single matched Android comparison.

### Phase E — Matched Android Comparison ([L05_D1_ANDROID_COMPARISON.json](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_D1_ANDROID_COMPARISON.json))
- Executed [L05_D1_ANDROID_COMPARISON_RUNNER.py](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_D1_ANDROID_COMPARISON_RUNNER.py) using UI consent (`Connect Live`), zero outbound writes, zero retries.
- **UI Automation Note (Harness Only):** During Phase E initial poll completion, `scroll_to_top()` (`x=540`) interacted with `MapCanvas` pan (`Pan: (0, 3678)`) instead of the outer `ScrollView`, leaving `Stop Live` scrolled out of view. Immediately dragging the outer `ScrollView` edge (`x=120`) brought controls back (`Maps: 35 | gen 35 | 104x84`), tapped `Stop Live`, returned the UI to `IDLE`, and closed `/proc/net/tcp6` (`[]` sockets). Future hardware acceptance automation (`L05-R2`) should scroll outer containers outside `MapCanvas` bounds (`x=120`) before tapping `Stop Live`.

### Phase F — Passive Packet Capture Capability Check
- Windows `PktMon status`: `Access is denied` (non-elevated); `tshark`/`dumpcap`/`wireshark`: absent.
- WSL `tcpdump`/`tshark`/`dumpcap`: absent.
- Android `RFCX90EZP3X`: non-root `uid=2000(shell)`; `tcpdump` absent.
- Router/AP mirror capture: `NOT_PROVISIONED`.
- Packet-level capture remains non-blocking because both Phase C (raw payload verified via `verify_capture.py`) and Phase E (live UI + `/proc/net/tcp6`) succeeded directly against `<OWNER_CONFIRMED_ROBOT_IP>:9999`.

---

## 3. Eight-Hypothesis Evaluation Summary ([L05_D1_HYPOTHESIS_MATRIX.json](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_D1_HYPOTHESIS_MATRIX.json))

| ID | Hypothesis | Determination |
| :--- | :--- | :--- |
| `H1` | Robot-state / operating-mode gating | **SUPPORTED** (0 B in R1 -> 89x103 static burst in Phase C -> 35 growing 103x82->104x84 maps in Phase E) |
| `H2` | Client-triggered `:9999` outbound write required | **DISPROVED** (0 outbound bytes succeeded on both Windows and Android) |
| `H3` | Deadline/cadence mismatch (`30s`/`10s`/`15s`) | **NUANCED** (`30s` first-MAP deadline NOT too short when streaming [798ms/3309ms]; post-burst silence >10s causes `STALE`) |
| `H4` | Single-client exclusivity / lingering socket conflict | **UNRESOLVED** for R1 (no concurrent overlap on test hosts; robot `FIN_WAIT_2` persistence confirmed on Windows close) |
| `H5` | Android app bug (socket/coroutine/UI/parser) | **DISPROVED** (unchanged APK streamed 35 live physical cycles and closed cleanly) |
| `H6` | Android device / Wi-Fi / `tcp6` / cellular stack | **DISPROVED** (phone `wlan0` + `tcp6` received 35 cycles cleanly) |
| `H7` | WSL2 vs Windows NAT difference | **SUPPORTED for historical WSL `U02`**, **DISPROVED for Android R1** |
| `H8` | HOSLAM wire framing / checksum divergence | **DISPROVED** (`verify_capture.py` passed Windows capture; Android decoded 35 cycles) |

---

## 4. Preservation, Security & Recommendations

- **Preserved State:** All `L05_R1_*` evidence and `L05_AUTOMATION_RUNNER.py` remain untouched (`L05_R1_EVIDENCE_MANIFEST.json` SHA-256 `0fffcbf523b8309969ce7ac5e014c6824b2c74478dcfd49392da6ad1c2d4e13d`), `.worktrees/loc-001-l04b` is git-clean, `app-local.apk` is unchanged (`f490a364...`), all live `:9999` sockets are closed on both Windows and Android, and raw captures/screenshots remain strictly local in `l05_evidence/raw_private/`.
- **Recommendation for Future `L05-R2` (Not Initiated Here):**
  1. No production Android code changes are needed to stream live physical HOSLAM telemetry.
  2. Before launching `L05-R2` (`HIL-02..HIL-05`), wait for any prior `:9999` `FIN_WAIT_2` socket to clear and ensure the Rapido R8S is in an active HOSLAM-streaming state (not idle-silent).
  3. Update the automation script's pre-stop scroll gesture to drag outside `MapCanvas` (`x=120`) before asserting `Stop Live`.

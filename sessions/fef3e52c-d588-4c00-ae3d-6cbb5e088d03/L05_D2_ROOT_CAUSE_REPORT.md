# L05-D2 Root Cause Report — Premature Live Stream Disconnection Diagnosis

- **Actual `L05-D2` Android Terminal Reason (Controlled Live Session):** **`USER_STOPPED_AT_BOUNDED_SAFETY_CAP -> IDLE`** (`codecErrorCode = NONE`, `streamErrorCode = NONE`). The unmodified accepted APK streamed **64 consecutive `308x325` HOSLAM `MAP`/`AUX`/`TRAJ` cycles continuously for `140,793 ms` (`~140.8 s`)** without any premature `3–5 s` disconnection, and closed cleanly via bounded safety `Stop Live` (`FIN_WAIT2` -> `[]`).
- **Prior Owner Sessions (`12:43:55..12:44:27 UTC`) Terminal Reason:** **UNRECOVERABLE_RETROSPECTIVELY** (Android PID `17152` was terminated by Recents `remove task` `SIGKILL` `30 s` before initial ADB inspection, [`LocalDiagnosticLogger.kt`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/app/local/LocalDiagnosticLogger.kt) is strictly in-memory, and router conntrack PCAP truncated all `:9999` flows at `10` packets / `9,996` bytes).
- **Final Verdict:** **`L05_D2_ISSUE_NOT_REPRODUCED`**

---

## 1. Preserved Accepted Baseline & Ownership Verification

| Item | Verified Value | Status |
| :--- | :--- | :---: |
| **Canonical `main` / Tree** | `68d2aea811b554a3a9dff4f9b02fe88394fd4c80` / tree `cb7dbf916d2cb759f5f39b977852264ae6489d9b` (`.worktrees/loc-001-l04b` clean at `0eef66be8545064279766e0cef7642c44f698a9b`) | PRESERVED |
| **Accepted Local APK SHA-256** | `f490a36451650d1f1cd2812cfb0336d7619eb60b6b274f6e940785c84096e0c9` (`app-local.apk` & installed `com.weback.robot.local` on `RFCX90EZP3X`) | MATCHED |
| **Prior Execution Owner (`041729aa...`)** | Verified idle (`0` concurrent L05 processes); all `041729aa` R0/R1/D1/R2/R3 manifests & checkpoint hashes verified intact | PRESERVED |
| **Current `L05-D2` Execution Owner** | `fef3e52c-d588-4c00-ae3d-6cbb5e088d03` | ACTIVE |
| **Pre-Existing R3 Manifests** | `L05_R3_EVIDENCE_MANIFEST.json` (`b0b057a3...`), `L05_R2_EVIDENCE_MANIFEST.json` (`3b3181f8...`), `L05_D1_EVIDENCE_MANIFEST.json` (`a99ddcc9...`), `L05_R1_EVIDENCE_MANIFEST.json` (`0fffcbf5...`), `L05_EVIDENCE_MANIFEST.json` (`8f74379b...`), `L05_CHECKPOINT.md` (`51e88731...`) | UNTOUCHED |

---

## 2. Router Connection Tracking PCAP Findings ([L05_D2_ROUTER_CAPTURE_ANALYSIS.json](file:///home/quan/.gemini/antigravity-cli/brain/fef3e52c-d588-4c00-ae3d-6cbb5e088d03/L05_D2_ROUTER_CAPTURE_ANALYSIS.json))

Inspected exact downloaded file on disk `/mnt/c/Users/ACER/Downloads/20BEB4C0F26A_conntrack_storage.pcap` (`537,209` bytes, SHA-256 `d0596fca56f0d5c4751e783c90b24065ec8651b53b2da5c20eac4959a6a39a98`; no `(1)` copy existed on disk):

1. **Global Structure Reproduced:** Little-endian PCAP v`2.4`, `LINKTYPE_ETHERNET (1)`, `snaplen = 1518`, `1,592` packet records, `0` trailing unparsed bytes, `0` snaplen truncations (`max incl_len = orig_len = 1494`), span `2026-11-29T12:42:41.161552Z .. 12:44:42.613573Z` (`121.452 s`).
2. **Three `:9999` Sessions Reproduced (`<PHONE_LAN_IP>` -> `<OWNER_CONFIRMED_ROBOT_IP>:9999`):**
   - **Port `49288` (`t_rel = 74.327..76.120 s`):** `SYN` -> `SYN,ACK` -> `ACK` (`1,789.2 ms` SYN-to-first-data / `1,681.9 ms` ACK-to-first-data), `7 x 1,428B = 9,996` inbound payload bytes in `3.54 ms`.
   - **Port `33756` (`t_rel = 80.732..83.682 s`):** `SYN` -> `SYN,ACK` -> `ACK` (`2,894.9 ms` SYN-to-first-data / `2,879.5 ms` ACK-to-first-data), `7 x 1,428B = 9,996` inbound payload bytes in `54.98 ms`.
   - **Port `34658` (`t_rel = 104.183..106.010 s`):** `SYN` -> `SYN,ACK` -> `ACK` (`1,735.1 ms` SYN-to-first-data / `1,624.8 ms` ACK-to-first-data), `7 x 1,428B = 9,996` inbound payload bytes in `92.24 ms`.
   - All `3` sessions show **`0` outbound application bytes**, **`0` `FIN`/`RST`**, and identical `hoslmap\0` headers declaring **`100,140` bytes** with width/height at offsets `28`/`32` (`MAP_WIDTH_OFFSET = 28`, `MAP_HEIGHT_OFFSET = 32` in [`HoslamFrameDecoder.kt`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFrameDecoder.kt#L27-L29)) equal to **`308x325`** (`36 + 308*325 + 4 = 100,140`), leaving `90,144` tail bytes uncaptured for frame #1.
3. **Why Router Conntrack Only Captured Prefixes (Visibility Investigation):**
   - Across all `189` IPv4 TCP flows (`max = 10`), all `150` UDP flows (`max = 10`), and `11/12` IPv6 TCP flows (`max = 10`), **no contiguous non-RST flow exceeded `10` packets**. (The sole `13`-packet IPv6 5-tuple on client port `40726 -> :443` consisted of `RST` teardowns on packets `#1293/#1295/#1301/#1308/#1321/#1347`, each recreating a new `<= 3`-packet conntrack tuple.)
   - Not even Android's TCP `ACK`s for the `7` server segments or later `FIN`/`RST` teardowns appear in the three `:9999` flows. Additionally, `366` records omit the 14-byte Ethernet header (`raw L3` headers mixed with `1,226` Ethernet-framed records across `257` transitions inside a `LINKTYPE_ETHERNET` file).
   - **Hypothesis Status:** Apparent per-flow conntrack storage cutoff at `<= 10` packets (which yields `~9,996 B` for a 3-pkt handshake + 7 full `1,428B` segments) is treated strictly as a strong empirical **hypothesis**, not a confirmed firmware specification.
   - **Strict Classification Rule:** Because `90,144` bytes of frame #1 and all subsequent packets are absent from the PCAP, **`HIL-03` remains incomplete (`FAIL_CLOSED`)**, and this truncated PCAP prefix **cannot** be treated as a malformed stream received by Android. *(Non-9999 PCAP traffic also shows `<OWNER_CONFIRMED_ROBOT_IP>` concurrently performed DNS queries to `<ROUTER_GATEWAY_IP>:53`, ICMP probes to `<EXTERNAL_CLOUD_IP>`, and TCP `:443` traffic around `12:43:49..12:44:32Z`.)*

---

## 3. Pre-Session Terminal State & Ringbuffer Forensics ([L05_D2_TERMINAL_STATE_EVIDENCE.json](file:///home/quan/.gemini/antigravity-cli/brain/fef3e52c-d588-4c00-ae3d-6cbb5e088d03/L05_D2_TERMINAL_STATE_EVIDENCE.json))

Before tapping anything on `RFCX90EZP3X`, read-only ADB UI/socket/logcat capture (`249,874` ringbuffer lines in private `d2_initial_ringbuffer_logcat.txt`) established:
- Prior app PID `17152` remained active in `MainActivity` across `19:41:46..19:46:52` local (`12:41:46..12:46:52 UTC`), opening `TrafficStats: tagSocket(109)` at `19:42:53.024`, `19:43:55.407`, `19:44:01.830`, and `19:44:25.133` local (`12:43:55..12:44:25 UTC`, matching the `3` PCAP `SYN`s `64..211 ms` later).
- **Zero crashes** (`FATAL`/`AndroidRuntime`), **zero backgrounding** (`onStop`), and **zero orientation/configuration changes** occurred during `19:43:55..19:44:36` local.
- `17152` was only backgrounded later at `19:46:52.650` (`WindowStopped set to true` `19:46:53.204`), frozen by `FreecessController` at `19:48:19.247`, and killed via Recents `remove task` (`SIGKILL`) at `19:53:15.113` (`12:53:15 UTC`), immediately relaunched as `pid=32539` at `19:53:15.897` on `Dashboard` `IDLE` with `0` `:9999` sockets.
- Because `17152` died before agent pre-session inspection and `LocalDiagnosticLogger` does not log to logcat or disk, the retrospective terminal reason (`REMOTE_EOF` vs `STREAM_IO_ERROR` vs `CODEC_ERROR` vs `IN_FRAME_TIMEOUT`) for those three killed sessions cannot be recovered.

---

## 4. Focused Source Audit Summary ([L05_D2_SOURCE_PATH_AUDIT.md](file:///home/quan/.gemini/antigravity-cli/brain/fef3e52c-d588-4c00-ae3d-6cbb5e088d03/L05_D2_SOURCE_PATH_AUDIT.md))

Audited all six required Kotlin components plus `MainActivity.kt` lifecycle forwarding:
- `CONNECT_TIMEOUT_MS` (`5,000 ms`) applies only to `rawSocket.connect(...)` and `connectTimeoutJob` is cancelled immediately upon `Connected`; `FIRST_MAP_TIMEOUT_MS` (`30,000 ms`) is cancelled on the first accepted `MAP`; `STALE_THRESHOLD_MS` (`10,000 ms`) updates UI state without closing the TCP socket; `IN_FRAME_TIMEOUT_MS` is `15,000 ms`; `SESSION_CAP_MS` is `180,000 ms`.
- **Zero** Android timer, retry, or coroutine cancellation defect exists that would disconnect an active foreground live stream `3–5 s` after first valid `MAP` rendering.

---

## 5. Single Bounded Android Diagnostic Session ([L05_D2_ANDROID_DIAGNOSTIC_SESSION.json](file:///home/quan/.gemini/antigravity-cli/brain/fef3e52c-d588-4c00-ae3d-6cbb5e088d03/L05_D2_ANDROID_DIAGNOSTIC_SESSION.json))

Executed **one** non-retried live session (`13:01:55Z..13:04:16Z`) using unmodified APK `f490a364...` and UI consent (`0` concurrent `:9999` sockets on Windows or Android):

| Milestone | Host Elapsed / Polled Window | Observed Evidence |
| :--- | :--- | :--- |
| **Connect Live Tap** | `145..280 ms` | Unconsented disabled -> consented enabled -> `Connect Live` tapped once |
| **Socket Handshake (`/proc/net/tcp6`, `50–80 ms` poll)** | `439 ms` (`SYN_SENT`) -> `568 ms` (`ESTABLISHED`) | `tcp6` local port `56902`, `uid=10542` (`153 ms: []`) |
| **Waiting for First MAP** | `280..2668 ms` | `WAITING FOR FIRST MAP` (`Stop Live` enabled) |
| **First MAP Rendered (`ui_samples[1]`)** | `2668..5063 ms` | `STREAMING (LIVE)`, `Maps: 2 \| Aux: 2 \| Trajectory: 2`, `308x325`, `gen 2`, `Map Age: 0 ms` |
| **Continuous Live Growth** | `5,063..59,100 ms` | Counter progression `Maps: 3 -> 5 -> 7 -> ... -> 26`, `gen 26`, `308x325` |
| **Owner Touch / Scroll Viewport Window (`ui_samples[25..44]`)** | `59,101..105,824 ms` | `d2_android_session_logcat.txt` records physical `InputReader` multi-touch pinch/zoom & scroll (`20:02:50..20:02:58`) and brief notification-shade pull (`20:02:59..20:03:00`), scrolling `StatusTruthfulnessCard` off the `uiautomator` viewport (`state=UNKNOWN`, `stop_enabled=True`) without `onStop()` or socket interruption (`/proc/net/tcp6` showed active `rx_queue_bytes` bursts of `5,712 B` at `62,969 ms`). Touch/scroll at `20:03:36` restored visibility at `105,824 ms` (`Maps: 49 \| gen 49`). |
| **Last Streaming Observation (`ui_samples[59]`)** | `138,541..140,793 ms` | `STREAMING (LIVE)`, **`Maps: 64 \| Aux: 64 \| Trajectory: 64`**, **`308x325`**, `gen 64`, `Map Age: 0 ms`, `stop_enabled = true` |
| **Bounded Safety Teardown** | Post-`140 s` tap (`20:04:12` local logcat / `143,379..144,349 ms` socket) | `Stop Live` tapped safely inside `180 s` cap -> `tcp6` `ESTABLISHED` -> `FIN_WAIT2` (`uid=0`, `143,379 ms`) -> `[]` (`144,349 ms`), UI `IDLE` (`stop_enabled = false`, `retained_map_visible = false`) |

### Measurement Honesty
- `uiautomator` poll cycles took `~2.2–2.4 s` each and `/proc/net/tcp6` sampled at `~50–80 ms`; neither claims wire-level millisecond accuracy. Nevertheless, continuous `ESTABLISHED` persistence across **`140.8 s`** and **`64`** decoded `308x325` frame cycles definitively rules out any systematic `3–5 s` Android disconnect on the exact same `308x325` stream geometry seen in the PCAP.

---

## 6. Conditional Section 6 Windows Differential Test — Gated `NOT_RUN`

- **Condition in Specification Section 6:** *"Execute only if Android evidence remains insufficient to isolate the failure."*
- **Decision:** **Gated `NOT_RUN`** (verified `Windows :9999` sockets clean `[]`). Because the single bounded Android diagnostic session streamed **`64` consecutive `308x325` MAP/AUX/TRAJ cycles for `140.8 s` without premature disconnection**, there was no reproducing Android failure to isolate differentially against native Windows, avoiding an unnecessary second live robot session.

---

## 7. Root Cause Classification & Remaining Observability Boundary

1. **Verdict Category (`L05_D2_ISSUE_NOT_REPRODUCED`):** Under controlled receive-only observation with the unmodified accepted APK against the exact same `308x325` robot map geometry (`100,140` B/frame), Android remained connected across `140.8 s` and `64` frame cycles (even across physical zoom/pan and notification-shade interactions).
2. **Comparison Across All Observed Sessions on `<OWNER_CONFIRMED_ROBOT_IP>:9999`:** Across prior L05 stages (`R1`: TCP accepted -> `0 B` over `30 s` `FIRST_MAP_TIMEOUT`; `D1 Phase C`: `2` `89x103` frames then `~74 s` silence; `D1 Phase E` / `R2` / `D2`: `35` / `227x175` / `64` `308x325` continuous live cycles) and the owner's `12:43..12:44 UTC` PCAP (where `<OWNER_CONFIRMED_ROBOT_IP>` also emitted DNS/ICMP/cloud-TLS traffic concurrently), TCP stream emission and session continuity have been observed to vary with robot/LAN operating state, while Android's `ReceiveOnlyTcpSource` / `HoslamStreamFramer` / `HoslamFrameDecoder` / `LocalMapRepository` behavior remained consistent and defect-free.
3. **Retrospective Ambiguity Honestly Preserved:** Without guessing beyond evidence, the specific terminal reason (`REMOTE_EOF` vs `STREAM_IO_ERROR` vs `CODEC_ERROR`) of the owner's earlier `12:43:55..12:44:27 UTC` disconnects cannot be uniquely determined today due to process kill + in-memory `LocalDiagnosticLogger` + router 10-packet conntrack truncation.

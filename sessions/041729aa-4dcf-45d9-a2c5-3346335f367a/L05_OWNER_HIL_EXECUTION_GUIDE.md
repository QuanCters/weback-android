# L05 Owner-Operated Hardware-in-the-Loop (HIL) Execution Guide (`HIL-01` – `HIL-05`)

> **STOP & AUTHORIZATION CHECK:** Do **NOT** execute any step in this guide until the human Product Owner and Lead Maintainer explicitly authorize Stage **L05** (`LOC-001` Task 7 / `TEST-LOCAL-523` / `AC-510.2`).
>
> **Scope Limit:** Covers **`HIL-01` through `HIL-05` ONLY**. **`HIL-06` (device-scoped WAN isolation, `AC-510.3`) belongs to Stage L06 (Task 8) and remains STRICTLY UNAUTHORIZED.**
>
> **Privacy Rule:** Keep all raw packet captures (`.pcap`/`.pcapng`), raw HOSLAM dumps, real router/robot IPv4s, MACs, Wi-Fi SSIDs, and unredacted `adb logcat` files **strictly private** outside Git and CI artifacts.

---

## Verified Target Artifact Provenance

| Field | Verified Value |
| :--- | :--- |
| **Landed Canonical `main` Commit** | `68d2aea811b554a3a9dff4f9b02fe88394fd4c80` (sole parent `d52d685de768cf187d7156a925e825f17ea91111`, tree `cb7dbf916d2cb759f5f39b977852264ae6489d9b`) |
| **Local APK Absolute Path** | `/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/build/outputs/apk/local/app-local.apk` |
| **Local APK Full SHA-256** | `f490a36451650d1f1cd2812cfb0336d7619eb60b6b274f6e940785c84096e0c9` (`25,157,705` bytes) |
| **Application ID & App Label** | `com.weback.robot.local` — `"WeBack Robot Local Map (Read-Only)"` |
| **SDK Floor / Target** | `minSdk = 31` (Android 12), `targetSdk = 35` (Android 15), `debuggable = true` |
| **Declared External Permission** | `android.permission.INTERNET` ONLY (`usesCleartextTraffic = false`, `allowBackup = false`) |
| **Signature (APK Signature Scheme v2)** | Verified (`C=US, O=Android, CN=Android Debug`, cert SHA-256 `18c66cc394a5453a60eb8fabfa02a9975c32ee7208e84c33ff590f741d6df0d0`) |
| *(Optional Offline Control APK)* | `/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/build/outputs/apk/debug/app-debug.apk` (`com.weback.robot`, SHA-256 `6e59e63a97507e2a71d1c7c199ba5fe933d570bd54e26898c07fe94218ab93c5`) |

---

## Section A — Windows / WSL and ADB Preparation

### A.1 Preconditions
1. Physical Android test phone running **Android 12 or higher** (API level `>= 31`).
2. USB data cable connecting the test phone to your Windows PC (or directly attached into WSL via `usbipd-win` if running `adb` from WSL Linux; alternatively run Windows `adb.exe` from PowerShell while verifying the APK hash first).
3. On the phone: **Settings -> About phone -> Build number** (tap 7 times) -> **Developer options -> USB debugging** enabled.
4. No unintended Android devices or emulators connected.

### A.2 Exact Owner-Operated Steps
1. **Verify the exact local APK SHA-256 before copying or installing:**
   - In WSL:
     ```bash
     sha256sum /home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/build/outputs/apk/local/app-local.apk
     ```
     Required exact output: `f490a36451650d1f1cd2812cfb0336d7619eb60b6b274f6e940785c84096e0c9`
   - If copying to Windows (e.g., `C:\Users\<YOU>\Downloads\app-local.apk`), re-verify in PowerShell:
     ```powershell
     Get-FileHash -Algorithm SHA256 C:\Users\<YOU>\Downloads\app-local.apk
     ```
     Confirm exact match `F490A36451650D1F1CD2812CFB0336D7619EB60B6B274F6E940785C84096E0C9`.
2. **Verify USB connection, ADB authorization, and identify the exact phone serial:**
   - Run `adb devices -l` (in WSL `adb`, or Windows `adb.exe`).
   - Confirm the target phone prompts **"Allow USB debugging?"**, tap **Allow**, and verify `adb devices -l` shows your intended phone `<SERIAL>` in state `device` (not `unauthorized` or `offline`).
   - Record `<SERIAL>` and pass `-s <SERIAL>` on every subsequent `adb` command.
3. **Verify Android version (`>= 12`, API `>= 31`) and model identity:**
   ```bash
   adb -s <SERIAL> shell getprop ro.product.model
   adb -s <SERIAL> shell getprop ro.build.version.release
   adb -s <SERIAL> shell getprop ro.build.version.sdk
   ```
   Confirm `ro.build.version.release` >= `12` and `ro.build.version.sdk` >= `31`.
4. **Verify whether any older package exists and install ONLY the verified `local` variant:**
   - Do **not** install `app-pilot.apk` (`com.weback.robot.pilot`).
   - Install `app-local.apk`:
     ```bash
     adb -s <SERIAL> install -r /path/to/app-local.apk
     ```
     *(If `INSTALL_FAILED_UPDATE_INCOMPATIBLE` occurs because a differently signed build was previously installed, run `adb -s <SERIAL> uninstall com.weback.robot.local` first, then `install`.)*
5. **Confirm installed application ID, permissions, and launch procedure:**
   ```bash
   adb -s <SERIAL> shell pm list packages com.weback.robot
   adb -s <SERIAL> shell dumpsys package com.weback.robot.local | grep -E "versionName|versionCode|requested permissions:|android.permission.|DYNAMIC_RECEIVER" -A2
   ```
   - Confirm `package:com.weback.robot.local` is installed, `versionName=0.1.0-alpha`, `versionCode=1`, and external permission is **solely** `android.permission.INTERNET`.
   - Clear `logcat` ring before testing:
     ```bash
     adb -s <SERIAL> logcat -c
     ```
   - Launch via launcher icon **`WeBack Robot Local Map (Read-Only)`** or via ADB:
     ```bash
     adb -s <SERIAL> shell am start -n com.weback.robot.local/com.weback.robot.MainActivity
     ```
   - Notice the app opens on the offline simulator screen (**`Simulator Mode (Offline)`** badge). Tap the button **`Local Map Replay Viewer (Offline)`** to open the Map Viewer screen (**`Local Read-Only Map Viewer`**).

### A.3 PASS / FAIL & Abort
- **PASS:** Exact `app-local.apk` SHA-256 matches `f490a364...`, Android API `>= 31`, `com.weback.robot.local` installs and launches cleanly to `DashboardScreen` with zero crashes.
- **FAIL:** Hash mismatch, Android `< 12`, wrong package/permissions, or crash on launch.
- **Abort / Teardown:** Run `adb -s <SERIAL> shell am force-stop com.weback.robot.local` (and `adb -s <SERIAL> uninstall com.weback.robot.local` if aborting test campaign).

---

## Section B — `HIL-01`: Target Validation, Consent Gate & No-Auto-Connect

### B.1 Preconditions
1. Section A completed (`app-local.apk` installed and launched).
2. Phone connected to the owner's private Wi-Fi LAN where the owned Rapido R8S robot resides.
3. Owner has independently verified the robot's actual literal RFC1918 IPv4 address (e.g., via owner router DHCP/ARP table matching the robot's MAC address; **never** scan the subnet).
4. Router-side capture (Section D) may optionally already be running to prove zero pre-consent packets leave the phone.

### B.2 Exact Human-Operated Steps
1. On `DashboardScreen`, verify the **`OFFLINE`** / **`Simulator Mode (Offline)`** notice is displayed (and confirm no Cloud Pilot button exists).
2. Tap **`Local Map Replay Viewer (Offline)`**.
3. On **`Local Read-Only Map Viewer`**, inspect the initial state **without** entering an IP or tapping any button:
   - Status card badge: **`LOCAL READ-ONLY`**
   - State label: **`IDLE`**
   - Acceptance label: **`Awaiting first valid map`**
   - Age label: **`Map Age: 0 ms (0s)`**
   - Counters label: **`Maps: 0 | Aux: 0 | Trajectory (opaque counts only): 0`**
   - Canvas placeholder: **`No map frame rendered`**
4. Inspect the **`Local LAN Read-Only HOSLAM Stream (Fixed Port 9999)`** card and verify both disclosures are clearly visible:
   - Red security warning: **`Warning: HOSLAM TCP port 9999 is unauthenticated and unencrypted on your local LAN. This client is strictly receive-only (0 outbound command bytes).`**
   - Trust notice: **`Trust Notice: Android INTERNET permission and canonical RFC1918 IPv4 checks (.1-.254, zero DNS) are application-level controls, not kernel network isolation.`**
5. Inspect the **`Unsupported Capabilities (Explicitly Disabled)`** card and verify all 4 info rows and 5 disabled buttons are present and non-interactive (`Clean — UNSUPPORTED`, `Robot Pause — UNSUPPORTED`, `Robot Resume — UNSUPPORTED`, `Dock — UNSUPPORTED`, `Locate — UNSUPPORTED`).
6. Verify fail-closed validation on **`Canonical RFC1918 IPv4 (Port 9999)`** by entering each invalid target in turn:
   - Public IP `8.8.8.8` -> error **`Invalid LAN IPv4 target (NON_RFC1918_OR_RESTRICTED). Enter a canonical RFC1918 literal ending in .1-.254.`**
   - Network/broadcast `.0` or `.255` (e.g., `192.168.1.0`, `192.168.1.255`) -> error **`... (BROADCAST_OR_NETWORK_LAST_OCTET)...`**
   - Hostname `robot.local` or `localhost` -> error **`... (NON_CANONICAL_IPV4)...`**
   - IP with port `192.168.1.50:9999` -> error **`... (URI_OR_USERINFO_FORBIDDEN)...`**
   - Attempt tapping **`Confirm manual RFC1918 read-only observation on port 9999`** while invalid -> **`Connect Live`** MUST remain disabled.
7. Clear the field and manually type the confirmed owned robot literal RFC1918 IPv4 (no port suffix, fixed TCP port `9999` is enforced automatically).
8. Verify:
   - Validation error disappears.
   - Checkbox **`Confirm manual RFC1918 read-only observation on port 9999`** is **unchecked** (typing in the IP field automatically unchecks it).
   - **`Connect Live`** remains disabled until you explicitly check the box.
9. Check **`Confirm manual RFC1918 read-only observation on port 9999`** -> verify **`Connect Live`** becomes enabled, while **zero network connection starts automatically** until you tap **`Connect Live`**.

### B.3 Expected Result & PASS / FAIL Criteria
- **PASS:** Opens in `IDLE` with zero auto-connect; security warning and application-level trust disclosure visible; all invalid targets rejected with `Connect Live` disabled; valid RFC1918 `.1..254` target keeps `Connect Live` disabled until per-session consent checkbox is checked; unsupported controls disabled.
- **FAIL:** Any automatic connection on launch/navigation/typing; any invalid/non-RFC1918/`.0`/`.255`/hostname target enabling `Connect Live`; missing unauthenticated/unencrypted warning; or enabled control button (`Clean`/`Dock`/etc.).

### B.4 Evidence to Collect & Abort/Teardown
- **Evidence:** Screenshot of initial `IDLE` screen + disclosures, screenshot of invalid-IP rejection, screenshot with valid IP redacted (or checkbox state recorded in sanitized checklist).
- **Abort / Safe Teardown:** Uncheck the checkbox, clear the IP field, or run `adb -s <SERIAL> shell am force-stop com.weback.robot.local`.

---

## Section C — `HIL-02`: Physical Map Reception (`<= 180s`, `>= 1` Map, `>= 2` Distinct Raster Hashes)

### C.1 Preconditions
1. `HIL-01` PASSED; literal owned robot IPv4 entered and **`Confirm manual RFC1918 read-only observation on port 9999`** checked.
2. **Mandatory Concurrent Capture (`HIL-03` dependency & `>= 2` Hash Verification):** Start your private router-side / AP-mirror packet capture (Section D) **before** tapping **`Connect Live`** so you capture the complete TCP `9999` stream from handshake through teardown.
3. Ensure the owned Rapido R8S is powered on and emitting HOSLAM map frames on TCP port `9999` (wait to observe live movement/SLAM updates if testing live-update `>= 2` distinct raster hashes).

### C.2 Exact Human-Operated Steps
1. Start a timer/stopwatch (`<= 180 seconds` max live session window).
2. Tap **`Connect Live`**.
3. Observe state transitions on **`StatusTruthfulnessCard`**:
   - Brief **`CONNECTING`** (`<= 5s` connect budget) -> **`WAITING FOR FIRST MAP`** (`<= 30s` first-map budget).
   - Notice: when **`Connect Live`** is tapped, the app automatically resets the confirmation checkbox (`isTargetConfirmed = false`) and disables **`Connect Live`** while enabling **`Stop Live`**.
4. Wait for the first valid `hoslmap\0` frame (`< 30s` after connect):
   - Source badge MUST read **`LOCAL READ-ONLY`** (distinct from **`SYNTHETIC REPLAY`**).
   - State label MUST read **`STREAMING (LIVE)`**.
   - Acceptance label MUST read **`Accepted (N map frames)`** (`N >= 1`).
   - Counters label updates as **`Maps: N | Aux: A | Trajectory (opaque counts only): T`**.
   - Grayscale occupancy raster renders in **`Raster Map View (Raw 8-bit Grayscale)`**.
5. Test purely visual viewport gestures/buttons (`Zoom +`, `Zoom -`, `Pan +`, pinch/drag, and `Reset View`) and verify **`Zoom: ...x | Pan: (..., ...)`** updates visually without transmitting any outbound robot bytes or drawing pose/trajectory overlays.
6. Observe live updates until `Maps >= 2` (and visible map change or robot exploration occurs) within **`<= 180 seconds`** total connected time, then tap **`Stop Live`** (or allow the `180s` session cap to trigger if intentionally testing cap behavior, which displays **`DISCONNECTED / STALE (180s session limit)`**).
7. **(Truthful Synthetic Replay vs Live Map Distinction Check):** After stopping live (`IDLE`), tap **`Play Replay`** under **`Synthetic Fixture Replay Controls`**.
   - Verify the source badge changes to **`SYNTHETIC REPLAY`**, state reads **`PLAYING (SYNTHETIC REPLAY — NOT LIVE)`**, and after completion (`4` synthetic maps) state reads **`DISCONNECTED / STALE`** with **`SYNTHETIC REPLAY`** badge — visibly never labeled **`STREAMING (LIVE)`**.
   - Note that **`Local Map Replay Viewer (Offline)`** on `DashboardScreen` is just the navigation button label; once inside `MapScreen`, **`SYNTHETIC REPLAY`** vs **`LOCAL READ-ONLY`** + **`STREAMING (LIVE)`** distinguishes offline replay from live LAN observation.

### C.3 Expected Result, PASS / FAIL Criteria & Explicit Limitation
- **CRITICAL OBSERVABILITY LIMITATION (MUST READ):**
  - `app-local.apk` tracks `RasterSnapshot.rasterSha256` internally in Kotlin, **but neither `MapScreen`, `MapCanvas`, `MapViewModel`, nor `LocalDiagnosticLogger` displays or logs `rasterSha256` on screen or in `logcat`**.
  - Therefore, with `app-local.apk` alone, you can observe `Maps: N` (`>= 1` / `>= 2`), `Map Age: ... ms`, and visual raster updates on `MapCanvas`, **not** the cryptographic SHA-256 digests.
  - To satisfy `AC-510.2` (`>= 1` valid map frame, and **`>= 2` distinct raster SHA-256 hashes** for a live-update claim) without weakening the acceptance criterion, compute SHA-256 independently from the **TCP `:9999` byte stream captured in your private router capture** (decompress-free raw `hoslmap\0` payload bytes `[36 .. 36 + W * H - 1]` for each `hoslmap\0` frame in the reassembled TCP stream), confirming `>= 2` distinct raster SHA-256 hashes alongside UI `Maps >= 2`.
- **PASS:**
  - `LOCAL READ-ONLY` badge and `STREAMING (LIVE)` observed within `<= 180s` session (`connect <= 5s`, `firstMap <= 30s`).
  - `Maps >= 1` (`Accepted (N map frames)`) and visible grayscale raster rendered with working `Zoom +`/`Zoom -`/`Pan +`/`Reset View` and zero pose/trajectory overlay.
  - For live-update claim: `Maps >= 2` in UI **AND** `>= 2` distinct `hoslmap\0` raster SHA-256 digests independently verified from the private captured TCP `:9999` stream.
  - Synthetic replay visibly displays `SYNTHETIC REPLAY` and `PLAYING (SYNTHETIC REPLAY — NOT LIVE)`, never `STREAMING (LIVE)`.
- **FAIL:** `CONNECT_TIMEOUT`, `FIRST_MAP_TIMEOUT`, `CODEC_ERROR`, `DISCONNECTED — No valid map received`, `Maps == 0`, session exceeds `180s` without `SESSION_LIMIT_REACHED`, or fewer than `2` distinct raster SHA-256 hashes when claiming live updates.

### C.4 Evidence to Collect & Abort/Teardown
- **Evidence:** Screenshots (with any sensitive household layout cropped/redacted if needed, or stored strictly privately) showing `LOCAL READ-ONLY` + `STREAMING (LIVE)` + `Accepted (N map frames)`, screenshots of `SYNTHETIC REPLAY`, recorded session duration (`<= 180s`), and sanitized offline hash check summary (`frame_count`, `distinct_raster_sha256_count >= 2` — hashes/count only, zero raw pixels/BIN in Git).
- **Abort / Safe Teardown:** Tap **`Stop Live`** immediately (must transition to `IDLE` and clear the map canvas). If UI stalls, execute `adb -s <SERIAL> shell am force-stop com.weback.robot.local`.

---

## Section D — `HIL-03`: Receive-Only Network Evidence (Router-Side Capture)

### D.1 Preconditions
1. Owner-controlled router, managed switch port mirror, or dedicated owner AP capable of capturing all LAN traffic between `<PHONE_IP>` and `<ROBOT_IP>` (plus any outbound WAN/LAN traffic from `<PHONE_IP>`).
2. Capture started **before** tapping **`Connect Live`** and stopped **after** teardown (`Stop Live` / disconnect).

### D.2 Exact Human-Operated Steps
1. On your owner router / capture host, start packet capture on the LAN/WLAN interface carrying the phone and robot traffic (e.g., `tcpdump -i <IFACE> -w private_hil03.pcap "host <PHONE_IP>"`). *(Keep `private_hil03.pcap` strictly on your private offline machine; never commit or upload it.)*
2. Run a complete live map reception session (`HIL-02`) until `Maps >= 1` (or `>= 2` for live updates), then tap **`Stop Live`**.
3. Stop the capture and inspect the private `.pcap` using Wireshark or `tshark`:
   - **Check 1 — Phone -> Robot outbound application payload bytes on TCP `9999` MUST be `0`:**
     ```bash
     tshark -r private_hil03.pcap -Y "ip.src == <PHONE_IP> && ip.dst == <ROBOT_IP> && tcp.dstport == 9999 && tcp.len > 0"
     ```
     Expected: **0 packets** (`0` outbound application payload bytes).
   - **Check 2 — Inspect TCP protocol control packets separately from application payload:**
     ```bash
     tshark -r private_hil03.pcap -Y "ip.src == <PHONE_IP> && ip.dst == <ROBOT_IP> && tcp.dstport == 9999 && tcp.len == 0" -T fields -e frame.number -e frame.time_relative -e tcp.flags.str -e tcp.len
     ```
     Confirm that outbound phone -> robot packets consist **strictly** of zero-payload TCP transport control packets (`SYN`, `ACK`, `FIN`, `RST`, window updates with `tcp.len == 0`) required by the OS TCP stack to receive the inbound HOSLAM stream.
   - **Check 3 — Verify inbound Robot -> Phone application stream on TCP `9999`:**
     ```bash
     tshark -r private_hil03.pcap -Y "ip.src == <ROBOT_IP> && ip.dst == <PHONE_IP> && tcp.srcport == 9999 && tcp.len > 0" | wc -l
     ```
     Confirm `> 0` inbound HOSLAM payload packets corresponding to the `HIL-02` session.
   - **Check 4 — Check for unexpected destinations from `com.weback.robot.local`:**
     Inspect whether any unexpected LAN subnet scan, DNS query, mDNS/SSDP probe, or cloud pilot endpoint (`AWS` / WeBack cloud) was initiated during the `Connect Live` window (note: background OS traffic from other Android apps on a non-WAN-isolated phone may appear in capture — filter/identify and confirm zero `com.weback.robot.local` traffic to non-target IPs or ports; device-scoped WAN blocking belongs to `HIL-06` in L06).

### D.3 PASS / FAIL Criteria & Sanitized Export
- **PASS:**
  - `tcp.len > 0` packets from `<PHONE_IP>` to `<ROBOT_IP>:9999` = **`0`** (`0` outbound application bytes).
  - Outbound `<PHONE_IP> -> <ROBOT_IP>:9999` packets have strictly `tcp.len == 0` (TCP handshake/ACK/FIN/RST only).
  - Zero unexpected port probes, LAN sweeps, or cloud-pilot connections from the app.
  - Raw `.pcap` kept strictly private; only sanitized aggregate counts exported.
- **FAIL:** Any single packet with `tcp.len > 0` from phone -> robot on port `9999`, any port/IP scan, any DNS lookup for robot host, or any unredacted raw IP/SSID/PCAP committed to Git.
- **Abort / Safe Teardown:** Stop `tcpdump`, close live session (`Stop Live`), store `private_hil03.pcap` in an encrypted/private non-repo folder.

---

## Section E — `HIL-04`: Lifecycle Teardown (Stop, Background, Rotation, Screen Exit, Relaunch)

### E.1 Preconditions
1. Router-side capture active (to observe TCP `FIN`/`RST` timing on teardown).
2. Auto-rotate enabled in Android Quick Settings (needed for Subtest 3).
3. Confirmed literal RFC1918 robot IPv4 entered.

### E.2 Exact Human-Operated Steps (5 Subtests)
*(Wait ~2 seconds after each teardown to observe zero automatic reconnect, and note capture `FIN`/`RST` timestamp relative to each action.)*

1. **Subtest 1 — `Stop Live` button:**
   - Check confirmation box, tap **`Connect Live`**, wait until **`STREAMING (LIVE)`** renders a map.
   - Tap **`Stop Live`**.
   - Verify immediately: state = **`IDLE`**, canvas = **`No map frame rendered`**, confirmation checkbox **unchecked**, **`Connect Live`** **disabled**.
2. **Subtest 2 — App Backgrounding (`ON_STOP`):**
   - Check confirmation box, tap **`Connect Live`**, wait until **`STREAMING (LIVE)`** renders a map.
   - Press Android **Home** button (or switch to another app) for `>= 3 seconds`.
   - Re-open `WeBack Robot Local Map (Read-Only)` from Recents.
   - Verify: state = **`DISCONNECTED (Backgrounded — Manual Reconnect Required)`**, canvas = **`No map frame rendered`**, confirmation checkbox **unchecked**, **`Reconnect`** **disabled**, zero automatic reconnect.
3. **Subtest 3 — Screen Rotation (`Configuration Change`):**
   - Check confirmation box, tap **`Reconnect`**, wait until **`STREAMING (LIVE)`** renders a map.
   - Physically rotate the phone from Portrait to Landscape (ensure display actually rotates).
   - Verify immediately: state = **`DISCONNECTED (Configuration Changed — Manual Reconnect Required)`**, canvas = **`No map frame rendered`**, confirmation checkbox **unchecked**, **`Reconnect`** **disabled**, zero automatic reconnect. Rotate back to Portrait.
4. **Subtest 4 — Screen Exit (`Back to Simulator` and System Back):**
   - Check confirmation box, tap **`Reconnect`**, wait until **`STREAMING (LIVE)`** renders a map.
   - Tap **`Back to Simulator`** (and repeat once using the Android system Back gesture/button).
   - Verify: returns to **`Simulator Mode (Offline)`** (`DashboardScreen`). Wait `>= 3 seconds`, then tap **`Local Map Replay Viewer (Offline)`**.
   - Verify: state = **`IDLE`**, canvas = **`No map frame rendered`**, confirmation checkbox **unchecked**, zero automatic reconnect.
5. **Subtest 5 — Process Kill & App Relaunch + Sandbox / Logcat Privacy Audit (`HIL-04` + `HIL-05` privacy):**
   - Check confirmation box, tap **`Connect Live`**, wait until **`STREAMING (LIVE)`** renders a map.
   - Kill and relaunch the app:
     ```bash
     adb -s <SERIAL> shell am force-stop com.weback.robot.local
     adb -s <SERIAL> shell am start -n com.weback.robot.local/com.weback.robot.MainActivity
     ```
   - Open **`Local Map Replay Viewer (Offline)`**.
   - Verify: state = **`IDLE`**, **`Canonical RFC1918 IPv4 (Port 9999)`** is empty, confirmation checkbox **unchecked**, canvas = **`No map frame rendered`**, zero automatic reconnect.
   - Inspect app sandbox storage and `adb logcat`:
     ```bash
     adb -s <SERIAL> shell run-as com.weback.robot.local ls -laR files cache shared_prefs
     adb -s <SERIAL> logcat -d -v time > private_hil_logcat.txt
     ```
     Search `private_hil_logcat.txt` (kept strictly private, never committed) for your literal `<ROBOT_IP>`, `:9999`, your Wi-Fi SSID, and `"hoslmap"` — confirm **0 matches** from `com.weback.robot.local`. Confirm `files/`, `cache/`, and `shared_prefs/` contain **0** persisted map images, `.bin` dumps, or target IPs.

### E.3 Expected Result, PASS / FAIL Criteria & Explicit Limitations
- **EXPLICIT LIMITATIONS IDENTIFIED:**
  1. **Teardown Timing (`<= 1,000 ms`):** `app-local.apk` does **not** emit `socket.close()` timestamps to `logcat` or the UI. To verify the `<= 1,000 ms` socket teardown requirement externally, compare the phone's outbound TCP `FIN`/`RST` timestamp in the router-side `.pcap` against a clock-synced video/ADB trigger timestamp (e.g., `adb shell date +%s.%3N` alongside tap/action, or screen recording with wall-clock overlay synced via NTP to the capture host). If your capture setup cannot establish sub-second tap-to-packet clock alignment, document that exact measurement limitation alongside the router `.pcap` observation of prompt `FIN`/`RST` completion and zero trailing packets. *(Note: deterministic `<= 1,000 ms` close is verified in JVM tests `LocalLifecycleTeardownTest` & `ReceiveOnlyTcpBoundaryTest`.)*
  2. **No In-App Diagnostic Viewer:** `app-local.apk` has no in-app diagnostic viewer UI (`LocalDiagnosticLogger` is in-memory only). Do not look for a log viewer screen; rely on `adb logcat` and `run-as` sandbox inspection above.
- **PASS:** All 5 teardown paths clear the map canvas (`No map frame rendered`), enter exact expected state/reason labels, uncheck consent, disable connect/reconnect with zero automatic reconnect, emit prompt TCP `FIN`/`RST` in router capture (`<= 1,000 ms` where time-synced), and leave zero IP/SSID/map leaks in `logcat` or app sandbox disk.
- **FAIL:** Any retained map pixels after Stop/Background/Rotation/Exit/Relaunch; any automatic socket reconnect; checkbox staying checked; or any raw IP/SSID/secret/map dump found in `logcat` or sandbox disk.
- **Abort / Safe Teardown:** `adb -s <SERIAL> shell am force-stop com.weback.robot.local` + disable Wi-Fi on test phone if needed.

---

## Section F — `HIL-05`: Manual Second-Session Recovery

### F.1 Preconditions
1. `HIL-04` completed (`DISCONNECTED` or `IDLE` terminal state from previous session, zero active socket).
2. Rapido R8S still powered on and serving HOSLAM frames on `<ROBOT_IP>:9999`.
3. Router capture running to confirm clean second TCP session and zero outbound app payload bytes.

### F.2 Exact Human-Operated Steps
1. From **`DISCONNECTED (...)`** (after Background/Rotation/EOF) or **`IDLE`** (after Stop/Exit/Relaunch), verify **`Connect Live`** / **`Reconnect`** is disabled until consent is freshly granted.
2. Enter/verify the confirmed literal RFC1918 IPv4 in **`Canonical RFC1918 IPv4 (Port 9999)`**.
3. Explicitly check **`Confirm manual RFC1918 read-only observation on port 9999`**.
4. Tap **`Connect Live`** (from `IDLE`) or **`Reconnect`** (from `DISCONNECTED`/`ERROR`).
5. Observe live session recovery:
   - Transitions **`CONNECTING`** -> **`WAITING FOR FIRST MAP`** -> **`STREAMING (LIVE)`**.
   - **`Accepted (N map frames)`** (`N >= 1`) and **`Maps:`** resets cleanly for Session 2 (counting up from `1`, not carrying over prior session errors or stale map snapshots).
6. Tap **`Stop Live`** to end cleanly (`IDLE`, `No map frame rendered`).

### F.3 PASS / FAIL Criteria & Abort/Teardown
- **PASS:** Fresh manual consent required and enforced; second TCP session connects and renders valid live map frames cleanly (`STREAMING (LIVE)`, `Maps >= 1`); zero stale error/codec tags or stale previous-session pixels carried over; router capture shows `0` outbound application payload bytes across Session 2; final `Stop Live` returns cleanly to `IDLE`.
- **FAIL:** Connection starts without fresh checkbox consent; Session 2 fails to recover; stale `ERROR`/`CODEC` text or old-session snapshot persists; or router capture records `> 0` outbound app bytes.
- **Abort / Safe Teardown:** Tap **`Stop Live`** (or run `adb -s <SERIAL> shell am force-stop com.weback.robot.local`), stop router capture, disconnect test phone from test LAN if concluding HIL.

---

## Section G — Sanitized Evidence Recording Template (Safe for Sign-Off Summary)

*(Record ONLY sanitized values below — NEVER put real IPv4s, MACs, SSIDs, raw `.pcap`, raw `.bin`, or raw `logcat` in Git.)*

```json
{
  "change_id": "LOC-001",
  "gate": "L05-TEST-LOCAL-523",
  "ac_id": "AC-510.2",
  "local_apk_sha256": "f490a36451650d1f1cd2812cfb0336d7619eb60b6b274f6e940785c84096e0c9",
  "landed_main_sha": "68d2aea811b554a3a9dff4f9b02fe88394fd4c80",
  "device_android_version": "<REDACTED_>=12_MODEL>",
  "hil_01_target_consent": "PASS | FAIL",
  "hil_02_map_reception": {
    "status": "PASS | FAIL",
    "session_duration_seconds": 0,
    "ui_map_count": 0,
    "distinct_raster_sha256_count_from_private_capture": 0,
    "synthetic_vs_live_distinguished": true
  },
  "hil_03_receive_only": {
    "status": "PASS | FAIL",
    "outbound_app_payload_bytes_port_9999": 0,
    "outbound_tcp_control_only_packets": 0,
    "unexpected_destinations": 0
  },
  "hil_04_lifecycle_teardown": {
    "stop": "PASS | FAIL",
    "background": "PASS | FAIL",
    "rotation": "PASS | FAIL",
    "screen_exit": "PASS | FAIL",
    "relaunch": "PASS | FAIL",
    "teardown_timing_method_and_result": "<router FIN/RST delta or explicit sync limitation>",
    "logcat_and_sandbox_privacy_clean": true
  },
  "hil_05_second_session_recovery": "PASS | FAIL",
  "hil_06_wan_isolation": "NOT_RUN (UNAUTHORIZED_IN_L05)"
}
```

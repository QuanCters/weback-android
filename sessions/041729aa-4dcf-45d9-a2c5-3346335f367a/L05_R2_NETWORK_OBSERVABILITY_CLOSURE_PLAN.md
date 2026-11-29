# L05-R2 Network Observability Closure Plan (`HIL-03` & Formal Live-Update Hash Verification)

## 1. Current Gap Statement

In Stage `L05-R2`, functional physical hardware verification of `com.weback.robot.local` (`HIL-01`, `HIL-02` core map reception, `HIL-04`, `HIL-05`, synthetic replay, and post-MAP privacy audit) executes against the live phone (`SM-S911B`) and Rapido R8S (`<OWNER_CONFIRMED_ROBOT_IP>:9999`), whereas wire-level `HIL-03` criteria and the formal `>= 2` distinct raster SHA-256 hash verification (`AC-510.2`) remain **`INCONCLUSIVE`** due to absence of bidirectional phone-to-robot network capture.

Under `L05-R2` verification integrity rules, none of the following substitute for bidirectional Android-to-robot wire evidence:
- Native Windows positive-control write counts (`L05-D1` Phase C)
- Source code inspection (`ReceiveOnlyTcpSource.kt`) or loopback unit tests (`ReceiveOnlyTcpBoundaryTest`)
- UI MAP counters or observed dimension changes (`103x82 -> 104x84`)
- Kernel `/proc/net/tcp6` socket state snapshots

---

## 2. Why Host & Phone Vantage Points Could Not Capture Peer Wi-Fi Unicast

| Vantage Point | Assessed State | Technical Blocker |
| :--- | :--- | :--- |
| Windows Workstation (`Wi-Fi`) | Standard WPA2 infrastructure STA (`PktMon` access denied non-elevated; `tshark` absent) | Even if elevated on Windows, a separate Wi-Fi STA does not receive encrypted AP-relayed unicast frames between Android `wlan0` and the Rapido R8S |
| WSL2 (`eth0`) | Hyper-V virtual NAT `/20` subnet; `tcpdump`/`tshark` absent | Traffic between `wlan0` phone and LAN robot never traverses WSL2 `eth0` |
| Android Test Phone (`RFCX90EZP3X`) | Non-root `uid=2000`; `tcpdump` absent; VPN capture unauthorized | Non-root shell cannot attach `AF_PACKET` raw sockets; on-device VPN alters routing/UID path |

---

## 3. Minimal Owner Prerequisites to Close `HIL-03` Cleanly

To upgrade `HIL-03` and formal `AC-510.2` raster-hash verification from `INCONCLUSIVE` to `PASS`:

1. **Authorized Capture Vantage Point (Choose One):**
   - **Option A (Preferred — Router / AP Shell Capture):** Owner enables temporary SSH/console read-only `tcpdump` on the Wi-Fi LAN bridge/AP interface (`br-lan` / confirmed LAN bridge seeing both Android `wlan0` and `<OWNER_CONFIRMED_ROBOT_IP>`), scoped strictly with:
     `tcpdump -i <verified_lan_bridge> -nn -s 0 -w /tmp/l05_hil03.pcap "host <PHONE_LAN_IP> and host <OWNER_CONFIRMED_ROBOT_IP> and tcp port 9999"`
   - **Option B (Managed Switch / Tap Port Mirror):** Mirror the AP/router uplink port into a passive capture NIC running `dumpcap`/`tshark` filtered strictly to phone IP + robot IP + TCP port `9999`.

2. **Clock Synchronization for `<= 1,000 ms` Teardown Measurement:**
   - Synchronize capture host clock via NTP and capture exact millisecond timestamps around ADB UI actions (`date -u +%s.%3N` before/after `Connect Live` and `Stop Live` / `Home` / `Rotation` / `Back`).

3. **Execution & Offline Verification Pipeline:**
   - Start capture *before* tapping manual consent + `Connect Live`.
   - Confirm active robot HOSLAM streaming (`>= 2` distinct MAP frames within `30 s`, total session `<= 180 s`), tap `Stop Live`, wait `>= 5 s` after teardown to observe TCP `FIN`/`ACK`/`RST` timing, and stop capture cleanly.
   - Store the raw PCAP strictly locally in private evidence storage (`l05_evidence/raw_private/`, NEVER in Git).
   - Run bidirectional TCP stream reassembly offline to independently verify:
     1. Client-to-server payload length **`== 0` bytes** across entire connection lifetime (`SYN` -> `FIN`/`RST`).
     2. Server-to-client payload **`> 0` bytes** passing `docs/rapido_spec_pack/tools/verify_capture.py`.
     3. **`>= 2` unique SHA-256 map raster digests** decoded directly from server-to-client `hoslmap\0` frames.
     4. Single TCP connection (no unintended reconnects) and `FIN`/`RST` emission within `<= 1,000 ms` of teardown trigger (explicitly noting ADB action dispatch offset).

# Stage L05-R3 — Capture Plan Review (Phase B)

- **Stage / Gate:** `L05-R3` (`LOC-001` rev `1.3.0`, Task 7) — Phase B Capture Plan Review
- **Status:** **`NOT_APPLICABLE_AWAITING_PROVISIONING`**
- **Timestamp (UTC):** `2026-11-29T11:51:36Z`
- **Prerequisite Reference:** [L05_R3_NETWORK_CAPTURE_FEASIBILITY.md](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_R3_NETWORK_CAPTURE_FEASIBILITY.md)

---

## 1. Gate Status Explanation

Per the L05-R3 execution gate:
- Phase A verified that **zero suitable bidirectional capture points** are currently provisioned or authorized across Windows host (`Wi-Fi` STA non-elevated, peer WPA2 unicast invisible), WSL2 (`eth0` isolated NAT), Android `RFCX90EZP3X` (non-root `uid=2000`, `NO_TCPDUMP`), or LAN router/AP/switch mirror (`unprovisioned`).
- Consequently, **zero live Android packet captures were configured or run**, and Phase B cannot approve a concrete live capture plan until the human hardware owner provisions a capture path and authorizes `L05-R4`.

---

## 2. Mandatory Pre-Execution Plan Checklist for Future Provisioned Capture (`L05-R4`)

Before launching the single captured Android live session in `L05-R4`, the execution owner and independent verifier must positively verify and sign off all six items below:

| Item | Requirement | Verification Criteria Before `Connect Live` |
| :---: | :--- | :--- |
| **1** | **True Bidirectional Vantage Point** | Capture interface observes both `SM-S911B -> robot:9999` (`C->S`) and `robot:9999 -> SM-S911B` (`S->C`) Ethernet/IP/TCP segments, proven beforehand via a TCP handshake control test or bidirectional packet counter check. |
| **2** | **Strict Filter Scoping & Minimal Capture Footprint** | Capture filter is narrowed strictly to `host <PHONE_LAN_IP> and host <OWNER_CONFIRMED_ROBOT_IP> and tcp port 9999` (plus optional ARP/SYN correlation on the target hosts only). Unrelated LAN hosts and ports are excluded. |
| **3** | **Full Snaplen & Lossless Ring Accounting** | Full frame snaplen (`-s 0` / unlimited) with zero kernel/pcap dropped-packet counters (`drop_count == 0`). Truncated headers invalidate HOSLAM checksum verification (`fail-closed`). |
| **4** | **Topology Preservation vs Explicit Caveat** | If the capture preserves the standard home AP L2/L3 path (router/AP capture or switch SPAN/TAP), note `TOPOLOGY_PRESERVED`. If a bridge/hotspot/secondary capture AP is used instead, require **written PO topology-change authorization** and record a mandatory caveat in the acceptance report. |
| **5** | **Monotonic Clock Correlation for `<= 1,000 ms` Teardown** | Synchronize host capture clock reference (`UTC` / monotonic offset) against the ADB `Stop Live` button press window (`t0`) so wire `FIN` / `RST` latency can be distinguished from ADB/UI poll latency and remote robot `ACK` delay. |
| **6** | **Private Raw Capture Handling & Zero Git Exposure** | Raw `.pcap`/`.pcapng` files remain exclusively under private brain `l05_evidence/raw_private/` (never inside `/home/quan/workspace/project/weback-android`), are hashed into the manifest, and are excluded from sanitized reports. |

# L05-D1 Phase A — Historical Positive-Control Audit

## 1. Purpose

Reconstruct strictly verified facts regarding the historical native Windows HOSLAM stream capture (`E-002`), the reported historical WSL failure (`U02`), and missing primary artifacts (`E-003`, `E-004`, original Windows capture client), while explicitly marking all unrecorded historical parameters `UNKNOWN`.

---

## 2. Verified Present Artifacts

| Artifact ID | Location | Verified Size | Verified SHA-256 | Tool Verification Result | Privacy Handling |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `E-002` (Private capture) | `/mnt/c/Users/ACER/rapido-research/hoslmap_20261127_075438.bin` | `4,602,152` bytes (mtime `Nov 27 00:58`) | `f31a89d74346ec7f9d5e74970d454cd69c3a66759dff907d6150cfaeeb41358a` | `docs/rapido_spec_pack/tools/verify_capture.py` exited `0`: `PASS — offline wire layout only; not hardware acceptance` | Raw binary kept private on host; raw pixel payload never read or copied |
| `rapido_r8s_specification_pack.zip` | `/mnt/c/Users/ACER/Downloads/rapido_r8s_specification_pack.zip` | 25 zip entries (docs, synthetic fixtures, `verify_capture.py`) | Matches repo `docs/rapido_spec_pack/` structure (verified 25 entries via `zipfile.ZipFile`) | Listed entries only; contains no live captures or TCP client scripts | Sanitized spec pack |

### Verified `E-002` Wire Summary (`verify_capture.py` output)

- Total size: `4,602,152` bytes
- Total frames: `230`
  - `map` (`hoslmap\0`): `77`
  - `aux` (`hoslcac\0`): `77`
  - `trajectory` (`hosltraj`): `76`
- Map dimensions:
  - `278x213`: `28` frames (row/frame alignment trailing zero-padding `2` bytes)
  - `278x214`: `49` frames (trailing zero-padding `0` bytes)
- Unique map rasters: `73`
- Checksum invariant verified across all 230 frames: `sum(frame[:-4]) & 0xffffffff == uint32_le(frame[-4:])`

### Cross-Reference to Canonical Spec Records

- `specs/changes/LOC-001/hoslam-evidence-and-unknowns.md` records `E-002` with exact byte count `4,602,152`, `230` frames (`77` map / `77` aux / `76` trajectory), `28` x `278x213` and `49` x `278x214`, `73` unique rasters, matching the disk file on the Windows host.
- `docs/engineering/L01_BASELINE_RECONCILIATION_REPORT.md` recorded `E-002` as `NOT_RUN` during Stage L01/L01F because the private capture had not been provided to the workspace during software-only L01; it is now verified locally during `L05-D1`.
- `LOC-001` Unknown `U02` documents both stream stability/cadence across robot operating states and the historical discrepancy where native Windows reception succeeded while WSL reception failed.

---

## 3. Absent Historical Artifacts (Verified Missing from Scanned Paths)

Exhaustive search across the workspace (`/home/quan/workspace/project/weback-android`), `/home/quan/workspace/project/weback/`, `/home/quan` (depth 2), Windows `/mnt/c/Users/ACER/{Desktop,Documents,Downloads,rapido-research}`, and all 25 entries inside `rapido_r8s_specification_pack.zip` confirmed the following historical files are **ABSENT** on this host:

| Artifact | Spec Reference | Search Result |
| :--- | :--- | :--- |
| `robot_2.pcap` | `E-003` (`5a4fbda8...`) | **ABSENT** |
| `rapido_hoslmap_decode.py` | `E-004` (`b6073016...`) | **ABSENT** |
| Historical native Windows TCP receive script/executable | Reported in pre-project research | **ABSENT** (Note: native Windows Python is also not installed on this host — `py.exe` reports no installed Pythons) |
| Historical WSL failed connection log / packet capture | Reported in `U02` / research dossier | **ABSENT** |

---

## 4. Unrecorded Historical Conditions Explicitly Marked `UNKNOWN`

Because `E-003`, `E-004`, the original Windows capture script, and any WSL error log are absent and no timing/state metadata is embedded inside the raw `E-002` byte stream, the following historical conditions are **UNKNOWN** and MUST NOT be assumed:

1. **Robot Operational State during `E-002`:** Whether the Rapido R8S was actively cleaning/mapping, paused, returning to dock, or docked/idle/standby when `hoslmap_20261127_075438.bin` was captured is **UNKNOWN**.
2. **Official Companion App / Cloud Interaction:** Whether the official mobile app or WeBack cloud session triggered or co-existed with the `:9999` capture on `2026-11-27` is **UNKNOWN**.
3. **Timing & Throughput Profile:** Total capture duration, time-to-first-byte (`TTFB`), time-to-first-MAP, and frame cadence in seconds/Hz during `E-002` are **UNKNOWN**.
4. **Historical Windows Client Implementation:** Which runtime/tool captured `E-002` (PowerShell `.NET`, removed Python install, `ncat`, custom binary) and its exact socket options (`SO_RCVBUF`, `TCP_NODELAY`, IPv4 literal, timeouts) are **UNKNOWN**.
5. **Exact Mechanism of Historical WSL Failure:** Whether historical WSL failed at TCP connect (due to WSL2 virtual NAT interface `<WSL_ETH0_SUBNET_REDACTED>/20` / Hyper-V firewall / LAN asymmetry) or connected and read `0` bytes is **UNKNOWN**. (Phase B inspection in `L05-D1` confirms WSL2 currently uses virtual NAT `eth0` on `<WSL_ETH0_SUBNET_REDACTED>/20`, MTU `1280`, not bridged directly onto the home Wi-Fi `/24` LAN.)
6. **TCP-Level Handshake & Keepalive Behavior:** Without `robot_2.pcap` (`E-003`), packet-level details (SYN/ACK MSS, window scaling, TCP keepalives, FIN/RST cause at stream end) are **UNKNOWN**.

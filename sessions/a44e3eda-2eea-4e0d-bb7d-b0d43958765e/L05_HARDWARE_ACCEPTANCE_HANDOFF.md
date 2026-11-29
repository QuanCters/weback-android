# Stage L05 Hardware-in-the-Loop (HIL) Acceptance Handoff (`LOC-001`, Task 7 / `REQ-LOCAL-510`)

> **Status:** **`NOT_RUN` / `BLOCKED / PENDING_APPROVAL`** (strictly read-only handoff prepared under L04B boundaries; zero ADB, device, physical LAN, or robot actions executed).
>
> **Prerequisite Gate:** Requires human Product Owner & Lead Maintainer **G6 merge** of Draft PR `#23` (`4d0c8205e625d670bc933013d65a2993ecdbc8d6`) into `main`, followed by explicit human L05 hardware acceptance authorization per `specs/changes/LOC-001/validation.md` (`TEST-LOCAL-511`).

---

## 1. Exact Candidate Build Artifacts Available Locally

Built cleanly from committed L04B candidate `4d0c8205e625d670bc933013d65a2993ecdbc8d6` (tree `979049872a53787d21bc425a6d88e877e97f78c7`) inside `/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b`:

| Artifact Role | Variant / Policy Mode | Application ID | Local Path | Size (bytes) | Local SHA-256 Digest |
| :--- | :--- | :--- | :--- | ---: | :--- |
| **Live LAN Local Build (L05 Target)** | `local` (`apk_validator.py --connectivity-policy local` PASS) | `com.weback.robot.local` | `/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/build/outputs/apk/local/app-local.apk` | `25,157,741` | `dacb2659d8661d779d214d37c3c437a6aed9f73dbeb28584351f64bbf3882226` |
| **Offline Simulator Regression Control** | `debug` / `offline` (`apk_validator.py --connectivity-policy offline` PASS) | `com.weback.robot` | `/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/build/outputs/apk/debug/app-debug.apk` | `26,009,767` | `8fbed24020526381ef47382c7761841fa4297098201514b2d6f5e042f8c8bcde` |
| **Cloud Pilot Isolation Control** | `pilot` (`apk_validator.py --connectivity-policy pilot` PASS) | `com.weback.robot.pilot` | `/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/build/outputs/apk/pilot/app-pilot.apk` | `26,009,827` | `4430e2ae45694f93bbcfca8d8eace34720fb3ec111ef7e2b1dfc4dafe11cf2f2` |

*(Note: After L04B G6 squash merge into `main`, L05 should re-build from the merged `main` commit or explicitly authorize installing the exact G6-merged `app-local.apk` & `app-debug.apk` artifacts.)*

---

## 2. Explicit `NOT_RUN` & Safety Boundary Disclosure During L04B

- **Physical Device / Emulator / ADB:** **NOT RUN** (zero `adb` commands executed).
- **Physical Robot Contact / Live Wi-Fi / LAN Discovery:** **NOT RUN** (zero outbound packets, zero subnet scanning, zero physical robot pairing).
- **`TEST-LOCAL-511` Hardware Acceptance Status:** **`BLOCKED / PENDING_APPROVAL`** (fail-closed per `specs/changes/LOC-001/validation.md`).

---

## 3. Authorized Human L05 Execution Checklist (Post-G6 Merge)

Once L04B PR `#23` is merged at G6 and the human Product Owner / Lead Maintainer explicitly authorizes physical HIL execution on an isolated, owner-controlled Android test phone and robot LAN AP:

1. **`HIL-01` — Variant Separation & Offline Control Check (`com.weback.robot` vs `com.weback.robot.local`):**
   - Install `app-debug.apk` (`com.weback.robot`) and `app-local.apk` (`com.weback.robot.local`) side-by-side on the authorized test phone (distinct application IDs).
   - Confirm `com.weback.robot` remains strictly offline (`SYNTHETIC_REPLAY` only, zero `Live LAN` target UI, zero `INTERNET` permission).
2. **`HIL-02` — Fail-Closed Target Policy & No-Auto-Connect on Launch (`com.weback.robot.local`):**
   - Open Local Map screen in `com.weback.robot.local`; verify it opens in `IDLE` (`SYNTHETIC_REPLAY`) with zero automatic socket connections, displays explicit warning/isolation notice, rejects non-RFC1918 / `.0` / `.255` / hostnames / wrong ports, and requires explicit per-session checkbox confirmation before enabling Live Connect.
3. **`HIL-03` — Isolated Live LAN HOSLAM Streaming & Receive-Only Contract (`TCP :9999`):**
   - Connect phone to the owner's isolated robot Wi-Fi LAN, enter the exact literal RFC-1918 robot IPv4 (`192.168.x.x` or `10.x.x.x`), confirm consent, tap Live Connect, and observe live decoded HOSLAM map rendering on port `9999` (`WaitingForMap -> Streaming`).
   - Capture LAN packet trace on the owner network and verify **0 application-layer outbound payload bytes** from phone -> robot (receive-only TCP read telemetry only; zero clean/dock/motion/control frames).
4. **`HIL-04` — Real-Device Teardown & Consent Reset (Stop / Background / Rotation / Screen Exit):**
   - Verify tapping `Stop Live`, navigating back (`BackHandler`), rotating configuration (`CONFIG_CHANGE_RECONNECT_REQUIRED`), and backgrounding (`ON_STOP` / `BACKGROUNDED`) each tear down the live TCP socket promptly (`<= 1,000 ms`), clear any rendered household raster snapshot from UI/repository state, and reset `isTargetConfirmed = false` (requiring fresh explicit confirmation before reconnect).
5. **`HIL-05` — Privacy, Diagnostic Redaction & Zero Household Map Disk Persistence:**
   - Capture/inspect `adb logcat` and the in-app sanitized diagnostic viewer + app sandbox data directory; confirm **0** raw literal IPv4 addresses, **0** ports, **0** Wi-Fi SSIDs, **0** auth tokens/secrets, and **0** persisted household map images/raw byte dumps on disk.
6. **`HIL-06` — Evidence Sign-Off & Git Hygiene Check:**
   - Ensure zero captured robot frames, IPv4s, SSIDs, or device logs containing private data are committed to Git; record sanitized HIL pass/fail summary separately for human L05 sign-off.

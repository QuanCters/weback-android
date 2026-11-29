# Stage L05 Hardware-in-the-Loop (HIL) Acceptance Handoff — Refreshed for `L04B-R2` (`0eef66be`)

> **Status:** **`NOT_RUN` / `BLOCKED / PENDING_APPROVAL`** (strictly read-only handoff prepared under L04B-R2 boundaries; zero ADB, device, physical LAN, or robot actions executed).
>
> **Prerequisite Gate:** Requires human Product Owner & Lead Maintainer **G6 merge** of Draft PR `#23` (`0eef66be8545064279766e0cef7642c44f698a9b`) into `main`, followed by explicit human L05 hardware acceptance authorization per `specs/changes/LOC-001/validation.md` (`TEST-LOCAL-523` / `AC-510.2`). *(Original pre-R2 handoff `L05_HARDWARE_ACCEPTANCE_HANDOFF.md` preserved untouched.)*

---

## 1. Refreshed Candidate Build Artifacts Available Locally (`0eef66be`)

Built cleanly from committed L04B-R2 candidate `0eef66be8545064279766e0cef7642c44f698a9b` (tree `cb7dbf916d2cb759f5f39b977852264ae6489d9b`) inside `/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b`:

| Artifact Role | Variant / Policy Mode | Application ID | Local Path | Size (bytes) | Local SHA-256 Digest (`0eef66be`) |
| :--- | :--- | :--- | :--- | ---: | :--- |
| **Live LAN Local Build (L05 Target)** | `local` (`apk_validator.py --connectivity-policy local` PASS) | `com.weback.robot.local` | `/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/build/outputs/apk/local/app-local.apk` | `25,157,705` | `f490a36451650d1f1cd2812cfb0336d7619eb60b6b274f6e940785c84096e0c9` |
| **Offline Simulator Regression Control** | `debug` / `offline` (`apk_validator.py --connectivity-policy offline` PASS) | `com.weback.robot` | `/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/build/outputs/apk/debug/app-debug.apk` | `26,009,731` | `6e59e63a97507e2a71d1c7c199ba5fe933d570bd54e26898c07fe94218ab93c5` |
| **Cloud Pilot Isolation Control** | `pilot` (`apk_validator.py --connectivity-policy pilot` PASS) | `com.weback.robot.pilot` | `/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/build/outputs/apk/pilot/app-pilot.apk` | `26,009,787` | `f0c7b9f954a59250201e59a9cbaa7380123cab8de1b88150ad98df50c9b621dc` |
| **Unsigned Release Artifact** | `release` (built & DEX-verified) | `com.weback.robot` | `/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/build/outputs/apk/release/app-release-unsigned.apk` | `20,028,598` | `5d79d56fbcafaeca2a1cc1cb65491e1d658301045a6138c6fb6ebe699bc5aa7f` |

*(Remote CI Run `46176357568-1` independently validated the corresponding CI-built APKs with zero `LOCAL_LIVE_DEX_RULES` leaks and zero `*Kt` facades.)*

---

## 2. Explicit `NOT_RUN` Disclosure & Authorized Human L05 Checklist (`TEST-LOCAL-523` / `HIL-01`..`HIL-05`, plus separate `L06` `HIL-06`)

- **Physical Device / Emulator / ADB / LAN Discovery / Robot Contact:** **NOT RUN** during L04B and L04B-R2 (`TEST-LOCAL-523` `AC-510.2` / `AC-510.3` remain strictly **`NOT_RUN`**).
- **Post-G6 Authorized Human Steps (`HIL-01`..`HIL-05` for L05 / Task 7; `HIL-06` requires separate L06 / Task 8 authorization):**
  1. `HIL-01`: Side-by-side target/consent & variant isolation check (`app-debug.apk` `com.weback.robot` offline control vs `app-local.apk` `com.weback.robot.local`).
  2. `HIL-02`: Launch idle/no-auto-connect, `<= 180s` live session confirmation (`>= 1` valid map; `>= 2` distinct raster hashes for live-update claim).
  3. `HIL-03`: Owner router packet trace confirming `0` outbound application bytes on TCP `9999`.
  4. `HIL-04`: Stop / background / rotation / relaunch teardown (`<= 1,000 ms`), clearing snapshot & resetting consent (`isTargetConfirmed = false`).
  5. `HIL-05`: Second session recovery + privacy verification (`adb logcat`, diagnostic viewer, sandbox dir: `0` raw IPs/ports/SSIDs/secrets, `0` persisted household map dumps, keeping private captures/IPs/SSIDs out of Git).
  6. `HIL-06` *(separate Stage L06 / Task 8 authorization only)*: Separately authorized device-only WAN isolation test (`AC-510.3`).

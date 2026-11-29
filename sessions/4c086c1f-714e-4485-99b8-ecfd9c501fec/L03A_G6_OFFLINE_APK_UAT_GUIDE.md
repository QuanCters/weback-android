# Stage L03A-G6 — Offline Debug APK Owner-UAT Handoff Guide

- **Status:** **`Physical Android UAT: NOT_RUN`** (awaiting owner execution on an authorized physical device; no ADB install, device interaction, or live robot activity performed by agent; **`Live robot interaction: NOT_AUTHORIZED`**)
- **Merged `origin/main` Commit:** `948c0b23a70a73a83bf2d8cb02e88e071618e2d4` (`PR #20` squash-merged from accepted R2 candidate `10bba30269a93d87f6a8ef38b57a734449f67c49`)
- **Verified Equivalent Git Tree:** `397db62c2a865c25390e3dd4fb6ec3901257502d`

---

## 1. Verified Offline Debug APK Artifact & Provenance

- **Absolute Path:** `/home/quan/workspace/project/weback-android/.worktrees/loc-001-l03a/app/build/outputs/apk/debug/app-debug.apk`
- **File Size:** `27,104,495` bytes
- **Full SHA-256:** `0625532012bf9467a7d8d5714dc369eb424e8d7c2cdbcb79d1e71d7664fa9fd6`
- **Application ID:** `com.weback.robot` (`minSdk = 31`, `targetSdk = 35`, `versionName = 0.1.0-alpha`)
- **Build & Verification Provenance:**
  - Built directly by local candidate run `l03a-r2-candidate-01` (`artifacts/verification/l03a-r2-candidate-01/report.json`) on exact accepted candidate `10bba30269a93d87f6a8ef38b57a734449f67c49` (whose tree `397db62c2a865c25390e3dd4fb6ec3901257502d` matches merged `origin/main` `948c0b23a70a73a83bf2d8cb02e88e071618e2d4` identically).
  - Passed `apk-validation` (`verification/checks/apk_validator.py --connectivity-policy offline`): **`INTERNET`-free manifest**, `usesCleartextTraffic = "false"`, `allowBackup = "false"`, clean DEX/native integrity, zero `ReceiveOnlyTcpSource` / `LocalLanTrustPolicy` / `LocalDiagnosticSanitizer`.
  - Contains packaged synthetic assets matching [manifest.json](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l03a/app/src/main/assets/synthetic_fixtures/manifest.json):
    - `assets/synthetic_fixtures/valid_mixed.bin`: `220` bytes, SHA-256 `631aa7fabc331da5b9245a193a4f00c0a242096e487db96dfca2707835a46fe5`
    - `assets/synthetic_fixtures/manifest.json`: `2,140` bytes, SHA-256 `a7adc22e4a639f9e6a3f5e2b0c4e97b2e39821fd47e9ae86ab7e5f73ec5bec93`

---

## 2. Exact Owner Installation, Permission Check & Launch Commands

1. **Verify exact APK SHA-256 before installing:**
   ```bash
   sha256sum /home/quan/workspace/project/weback-android/.worktrees/loc-001-l03a/app/build/outputs/apk/debug/app-debug.apk
   ```
   Expected:
   `0625532012bf9467a7d8d5714dc369eb424e8d7c2cdbcb79d1e71d7664fa9fd6`

2. **Install onto an authorized Android >= 12 phone over ADB:**
   ```bash
   adb install -r /home/quan/workspace/project/weback-android/.worktrees/loc-001-l03a/app/build/outputs/apk/debug/app-debug.apk
   ```

3. **Confirm offline `INTERNET`-free permission manifest on device:**
   ```bash
   adb shell dumpsys package com.weback.robot | grep -i permission
   ```
   Confirm `android.permission.INTERNET` is absent.

4. **Launch the application:**
   ```bash
   adb shell am start -n com.weback.robot/.MainActivity
   ```

---

## 3. Concise Offline Synthetic Replay UAT Checklist

1. **Dashboard & Explicit Navigation:**
   - Verify offline simulator UI opens (`Offline Simulator` badge visible) and existing controls (`Clean`, `Pause`, `Resume`, `Dock`) work locally without network access.
   - Tap **`Local Map Replay Viewer (Offline)`** (`btn_open_local_map`) to enter `MapScreen`.
2. **Source & State Truthfulness (`AC-505.2`, `F-L03A-R1-02`):**
   - Confirm source badge displays **`SYNTHETIC REPLAY`** and initial state displays **`IDLE`**.
   - Tap **`Play Replay`**: confirm while playing it displays **`PLAYING (SYNTHETIC REPLAY — NOT LIVE)`** (zero positive `"LIVE"` claim).
   - Tap **`Pause Replay`**: confirm state displays **`PAUSED (SYNTHETIC REPLAY)`**; tap **`Resume Replay`** to finish replay.
   - At clean EOF, confirm final state displays **`DISCONNECTED / STALE`** (`Accepted (4 map frames)`) and counters show **`Maps: 4 | Aux: 1 | Trajectory (opaque counts only): 1`**.
3. **Important Raster Expectation (`valid_mixed.bin`):**
   - The packaged synthetic fixture (`valid_mixed.bin`, unmodified) contains strictly four authored MAP frames with dimensions **`2x2`**, **`3x1`**, **`2x1`**, and **`1x1`** (grayscale pixels `00 7F 80 FF`, `FF 00 80`, `80 7F`, and `FF`).
   - Therefore, the final retained raster displayed on `MapCanvas` after EOF is an authored **`1x1` white pixel (`0xFF`)** scaled inside the viewport, **not** a realistic household floor plan.
4. **Purely Visual Gestures & Restart:**
   - Exercise `Zoom +`, `Zoom -`, `Pan +`, `Reset View`, and `Restart Replay`.
5. **Configuration-Change Continuity (`AC-505.2`):**
   - Rotate the device (or trigger activity recreation) and confirm synthetic replay state, counters, and retained snapshot remain visible cleanly.
6. **Unsupported Capabilities & Explicit Non-Fallback Return (`AC-510.1`, `AC-501.3`):**
   - Verify robot action controls (`Clean`, `Pause`, `Resume`, `Dock`, `Locate`) and telemetry/overlay/rooms/firmware rows remain disabled and visibly labeled **`UNSUPPORTED`**.
   - Tap **`Back to Simulator`** (and test system Back) to confirm clean return to `DashboardScreen`.

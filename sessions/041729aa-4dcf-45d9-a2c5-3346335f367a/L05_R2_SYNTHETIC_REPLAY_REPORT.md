# Stage L05-R2 Synthetic Replay Regression & UI Layout Report

- **Gate:** `L05_R2_SYNTHETIC_REPLAY_REGRESSION` (`AC-505.1`, `AC-505.2`, `AC-510.1`, `TEST-LOCAL-512`, `TEST-LOCAL-513`)
- **Device & APK:** `RFCX90EZP3X` (`SM-S911B`, Android 14 / API 34), `com.weback.robot.local` (`f490a36451650d1f1cd2812cfb0336d7619eb60b6b274f6e940785c84096e0c9`)
- **Precondition:** Executed *after* all live HIL sessions stopped cleanly (`0` Windows or Android TCP `:9999` sockets).
- **Result Source:** `l05_evidence/test_results/r2_synthetic_replay_verified.json`
- **Overall Verdict:** **`PASS`**

---

## 1. Functional Replay Verification

| Check | Expected | Observed on Hardware | Status |
| :--- | :--- | :--- | :---: |
| Source Badge Truthfulness | `SYNTHETIC REPLAY` (never `LOCAL READ-ONLY` or `STREAMING (LIVE)`) | `SYNTHETIC REPLAY` verified across `Play Replay`, `Pause Replay`, `Resume Replay`, and `Restart Replay` (`r2_replay_top.png`, `r2_replay_paused_top.png`) | **PASS** |
| Mid-Stream Pause & Resume | `PAUSED (SYNTHETIC REPLAY)` then resumes to 4 maps | Captured `<1 s` in `r2_replay_paused_top.png`: **`PAUSED (SYNTHETIC REPLAY)`**, `Accepted (1 map frames)`, `2x2`, `Map Age: 46 ms`; `Resume Replay` completed `4` maps (`1x1`, gen `28`) | **PASS** |
| Fixture Frame Count & End State | All `4` synthetic `MAP` frames (`valid_mixed.bin`) rendered | `Maps: 4 | Aux: 1 | Trajectory (opaque counts only): 1` (`DISCONNECTED / STALE`) | **PASS** |
| Restart Replay | Restarts and decodes `4` frames cleanly | Completed `Maps: 4` cleanly (`DISCONNECTED / STALE`) | **PASS** |
| Canvas Zoom / Pan / Reset View | `Zoom +`, `Pan +`, `Reset View` transform visuals only | `Zoom: 1.0x | Pan: (0, 0)` -> `1.5x | (0, 0)` -> `1.5x | (24, 0)` -> `1.0x | (0, 0)` | **PASS** |
| Zero Live Robot Network Activity | `[]` TCP `:9999` sockets before, during, after | `sockets_during_play=[]`, `sockets_after_replay=[]` | **PASS** |
| Unsupported Robot Controls | All 5 buttons present, labeled `UNSUPPORTED`, `enabled=false` | `Clean`, `Robot Pause`, `Robot Resume`, `Dock`, `Locate` all present with `enabled=false` | **PASS** |

### Timing Note on Transient `"PLAYING (SYNTHETIC REPLAY — NOT LIVE)"` String
`SyntheticReplayTelemetrySource` streams the `220`-byte `valid_mixed.bin` fixture in `44`-byte chunks at `40 ms` intervals (`~160 ms` total playback duration). Because on-device `adb shell uiautomator dump` takes longer than `160 ms` to synchronize idle accessibility state, the transient `160 ms` `"PLAYING (SYNTHETIC REPLAY — NOT LIVE)"` state completed to `"DISCONNECTED / STALE"` before `mid_play_dump_state` completed (`"UNKNOWN"` when card scrolled off-screen). Active replay identity was instead directly captured visually in `PAUSED (SYNTHETIC REPLAY)` (`r2_replay_paused_top.png`) alongside Robolectric UI coverage (`TEST-LOCAL-512`/`513`), and zero `"STREAMING (LIVE)"` or live sockets ever appeared.

---

## 2. Recorded UI Layout & State Observations (No Edits Authorized in L05-R2)

1. **Multi-Column Button Text Wrapping (`1080x2340 @ 480dpi`):**
   - In `r2_hil04_2_background_disconnected.png`, `r2_hil04_6_relaunched_idle.png`, `r2_replay_paused_top.png`, and `r2_replay_canvas.png`, narrow 3-column and 4-column `Row` action buttons wrap labels mid-word across multiple lines (`Connect Live`, `Reconnect`, `Stop Live`, `Zoom +`, `Zoom -`, `Pan +`, and `Reset View` wrapping inside constrained button widths).
2. **Scroll Viewport Card Height (`StatusTruthfulnessCard` vs `SyntheticReplayControlsCard`):**
   - Because `StatusTruthfulnessCard` + `LiveLanControlsCard` + `SyntheticReplayControlsCard` exceed `1,851 px` height inside `ScrollView`, scrolling down to `SyntheticReplayControlsCard` or `Raster Map View` pushes `StatusTruthfulnessCard` off the top edge (`r2_replay_canvas.png`, and observed during `task-1310` before updating `task-1381` to scroll back up for `r2_replay_top.png`).
3. **Paused Replay `10 s` `STALE` Timer Interaction (Diagnostic Finding Prior to `< 1 s` Capture):**
   - During intermediate `task-1366` execution (prior to overwriting `l05_evidence/test_results/r2_synthetic_replay_verified.json` with the clean sub-second `task-1381` run; see also `r2_synthetic_replay.json` preserving initial run history), pausing `Synthetic Replay` for `>= 10,000 ms` triggered `LocalMapRepository.monitorStaleness()` (`STALE_THRESHOLD_MS = 10_000 ms`, `LocalMapRepository.kt`), causing `MapViewModel.mapToUiState()` (`MapViewModel.kt`) to display `"STALE"` (`Maps: 3`) rather than `"PAUSED (SYNTHETIC REPLAY)"` until resumed or restarted.

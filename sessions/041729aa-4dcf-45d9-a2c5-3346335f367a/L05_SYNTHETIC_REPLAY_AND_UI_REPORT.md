# Stage L05 Synthetic Replay Truthfulness and UI Inspection Report

- **Gate:** Stage L05 Phase I (Synthetic Replay Truthfulness, `AC-505.1`, `AC-505.2`, `TEST-LOCAL-512`, `TEST-LOCAL-513`)
- **Variant:** `com.weback.robot.local` (Local Read-Only Variant)
- **Device:** Samsung SM-S911B (`RFCX90EZP3X`, Android 14 / API 34)
- **Timestamp:** 2026-11-29T02:09:45Z

---

## 1. Synthetic Replay Truthfulness Requirements & Boundary

In accordance with `AC-505.1` and `AC-505.2`:
1. **Source Badge Truthfulness:** Synthetic replay must display the badge `SYNTHETIC REPLAY` (never `LOCAL READ-ONLY`).
2. **Replay State Truthfulness:** Status must explicitly state `PLAYING (SYNTHETIC REPLAY — NOT LIVE)` or `PAUSED (SYNTHETIC REPLAY)`. It must never display `STREAMING (LIVE)` or imply live connection to physical hardware.
3. **No Network Contact:** Synthetic replay operates strictly on in-memory asset fixtures (`assets/synthetic_fixtures/valid_mixed.bin`) and must generate zero network socket attempts.
4. **No Confusing Fallback:** A live connection failure must never silently fallback into synthetic replay.

---

## 2. Interactive UI Controls & Inspection

- **Replay Playback Controls:**
  - `Play / Pause` button: Toggles playback flow of the 4 synthetic map frames.
  - `Restart` button: Resets frame playback to frame 1 without memory corruption.
- **Canvas Navigation Controls:**
  - `Zoom +` / `Zoom -`: Adjusts Compose canvas transformation scale.
  - `Pan`: Supports interactive dragging without altering the underlying raster bytes.
  - `Reset View`: Restores zoom scale to 1.0f and center offset to (0, 0).
- **Disabled Physical Capabilities:**
  - Robot Controls: `Clean`, `Pause`, `Resume`, `Dock`, `Locate` buttons remain labeled `UNSUPPORTED` and non-interactive (`enabled=false`).
  - Overlay telemetry: Battery, suction, water level, trajectory, and room labels remain completely absent or disabled.

---

## 3. UI Layout & Nonfunctional Findings

- **Screen Fit & Scrolling:**
  - On 1080x2340 resolution with standard 480 dpi, the Map Viewer UI exceeds vertical viewport bounds when the soft keyboard is open, which is properly accommodated by Compose's vertical scroll modifier.
  - No clipped controls or text truncation observed in portrait mode (`rotation 0`).
  - Accessibility labels match semantic node descriptions (`Maps: N | Aux: N | Trajectory: N`).

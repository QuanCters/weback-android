# Stage L03A Design & TDD Implementation Plan

## 1. Scope & Allowed Paths Verification
Strictly constrained to:
1. `app/src/main/assets/synthetic_fixtures/` (`valid_mixed.bin` + `manifest.json` ONLY; byte-identical to `app/src/test/resources/hoslam/{valid_mixed.bin,manifest.json}`)
2. `app/src/main/java/com/weback/robot/protocol/local/` (`LocalTelemetryStreamSource.kt`, `SyntheticReplayTelemetrySource.kt`)
3. `app/src/main/java/com/weback/robot/app/local/` (`LocalMapModels.kt`, `LocalDiagnosticLogger.kt`, `LocalMapRepository.kt`)
4. `app/src/main/java/com/weback/robot/ui/map/` (`MapViewModel.kt`, `MapScreen.kt`, `MapCanvas.kt`)
5. `app/src/main/java/com/weback/robot/core/AppContainer.kt`
6. `app/src/main/java/com/weback/robot/MainActivity.kt`
7. `app/src/main/java/com/weback/robot/ui/screens/DashboardScreen.kt`
8. `app/src/main/res/values/strings.xml`
9. `app/src/test/java/com/weback/robot/app/local/` (`SyntheticReplayTelemetrySourceTest.kt`, `LocalDiagnosticLoggerTest.kt`, `LocalMapRepositoryTest.kt`)
10. `app/src/test/java/com/weback/robot/ui/map/` (`LocalReplayViewerTest.kt`, `LocalMapTruthfulnessUiTest.kt`)
11. `specs/changes/LOC-001/traceability.json` (L03A ACs `AC-501.3`, `AC-505.1`, `AC-505.2`, `AC-510.1` ONLY)

## 2. Vertical Slices & Independent Oracles
- **Slice A — Synthetic Assets & `LocalTelemetryStreamSource` / `SyntheticReplayTelemetrySource`:**
  - Verify `valid_mixed.bin` SHA-256 (`631aa7fabc331da5b9245a193a4f00c0a242096e487db96dfca2707835a46fe5`) and `manifest.json` SHA-256 (`a7adc22e4a639f9e6a3f5e2b0c4e97b2e39821fd47e9ae86ab7e5f73ec5bec93`).
  - `LocalTelemetryStreamSource` exposes read-only `sourceKind` and `openStream(): Flow<LocalTelemetryEvent>` (`Connected`, `BytesChunk`, `EndOfStream`, `StreamFailure(LocalStreamFailureCode)`) with zero outbound write/command methods (`AC-507.1`).
  - `SyntheticReplayTelemetrySource` verifies SHA-256 or loads exact `valid_mixed.bin` from `AssetManager` (with injectable byte loader for pure-JVM unit testing), supports deterministic `pause()`, `resume()`, `restart()`, emits fixed-size defensive chunks (`bytes.copyOf()`), and closes/cancels cleanly.

- **Slice B — `LocalMapRepository` & `LocalDiagnosticLogger` / `LocalDiagnosticEvent`:**
  - `LocalMapConnectionState` matches `design.md` §3.1: `IDLE`, `CONNECTING`, `WAITING_FOR_MAP`, `STREAMING`, `STALE`, `DISCONNECTED`, `ERROR`.
  - `LocalMapTerminalReason` covers `NONE`, `USER_STOPPED`, `EOF_BEFORE_FIRST_MAP`, `REMOTE_EOF`, `SESSION_LIMIT_REACHED`, `BACKGROUNDED`, `CONFIG_CHANGE_RECONNECT_REQUIRED`, `CODEC_ERROR`, `STREAM_IO_ERROR`, `FIRST_MAP_TIMEOUT`, `IN_FRAME_TIMEOUT`, `ASSET_LOAD_FAILED`.
  - `LocalMapRepository` owns session `HoslamStreamFramer` + `HoslamFrameDecoder` under `stateMutex` + `activeGenerationId` fencing, enforces monotonic `elapsedMs()`, handles `ValidMap` vs `Aux` vs `Trajectory` vs `PartialBytes` vs `EndOfStream`:
    - Zero-map clean `EndOfStream` transitions to `DISCONNECTED(EOF_BEFORE_FIRST_MAP)` with `snapshot = null` and `mapAccepted = false` (**rejects map-view acceptance**).
    - `HoslamFrame.Map` updates `currentSnapshot`, increments `mapCount`, sets `lastValidMapElapsedMs = nowMs`, resets `stale` timer (`10_000L`), clears `inFrame` timer.
    - `HoslamFrame.Aux` and `HoslamFrame.Trajectory` increment raw `auxCount` / `trajectoryCount` ONLY — **MUST NOT reset `lastValidMapElapsedMs` or stale timer (kills Mutant `M11b`)** and emit zero pose/heading/float coordinates.
    - `Play` / `Pause` / `Restart` replay actions delegate safely for `SYNTHETIC_REPLAY` source without touching `SimulatorRobotTransport` or cloud pilot gateways (`0` fallback calls).
    - `LocalDiagnosticEvent` + `LocalDiagnosticLogger` enforce closed-enum fields, bounded integers/longs only (zero raw/formatted IPs, SSIDs, `Throwable`, exception messages, JWTs, binary payloads, or pixel buffers), `<= 200` ring entries, and `<= 512` chars/entry.

- **Slice C — `MapViewModel`, `MapScreen`, `MapCanvas`, & Explicit Navigation:**
  - `MapCanvas` caches strictly `1` `ImageBitmap` keyed by `RasterSnapshot.frameGeneration` (decoded as immutable ARGB grayscale `(v, v, v, 255)` with zero ZLIB/coordinate overlays), supports purely visual pan (`offsetX`, `offsetY`), zoom (`scale` bounded), and `Reset View` (`1f`, `0f`, `0f`), plus optional test/semantic tags.
  - `MapViewModel` preserves `LocalMapRepository` replay state across `ActivityScenario.recreate()` (application-scoped repository + ViewModel factory; no disconnect on `SYNTHETIC_REPLAY` config change).
  - `MapScreen` truthfully displays source badge (`SYNTHETIC REPLAY` vs `SIMULATOR` vs `LOCAL READ-ONLY`), connection/staleness state (`IDLE`, `CONNECTING`, `WAITING_FOR_MAP`, `STREAMING`, `STALE`, `DISCONNECTED`, `ERROR`, plus `DISCONNECTED / STALE`, `ERROR / STALE`, `PAUSED (SYNTHETIC REPLAY)`), monotonic receive age, `mapCount` / `auxCount` / `trajectoryCount` raw counts only, accessible semantic `contentDescription` for nonvisual states, Play/Pause/Restart controls, explicit `Back to Simulator` action, and visible `UNSUPPORTED` badges/cards covering `LF-010`..`LF-013` & `LF-015` (Clean/Pause/Resume/Dock/locate, battery/suction/water/fault telemetry, trajectory/pose/heading overlays, rooms/zones/schedules/settings, Zigma Free/firmware).
  - `AppContainer.kt` wires `localMapRepository` cleanly alongside existing simulator/pilot singletons and closes it in `close()`; `DashboardScreen.kt` adds explicit optional `onOpenLocalMap` button preserving all 217 existing unit tests and existing mock/live pilot UI workflows.

## 3. Mutant M11b Isolated Temp-Workspace Proof
- Copy committed candidate into `tempfile.TemporaryDirectory()`, apply single-fault patch in `LocalMapRepository.kt` causing `HoslamFrame.Aux` / `HoslamFrame.Trajectory` to reset freshness (`lastValidMapElapsedMs = nowMs` or clear `Stale`), run `./gradlew testDebugUnitTest --tests "com.weback.robot.app.local.LocalMapRepositoryTest" --no-daemon`, assert exit code != 0 (killed by behavioral assertions), and delete temp workspace.

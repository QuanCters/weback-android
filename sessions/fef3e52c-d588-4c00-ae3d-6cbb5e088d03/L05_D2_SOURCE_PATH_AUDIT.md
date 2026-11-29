# L05-D2 Focused Source Audit — Post-MAP Live Session Termination Paths

- **Repository / Worktree:** [`weback-android/.worktrees/loc-001-l04b`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b)
- **Baseline:** Canonical `main` `68d2aea811b554a3a9dff4f9b02fe88394fd4c80` (tree `cb7dbf916d2cb759f5f39b977852264ae6489d9b`; clean L04B commit `0eef66be8545064279766e0cef7642c44f698a9b`)
- **Audited Source Files (`0` modifications):**
  - [`ReceiveOnlyTcpSource.kt`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/local/java/com/weback/robot/protocol/local/ReceiveOnlyTcpSource.kt)
  - [`LocalDiagnosticSanitizer.kt`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/local/java/com/weback/robot/security/LocalDiagnosticSanitizer.kt)
  - [`LocalMapRepository.kt`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt)
  - [`MapViewModel.kt`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/ui/map/MapViewModel.kt)
  - [`HoslamStreamFramer.kt`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/protocol/local/codec/HoslamStreamFramer.kt)
  - [`HoslamFrameDecoder.kt`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFrameDecoder.kt)
  - Lifecycle caller check: [`MainActivity.kt`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/MainActivity.kt) and diagnostic logger [`LocalDiagnosticLogger.kt`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/app/local/LocalDiagnosticLogger.kt)

---

## 1. Executive Conclusion

**No inspected production code path can unexpectedly close an active `LIVE_LAN_READ_ONLY` session ~3–5 seconds after a valid `hoslmap\0` frame is accepted and rendered unless triggered by an external transport closure, transport I/O error, codec rejection on a subsequent frame, Activity background/configuration lifecycle event, or explicit user stop action.**

---

## 2. Verification of Configured Deadlines & Cancellation Logic

| Deadline | Constant (`LocalMapRepository.kt`) | Armed At | Disarmed / Effect | Can It Close Session 3–5s Post-MAP? |
| :--- | :--- | :--- | :--- | :---: |
| **Connect** | `CONNECT_TIMEOUT_MS = 5_000` (and `connectTimeoutMs = 5_000` passed to `rawSocket.connect(endpoint.toSocketAddress(), connectTimeoutMs)` at [`ReceiveOnlyTcpSource.kt:122`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/local/java/com/weback/robot/protocol/local/ReceiveOnlyTcpSource.kt#L122)) | Session connect start | Cancelled immediately on `Connected` (`connectTimeoutJob.cancel()` and `connectDeadlineStartedElapsedMs = null` at [`LocalMapRepository.kt:378-405`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt#L378-L405)); `soTimeout` is never set on the connected `Socket`. | **NO** |
| **First MAP** | `FIRST_MAP_TIMEOUT_MS = 30_000` | On `Connected` -> `WAITING_FOR_MAP` (`378-405`) | Cancelled immediately on first accepted `HoslamFrame.Map` (`firstMapJob` cancelled at [`LocalMapRepository.kt:468-503`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt#L468-L503)). | **NO** |
| **Stale** | `STALE_THRESHOLD_MS = 10_000L` | On first/each accepted `HoslamFrame.Map` (`lastValidMapElapsedMs = nowMs`, launches `staleJob`) | Transitions `ConnectionState` to `STALE` after `10 s` without a new `MAP` ([`LocalMapRepository.kt:741-781`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt#L741-L781)), **keeping the TCP socket open**. | **NO** *(non-closing & 10s)* |
| **In-Frame** | `IN_FRAME_TIMEOUT_MS = 15_000` | When `partialFrameStartedElapsedMs` tracks incomplete header/body bytes across chunks ([`LocalMapRepository.kt:542-560`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt#L542-L560)) | Cleared and `inFrameJob` cancelled on every completed frame ([`LocalMapRepository.kt:464-466`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt#L464-L466)); otherwise fires at `15 s` -> `ERROR (IN_FRAME_TIMEOUT)` ([`LocalMapRepository.kt:668-691`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt#L668-L691)). | **NO** *(requires 15s stalled partial frame)* |
| **Session Cap** | `SESSION_CAP_MS = 180_000L` | On `Connected` (`sessionCapJob`, [`LocalMapRepository.kt:378-405`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt#L378-L405)) | Closes session at `180 s` -> `DISCONNECTED (SESSION_LIMIT_REACHED)` ([`LocalMapRepository.kt:880-907`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt#L880-L907)). | **NO** *(180s)* |

### Specific Answer on the `5 s` Connect Timeout
- `ReceiveOnlyTcpSource.kt` passes `connectTimeoutMs` (`5_000`) **solely** to `rawSocket.connect(endpoint.toSocketAddress(), connectTimeoutMs)` at [`ReceiveOnlyTcpSource.kt:122`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/local/java/com/weback/robot/protocol/local/ReceiveOnlyTcpSource.kt#L122). It does **not** set `Socket.soTimeout`, so `input.read(buffer)` in [`ReceiveOnlyTcpSource.kt:145-156`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/local/java/com/weback/robot/protocol/local/ReceiveOnlyTcpSource.kt#L145-L156) blocks without any `5 s` socket read timeout.
- Simultaneously, `LocalMapRepository.kt` cancels `connectTimeoutJob` and sets `connectDeadlineStartedElapsedMs = null` when handling `LocalTelemetryEvent.Connected` ([`LocalMapRepository.kt:378-405`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt#L378-L405)). Once a valid `MAP` frame arrives, neither the `5 s` connect deadline nor the `30 s` first-MAP deadline can trigger.

---

## 3. Exhaustive Audit of Every Post-MAP Closure Path

### Path 1 — TCP `EOF` / Clean Peer FIN (`REMOTE_EOF` vs `TRUNCATED_FRAME`)
- **Origin:** `input.read(buffer)` returns `-1` -> reader loop in [`ReceiveOnlyTcpSource.kt:145-156`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/local/java/com/weback/robot/protocol/local/ReceiveOnlyTcpSource.kt#L145-L156) emits `LocalTelemetryEvent.EndOfStream` (when `isActive && !session.isClosed()`) and breaks out of the loop, triggering `closeSession(...)` and channel `close()`.
- **Repository handling (`LocalMapRepository.kt:562-603`, `handleEndOfStreamLocked`):**
  1. Calls `activeFramer.finish()` ([`HoslamStreamFramer.kt`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/protocol/local/codec/HoslamStreamFramer.kt)):
     - If `activeFrameBuffer != null || bufferedHeaderBytes > 0`, `finish()` returns a `TruncatedFrame` codec failure -> routed to `transitionToCodecErrorLocked` (`ConnectionState.ERROR`, `CODEC_ERROR`, `codecErrorCode = TRUNCATED_FRAME`, UI displays `"ERROR / STALE (TRUNCATED_FRAME)"` because snapshot is retained per [`MapViewModel.kt:225-266`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/ui/map/MapViewModel.kt#L225-L266)).
     - Otherwise (EOF on clean frame boundary with `hasAcceptedMap == true`), transitions to `ConnectionState.DISCONNECTED` with `terminalReason = REMOTE_EOF` (UI retains last raster and displays `"DISCONNECTED / STALE"`, with `Stop Live` disabled).
- **Assessment:** Cannot fire unless the OS TCP stack receives `FIN` / `EOF` on the socket from the robot or an intervening peer/reset path.

### Path 2 — Socket `IOException` (`STREAM_IO_ERROR`)
- **Origin:** `input.read(buffer)` throws `Throwable` (e.g., `ECONNRESET`, `ETIMEDOUT`, `SocketException`, interface drop) -> [`ReceiveOnlyTcpSource.kt:159-166`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/local/java/com/weback/robot/protocol/local/ReceiveOnlyTcpSource.kt#L159-L166) catches `Throwable`, maps via `sanitizer.classifyFailure(t)` in [`LocalDiagnosticSanitizer.kt`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/local/java/com/weback/robot/security/LocalDiagnosticSanitizer.kt) (`SocketTimeoutException -> CONNECT_TIMEOUT`, else `IO_FAILURE`), and sends `StreamFailure(...)`.
- **Repository handling (`LocalMapRepository.kt:605-636`, `handleStreamFailureLocked`):** Transitions to `ConnectionState.ERROR` (`STREAM_IO_ERROR` for `IO_FAILURE`, UI displays `"ERROR / STALE (STREAM_IO_ERROR)"`, retains raster, disables `Stop Live`).
- **Assessment:** Driven strictly by real kernel/socket failure (`RST`, network drop, abort), never by local timer logic.

### Path 3 — Envelope or Frame Decoder Rejection on Subsequent `MAP`, `AUX`, or `TRAJ` (`CODEC_ERROR`)
- **Framer checks ([`HoslamStreamFramer.kt`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/protocol/local/codec/HoslamStreamFramer.kt)):**
  - `12`-byte header: 8-byte magic must be `{hoslmap\0, hoslcac\0, hosltraj}`, u32 LE total length in `16..2_097_152`, and trailing 4-byte u32 LE additive checksum over frame bytes `[0 until totalLength - 4)`.
- **Decoder checks ([`HoslamFrameDecoder.kt:59-177`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFrameDecoder.kt#L59-L177)):**
  - `MAP`: `totalLength >= 40` (`REASON_MAP_LENGTH_BELOW_40`); u32 LE `width` (`MAP_WIDTH_OFFSET = 28`) and `height` (`MAP_HEIGHT_OFFSET = 32`) in `1..1024` with `width * height <= 1_048_576` (`InvalidDimensions`); `totalLength == aligned + 4` where `aligned = ((36 + width * height) + 3) and 3.inv()` (`REASON_MAP_LENGTH_LAYOUT_MISMATCH`); any padding bytes in `36 + width * height until aligned` must be `0` (`InvalidPadding`).
  - `AUX`: `totalLength == 20` (`REASON_AUX_LENGTH_NOT_20`).
  - `TRAJECTORY`: `totalLength >= 16` and `(totalLength - 16) % 8 == 0` (`REASON_TRAJ_LENGTH_NOT_PAIR_ALIGNED`).
- **Assessment:** Would deterministically close session immediately upon any invalid subsequent frame, surfacing exact subtype (`codecErrorCode != NONE` -> `"ERROR / STALE (<SUBTYPE>)"` per [`MapViewModel.kt:225-266`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/ui/map/MapViewModel.kt#L225-L266)). Note that during `L05-D2` live streaming (`64` `MAP` + `64` `AUX` + `64` `TRAJ` cycles), `0` frames failed validation.

### Path 4 — In-Frame Stall Timeout (`IN_FRAME_TIMEOUT`)
- Starts `inFrameJob` (`15_000 ms`) whenever partial header/body bytes remain pending between chunks ([`LocalMapRepository.kt:542-560`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt#L542-L560)), and cancels/resets `partialFrameStartedElapsedMs` immediately when the frame completes (`464-466`). Cannot fire at `3–5 s`.

### Path 5 — Session Cap (`SESSION_LIMIT_REACHED`)
- `sessionCapJob` sleeps `SESSION_CAP_MS = 180_000L` and transitions to `DISCONNECTED (SESSION_LIMIT_REACHED)` -> UI `"DISCONNECTED / STALE (180s session limit)"` ([`LocalMapRepository.kt:880-907`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt#L880-L907); [`MapViewModel.kt:225-266`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/ui/map/MapViewModel.kt#L225-L266)). Cannot fire at `3–5 s`.

### Path 6 — Generation Ownership, Stream Completion & Coroutine Cancellation
- [`ReceiveOnlyTcpSource.kt:284-301`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/local/java/com/weback/robot/protocol/local/ReceiveOnlyTcpSource.kt#L284-L301) (`VariantStreamSource.openStream()`) wraps flow collection with `.onCompletion { handle.cancelAndClose() ... }`, closing `TrackedSession` when collection finishes or its collector coroutine is cancelled (e.g., repository-initiated stop/lifecycle teardown).
- Repository generation/session guards prevent stale callbacks from an older closed session from overwriting a newer session, and do not cancel the active generation unless a new connect, explicit stop/exit, host change, lifecycle event, or terminal error closes it.

### Path 7 — Android Lifecycle, Configuration Change & Explicit UI Actions
- [`MainActivity.kt:57-61`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/MainActivity.kt#L57-L61) forwards:
  - `onConfigurationChanged` -> `onConfigurationChanged()` -> [`LocalMapRepository.kt:271-335`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt#L271-L335) -> `DISCONNECTED (CONFIG_CHANGE_RECONNECT_REQUIRED)`
  - `onStop` -> `onLifecycleBackground()` -> [`LocalMapRepository.kt:271-335`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt#L271-L335) -> `DISCONNECTED (BACKGROUNDED)`
- `stopSession`, `onScreenExit`, and `updateTargetHost` transition cleanly to `IDLE`, closing any open socket and clearing `isTargetConfirmed` in [`MapViewModel.kt`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/ui/map/MapViewModel.kt).
- Note on observability: [`LocalDiagnosticLogger.kt`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/app/local/LocalDiagnosticLogger.kt) keeps sanitized diagnostic events in an in-memory `ArrayDeque<String>` without writing to `logcat` or disk, so process termination (such as Recents task removal) erases historical terminal reasons.

# OBS-001 — Current Observability Audit

- **Document ID:** `SPEC-AUDIT-OBS001`
- **Base Commit:** `68d2aea811b554a3a9dff4f9b02fe88394fd4c80`
- **Audit Method:** Static read of the exact base tree in `.worktrees/obs-001-spec`. Every claim below
  cites `path:line` or an exact symbol. **Zero claim in this document is inferred from behaviour
  observed at runtime**, because this stage runs zero builds, zero ADB, and zero hardware.
- **Companion evidence (not re-published here):** session `fef3e52c-d588-4c00-ae3d-6cbb5e088d03`.

---

## 1. Why This Audit Exists

[Constitution C-001](../../constitution.md) forbids asserting capability without reproducible
evidence. The OBS-001 brief requires that the Inspector **not invent currently unavailable metrics**.
Therefore every proposed Inspector field is assigned one of exactly three provenance classes:

| Class | Meaning | Implementation consequence |
| :--- | :--- | :--- |
| `AVAILABLE_NOW` | The value already exists on a type the Inspector can read without touching the network, the codec, or any protected path. | Inspector may display directly. |
| `DERIVABLE_WITHOUT_NEW_INSTRUMENTATION` | The value is a pure function of `AVAILABLE_NOW` values, or is already computed internally but not exposed. Exposure requires **no** behavioural change. | Inspector may display after a strictly additive accessor. |
| `REQUIRES_FUTURE_INSTRUMENTATION` | The value would require a new code path in the socket read loop, framer, or repository that changes observable behaviour or timing. | **Not displayed by OBS-001.** Deferred; see §6. |

A metric labelled `AVAILABLE_NOW` but lacking a citation below is an audit defect.

---

## 2. Observed State Surface (Source of Truth)

`LocalMapRepository` holds the single authoritative session state:

- `app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt:58` — `_state: MutableStateFlow<LocalMapRepositoryState>`
- `LocalMapRepository.kt:64` — `val state: StateFlow<LocalMapRepositoryState>`

`LocalMapRepositoryState` (`app/src/main/java/com/weback/robot/app/local/LocalMapModels.kt:124`) carries
exactly these fields relevant to diagnostics:

| Field | Type | Line |
| :--- | :--- | :--- |
| `sourceKind` | `LocalTelemetrySourceKind` | `LocalMapModels.kt:125` |
| `connectionState` | `LocalMapConnectionState` | `LocalMapModels.kt:126` |
| `terminalReason` | `LocalMapTerminalReason` | `LocalMapModels.kt:127` |
| `codecError` | `LocalCodecError?` | `LocalMapModels.kt:128` |
| `codecErrorCode` | `LocalCodecErrorCode` | `LocalMapModels.kt:129` |
| `replayState` | `SyntheticReplayPlaybackState` | `LocalMapModels.kt:130` |
| `currentSnapshot` | `RasterSnapshot?` | `LocalMapModels.kt:131` |
| `frameGeneration` | `Long` | `LocalMapModels.kt:132` |
| `sessionGeneration` | `Long` | `LocalMapModels.kt:133` |
| `mapCount` / `auxCount` / `trajectoryCount` | `Long` | `LocalMapModels.kt:134-136` |
| `lastValidMapElapsedMs` | `Long?` | `LocalMapModels.kt:137` |
| `mapAgeMs` | `Long` | `LocalMapModels.kt:138` |
| `mapViewAccepted` | `Boolean` | `LocalMapModels.kt:139` |
| `supportsLiveLan` | `Boolean` | `LocalMapModels.kt:140` |
| `streamErrorCode` | `LocalStreamFailureCode?` | `LocalMapModels.kt:141` |

**Audit conclusion A:** the entire *classified* diagnostic surface required by the OBS-001 brief
already exists on a single immutable object. No new classification logic is needed.

---

## 3. Field-by-Field Provenance Verdict

### 3.1 `Source kind` — `AVAILABLE_NOW`

- Field: `LocalMapRepositoryState.sourceKind` (`LocalMapModels.kt:125`).
- Enum: `LocalTelemetrySourceKind { SYNTHETIC_REPLAY("SYNTHETIC REPLAY"), LIVE_LAN_READ_ONLY("LOCAL READ-ONLY") }`
  (`app/src/main/java/com/weback/robot/protocol/local/LocalTelemetryStreamSource.kt:8-11`).
- Already rendered: `MapViewModel.mapToUiState` builds `sourceBadgeLabel` from
  `sourceKind.displayLabel` (`app/src/main/java/com/weback/robot/ui/map/MapViewModel.kt` —
  `sourceBadgeLabel = repoState.sourceKind.displayLabel`).
- **Verdict:** directly displayable; Inspector adds a copy, not a computation.

### 3.2 `Current connection state` — `AVAILABLE_NOW`

- Field: `LocalMapRepositoryState.connectionState` (`LocalMapModels.kt:126`).
- Enum: `LocalMapConnectionState { IDLE, CONNECTING, WAITING_FOR_MAP, STREAMING, STALE, DISCONNECTED, ERROR }`
  (`LocalMapModels.kt:12-22`).
- Truthful label derivation already exists in `MapViewModel.mapToUiState` (`connectionStateLabel`).
- **Verdict:** directly displayable. Inspector **must reuse** the same label derivation rules, not
  re-invent them, to avoid two truth surfaces (§ `design.md` §4.2).

### 3.3 `Typed terminal reason` — `AVAILABLE_NOW`

- Field: `LocalMapRepositoryState.terminalReason` (`LocalMapModels.kt:127`).
- Enum: `LocalMapTerminalReason` has `14` members (`LocalMapModels.kt:25-43`):
  `NONE, USER_STOPPED, EOF_BEFORE_FIRST_MAP, REMOTE_EOF, SESSION_LIMIT_REACHED, BACKGROUNDED,
  CONFIG_CHANGE_RECONNECT_REQUIRED, CODEC_ERROR, STREAM_IO_ERROR, FIRST_MAP_TIMEOUT, IN_FRAME_TIMEOUT,
  ASSET_LOAD_FAILED, TRUST_REJECTED, CONNECT_TIMEOUT`.
- Assignment sites (evidence that the value is really populated):
  - `REMOTE_EOF` / `EOF_BEFORE_FIRST_MAP` — `LocalMapRepository.kt` `handleEndOfStreamLocked`.
  - `STREAM_IO_ERROR` / `CONNECT_TIMEOUT` / `TRUST_REJECTED` / `ASSET_LOAD_FAILED` —
    `handleStreamFailureLocked`.
  - `CODEC_ERROR` — `transitionToCodecErrorLocked`.
  - `IN_FRAME_TIMEOUT` — `transitionToInFrameTimeoutLocked`.
  - `FIRST_MAP_TIMEOUT` — `transitionToFirstMapTimeoutLocked`.
  - `SESSION_LIMIT_REACHED` — `transitionToSessionCapReachedLocked`.
  - `BACKGROUNDED` / `CONFIG_CHANGE_RECONNECT_REQUIRED` — `onLifecycleBackground` / `onConfigurationChanged`.
  - `USER_STOPPED` — `transitionToIdleLocked`.
- **Verdict:** directly displayable. This is the field whose destruction by process death caused
  the `L05-D2` ambiguity.

### 3.4 `Typed codec error code` — `AVAILABLE_NOW`

- Field: `LocalMapRepositoryState.codecErrorCode` (`LocalMapModels.kt:129`).
- Enum: `LocalCodecErrorCode { NONE, INVALID_MAGIC, INVALID_LENGTH, FRAME_TOO_LARGE, TRUNCATED_FRAME,
  INVALID_CHECKSUM, UNSUPPORTED_LAYOUT, INVALID_DIMENSIONS, INVALID_PADDING }` (`LocalMapModels.kt:45-55`).
- Mapping from the domain error type is total and exhaustive: `LocalCodecError.toCode()`
  (`LocalMapModels.kt:57-67`), covering all `9` `LocalCodecError` variants
  (`app/src/main/java/com/weback/robot/domain/map/LocalCodecError.kt`).
- **Verdict:** directly displayable; the enum is closed, so Inspector coverage is provable by
  exhaustiveness rather than by sampling.

### 3.5 `Typed stream error code` — `AVAILABLE_NOW`

- Field: `LocalMapRepositoryState.streamErrorCode` (`LocalMapModels.kt:141`).
- Enum: `LocalStreamFailureCode { ASSET_LOAD_FAILED, TRUST_REJECTED, CONNECT_TIMEOUT, IO_FAILURE }`
  (`LocalTelemetryStreamSource.kt:16-21`).
- Raw `Throwable` is **never** propagated: `LocalDiagnosticSanitizer.classifyFailure` maps
  `SocketTimeoutException -> CONNECT_TIMEOUT`, everything else `-> IO_FAILURE`, without reading
  `Throwable.message` (`app/src/local/java/com/weback/robot/security/LocalDiagnosticSanitizer.kt:10-15`).
- **Verdict:** directly displayable. `IO_FAILURE` is the coarsest code and therefore the most likely
  to appear in an intermittent-failure post-mortem; it is exactly the ambiguity classes that
  `REQUIRES_FUTURE_INSTRUMENTATION` §6.1 discusses.

### 3.6 `Session-relative monotonic timing` — `AVAILABLE_NOW` (session) / `DERIVABLE` (per-event)

- Anchor: `sessionStartedElapsedMs` set from `clock.elapsedMs()` at session start
  (`LocalMapRepository.kt` `startSessionWithActiveSourceLocked`).
- Per-event value: `LocalDiagnosticEvent.elapsedSessionMs` computed as
  `(clock.elapsedMs() - sessionStartedElapsedMs).coerceAtLeast(0L)` in `logLocked`
  (`LocalMapRepository.kt`, `logLocked`), and stored per entry by `LocalDiagnosticLogger.log`
  (`app/src/main/java/com/weback/robot/app/local/LocalDiagnosticLogger.kt:34` — `append(" t=").append(event.elapsedSessionMs)`).
- Clock monotonicity: `MonotonicClock`/`SystemMonotonicClock`
  (`app/src/main/java/com/weback/robot/core/MonotonicClock.kt`), i.e. `elapsedRealtimeMs`, not wall clock.
- **Verdict:** session-relative timing is available for **logged events only**. A "time since session
  start" scalar for the *current* moment is `DERIVABLE_WITHOUT_NEW_INSTRUMENTATION` (read the clock,
  subtract the session anchor). Wall-clock/UTC timestamps are **deliberately unavailable**; see §5.3.

### 3.7 `Received-byte counters` — `REQUIRES_FUTURE_INSTRUMENTATION`

This is the single most important negative finding of this audit.

- `ReceiveOnlyTcpSource` reads via `input.read(buffer)` into an `8_192`-byte buffer and immediately
  emits `LocalTelemetryEvent.BytesChunk(buffer.copyOf(bytesRead))`
  (`app/src/local/java/com/weback/robot/protocol/local/ReceiveOnlyTcpSource.kt`, read loop).
- **The byte count is never accumulated, never stored, and never emitted.** `bytesRead` is a local.
- The repository does **not** count bytes either: `handleBytesChunkLocked` forwards `bytes` straight
  into `activeFramer.feed(bytes)` and only reacts to `HoslamFeedResult`
  (`LocalMapRepository.kt` `handleBytesChunkLocked`).
- The framer *does* maintain a byte offset internally: `bytesConsumed` (`private var` at
  `app/src/main/java/com/weback/robot/protocol/local/codec/HoslamStreamFramer.kt:34`, incremented in
  `consumeHeaderBytes`), and it is only surfaced on `HoslamFinishResult.EndOfStream(framesDelivered, bytesConsumed)`
  (`app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFinishResult.kt`).
- `LocalMapRepository.handleEndOfStreamLocked` destructures `HoslamFinishResult` but **discards both
  counters** — it only distinguishes `Failed` vs `EndOfStream`.
- **Verdict:** at the base commit, **no layer exposes a live received-byte counter.** Therefore:
  - **OBS-001 does NOT display a live received-byte counter.**
  - A *terminal* byte count is `DERIVABLE_WITHOUT_NEW_INSTRUMENTATION` only for the clean-EOF path,
    because `HoslamFinishResult.EndOfStream` already carries it and the repository merely drops it.
    OBS-001 may surface it **for `DISCONNECTED(REMOTE_EOF|EOF_BEFORE_FIRST_MAP)` only**.
  - A *live* counter for `STREAMING`/`STALE` is `REQUIRES_FUTURE_INSTRUMENTATION` (§6.1) and is
    explicitly out of OBS-001 scope.

### 3.8 `Valid MAP / AUX / TRAJ counts` — `AVAILABLE_NOW`

- Fields: `mapCount`, `auxCount`, `trajectoryCount` (`LocalMapModels.kt:134-136`), all `Long`,
  incremented only on decoded frames (`LocalMapRepository.kt` `processDecodedFrameLocked`).
- **The counts are already truthful by construction:** increments happen strictly inside the
  `HoslamDecodeResult.Decoded` branch, never on raw or rejected frames.
  `auxCount`/`trajectoryCount` increments never touch `lastValidMapElapsedMs` (same function), which is
  the guarantee behind `AC-504.2` / `AC-505.2`.
- **Verdict:** directly displayable. Note the deliberate truth-preserving behaviour at user stop:
  `L05_D2_TERMINAL_STATE_EVIDENCE.json` records `final_preserved_counters_after_user_stop` all zero,
  because `transitionToIdleLocked` constructs a **fresh** `LocalMapRepositoryState`
  (`LocalMapRepository.kt`), dropping counters by design. The Inspector must therefore present
  counters as **session-scoped**, and its export must be taken *before* pressing `Stop Live`
  (see `OBS001_UI_PROPOSAL.md` §5 — this is a genuine operational hazard, not a defect).

### 3.9 `Last validated frame dimensions` — `AVAILABLE_NOW`

- Derived from `currentSnapshot: RasterSnapshot?` via `width`/`height`
  (`app/src/main/java/com/weback/robot/domain/map/RasterSnapshot.kt` — constructor properties).
- Already surfaced: `MapViewModel` builds `"Map ${snap.width}x${snap.height}, generation ${snap.frameGeneration}"`.
- Retention semantics: retained on `REMOTE_EOF`/`SESSION_LIMIT_REACHED`/`ERROR` when a prior map
  existed (`hasPriorMap` guards in `handleEndOfStreamLocked` / `transitionToSessionCapReachedLocked` /
  `transitionToCodecErrorLocked`), cleared on `BACKGROUNDED`/`CONFIG_CHANGE_RECONNECT_REQUIRED`
  and on user stop (`disconnectAndClearSnapshotLocked`, `transitionToIdleLocked`).
- **Verdict:** directly displayable **as integers only**. `RasterSnapshot` pixels must never reach
  the Inspector or the export (privacy contract `REQ-OBS-603`).

### 3.10 `Session generation` — `AVAILABLE_NOW`

- Field: `LocalMapRepositoryState.sessionGeneration` (`LocalMapModels.kt:133`), driven by
  `activeGenerationId` which is incremented on every start and every terminal transition
  (`startSessionWithActiveSourceLocked`, `transitionToIdleLocked`, `disconnectAndClearSnapshotLocked`).
- Generation fencing is enforced at every event boundary
  (`if (closed || expectedGen != activeGenerationId) return` in `handleStreamEvent`,
  `updateMapAgeAndStalenessLocked`, `enterStaleLocked`, `evaluateDueDeadlinesLocked`, and the four
  `waitAndFire*` watchdogs).
- **Verdict:** directly displayable. This value is the Inspector's own correctness anchor: it lets a
  reader distinguish "reason belongs to the session I am looking at" from "reason belongs to a
  superseded session" without any correlation identifier.

### 3.11 `Sanitized lifecycle transition history` — `AVAILABLE_NOW` (as opaque bounded entries)

- `LocalDiagnosticLogger` stores `ArrayDeque<String>` bounded to `MAX_ENTRIES = 200` and
  `MAX_ENTRY_CHARS = 512` (`LocalDiagnosticLogger.kt:6-10` interface, `:70-73` bounds constants),
  formatting only closed enums and `Long`/`Int` values (`LocalDiagnosticLogger.kt:29-54` `log`).
- `LocalDiagnosticCategory` is closed and has `14` members (`LocalMapModels.kt:82-97`).
- Read access already exists: `LocalDiagnosticSink.snapshotEntries()`
  (`LocalDiagnosticLogger.kt`, interface) and `LocalMapRepository.diagnosticSink`
  (`LocalMapRepository.kt:84-86`).
- **Verdict:** displayable **as the existing opaque formatted lines**. This is the only place where a
  formatted `String` already exists in the local diagnostic path; OBS-001 may display and export it
  verbatim because it is already proven privacy-bounded by `AC-508.2` construction (no interpolation
  of any external value). OBS-001 must **not** introduce any new free-form `String` into the
  structured model (§ `design.md` §4.3).

### 3.12 `User-initiated diagnostic summary export` — `REQUIRES_NEW_SURFACE` (not new instrumentation)

- No export/share/clipboard/file-write surface exists anywhere in the local path. Evidence:
  - `app/src/main/AndroidManifest.xml` declares **zero** `<provider>` elements (no `FileProvider`).
  - `app/src/local/AndroidManifest.xml` declares **only** `android.permission.INTERNET`.
  - A repository-wide scan for `FileProvider|ACTION_SEND|ClipboardManager` finds no local-path match.
- The existing cloud export precedent is `app/src/cloudPilot/java/com/weback/robot/security/PilotSanitizedExporter.kt`,
  which is **not** on the `local` variant classpath (`LOCAL_LIVE_DEX_RULES` / `CLOUD_PILOT_DEX_RULES`
  split described in `specs/changes/LOC-001/t4-transition-proposal.md` §3.3) and must **not** be reused or moved.
- **Verdict:** the export is a **new UI + new pure formatter**, but it is not "new instrumentation" in
  the sense of touching the stream path. It is classified `REQUIRES_NEW_SURFACE` and is bounded by
  §4 of the requirements. The default delivery mechanism is **in-app read-only text with explicit
  user-driven copy**, requiring **no permission and no file write** (see `design.md` §6).

---

## 4. Summary Matrix (Authoritative)

| Inspector datum | Class | Citation | Displayed by OBS-001? |
| :--- | :--- | :--- | :--- |
| Source kind | `AVAILABLE_NOW` | `LocalMapModels.kt:125`, `LocalTelemetryStreamSource.kt:8-11` | Yes |
| Connection state | `AVAILABLE_NOW` | `LocalMapModels.kt:126`, `:12-22` | Yes |
| Terminal reason | `AVAILABLE_NOW` | `LocalMapModels.kt:127`, `:25-43` | Yes |
| Codec error code | `AVAILABLE_NOW` | `LocalMapModels.kt:129`, `:45-55`, `:57-67` | Yes |
| Stream error code | `AVAILABLE_NOW` | `LocalMapModels.kt:141`, `LocalTelemetryStreamSource.kt:16-21` | Yes |
| Session-relative event timing | `AVAILABLE_NOW` | `LocalMapRepository.kt` `logLocked`, `LocalDiagnosticLogger.kt` `t=` | Yes |
| Current session elapsed | `DERIVABLE_WITHOUT_NEW_INSTRUMENTATION` | `MonotonicClock.elapsedMs()` − session anchor | Yes |
| Session generation | `AVAILABLE_NOW` | `LocalMapModels.kt:133` | Yes |
| MAP/AUX/TRAJ valid counts | `AVAILABLE_NOW` | `LocalMapModels.kt:134-136` | Yes |
| Last validated dimensions | `AVAILABLE_NOW` | `LocalMapModels.kt:131`, `RasterSnapshot.width/height` | Yes (integers only) |
| Lifecycle transition history | `AVAILABLE_NOW` | `LocalDiagnosticLogger`, `LocalDiagnosticCategory` | Yes (opaque bounded lines) |
| Terminal received-byte count (clean EOF) | `DERIVABLE_WITHOUT_NEW_INSTRUMENTATION` | `HoslamFinishResult.EndOfStream.bytesConsumed`, currently discarded in `handleEndOfStreamLocked` | Yes, terminal-clean-EOF only |
| Terminal frames-delivered count (clean EOF) | `DERIVABLE_WITHOUT_NEW_INSTRUMENTATION` | `HoslamFinishResult.EndOfStream.framesDelivered` | Yes, terminal-clean-EOF only |
| **Live received-byte counter** | `REQUIRES_FUTURE_INSTRUMENTATION` | none — `ReceiveOnlyTcpSource` read loop keeps `bytesRead` local | **No** (deferred §6.1) |
| **Last socket error timestamp** | `REQUIRES_FUTURE_INSTRUMENTATION` | none — sanitizer discards all timing | **No** (deferred §6.2) |
| **Peer address / port / SSID / RSSI** | `PROHIBITED` | `AC-507.2`, `AC-508.2` | **Never** |
| **Wall-clock UTC timestamps** | `DEFERRED_BY_DESIGN` | see §5.3 | **No** |

---

## 5. Deep Findings

### 5.1 `IO_FAILURE` Is an Absorbing Ambiguity

`LocalDiagnosticSanitizer` collapses **every** non-timeout `Throwable` — `ConnectException`,
`SocketException` ("Socket closed"), `EOFException`, `IOException`, and `IllegalStateException` — into
the single code `IO_FAILURE` (`LocalDiagnosticSanitizer.kt:11-14`). This is correct for privacy (it
never reads `message`), but it means the Inspector **cannot** distinguish a remote reset from a local
close from a truncated read.

**Consequence for OBS-001:** the Inspector must not imply that `IO_FAILURE` identifies a cause. The UI
copy is normative (`OBS001_UI_PROPOSAL.md` §4.3) and says exactly this. This is precisely the
limitation that `L05_D2_ROOT_CAUSE_REPORT.md` §7.3 preserves honestly, and OBS-001 does **not**
pretend to remove it. A finer classification is `REQUIRES_FUTURE_INSTRUMENTATION` (§6.1) because it
would require the sanitizer to inspect exception *subtypes* it currently does not, which is a `T3`
privacy-boundary change requiring its own review.

### 5.2 Counters Are Destroyed at User Stop — By Design

`transitionToIdleLocked` (`LocalMapRepository.kt`) constructs a **new** `LocalMapRepositoryState`
rather than copying, so `mapCount`/`auxCount`/`trajectoryCount`/`currentSnapshot` reset to their
constructor defaults. This matches `AC-508.1`'s "`UserStop` … -> `Idle` clearing map" and is confirmed
empirically by `L05_D2_TERMINAL_STATE_EVIDENCE.json`
`final_preserved_counters_after_user_stop = {map:0, aux:0, traj:0}` while the peak was `64/64/64`.

**Consequence for OBS-001:** the Inspector is a *live/terminal* view, not a post-stop autopsy view. It
must (a) label counters as session-scoped, and (b) offer export while the session is terminal but not
yet stopped. Changing this reset behaviour would be a **spec change to `LOC-001`**, which OBS-001 is
forbidden to make (`OBS001_ALLOWED_PATHS.json` `forbidden_paths` includes `LocalMapRepositoryState`
semantic change; escalation required).

### 5.3 Wall-Clock Time Is Deliberately Absent

Local diagnostics carry only `elapsedSessionMs`. There is no wall-clock timestamp anywhere in the local
diagnostic path, and `MonotonicClock` is by definition not wall time. Adding wall-clock stamps would
require a new clock dependency and would create a correlation surface (time zone, device locale,
approximate location inference from "when did the user run this").

**OBS-001 decision:** export carries **monotonic session-relative offsets only**, plus an
operator-supplied free-text session label of bounded length that the *user* controls
(see `design.md` §6.3, and note it is the only user-authored string, stored nowhere automatically).

### 5.4 The Existing UI Already Shows Most of This — Until It Doesn't

`MapViewModel.mapToUiState` already computes `connectionStateLabel`, `acceptanceStatusLabel`,
`countersLabel`, `ageLabel`, and a full `accessibilitySummary`. So why is a new surface needed?

1. **Discoverability:** these live only inside `StatusTruthfulnessCard` on the map screen
   (`app/src/main/java/com/weback/robot/ui/map/MapScreen.kt:181-252`), and `L05-D2` recorded that the
   card **scrolled out of the `uiautomator` viewport** during owner pinch/zoom
   (`L05_D2_ROOT_CAUSE_REPORT.md` §5), producing `state=UNKNOWN`.
2. **No history:** the card shows *now*; it cannot show the `3` preceding generations.
3. **No export:** nothing can leave the device, so a photograph or `uiautomator dump` was the only
   capture channel, and both were lost to the process kill.
4. **No typed terminal projection:** the card composes a human label; the raw typed enums
   (`terminalReason`, `codecErrorCode`, `streamErrorCode`, `sessionGeneration`) are not individually
   exposed.

**Therefore the Inspector's value is durability + explicitness + export, not new computation.** This is
the central design constraint of `design.md`.

---

## 6. Deferred Instrumentation Register (Explicitly Out of Scope)

Each item below is **not** implemented by OBS-001. Recording them prevents scope creep and prevents a
future author from claiming they were "already covered".

### 6.1 Fidelity of stream-failure classification

- **Gap:** `IO_FAILURE` absorbs `^4` distinct causes (§5.1); no live byte counter (§3.7).
- **Would require:** reading exception **subtypes** in `LocalDiagnosticSanitizer` (`src/local/…/security/`)
  and adding a monotonic `Long` byte accumulator in the `ReceiveOnlyTcpSource` read loop.
- **Why deferred:** touches the live TCP read path and the privacy classifier. Both are `T3`-sensitive
  surfaces where a change can alter teardown timing (`AC-508.1`'s `<= 1_000 ms` close SLA) or reopen a
  leak channel via exception-subtype-derived inference. **Requires its own spec + threat model + review.**
- **Blocking?** No. OBS-001 delivers value without it (§7).

### 6.2 Sub-second event ordering and timeout attribution

- **Gap:** `elapsedSessionMs` granularity is the clock's, and deadline firing is observed only through
  the resulting state transition; the Inspector cannot say "the 15 s in-frame deadline fired at
  `t=27_431 ms`" unless a logger entry was emitted at that moment.
- **Would require:** per-deadline log emission in `LocalMapRepository`'s four `waitAndFire*` functions.
- **Why deferred:** `LocalMapRepository` is explicitly a protected semantic surface for `LOC-001`
  `AC-508.1`; adding log calls inside watchdog loops changes no behaviour but does add contention on
  the single `stateLock`. Cheap to do later, but it is a `LOC-001` amendment, not an OBS-001 deliverable.

### 6.3 Cross-process-death retention

- **Gap:** everything in §2 dies with the process.
- **Would require:** disk persistence (and therefore a persistence policy, a data-retention rule, a
  purge mechanism, and an encryption decision).
- **Why deferred:** the OBS-001 brief **mandates** `default must remain memory-only` and requires
  persistence to be a *separate optional policy decision requiring explicit approval*. See
  [`design.md` §7](design.md#7-persistence-policy-decision-locked-default-off) for the decision record
  and the exact approval gate.

### 6.4 Router/PCAP correlation

- **Gap:** correlating an exported diagnostic with a wire capture.
- **Why deferred — permanently for OBS-001:** would need a correlation identifier that is not a
  household identifier, and would re-open `L05-R4` capture scope. Explicitly forbidden by the OBS-001
  hard stop.

---

## 7. Sufficiency Argument

Does the `AVAILABLE_NOW` + `DERIVABLE` set actually resolve the failure mode that motivated OBS-001?

`L05_D2_TERMINAL_STATE_EVIDENCE.json` enumerates `8` indistinguishable candidate futures for the killed
sessions: `REMOTE_EOF`, `STREAM_IO_ERROR`, `CODEC_ERROR`, `IN_FRAME_TIMEOUT`, `FIRST_MAP_TIMEOUT`,
`SESSION_LIMIT_REACHED`, `BACKGROUNDED`, `CONFIG_CHANGE_RECONNECT_REQUIRED`.

With the `AVAILABLE_NOW` surface alone, an operator who exports while the terminal banner is still on
screen discriminates **all eight** without any new instrumentation:

| Candidate | Discriminating field | Value that identifies it |
| :--- | :--- | :--- |
| `REMOTE_EOF` | `terminalReason` + retained snapshot | `REMOTE_EOF`, `mapCount > 0` |
| `STREAM_IO_ERROR` | `terminalReason` + `streamErrorCode` | `STREAM_IO_ERROR`, `IO_FAILURE` |
| `CODEC_ERROR` | `terminalReason` + `codecErrorCode` | `CODEC_ERROR`, non-`NONE` codec code |
| `IN_FRAME_TIMEOUT` | `terminalReason` | `IN_FRAME_TIMEOUT` |
| `FIRST_MAP_TIMEOUT` | `terminalReason` + `mapCount == 0` | `FIRST_MAP_TIMEOUT` |
| `SESSION_LIMIT_REACHED` | `terminalReason` | `SESSION_LIMIT_REACHED` |
| `BACKGROUNDED` | `terminalReason` | `BACKGROUNDED` |
| `CONFIG_CHANGE_RECONNECT_REQUIRED` | `terminalReason` | `CONFIG_CHANGE_RECONNECT_REQUIRED` |

`sessionGeneration` + `elapsedSessionMs` place the failure in the session timeline; the transition
history supplies the ordered enum path that led there. **Verdict: sufficient** for the stated objective,
without inventing any metric (§ `REQ-OBS-602`).

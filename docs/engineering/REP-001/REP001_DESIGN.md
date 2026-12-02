# REP-001 — Design: Separate Replay Playback Clock and Live Monotonic Deadlines

| Field | Value |
|---|---|
| Change ID | `REP-001` |
| Revision | `1.1.0` (post-independent-review corrections) |
| Status | `DRAFT — AWAITING HUMAN APPROVAL` |
| Risk tier | `T2` |
| Canonical base | `68d2aea811b554a3a9dff4f9b02fe88394fd4c80` |
| Related requirements | `REP001_REQUIREMENTS.md` |
| Required precondition | `LOC-001` normative amendment (`REQ-REP-012`) |
| Related finding | `R3-FIND-02` |
| Production code change in this stage | **None** |

## 1. Design summary

Introduce **two clock domains** and bind each session generation to exactly one:

1. `LIVE_MONOTONIC` — existing `MonotonicClock` for `LIVE_LAN_READ_ONLY`.
2. `SYNTHETIC_PLAYBACK` — a logical playback clock for `SYNTHETIC_REPLAY` that advances only while
   replay state is `PLAYING`.

All existing connection states, playback states, terminal reasons, labels, map retention rules,
generation fencing, and live deadlines are preserved. The change is additive: it makes deadline
evaluation clock-domain aware and adds a `PAUSED` freeze to synthetic sessions.

## 2. Clock model

### 2.1 Live monotonic clock (unchanged)

- Source: existing `MonotonicClock` (default `System.nanoTime() / 1_000_000`).
- Advances regardless of replay UI.
- Cannot be paused, rebased, or frozen by this change.
- Used only by `LIVE_MONOTONIC` generations.

### 2.2 Playback clock (new)

Conceptual accumulated-played model:

```text
playbackElapsedMs =
    accumulatedPlayedMs +
    if state == RUNNING then max(0, liveNowMs - runningSegmentStartedLiveMs)
    else 0
```

Properties:

- Starts at `0` on generation start.
- Advances only in `RUNNING`.
- Freezes in `FROZEN`.
- Never decreases within a generation.
- Resets only on a new generation (`Play` from inactive/terminal, or `Restart`).
- Subtractions must be non-negative and overflow-safe.
- The live clock is used only as the substrate to measure running segments; it is never compared
  directly to a playback anchor.

### 2.3 Playback clock state

```text
RESET     -> logical time 0, not yet running
RUNNING   -> accumulates live delta since runningSegmentStartedLiveMs
FROZEN    -> accumulatedPlayedMs fixed
TERMINAL  -> final frozen value after EOF/error/cap
```

Transitions:

| From | Event | To | Effect |
|---|---|---|---|
| `RESET` | start generation | `RUNNING` | `accumulatedPlayedMs = 0`; record segment origin |
| `RUNNING` | `Pause` / implicit pause | `FROZEN` | commit current segment delta |
| `FROZEN` | `Resume` | `RUNNING` | record new segment origin |
| `FROZEN` | `Restart` | `RESET` → `RUNNING` | new generation |
| `RUNNING` | terminal event | `TERMINAL` | commit final delta |
| `FROZEN` | terminal event | `TERMINAL` | keep frozen value |
| `TERMINAL` | `Play`/`Restart` | `RESET` → `RUNNING` | new generation |
| any | dispose/close | invalidated | value discarded |

## 3. Clock-domain binding

```text
clockDomain is immutable for a session generation.
sourceKind = LIVE_LAN_READ_ONLY  -> LIVE_MONOTONIC
sourceKind = SYNTHETIC_REPLAY    -> SYNTHETIC_PLAYBACK
```

Switching source creates a new generation and therefore a new domain. A deadline anchor MUST be
created, stored, and evaluated entirely within one domain.

### 3.1 Deadline classification

| Deadline | Domain for live | Domain for synthetic | Synthetic `PAUSED` |
|---|---|---|---|
| Connect `5,000 ms` | `LIVE_MONOTONIC` | Not installed | Not applicable |
| Stale `10,000 ms` (`>`) | `LIVE_MONOTONIC` | `SYNTHETIC_PLAYBACK` | Frozen |
| Incomplete frame `15,000 ms` (`>=`) | `LIVE_MONOTONIC` | `SYNTHETIC_PLAYBACK` | Frozen |
| First map `30,000 ms` (`>=`) | `LIVE_MONOTONIC` | `SYNTHETIC_PLAYBACK` | Frozen |
| Session cap `180,000 ms` (`>=`) | `LIVE_MONOTONIC` | `SYNTHETIC_PLAYBACK` | Frozen |

Explicit rationale for each:

- **Connect 5 s** is a network-safety bound. Synthetic replay opens no socket, so it has no
  connect deadline. Asset loading/digest failure maps to `ASSET_LOAD_FAILED`, not
  `CONNECT_TIMEOUT`.
- **Stale 10 s** describes live freshness. For replay, it is a playback-progress aid and must
  freeze on pause; otherwise a paused offline player is misrepresented as an unhealthy live
  connection.
- **Incomplete frame 15 s** protects memory from unbounded partial buffers. For replay it remains
  in playback time so a malformed or stalled fixture is still bounded, but a user pause must not
  convert a legitimate fixture into `IN_FRAME_TIMEOUT`.
- **First map 30 s** prevents a live session from hanging before any data. For replay it stays in
  playback time so dead or empty fixtures still fail deterministically.
- **Session cap 180 s** bounds resource usage. Keeping it in playback time preserves the bound
  without penalizing a paused user.

The design deliberately **does not** disable synthetic deadlines. All four post-connect deadlines
remain active in playback time.

### 3.2 Pre-`Connected` window (accepted residual risk)

A synthetic generation has **no installed deadline before `Connected`**:

- `connectTimeoutJob` is live-only (`LocalMapRepository.kt` `196-200`).
- `connectDeadlineStartedElapsedMs` is `null` for synthetic (`170-174`).
- First-map and session-cap jobs start only after `Connected` (`388-410`).
- `SyntheticReplayTelemetrySource.openStream()` performs the whole-file read and SHA-256 before
  emitting `Connected` (`SyntheticReplayTelemetrySource.kt` `58-82`), so a large custom fixture also
  has no timer.

REP-001 does not add a synthetic pre-`Connected` timer. This window is an accepted residual risk
bounded only by packaged-asset control and by explicit Stop/Restart/close. It MUST be stated as
unbounded in any evidence and MUST NOT be described as "globally bounded".

### 3.3 Same-domain rule for watchdogs

All four `waitAndFire*` loops and `monitorStaleness` derive `elapsed` as
`(nowMs - anchor).coerceAtLeast(0)` and then sleep `(CONST - elapsed).coerceAtLeast(1)`
(`LocalMapRepository.kt` `909-970`, `775-783`).

Therefore the requirement is stronger than "the evaluator uses the right clock":

> The anchor and `nowMs` MUST come from the **same** clock domain in the evaluator AND in every
> watchdog loop.

Consequences of violating this:

- Playback anchor minus live `nowMs` clamps to `0`, so the watchdog sleeps a full constant and the
  deadline never fires.
- Live `nowMs` compared against playback anchors can fire immediately.
- A frozen age of exactly `10,000` with a live reader makes `monitorStaleness` compute `delay(1)`
  and hot-loop while entering `STALE` from a paused session.

Implementation must additionally ensure the staleness loop re-reads the playback clock after a
resume so it does not spin on a stale `delay(1)`.

## 4. Orthogonal state machines

### 4.1 Connection FSM (unchanged)

```text
IDLE -> CONNECTING -> WAITING_FOR_MAP -> STREAMING <-> STALE
                                          |            |
                                          v            v
                                     DISCONNECTED / ERROR
```

No new connection states are added. Synthetic replay still passes through a short shared
`CONNECTING` state while the fixture is opened and validated; this state carries no connect
deadline for synthetic.

### 4.2 Playback FSM (unchanged states, clarified transitions)

| Current | Event | Next | Clock | Connection | Offset/parser/snapshot |
|---|---|---|---|---|---|
| `IDLE` | `Play` | `PLAYING` | reset → running | `CONNECTING` | reset |
| `PLAYING` | `Pause`/implicit pause | `PAUSED` | freeze | unchanged | preserved |
| `PAUSED` | `Resume` | `PLAYING` | running from frozen | unchanged | preserved |
| `PLAYING` | `Restart` | `PLAYING` | reset → running | new session | reset |
| `PAUSED` | `Restart` | `PLAYING` | reset → running | new session | reset |
| `COMPLETED` | `Play`/`Restart` | `PLAYING` | reset → running | new session | reset |
| `FAILED` | `Play`/`Restart` | `PLAYING` | reset → running | new session | reset |
| `PLAYING` | EOF with map | `COMPLETED` | terminal freeze | `DISCONNECTED(REMOTE_EOF)` | retained |
| `PLAYING` | EOF without map | `FAILED` | terminal freeze | `DISCONNECTED(EOF_BEFORE_FIRST_MAP)` | cleared |
| `PLAYING` | malformed/error | `FAILED` | terminal freeze | `ERROR(typed)` | retain last valid if any |
| `PLAYING` | first-map/in-frame/session deadline | `FAILED` | terminal freeze | `ERROR`/`DISCONNECTED` per existing rule | per existing rule |
| `PAUSED` | `BytesChunk` / `EndOfStream` / `StreamFailure` | no valid transition — event rejected | frozen | unchanged | unchanged |
| `PAUSED` | `Connected` | no state change; anchors installed | frozen | unchanged (session establishment only) | unchanged |
| `PLAYING` | first-map or in-frame deadline | `FAILED` | terminal freeze | `ERROR(typed)` | cleared |
| `PLAYING` | session cap | `COMPLETED` if a prior valid map exists, else `FAILED` | terminal freeze | `DISCONNECTED(SESSION_LIMIT_REACHED)` | retained if map exists, else cleared |
| any | close/process death | `IDLE` | discarded | `IDLE` | cleared |

While `PAUSED`, the repository MUST reject **data and terminal** stream events for the current
generation rather than relying on source-side gating. Base `handleEndOfStreamLocked` and
`handleStreamFailureLocked` check only active connection state and generation
(`LocalMapRepository.kt` `565`, `607`), so a non-gating source can drive `PAUSED → COMPLETED` or
`PAUSED → ERROR` today.

`Connected` is **not** a rejectable event. `SyntheticReplayTelemetrySource.openStream()` emits
`Connected` before the first pause gate (`SyntheticReplayTelemetrySource.kt` `82` vs `89`), and
`connectedElapsedMs` is the anchor for both the first-map and session-cap deadlines
(`LocalMapRepository.kt` `170-174`, `388-410`). Discarding it would leave a resumed session with
no cap deadline. Therefore, while `PAUSED`, `Connected` MUST be accepted and MUST install the
anchors at the current frozen playback instant, consuming zero playback time. Race ordering is
specified in §8.

## 5. Boundary semantics

| Deadline | Before boundary | At boundary |
|---|---|---|
| Stale | `9,999 ms` → `STREAMING`; `10,000 ms` → `STREAMING` | `10,001 ms` → `STALE` (strict `>`) |
| Incomplete frame | `14,999 ms` → allowed | `15,000 ms` → `IN_FRAME_TIMEOUT` |
| First map | `29,999 ms` → map accepted | `30,000 ms` → `FIRST_MAP_TIMEOUT` |
| Session cap | `179,999 ms` → event may commit | `180,000 ms` → `SESSION_LIMIT_REACHED` |
| Live connect | `4,999 ms` → `CONNECTING` | `5,000 ms` → `CONNECT_TIMEOUT` |

The stale threshold remains strict `>` because changing it to `>=` would alter live behavior and
violate `REQ-REP-010.1`.

## 6. Playback command semantics

### 6.1 Play

- From inactive/terminal: new generation, reset time/offset/parser/snapshot/counters/anchors.
- While `PLAYING`: no-op.
- While `PAUSED`: reuses the `Resume` path.
- Must not start a synthetic connect timeout.

### 6.2 Pause

Atomic under the repository lock:

1. Commit the running playback segment.
2. Freeze the clock.
3. Gate source emission.
4. Set replay `PAUSED`.
5. Preserve connection, parser, offset, snapshot, counters, anchors, generation.
6. Emit the paused diagnostic category (existing `REPLAY_PAUSED`).

Pause must not change connection state, extend any remaining budget, reset any anchor, change any
terminal reason, or increment generation. Suspending or clock-gating watchdog coroutines is
required by §3.1 and is not a budget reset.

### 6.3 Resume

1. Open a new playback segment.
2. Set replay `PLAYING`.
3. Preserve all logical anchors.
4. Evaluate due deadlines at the current playback instant before processing a newly delivered
   event.
5. Continue at the exact fixture byte offset.

### 6.4 Restart

- Valid from `PLAYING`, `PAUSED`, `COMPLETED`, `FAILED`.
- Invalidates the prior generation before starting the new collection.
- Resets all state and anchors.
- Late callbacks from the old generation are discarded by the existing fence.

## 7. Lifecycle semantics

| Event | Synthetic replay | Live LAN |
|---|---|---|
| Rotation / configuration change | Preserve everything; `PLAYING` stays `PLAYING`, `PAUSED` stays `PAUSED`; no reconnect reason | `DISCONNECTED(CONFIG_CHANGE_RECONNECT_REQUIRED)`; map cleared; manual reconnect |
| Background | Implicit pause; freeze clock; preserve state; no auto-resume | `DISCONNECTED(BACKGROUNDED)`; map cleared |
| Foreground | No automatic resume | No automatic reconnect |
| Screen exit | Implicit pause; in-process retention | `IDLE`; map cleared; socket closed |
| Process death | `IDLE` on next start; no persistence | `IDLE`; no persistence |

## 8. Race and precedence

### 8.1 Serialization

All inputs serialize under the existing `stateLock` and generation fence:

1. Reject stale generation.
2. Honor already-committed terminal state.
3. Apply explicit destructive lifecycle action (`Restart`, source switch, explicit stop, close).
4. Evaluate due deadlines using the generation's clock.
5. Process the stream event.
6. Apply pause/resume transition when relevant.
7. Refresh derived age/UI.

### 8.2 Linearization for pause vs event

Whichever acquires the lock first wins:

- Pause first: subsequent `BytesChunk`, `EndOfStream`, and `StreamFailure` events are **rejected**
  for that generation until resume. They are not buffered and not deferred. `Connected` remains
  accepted so session anchors can be installed (§4.2).
- Event first: the event is processed at its playback timestamp, then pause freezes after it.
- Restart first: all old-generation events are discarded.
- Old-generation EOF/error first: a later `Restart` still starts a fresh generation.

The repository MUST enforce rejection itself; it MUST NOT rely on the source honouring `pause()`.
A test double that implements only `LocalTelemetryStreamSource` will continue to emit.

### 8.3 Equal deadlines (preserved, not redefined)

Base tie behavior is preserved exactly: `SESSION_CAP` wins any tie; otherwise the first-considered
kind wins, and consideration order is `FIRST_MAP_TIMEOUT`, then `IN_FRAME_TIMEOUT`, then
`SESSION_CAP` (`LocalMapRepository.kt` `801-815`). REP-001 does not introduce a new ordering,
because doing so would change a reachable live terminal reason and violate `REQ-REP-010.2`.
A `FIRST_MAP` / `IN_FRAME` tie is reachable when the first partial byte arrives at exactly
`connectedAt + 15,000 ms`.

### 8.4 Committed error

An already committed `ERROR` remains authoritative over a later session cap, for both domains.

### 8.5 Pause at a boundary

- Pause at playback `14,999 ms` with a partial frame: freezes before timeout.
- Pause presented at playback `>= 15,000 ms`: the in-frame timeout commits first.
- Pause at map age `10,000 ms`: freezes in `STREAMING`; stale occurs only after resume advances
  playback to `10,001 ms`.

## 9. Data and API concept (implementation guidance, not authorization)

### 9.1 Clock domain

```kotlin
enum class SessionClockDomain { LIVE_MONOTONIC, SYNTHETIC_PLAYBACK }
```

### 9.2 Playback clock

```kotlin
enum class ReplayClockState { RESET, RUNNING, FROZEN, TERMINAL }

data class ReplayClockSnapshot(
    val generationId: Long,
    val state: ReplayClockState,
    val accumulatedPlayedMs: Long,
    val runningSegmentStartedLiveMs: Long?
)

interface ReplayPlaybackClock {
    fun startGeneration(liveNowMs: Long)
    fun pause(liveNowMs: Long)
    fun resume(liveNowMs: Long)
    fun freezeTerminal(liveNowMs: Long)
    fun elapsedMs(liveNowMs: Long): Long
    fun reset()
}
```

### 9.3 Deadline context

```kotlin
data class SessionDeadlineContext(
    val clockDomain: SessionClockDomain,
    val sessionStartedClockMs: Long?,
    val connectStartedClockMs: Long?,
    val connectedClockMs: Long?,
    val firstPartialByteClockMs: Long?,
    val lastValidMapClockMs: Long?
)
```

Field names that imply elapsed realtime must be domain-neutral after implementation, or the
domain must be unambiguous from the owning generation.

### 9.4 Repository state

Additive fields only:

```kotlin
data class LocalMapRepositoryState(
    // existing fields unchanged
    val clockDomain: SessionClockDomain,
    val sessionClockElapsedMs: Long   // playback elapsed for SYNTHETIC_PLAYBACK
)
```

The single observable name for logical replay time is **`sessionClockElapsedMs`**. Test plans,
matrix rows, and this design must use that name; "playback elapsed" is prose only. Do not expose
raw live timestamps to the UI. The UI consumes derived `mapAgeMs` and labels.

### 9.5 Ownership

- `SyntheticReplayTelemetrySource` continues to own fixture loading, hashing, byte order, offset,
  and pause gating.
- `LocalMapRepository` owns the playback clock, deadline anchors, deadline evaluation, playback
  FSM, generation fencing, and terminal state.
- The source must not define product time semantics.

## 10. UI and labels

| Condition | Required label |
|---|---|
| Synthetic playing | `PLAYING (SYNTHETIC REPLAY — NOT LIVE)` |
| Synthetic paused while `STREAMING` | `PAUSED (SYNTHETIC REPLAY)` |
| Synthetic paused while `STALE` | `PAUSED (SYNTHETIC REPLAY)` — never bare `STALE` |
| Synthetic paused while `CONNECTING` | `PAUSED (SYNTHETIC REPLAY)` — never bare `CONNECTING` |
| Synthetic paused while `WAITING_FOR_MAP` | `PAUSED (SYNTHETIC REPLAY)` — never bare `WAITING FOR FIRST MAP` |
| Synthetic EOF with map | `DISCONNECTED / STALE` + `SYNTHETIC REPLAY` badge |
| Synthetic EOF without map | `DISCONNECTED — No valid map received` |
| Synthetic error with map | `ERROR / STALE (<code>)` |
| Synthetic error without map | `ERROR (<code>)` |
| Live streaming | `STREAMING (LIVE)` |
| Live stale | `STALE` |
| Live session cap with map | `DISCONNECTED / STALE (180s session limit)` |

Map age for synthetic replay derives from playback time and freezes while paused. Auxiliary and
trajectory counters remain raw counts and never reset freshness. Accessibility text derives from
the source badge plus the state label: it must name `SYNTHETIC REPLAY` and must contain no positive
`LIVE` claim. It is not required to contain the literal `NOT LIVE`.

## 11. Invariants

| ID | Invariant |
|---|---|
| `REP-001-I01` | No deadline compares anchors across clock domains. |
| `REP-001-I02` | `clockDomain` is immutable within a generation. |
| `REP-001-I03` | While `PAUSED`, playback elapsed is constant. |
| `REP-001-I04` | No synthetic deadline transition may occur solely due to live elapsed time while paused. |
| `REP-001-I05` | Resume preserves remaining budgets; it never resets them. |
| `REP-001-I06` | Restart resets playback time and all anchors to a new generation. |
| `REP-001-I07` | Staleness depends only on last valid map age. |
| `REP-001-I08` | Synthetic `isLive` is always `false`. |
| `REP-001-I09` | Event-boundary deadline checks precede event processing. |
| `REP-001-I10` | Terminal state is monotonic per generation. |
| `REP-001-I11` | Replay clock state is in-memory only; no persistence. |
| `REP-001-I12` | Live behavior is unchanged. |
| `REP-001-I13` | No `delay()` computation, elapsed value, or due-deadline comparison mixes a playback anchor with a live `nowMs`, or vice versa. |
| `REP-001-I14` | While `PAUSED`, stream events for the current generation are rejected by the repository itself. |
| `REP-001-I15` | Playback time is monotonic non-decreasing; negative deltas clamp to `0`. |

## 12. Rejected alternatives

| Alternative | Why rejected |
|---|---|
| Disable all synthetic deadlines | Unbounded malformed/custom fixture replay; hides real stalls |
| Cancel watchdogs on pause and restart full durations on resume | Grants fresh budget; violates exact resume |
| Subtract total pause duration from each anchor | Error-prone with repeated pauses and mixed domains |
| Keep live time but suppress `STALE` while paused | Map age and remaining budget become ambiguous; immediate stale/error after long pause |
| Fix only the UI label | Leaves incorrect state transitions and possible cap termination |
| Move replay into a separate repository | Duplicates the FSM and risks divergence |

## 13. Migration and compatibility

- No schema, storage, permission, or dependency change.
- Public UI entry points stay stable; `playOrResumeReplay()` may remain a façade that dispatches to
  explicit Play/Resume internally.
- Existing tests remain valid; only additive tests are proposed.
- No change to `policies/`, `verification/`, APK, or CI.

## 14. Rollout and hard stops

1. Human approval of `REP001_REQUIREMENTS.md` and this design.
2. Human approval of `REP001_VALIDATION.md` and the regression matrix.
3. Separate implementation authorization with an allowed-path manifest.
4. RED evidence captured on base `68d2aea` before any production edit.
5. GREEN evidence with all pre-existing tests passing unchanged.
6. Human review and merge authorization.

Hard stop: no production implementation may begin until steps 1–4 are satisfied.

## 15. Residual ambiguity

- Exact combined paused/stale UI wording requires product approval if the freeze design is not
  adopted; the recommended design avoids the combined state entirely.
- Screen-exit retention is specified as in-process only; durable persistence is out of scope.
- The `CONNECTING` label for synthetic replay is retained for minimal scope; it does not imply a
  socket or a connect deadline.

On 2026-11-30 QuanCters approved a bounded handoff for the packaged synthetic replay source. Use a rendezvous flow. Its collector may hold one current-generation data or terminal event through pause, delivering it once under the repository lock after resume. Connected remains immediate. Stop, restart and close invalidate the handoff. Live and non-cooperative sources retain the signed rejection and fencing rules. Separate producer and consumer schedulers must demonstrate zero paused maps, a single fixture read and exact EOF or typed failure on resume.

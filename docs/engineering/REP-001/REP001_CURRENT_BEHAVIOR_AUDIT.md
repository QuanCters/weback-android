# REP-001 — Current Behavior Audit (Synthetic Replay Clock Semantics)

| Field | Value |
|---|---|
| Change ID | `REP-001` |
| Audit status | `COMPLETE — READ-ONLY` |
| Revision | `1.1.0` (post-independent-review corrections) |
| Canonical base | `68d2aea811b554a3a9dff4f9b02fe88394fd4c80` |
| Worktree | `.worktrees/rep-001-replay-clock` |
| Branch | `spec/REP-001-replay-clock` |
| Evidence branch (publication target) | `fct-004c-candidate` |
| Session directory | `sessions/50f0e8c8-d6f2-4fa9-ab82-f6d291d0723d/` |
| Confirmed finding | `R3-FIND-02` (L05-R3 residual findings) |
| Production edits in this stage | `0` |
| Tests / builds / ADB / hardware run | `NONE` (not authorized) |

## 1. Scope and evidence basis

This audit reconstructs the behavior present at the canonical base. It is based on static
inspection of the repository only. No production code, APK, policy, CI, hardware, or L05-R4
worktree was touched.

Evidence read:

- `specs/constitution.md` (`C-002`, `C-003`, `C-004`, `C-008`, `C-009`, `C-012`).
- `specs/tech-stack.md` (pinned Kotlin/Compose/coroutines/test stack).
- `docs/reference/RE_BASELINE.md`.
- `specs/changes/LOC-001/requirements.md` (`AC-505.1`, `AC-505.2`, `AC-508.1`).
- `specs/changes/LOC-001/design.md` (§3.1 normative FSM, §3.3 budgets and races).
- `specs/changes/LOC-001/validation.md` (`TEST-LOCAL-512`, `TEST-LOCAL-513`, `TEST-LOCAL-518`, `TEST-LOCAL-519`).
- `specs/changes/LOC-001/tasks.md` (`Task 4` / `L03A`, `Task 6` / `L04B`).
- `sessions/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_R3_RESIDUAL_FINDINGS_REGISTER.json` (`R3-FIND-02`).
- `LocalMapRepository.kt`, `LocalMapModels.kt`, `SyntheticReplayTelemetrySource.kt`,
  `MapViewModel.kt`, `MapScreen.kt`, `MainActivity.kt`, `MonotonicClock.kt`,
  `OfflineAppContainer.kt`.
- Existing replay, deadline, lifecycle, truthfulness, and activity tests.

## 2. Ownership map

The implementation has three distinct owners. Confusing these owners is the root of the defect.

| Concern | Owner | Evidence |
|---|---|---|
| Fixture byte pacing and emission gate | `SyntheticReplayTelemetrySource` | `app/src/main/java/com/weback/robot/protocol/local/SyntheticReplayTelemetrySource.kt` |
| Connection/freshness FSM, session generation, deadline anchors, watchdog jobs, replay playback state | `LocalMapRepository` | `app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt` |
| Presentation labels and control enablement | `MapViewModel` / `MapScreen` | `app/src/main/java/com/weback/robot/ui/map/MapViewModel.kt`, `MapScreen.kt` |
| Configuration-change vs background distinction | `MainActivity` | `app/src/main/java/com/weback/robot/MainActivity.kt` (`53-62`) |
| Clock injection point | `OfflineAppContainer` / `AppContainer` | `app/src/main/java/com/weback/robot/core/OfflineAppContainer.kt` (`18-28`, `65`) |

Key consequence:

> **Pause is implemented only at the byte-emission layer. The repository's monotonic
> freshness and deadline clocks are not paused, rebased, or source-differentiated.**

## 3. Current replay state machine

### 3.1 Enums

`LocalMapConnectionState` — `LocalMapModels.kt` `12-20`:

```text
IDLE, CONNECTING, WAITING_FOR_MAP, STREAMING, STALE, DISCONNECTED, ERROR
```

`SyntheticReplayPlaybackState` — `LocalMapModels.kt` `71-77`:

```text
IDLE, PLAYING, PAUSED, COMPLETED, FAILED
```

These are orthogonal. Active connection states are `CONNECTING | WAITING_FOR_MAP | STREAMING |
STALE` (`LocalMapRepository.kt` `1026-1030`). Because `STALE` counts as active, `Pause` is accepted
from `STALE`, which makes `PAUSED + STALE` a reachable combined state today.

### 3.2 Current transitions

| Event | Current behavior | Evidence |
|---|---|---|
| `Play` from `IDLE`/terminal | New generation; replay `PLAYING`; source reset; fresh framer/decoder; state cleared | `LocalMapRepository.kt` `159-205`, `207-234` |
| `Play` while `PAUSED` and connection active | In-place resume; replay `PLAYING`; no generation change; no offset reset | `LocalMapRepository.kt` `219-233` |
| **`Play` while `PLAYING`** | **Falls through to `startSession()` → new generation, byte offset `0`, parser/snapshot/counters cleared. Play-while-playing is effectively a restart today.** | `LocalMapRepository.kt` `207-234` (in-place branch requires `PAUSED`) |
| `Pause` while `PLAYING` and connection active (including `STALE`) | Source `pause()`; replay `PAUSED`; connection unchanged; `mapAgeMs` sampled once from the live monotonic clock | `LocalMapRepository.kt` `236-254` |
| `Restart` | Switches to synthetic if needed; logs `REPLAY_RESTARTED`; unconditional `startSession()`; new generation; offset returns to `0` | `LocalMapRepository.kt` `256-270`, `159-205`; `SyntheticReplayTelemetrySource.kt` `93-99` |
| `Stop` | `IDLE` / `USER_STOPPED`; snapshot cleared | `LocalMapRepository.kt` `271-276`, `693-710` |
| Clean EOF with at least one map | `DISCONNECTED` / `REMOTE_EOF`; replay `COMPLETED`; snapshot retained | `LocalMapRepository.kt` `565-606` |
| Clean EOF with zero maps | `DISCONNECTED` / `EOF_BEFORE_FIRST_MAP`; replay `FAILED`; no snapshot | `LocalMapRepository.kt` `577-604` |
| Codec error | `ERROR` / `CODEC_ERROR`; replay `FAILED`; prior valid snapshot may be retained | `LocalMapRepository.kt` `641-671` |
| Asset load/digest failure | `ERROR` / `ASSET_LOAD_FAILED`; replay `FAILED` | `SyntheticReplayTelemetrySource.kt` `64`, `67`, `70`, `77`; mapping at `LocalMapRepository.kt` `615` |
| Rotation / configuration change while synthetic | No-op; replay, snapshot, and jobs survive | `LocalMapRepository.kt` `325-335`; `MainActivity.kt` `53-62` |
| Background while playing | Source `pause()`; replay `PAUSED`; connection/snapshot retained; watchdogs remain active | `LocalMapRepository.kt` `302-321` |
| Screen exit while synthetic | Source `pause()`; replay `PAUSED`; connection/snapshot retained | `LocalMapRepository.kt` `278-300` |
| Screen exit while live | `IDLE` / `USER_STOPPED`; map cleared; source closed | `LocalMapRepository.kt` `278-300` |
| Stream event while `PAUSED` | **Not rejected.** `handleEndOfStreamLocked` and `handleStreamFailureLocked` check only active connection state and generation, not `replayState`. A non-gating source delivering `EndOfStream` while paused produces `PAUSED → COMPLETED` (`DISCONNECTED/REMOTE_EOF`). | `LocalMapRepository.kt` `565`, `607` |

### 3.3 Current long-pause outcomes

While `PAUSED`, repository jobs and anchors are unchanged. The source only blocks future chunks and
EOF (`SyntheticReplayTelemetrySource.kt` `88-99`). Therefore:

| Pause point | Current eventual outcome |
|---|---|
| After a complete map, age > 10,000 ms | `STREAMING` becomes `STALE` while replay remains `PAUSED` |
| Before first map, elapsed >= 30,000 ms | `WAITING_FOR_MAP` becomes `ERROR` / `FIRST_MAP_TIMEOUT`; replay `FAILED` |
| With an incomplete frame, elapsed >= 15,000 ms | Active state becomes `ERROR` / `IN_FRAME_TIMEOUT`; replay `FAILED` |
| Elapsed >= 180,000 ms | `DISCONNECTED` / `SESSION_LIMIT_REACHED`; replay `COMPLETED` if a map exists, otherwise `FAILED` |
| Resume after any terminal transition | Play path no longer matches in-place resume; a new generation starts |

`pauseReplay()` samples `mapAgeMs` once but does not stop `monitorStaleness`, cancel `firstMapJob`,
cancel `sessionCapJob`, or change any deadline anchor (`LocalMapRepository.kt` `236-254`).
`refreshClock()` evaluates deadlines and then staleness without checking `replayState`
(`LocalMapRepository.kt` `337-347`, `741-772`). `MapScreen` invokes `refreshClock()` on `ON_RESUME`
(`MapScreen.kt` `53-66`), so a long background pause is reconciled immediately on foreground,
before the user can press Resume.

## 4. Clock and deadline inventory

### 4.1 Clocks

| Clock | Implementation | Domain | Pausable |
|---|---|---|---|
| Live monotonic | `MonotonicClock` → `System.nanoTime() / 1_000_000` by default | Elapsed monotonic time for the process | No |
| Coroutine scheduler | `delay(...)` inside source and watchdogs | Dispatch time only; not a product clock | No |
| Replay logical | **Does not exist** | — | — |

Evidence: `app/src/main/java/com/weback/robot/core/MonotonicClock.kt` `6-15`;
`LocalMapRepository.kt` `38-46`; source `delay` at `SyntheticReplayTelemetrySource.kt` `91-95`.

Note: `AC-508.1` names `elapsedRealtimeMs()`, while the base implementation is
`System.nanoTime()`. Both are monotonic; neither is wall-clock. REP-001 must not change this.

The repository stores raw monotonic anchors:

- `sessionStartedElapsedMs`
- `connectDeadlineStartedElapsedMs`
- `connectedElapsedMs`
- `partialFrameStartedElapsedMs`
- `lastValidMapElapsedMs` (in state)

Evidence: `LocalMapRepository.kt` `66-73`; `LocalMapModels.kt` `124-142`.

### 4.2 Deadline matrix as implemented

| Deadline | Value | Anchor | Source-specific today? | Enforced by |
|---|---:|---|---|---|
| Connect | 5,000 ms | session start | **Live only** | `connectTimeoutJob` (`196-200`), event-boundary check |
| First map | 30,000 ms | `Connected` | No | `firstMapJob` (`396-399`), event-boundary check |
| Stale | 10,000 ms, strict `>` | last valid map | No | `staleJob` (`499-501`), `refreshClock`, event-boundary age update |
| Incomplete frame | 15,000 ms, `>=` | first partial byte | No | `inFrameJob` (`556-558`), event-boundary check |
| Session cap | 180,000 ms, `>=` | `Connected` | No | `sessionCapJob` (`407-410`), event-boundary check |
| Synthetic chunk pace | 40 ms | between chunks | Synthetic only | source `delay` `91-95` |

Constants: `LocalMapRepository.kt` `1033-1038`. Inclusive comparison: `796-815`. Staleness uses
strict `>` (`745`, `775`).

### 4.4 Dual enforcement

Deadlines are enforced by watchdog coroutines **and** synchronously at every stream-event
boundary and `refreshClock()`. Evidence: `LocalMapRepository.kt` `369-373`, `796-855`, `909-970`.

### 4.5 Equal-deadline tie behavior (base)

`evaluateDueDeadlinesLocked` considers `FIRST_MAP_TIMEOUT` (only in `WAITING_FOR_MAP`), then
`IN_FRAME_TIMEOUT`, then `SESSION_CAP`. It replaces the current winner only when strictly earlier,
or when equal and the new kind is `SESSION_CAP` (`LocalMapRepository.kt` `801-815`).

Base tie order is therefore:

```text
SESSION_CAP wins any tie
otherwise the first-considered kind wins: FIRST_MAP_TIMEOUT > IN_FRAME_TIMEOUT > CONNECT_TIMEOUT
```

A `FIRST_MAP` / `IN_FRAME` tie is reachable when the first partial byte arrives at exactly
`connectedAt + 15,000 ms`.

### 4.6 Watchdog time source (critical seam)

All four watchdogs compute:

```text
elapsed  = (clock.elapsedMs() - anchor).coerceAtLeast(0)
waitMs   = (CONST - elapsed).coerceAtLeast(1)
```

Evidence: `LocalMapRepository.kt` `909-970`; staleness loop `775-783`.

If anchors become playback-domain values while `nowMs` stays live, `elapsed` becomes a large
negative, clamps to `0`, and the watchdog sleeps a full constant each iteration. Conversely
`evaluateDueDeadlinesLocked(expectedGen, clock.elapsedMs())` would compare live time against
playback anchors and fire spuriously. If age freezes at exactly `10,000`, the staleness loop
computes `delay(1)` and hot-loops while reading the live clock, entering `STALE` from a paused
session.

REP-001 must therefore require that **anchor and `nowMs` come from the same domain in both the
watchdog loops and the evaluator**, not only in the evaluator.

## 5. Current behavior vs normative text

### 5.1 `AC-505.1`

`AC-505.1` requires `Play`, `Pause`, `Restart` scoped to fixture replay
(`specs/changes/LOC-001/requirements.md` line 54). It does not define what pause does to replay
time, freshness, or deadlines. Both "pause only emission" and "pause playback time" satisfy the
literal text.

### 5.2 `AC-505.2`

`AC-505.2` requires truthful source/freshness labels and monotonic receive age
(`requirements.md` line 55). It does not define precedence between playback truth (`PAUSED`) and
connection truth (`STALE`). `MapViewModel` checks `PAUSED` only inside the `STREAMING` branch
(`MapViewModel.kt` `236-243`); the `STALE` branch unconditionally returns `"STALE"`
(`MapViewModel.kt` `244`). `CONNECTING` and `WAITING_FOR_MAP` also ignore `replayState`
(`232-235`), so a replay paused before the first map renders `"WAITING FOR FIRST MAP"` with no
paused identity.

### 5.3 `AC-508.1` — corrected reading (governance-relevant)

`AC-508.1` (`requirements.md` line 78) is scoped to **`LocalMapRepository`** and is **not**
qualified by source kind. It requires the complete FSM including
`Rotation/ConfigChange -> Disconnected(CONFIG_CHANGE_RECONNECT_REQUIRED)` clearing the map, and it
requires monotonic `elapsedRealtimeMs()` with the 5/10/15/30/180-second budgets.

Two consequences the earlier draft of this audit understated:

1. Read literally, `AC-508.1` applies its deadlines and rotation rule to **all**
   `LocalMapRepository` sessions, including synthetic replay. Base already deviates: it returns
   early for synthetic on configuration change (`LocalMapRepository.kt` `325-335`), which
   `AC-508.1` does not exempt, and `design.md` §3.3 says synthetic replay "preserves replay state
   across `Activity.recreate()`" (`design.md` `265`).
2. `design.md` §3.3 calls 180,000 ms the "max **live** session cap" (`design.md` `263`), implying a
   live scope that `AC-508.1` does not state.

**The normative corpus is internally inconsistent, not merely silent.** `requirements.md` is
source-agnostic; `design.md` §3.1/§3.3 is partly live-scoped and partly replay-specific.

Governance consequence: REP-001 cannot simply "clarify" the text by editing a frozen approved
change. It requires a separately authorized normative amendment. REP-001 in this stage does **not**
modify `specs/changes/LOC-001/` and records that amendment as a hard precondition
(`REQ-REP-012`).

### 5.4 Exact specification gap

The missing normative mapping is:

> **For `sourceKind == SYNTHETIC_REPLAY`, how does `SyntheticReplayPlaybackState.PAUSED`
> interact with the repository's monotonic freshness and deadline clocks, and which document has
> authority over the answer?**

Unspecified or contradictory today:

1. Does paused wall time count toward the 10,000 ms stale threshold?
2. Does it count toward the 30,000 ms first-map deadline?
3. Does it count toward the 15,000 ms absolute incomplete-frame deadline?
4. Does it count toward the 180,000 ms session cap?
5. Does displayed map age freeze during pause?
6. Can a paused replay transition to `STALE`?
7. Can a paused replay terminate as `SESSION_LIMIT_REACHED`?
8. Which label wins when playback is `PAUSED` and connection is `STALE`, `CONNECTING`, or
   `WAITING_FOR_MAP`?
9. How do repeated pause/resume intervals accumulate?
10. How do background pause, screen-exit pause, and rotation interact with replay time?
11. Are stream events delivered while `PAUSED` rejected by the repository? Base checks only active
    connection state and generation in `handleEndOfStreamLocked` / `handleStreamFailureLocked`
    (`LocalMapRepository.kt` `565`, `607`), so a non-gating source can drive `PAUSED → COMPLETED`.

## 6. Confirmed defect mapping (`R3-FIND-02`)

| Finding element | Audit confirmation |
|---|---|
| Stale watchdog fires while synthetic replay is paused | Confirmed: `monitorStaleness` loops independently of `replayState` (`LocalMapRepository.kt` `765-783`) |
| Bare `STALE` overwrites paused label | Confirmed: `MapViewModel.kt` `244` precedes any paused check |
| Resume does not restore `STREAMING` immediately | Confirmed: resume only sets replay `PLAYING`; connection remains `STALE` until a new valid map (`LocalMapRepository.kt` `219-233`, `454-500`) |
| Session cap can terminate paused replay | Confirmed: `sessionCapJob` is not cancelled on pause (`LocalMapRepository.kt` `407-410`, `873-904`) |
| `PAUSED + STALE` reachable | Confirmed: `isActiveSessionState()` includes `STALE` (`LocalMapRepository.kt` `1026-1030`) |
| Existing test misses sustained pause | Confirmed: pause is immediately followed by resume before the clock advances past 10 s (`LocalMapTruthfulnessUiTest.kt` `305-355`) |
| Live LAN safety unaffected | Confirmed: live source has no pause control and keeps 5/10/15/30/180-second behavior |

## 7. Current test coverage relevant to this defect

### 7.1 Covered

- Source pause blocks chunks and EOF (`SyntheticReplayTelemetrySourceTest.kt` `85-125`).
- Valid replay, EOF, zero-map rejection (`LocalMapRepositoryTest.kt` `47-133`).
- Malformed before/after map and absolute 15 s trickle (`LocalMapRepositoryTest.kt` `222-274`).
- Replay UI play/pause/resume/restart (`LocalReplayViewerTest.kt` `57-115`).
- Truthful labels and clock jumps while playing (`LocalMapTruthfulnessUiTest.kt` `273-421`).
- Live 5/10/15/30/180 s boundaries and event races (`LocalTimeoutAndEofTest.kt` `60-730`).
- Live lifecycle teardown (`LocalLifecycleTeardownTest.kt` `66-344`).
- Synthetic recreation (`OfflineLocalMapActivityNavigationTest.kt` `148-350`).

### 7.2 Gaps

1. No sustained-pause test across 10,000 ms or 180,000 ms.
2. No exact `10,000 ms` stale-equality assertion in either domain. Existing live stale assertions
   are at `10,001` / `11,500` / `12,000`, never exactly `10,000`
   (`LocalMapRepositoryTest.kt` `186-196`; `LocalTimeoutAndEofTest.kt` `149-171`).
3. No replay-specific exact first-map, incomplete-frame, or session-cap boundary.
4. No test where the fake monotonic clock jumps without scheduler advancement during replay.
5. No test for `PAUSED + STALE` label precedence, nor for `PAUSED + CONNECTING` or
   `PAUSED + WAITING_FOR_MAP`.
6. No test for rotation while actively playing or while paused.
7. No test that a non-gating source delivering `EndOfStream` or `StreamFailure` while `PAUSED` is
   rejected.
8. No test for restart from `STALE`, or restart from `PAUSED` at a partial frame.
9. No test that session cap with **no valid map** yields replay `FAILED`.
10. Existing synthetic repository tests use a **non-advancing** injected clock
    (`LocalMapRepositoryTest.kt` `49-100`). They pass because the live clock is frozen; any
    implementation that seeds playback time from a wall or uptime source would break them.

Existing tests are strong for live safety and must remain untouched.

## 8. Blast radius and risks

| Risk | Assessment |
|---|---|
| Live LAN safety regression | High impact; mitigated by explicit domain isolation and the unchanged live suite |
| Watchdog cross-domain arithmetic | High; see §4.6; must be specified explicitly for `waitAndFire*` and `monitorStaleness` |
| Accidentally disabling all replay deadlines | Medium; explicitly rejected by this audit |
| **Pre-`Connected` synthetic window** | **Residual risk.** `connectTimeoutJob` is live-only (`196-200`), `connectDeadlineStartedElapsedMs` is `null` for synthetic (`170-174`), and first-map/cap jobs start only after `Connected` (`388-410`). A synthetic source that never emits `Connected`, or a very large custom fixture whose whole-file read plus SHA-256 runs before emission (`SyntheticReplayTelemetrySource.kt` `58-82`), has **no installed deadline**. Bounded in practice by packaged-asset control and by explicit Stop/Restart/close, but not by a timer. |
| Resume after long pause granting a fresh budget | Medium; spec must forbid budget reset |
| Multiple pause epochs drifting | Medium; require accumulation, not per-anchor subtraction |
| Rotation resetting playback time | Medium; require repository-scoped clock survival |
| Label regression / false LIVE | High visibility; exact label table required |
| Test weakening | Prohibited by `C-008`; all existing assertions preserved |
| Policy/CI impact | None proposed; `policies/` and `verification/` untouched |
| L05-R4 interference | None; separate worktree, no hardware/ADB/APK |

## 9. Audit conclusion

Base is internally consistent for **live** sessions. For **synthetic replay** it conflates two
concepts:

- fixture emission progress (pausable), and
- session freshness/deadline time (not pausable).

The normative corpus is also internally inconsistent about which source the deadlines govern
(§5.3). `R3-FIND-02` is confirmed as real code behavior and a real specification gap. The narrow
remediation is an explicit replay playback clock that advances only while replay is `PLAYING`,
together with a separately governed amendment that partitions deadlines by source, while
preserving the live monotonic safety clock and every live deadline unchanged.

Design: `REP001_DESIGN.md`. Verification: `REP001_VALIDATION.md` and
`REP001_REGRESSION_MATRIX.json`. Governance precondition: `REQ-REP-012`.

## 10. Audit limitations

- Static inspection only; no execution, instrumentation, or bytecode-level dynamic tracing.
- No physical device, ADB, APK, or network access.
- The L05-R3 register is used as accepted finding evidence, not re-litigated.
- Line references are to base `68d2aea`. Citation ranges were re-checked in revision `1.1.0`; a
  few multi-line ranges may be off by a small margin and the cited symbol name is authoritative.
- This document makes no claim that the proposed behavior is already implemented.

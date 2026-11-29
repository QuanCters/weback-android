# REP-001 — Requirements: Source-Specific Replay Clock Semantics

| Field | Value |
|---|---|
| Change ID | `REP-001` |
| Revision | `1.1.0` (post-independent-review corrections) |
| Status | `DRAFT — SPECIFICATION ONLY, AWAITING HUMAN APPROVAL` |
| Risk tier | `T2` (offline UI/state behavior; no network, no safety surface) |
| Canonical base | `68d2aea811b554a3a9dff4f9b02fe88394fd4c80` |
| Supersedes | Nothing |
| Modifies in this stage | **Nothing** under `specs/changes/LOC-001/` |
| Required precondition | Separately authorized `LOC-001` normative amendment (see `REQ-REP-012`) |
| Related finding | `R3-FIND-02` |
| Live behavior change | **None** |
| Production code change in this stage | **None** |

## 1. Problem statement

Synthetic replay (`SYNTHETIC_REPLAY`) currently shares the live LAN session clock. Pausing replay
stops fixture byte emission but does not stop map-age progression, staleness, the first-map
deadline, the absolute incomplete-frame deadline, or the 180-second session cap. A paused replay
can therefore become `STALE` or terminate as `SESSION_LIMIT_REACHED`, and the paused identity can
be masked by a bare `STALE` label (`R3-FIND-02`).

`AC-508.1` is scoped to `LocalMapRepository` and is **not** restricted to live LAN. It therefore
applies its deadlines and its rotation rule to synthetic replay too, while `design.md` §3.3 calls
180,000 ms the "max live session cap" and exempts synthetic replay from configuration-change
teardown. The corpus is internally inconsistent.

REP-001 cannot resolve that by editing a frozen approved change. It must be preceded by a
separately authorized `LOC-001` normative amendment (`REQ-REP-012`). This document specifies the
target behavior that amendment must legalise; it does not itself amend anything.

## 2. Goal

Define two explicit clock domains and bind each session generation to exactly one of them:

1. **Live monotonic safety clock** — unchanged for `LIVE_LAN_READ_ONLY`.
2. **Synthetic replay playback clock** — advances only while replay playback is `PLAYING`.

## 3. Non-goals

`REP-001` does **not**:

- Change any live LAN timeout value, comparison, terminal reason, label, or teardown behavior.
- Disable all replay deadlines; malformed or custom fixtures remain bounded.
- Add seek, speed control, looping, timeline scrubbing, or durable persistence.
- Change HOSLAM framing, decoding, buffering, or validation rules.
- Change map retention/clearing for live sessions.
- Add network access, fallback, or capability claims.
- Modify protected policies (`policies/`), verification harness (`verification/`), or CI.
- Modify or weaken any existing test assertion.
- Introduce ADB, hardware, or APK changes in this specification stage.

## 4. Definitions

| Term | Meaning |
|---|---|
| **Live monotonic clock** | `MonotonicClock` over `System.nanoTime()`-based elapsed time; cannot be paused by UI. |
| **Playback clock** | Logical monotonic session time owned by the synthetic replay generation; advances only while `PLAYING`. |
| **Playback elapsed** | Accumulated played milliseconds for the current replay generation, excluding all paused intervals. |
| **Clock domain** | Immutable per-generation tag: `LIVE_MONOTONIC` or `SYNTHETIC_PLAYBACK`. |
| **Active session state** | `CONNECTING`, `WAITING_FOR_MAP`, `STREAMING`, `STALE`. |
| **Implicit pause** | Pause entered via background, screen exit, or any non-user lifecycle path. |
| **Explicit pause** | Pause entered via the `Pause` control. |
| **Session generation** | Monotonic `sessionGeneration` identity that fences late callbacks. |

## 5. Normative requirements

### REQ-REP-001 — Separate clock domains

- **REQ-REP-001.1 (MUST):** Every session generation MUST be bound to exactly one clock domain at
  generation start. The domain MUST NOT change within a generation.
- **REQ-REP-001.2 (MUST):** `LIVE_LAN_READ_ONLY` sessions MUST use the live monotonic clock for
  all deadlines and ages, exactly as today.
- **REQ-REP-001.3 (MUST):** `SYNTHETIC_REPLAY` sessions MUST use the replay playback clock for
  replay freshness, first-map, incomplete-frame, and session-cap deadlines and for displayed map
  age.
- **REQ-REP-001.4 (MUST NOT):** No arithmetic on an anchor from one clock domain may be compared
  against a timestamp from the other domain.

### REQ-REP-002 — Playback clock semantics

- **REQ-REP-002.1 (MUST):** The playback clock MUST start at `0` when a replay generation starts.
- **REQ-REP-002.2 (MUST):** While replay state is `PLAYING`, playback elapsed MUST advance with
  monotonic time.
- **REQ-REP-002.3 (MUST):** While replay state is `PAUSED`, playback elapsed MUST NOT advance.
- **REQ-REP-002.4 (MUST):** `Resume` MUST continue from the exact frozen playback elapsed and MUST
  NOT grant a fresh budget.
- **REQ-REP-002.5 (MUST):** Multiple pause/resume intervals MUST accumulate exactly; paused
  duration MUST contribute exactly `0` playback milliseconds.
- **REQ-REP-002.6 (MUST):** `Restart` MUST create a new generation with playback elapsed `0`.
- **REQ-REP-002.7 (MUST):** Playback clock values MUST be monotonic non-decreasing within a
  generation while not restarted.

### REQ-REP-003 — Deadline classification by source and playback state

For `LIVE_LAN_READ_ONLY`, all existing deadlines remain unchanged.

For `SYNTHETIC_REPLAY`:

| Deadline | `PLAYING` | `PAUSED` |
|---|---|---|
| Connect `5,000 ms` | **Not applicable** — no synthetic connect deadline | Not applicable |
| Stale `10,000 ms` (strict `>`) | Playback clock | Frozen |
| Incomplete frame `15,000 ms` (`>=`) | Playback clock | Frozen |
| First map `30,000 ms` (`>=`) | Playback clock | Frozen |
| Session cap `180,000 ms` (`>=`) | Playback clock | Frozen |

- **REQ-REP-003.1 (MUST):** Synthetic replay MUST NOT start or evaluate a connect timeout.
  `ASSET_LOAD_FAILED` remains `ASSET_LOAD_FAILED`, never `CONNECT_TIMEOUT`.
- **REQ-REP-003.2 (MUST):** A paused synthetic replay MUST NOT transition to `STALE`,
  `FIRST_MAP_TIMEOUT`, `IN_FRAME_TIMEOUT`, or `SESSION_LIMIT_REACHED` solely because live
  monotonic time advanced.
- **REQ-REP-003.3 (MUST):** Synthetic deadlines MUST remain bounded **in playback time after
  `Connected`**; the session cap is retained in playback time and is not disabled. Total live time
  for a replay is intentionally unbounded because pause contributes zero playback time.
- **REQ-REP-003.4 (MUST):** Deadline remaining budget MUST be preserved across pause and resume.
- **REQ-REP-003.5 (MUST):** Auxiliary and trajectory frames MUST continue to increment only their
  counters and MUST NOT reset the stale budget or satisfy first-map acceptance.
- **REQ-REP-003.6 (MUST):** The pre-`Connected` synthetic window is an **accepted residual risk**,
  not a bounded window. It MUST be documented in `REP001_DESIGN.md` §3 and MUST NOT be represented
  as bounded in any evidence. Mitigation is explicit Stop/Restart/close and packaged-asset control;
  introducing a synthetic pre-`Connected` timer is out of scope for REP-001 and requires a
  separate decision.

### REQ-REP-004 — Boundary semantics

Applies to live and synthetic domains using their respective clocks.

| Condition | Required result |
|---|---|
| Map age `9,999 ms` | `STREAMING` |
| Map age `10,000 ms` | `STREAMING` (stale uses strict `>`) |
| Map age `10,001 ms` | `STALE` |
| Incomplete frame elapsed `14,999 ms` | Allowed |
| Incomplete frame elapsed `15,000 ms` | `IN_FRAME_TIMEOUT` before accepting completing bytes |
| First map elapsed `29,999 ms` | First valid map accepted |
| First map elapsed `30,000 ms` | `FIRST_MAP_TIMEOUT` before accepting the map |
| Session elapsed `179,999 ms` | Map/EOF/error may commit |
| Session elapsed `180,000 ms` | `SESSION_LIMIT_REACHED` wins before processing the event |
| Live connect elapsed `4,999 ms` | `CONNECTING` |
| Live connect elapsed `5,000 ms` | `CONNECT_TIMEOUT` |

- **REQ-REP-004.1 (MUST):** The stale comparison MUST remain strictly `> 10,000 ms` to preserve
  existing live semantics.
- **REQ-REP-004.2 (MUST):** First-map, incomplete-frame, session-cap, and live connect
  comparisons MUST remain `>=`.
- **REQ-REP-004.3 (MUST):** Event-boundary evaluation MUST precede event processing.

### REQ-REP-005 — Playback controls

- **REQ-REP-005.1 (MUST):** `Pause` MUST be accepted only for synthetic replay in `PLAYING` with
  an active connection state (`CONNECTING`, `WAITING_FOR_MAP`, `STREAMING`, `STALE`).
- **REQ-REP-005.2 (MUST):** `Pause` MUST atomically freeze the playback clock, block further
  fixture bytes and EOF, set replay `PAUSED`, and preserve connection state, parser buffer, byte
  offset, snapshot, counters, and all deadline anchors.
- **REQ-REP-005.3 (MUST):** `Resume` MUST be accepted only from `PAUSED`; it MUST continue the
  same generation and byte offset.
- **REQ-REP-005.4 (MUST):** `Restart` MUST be valid from `PLAYING`, `PAUSED`, `STALE`,
  `COMPLETED`, and `FAILED`; it MUST invalidate the prior generation and reset time, offset,
  parser, snapshot, counters, acceptance, and anchors.
- **REQ-REP-005.5 (MUST):** `Play` while already `PLAYING` MUST be an idempotent no-op. This is an
  intentional behavior change from base, where play-while-playing starts a new generation.
- **REQ-REP-005.6 (MUST):** `Play` from `COMPLETED`, `FAILED`, or an inactive state MUST create a
  fresh generation from byte `0`.
- **REQ-REP-005.7 (MUST):** While replay is `PAUSED`, the repository MUST reject `BytesChunk`,
  `EndOfStream`, and `StreamFailure` events for the current generation without processing them,
  independently of source-side gating. This prevents a non-gating source from driving
  `PAUSED → COMPLETED` or `PAUSED → ERROR`.
- **REQ-REP-005.7a (MUST):** `Connected` is the sole exception. While `PAUSED`, `Connected` MUST
  still be accepted and MUST install the first-map and session-cap anchors at the current frozen
  playback instant, consuming zero playback time. Discarding it would leave a resumed session with
  no cap deadline, because `SyntheticReplayTelemetrySource` emits `Connected` before its pause gate.
- **REQ-REP-005.7b (MUST):** Session-cap terminal replay state MUST distinguish prior progress:
  `COMPLETED` when at least one valid map was accepted, `FAILED` when none was. This preserves base
  behavior at `LocalMapRepository.kt` `880-905`.
- **REQ-REP-005.8 (MUST):** Pause MUST NOT extend a remaining budget, reset an anchor, or change a
  terminal reason. Suspending or clock-gating watchdog coroutines is required and is not a budget
  reset.
- **REQ-REP-005.9 (MUST):** `Stop` during synthetic replay MUST produce `IDLE(USER_STOPPED)` with
  replay `IDLE` and cleared snapshot, unchanged from base.

### REQ-REP-006 — Truthful labels

- **REQ-REP-006.1 (MUST):** `isLive` MUST remain `false` for every synthetic state, including
  `STALE` and terminal states.
- **REQ-REP-006.2 (MUST):** While replay is `PAUSED`, the primary state label MUST retain explicit
  paused synthetic identity **for every connection state in which pause is accepted**, including
  `CONNECTING`, `WAITING_FOR_MAP`, `STREAMING`, and `STALE`. Bare `STALE`, bare `CONNECTING`, and
  bare `WAITING FOR FIRST MAP` MUST NOT be the sole label while replay is paused.
- **REQ-REP-006.3 (MUST):** The source badge `SYNTHETIC REPLAY` and absence of any positive `LIVE`
  claim MUST hold in every replay state.
- **REQ-REP-006.4 (MUST):** Displayed map age for synthetic replay MUST derive from playback time
  and MUST freeze while paused. If pause is entered from `STALE`, `mapAgeMs` freezes at its current
  playback-derived value and the label remains paused synthetic identity.
- **REQ-REP-006.5 (MUST):** Accessibility text MUST name the source as `SYNTHETIC REPLAY` and MUST
  contain no positive `LIVE` claim. The accessibility summary is derived from the source badge plus
  the state label; it is not required to contain the literal string `NOT LIVE` unless a separate
  copy decision adds it.

### REQ-REP-007 — Lifecycle

- **REQ-REP-007.1 (MUST):** Rotation/configuration change during synthetic replay MUST preserve
  playback state, playback elapsed, byte offset, parser state, snapshot, counters, and anchors.
  `PLAYING` stays `PLAYING`; `PAUSED` stays `PAUSED`.
- **REQ-REP-007.2 (MUST NOT):** Rotation MUST NOT emit `CONFIG_CHANGE_RECONNECT_REQUIRED` for
  synthetic replay.
- **REQ-REP-007.3 (MUST):** Backgrounding an actively playing synthetic replay MUST behave as an
  implicit pause. Foregrounding MUST NOT auto-resume; explicit `Resume` is required.
- **REQ-REP-007.4 (MUST):** Screen exit during synthetic replay MUST behave as an implicit pause
  with in-process retention. No durable persistence is implied.
- **REQ-REP-007.5 (MUST):** Process death MUST NOT restore replay state; a new process starts
  `IDLE`.
- **REQ-REP-007.6 (MUST):** Live background/rotation/screen-exit behavior MUST remain exactly as
  specified today: disconnect, clear map, manual reconnect.

### REQ-REP-008 — EOF and malformed replay

- **REQ-REP-008.1 (MUST):** Clean EOF with at least one valid map MUST produce
  `DISCONNECTED(REMOTE_EOF)`, replay `COMPLETED`, retained snapshot, and no positive `LIVE` claim.
- **REQ-REP-008.2 (MUST):** Clean EOF before any valid map MUST produce
  `DISCONNECTED(EOF_BEFORE_FIRST_MAP)`, replay `FAILED`, no snapshot, and rejected map view.
- **REQ-REP-008.3 (MUST):** Malformed/truncated input MUST fail closed with the existing typed
  codec error, replay `FAILED`, and no partial frame rendering.
- **REQ-REP-008.4 (MUST):** A prior valid snapshot MAY be retained under the existing
  `ERROR / STALE` rule and MUST remain non-live.
- **REQ-REP-008.5 (MUST NOT):** No automatic restart, fallback, recovery, or cloud/simulator
  invocation may occur on replay EOF or error.

### REQ-REP-009 — Race and precedence

- **REQ-REP-009.1 (MUST):** Commands, stream events, lifecycle events, and watchdog callbacks MUST
  serialize under the existing repository state lock and generation fence.
- **REQ-REP-009.2 (MUST):** Deadline tie handling MUST preserve the base rule exactly:
  `SESSION_CAP` wins any tie; otherwise the first-considered kind wins. Consideration order is
  `FIRST_MAP_TIMEOUT`, then `IN_FRAME_TIMEOUT`, then `SESSION_CAP`. This applies identically in
  both clock domains and is **not** a new ordering.
- **REQ-REP-009.3 (MUST):** An already-committed `ERROR` MUST remain authoritative over a later
  session cap.
- **REQ-REP-009.4 (MUST):** A pause presented after a deadline has logically expired MUST not
  suppress that deadline; the deadline commits first.
- **REQ-REP-009.5 (MUST):** A pause committed before a deadline freezes the remaining budget, and
  resume MUST NOT make the deadline immediately due unless playback continues to the boundary.
- **REQ-REP-009.6 (MUST):** Any computation that derives `nowMs`, an elapsed value, a delay, or a
  due-deadline comparison MUST read the anchor and `nowMs` from the **same** clock domain. This
  applies to `waitAndFire*` loops and `monitorStaleness`, not only to the evaluator. A
  cross-domain subtraction that clamps to zero, or a `delay(1)` hot loop, is a MUST-NOT.
- **REQ-REP-009.7 (MUST):** Playback time MUST be monotonic non-decreasing within a generation.
  A negative or backwards delta from the injected clock MUST be clamped to `0`, never produce an
  earlier playback instant or a shorter budget.

### REQ-REP-010 — Preservation of live safety behavior

- **REQ-REP-010.1 (MUST):** Live connect `5,000 ms`, first map `30,000 ms`, stale `10,000 ms`
  (strict `>`), incomplete frame `15,000 ms` from the first byte, and session cap `180,000 ms`
  MUST be unchanged.
- **REQ-REP-010.2 (MUST):** Live terminal reasons, labels, map retention, generation fencing,
  socket close SLA (`<= 1,000 ms`), and no-auto-reconnect MUST be unchanged.
- **REQ-REP-010.3 (MUST):** Live background and rotation teardown MUST be unchanged.
- **REQ-REP-010.4 (MUST):** The replay clock MUST NOT be usable by live sessions and vice versa.

### REQ-REP-011 — Verification integrity

- **REQ-REP-011.1 (MUST):** No existing test, assertion, golden fixture, or coverage threshold may
  be deleted, disabled, or weakened (`C-008`).
- **REQ-REP-011.2 (MUST):** Each new RED test MUST fail on base `68d2aea` for the specified
  behavioral reason before any production change. A test that fails only because a new field or
  method does not yet exist is a **compile dependency**, not RED evidence, and MUST be classified
  separately as `GREEN_ONLY` or `requires_new_api`.
- **REQ-REP-011.3 (MUST):** Expected oracle values MUST be literal and independent of production
  clock constants, production time math, or production label derivation.
- **REQ-REP-011.4 (MUST):** The fake clock and the coroutine scheduler MUST be controlled
  separately so that clock-jump behavior is distinguishable from dispatch behavior.
- **REQ-REP-011.5 (MUST):** Live non-regression tests MUST run unchanged and pass.

### REQ-REP-012 — Governance precondition

- **REQ-REP-012.1 (MUST):** REP-001 requires a separately authorized normative amendment to the
  `LOC-001` specification set because `AC-508.1` is source-agnostic and `design.md` §3.3 is partly
  live-scoped. REP-001 in this stage MUST NOT edit `specs/changes/LOC-001/`.
- **REQ-REP-012.2 (MUST):** No production implementation may begin before that amendment is
  approved and its revision hashes are recorded.
- **REQ-REP-012.3 (MUST):** If the Product Owner or Lead Maintainer instead decides that
  `AC-508.1` already governs replay, REP-001 in its current form is withdrawn rather than
  implemented with an unratified deviation.

## 6. Acceptance criteria

### AC-REP-001 — Pause freezes replay time

Given synthetic replay `PLAYING` with a valid map, when the user pauses and live elapsed time
advances past `10,000 ms` and `180,000 ms`, then:
replay remains `PAUSED`; connection remains `STREAMING`; no `STALE`; no `SESSION_LIMIT_REACHED`;
map age is frozen; no map, counter, or byte offset changes.

### AC-REP-002 — Resume continues exactly

Given a paused replay at playback elapsed `X` with remaining budget `R`, when the user resumes,
then playback continues at `X`; the first accepted map/reference age evaluation uses playback time;
and the deadline does not fire before playback reaches `X + R`.

### AC-REP-003 — Restart resets generation

Given replay in `PLAYING`, `PAUSED`, `STALE`, `COMPLETED`, or `FAILED`, when the user restarts,
then a new generation begins with playback `0`, an empty parser, cleared snapshot and counters, and
old callbacks are discarded. Fixture position restart is verified through the observable
`sessionGeneration` and `mapCount`, not through a byte-offset surface.

### AC-REP-004 — Exact boundaries

Boundary behavior MUST match `REQ-REP-004` exactly for both domains:
`9,999` / `10,000` / `10,001`; `14,999` / `15,000`; `29,999` / `30,000`;
`179,999` / `180,000`; live `4,999` / `5,000`.

### AC-REP-005 — Labels remain truthful

In every replay state, source badge is `SYNTHETIC REPLAY`, `isLive == false`, and no positive
`LIVE` claim appears. While paused, paused identity is never replaced by a bare `STALE`,
`CONNECTING`, or `WAITING FOR FIRST MAP`, including when pause is entered from `STALE`.

### AC-REP-006 — Lifecycle preservation

Rotation while playing or paused preserves playback state and elapsed; background behaves as
implicit pause without auto-resume; screen exit behaves as implicit pause; process death does not
restore replay.

### AC-REP-007 — Malformed and EOF behavior preserved

Clean EOF with a map completes; zero-map EOF fails acceptance; malformed input fails closed with
typed codec error and no partial render; no fallback occurs; no automatic restart occurs after a
terminal state.

### AC-REP-008 — Live safety unchanged

Every live deadline, label, reason, retention rule, teardown SLA, and no-auto-reconnect behavior
is byte-for-byte equivalent to base `68d2aea`. A `pauseReplay()` call against a live source must be
rejected and must not suspend any live deadline.

### AC-REP-009 — Race determinism

Tie handling, committed-error precedence, pause-vs-deadline ordering, paused-event rejection, and
restart-vs-old-callback ordering match `REQ-REP-009`. Anchor and `nowMs` are always same-domain.

### AC-REP-010 — Governance closure

No implementation begins before the `LOC-001` normative amendment required by `REQ-REP-012` is
approved, or before REP-001 is withdrawn if that amendment is refused.

## 7. Constraints and assumptions

- Assumes the repository instance survives `Activity.recreate()` as today; no serialization of
  parser buffers is introduced.
- Assumes `SyntheticReplayTelemetrySource` remains the only synthetic fixture source.
- Assumes no new build variant, dependency, permission, or policy check is required.
- Assumes the existing `LocalMapRepositoryState` public surface can gain clock-domain metadata
  without breaking existing consumers or tests.
- Assumes no hardware, ADB, APK, or network validation is required for this change.
- Assumes pause-accepting sources are the concrete `SyntheticReplayTelemetrySource`. The
  repository currently hard-casts `activeSource as? SyntheticReplayTelemetrySource` before calling
  `pause()` / `resume()`, so a test double implementing only `LocalTelemetryStreamSource` will
  silently no-op. Any new double must either be the concrete class with an injected fixture
  provider, or the interface contract must be widened under separate approval.
- Assumes pre-`Connected` synthetic time remains unbounded (accepted residual risk,
  `REQ-REP-003.6`).

## 8. Risks

| Risk | Mitigation |
|---|---|
| Live regression | Explicit domain isolation + full live suite unchanged |
| Watchdog cross-domain arithmetic | Same-domain rule (`REQ-REP-009.6`) + dedicated oracles |
| Replay deadlines accidentally disabled | Session cap retained in playback time after `Connected`; malformed fixtures still bounded |
| Pre-`Connected` window unbounded | Accepted residual risk; documented, not claimed as bounded |
| Command semantics change (`Play` while playing) | Explicit requirement + dedicated oracle |
| Multiple pause accumulation drift | Single accumulated-played model, not per-anchor subtraction |
| Label regression | Exact label table + truthfulness tests |
| Test weakening | `C-008`; no test modification except adding new tests |
| Race nondeterminism | Serialized lock + generation fence + preserved tie rule |
| Governance: unratified deviation from `AC-508.1` | `REQ-REP-012` hard precondition |

## 9. Open questions requiring human decision

| ID | Question | Recommended answer | Blocking? |
|---|---|---|---|
| `Q-REP-01` | Should paused replay ever be allowed to show `STALE`? | No; pause freezes freshness | Yes |
| `Q-REP-02` | Should foreground auto-resume? | No; explicit `Resume` | Yes |
| `Q-REP-03` | Should the 180 s cap apply to replay at all? | Yes, in playback time | Yes |
| `Q-REP-04` | Should stale remain strict `>` 10,000 ms? | Yes, preserve live semantics | Yes |
| `Q-REP-05` | Should screen-exit retention persist across process death? | No | Yes |
| `Q-REP-06` | What copy is used when pause is entered from `STALE`, `CONNECTING`, or `WAITING_FOR_MAP`? | Reuse `PAUSED (SYNTHETIC REPLAY)`; no new wording | **Yes — blocking** |
| `Q-REP-07` | Is the `LOC-001` amendment authorized? | Yes, small and scoped | **Yes — blocking** |
| `Q-REP-08` | Should `Play` while `PLAYING` become a no-op? | Yes | Yes |

## 10. Traceability summary

| Requirement | Acceptance | Primary validation rows |
|---|---|---|
| `REQ-REP-001` | `AC-REP-008` | `TEST-REP-005`, `TEST-REP-011`, `TEST-REP-012`, `TEST-REP-025`..`TEST-REP-031`, `TEST-REP-033` |
| `REQ-REP-002` | `AC-REP-001`, `AC-REP-002` | `TEST-REP-001`..`TEST-REP-005` |
| `REQ-REP-003` | `AC-REP-001`, `AC-REP-004` | `TEST-REP-007`..`TEST-REP-012`, `TEST-REP-038`, `TEST-REP-042`, `TEST-REP-046`, `TEST-REP-047` |
| `REQ-REP-004` | `AC-REP-004` | `TEST-REP-007`..`TEST-REP-010`, `TEST-REP-014`, `TEST-REP-027E`, `TEST-REP-041` |
| `REQ-REP-005` | `AC-REP-003`, `AC-REP-009` | `TEST-REP-006`, `TEST-REP-018`, `TEST-REP-034`, `TEST-REP-036`, `TEST-REP-040`, `TEST-REP-046` |
| `REQ-REP-006` | `AC-REP-005` | `TEST-REP-019`, `TEST-REP-021`, `TEST-REP-035`..`TEST-REP-037` |
| `REQ-REP-007` | `AC-REP-006` | `TEST-REP-022`..`TEST-REP-024` |
| `REQ-REP-008` | `AC-REP-007` | `TEST-REP-015`..`TEST-REP-017`, `TEST-REP-038`, `TEST-REP-043` |
| `REQ-REP-009` | `AC-REP-009` | `TEST-REP-014`, `TEST-REP-030`, `TEST-REP-036`, `TEST-REP-041`, `TEST-REP-044` |
| `REQ-REP-010` | `AC-REP-008` | `TEST-REP-025`..`TEST-REP-033`, `TEST-REP-041`, `TEST-REP-046` |
| `REQ-REP-011` | All | `TEST-REP-045` |
| `REQ-REP-012` | `AC-REP-010` | Governance record, not a test |

# REP-001 — Validation and Regression Plan

| Field | Value |
|---|---|
| Change ID | `REP-001` |
| Revision | `1.1.0` (post-independent-review corrections) |
| Status | `DRAFT — AWAITING HUMAN APPROVAL` |
| Risk tier | `T2` |
| Canonical base | `68d2aea811b554a3a9dff4f9b02fe88394fd4c80` |
| Related | `REP001_REQUIREMENTS.md`, `REP001_DESIGN.md`, `REP001_REGRESSION_MATRIX.json` |
| Tests executed in this stage | **NONE** (specification only) |

## 1. Verification strategy

The change introduces a second clock domain. Verification must prove:

1. **New behavior:** synthetic replay time freezes on pause and advances only on play.
2. **Exact boundaries:** 9,999 / 10,000 / 15,000 / 30,000 / 180,000 ms, including the
   `Connected`-while-paused case that would otherwise disarm the session cap.
3. **Live non-regression:** every live deadline, label, reason, retention rule, and teardown is
   unchanged.
4. **Governance:** no implementation before the `LOC-001` amendment (`REQ-REP-012`).

Determinism requirements for **new** rows:

- No wall-clock sleeps, real sockets, hardware, ADB, or network.
- Fake monotonic clock owned by the test.
- Coroutine scheduler owned by the test and advanced **separately** from the fake clock.
- Literal expected values; no production constants, production clock math, or production label
  derivation.
- Observable assertions only: public state, counters, snapshot content, terminal reason, source
  kind, `isLive`, UI node text, and invocation counters.

Pre-existing suites are executed unchanged and are **not** required to be virtual-time only.
`LocalLifecycleTeardownTest` uses real loopback sockets with a wall-clock close limit, and
`LocalReplayViewerTest` uses `waitUntil(3_000)`. A flake in those suites must not be attributed to
REP-001 without evidence.

## 2. Oracle design

### 2.1 Test doubles

| Double | Purpose | Constraint |
|---|---|---|
| `FakeClock : MonotonicClock` | Mutable, test-controlled live monotonic time | One instance per run; separate from scheduler |
| `ControlledReplaySource` | Emits explicit `Connected`, `BytesChunk`, `EndOfStream`, `StreamFailure` | **New local double in the new test file.** Existing `MutableClock`/`ControlledStreamSource` are `private` nested classes in `LocalMapRepositoryTest` / `LocalMapTruthfulnessUiTest` and cannot be reused |
| `SyntheticReplayTelemetrySource` (concrete, injected fixture provider) | Required for any assertion that pause actually stops emission | The repository hard-casts `activeSource as? SyntheticReplayTelemetrySource` before `pause()` / `resume()` (`LocalMapRepository.kt` `243`, `289`, `315`), so a bare `LocalTelemetryStreamSource` double is silently not paused |
| `TestDispatcherProvider` + `StandardTestDispatcher` | Virtual scheduling | `app/src/test/java/com/weback/robot/testutils/TestDispatcherProvider.kt` |
| Compose Robolectric harness | Label and accessibility assertions | `LocalMapTruthfulnessUiTest` pattern |

Consequence, stated explicitly: **emission-gating tests must use the concrete source class**;
**event-rejection tests must use a deliberately non-gating double** (`TEST-REP-036`). Do not
conflate the two.

### 2.2 Independence rules

- Stale boundary literals: `9_999`, `10_000`, `10_001`.
- First-map boundary literals: `29_999`, `30_000`.
- In-frame boundary literals: `14_999`, `15_000`.
- Cap boundary literals: `179_999`, `180_000`.
- Live connect boundary literals: `4_999`, `5_000`.
- Expected labels are hardcoded strings.
- Expected replay time is the test's own literal arithmetic, never `sessionClockElapsedMs()` called
  from production to produce the expectation.
- No reference to `LocalMapRepository.STALE_THRESHOLD_MS` or peers.
- Existing live references carry their real literal values (`5_999`/`6_000`, `31_999`,
  `181_999`/`182_000`, `54_999`/`55_000` in `LocalTimeoutAndEofTest`). They are independent
  because they hardcode literals, not because of a label.

### 2.3 Evaluation triggers

A clock mutation alone is not observable. Each assertion is preceded by a documented trigger:

- `refreshClock()` for lifecycle/UI refresh.
- A stream event for event-boundary semantics.
- Scheduler advancement for watchdog semantics.

Clock-jump tests advance the fake clock **without** advancing the scheduler to prove
event-boundary precedence. Watchdog tests must advance **both**, because base recomputes elapsed
from the same frozen clock (`TEST-REP-011` note).

### 2.4 Naming

Logical replay time is observable only as `LocalMapRepositoryState.sessionClockElapsedMs`.
Byte offset is not an observable surface and must not be asserted.

## 3. Test inventory

Classifications are authoritative in `REP001_REGRESSION_MATRIX.json`; the table below must match it.

### 3.1 New tests

| ID | Intent | Classification on base |
|---|---|---|
| `TEST-REP-001` | Playback clock starts at 0, advances only while playing | `GREEN_ONLY` |
| `TEST-REP-002` | Pause freezes age and prevents `STALE` past 10,000 ms live | `RED` |
| `TEST-REP-003` | Resume continues without a fresh budget | `RED` |
| `TEST-REP-004` | Multiple pause epochs accumulate exactly | `RED` |
| `TEST-REP-005` | Long pause past 180,000 ms live does not trigger cap | `RED` |
| `TEST-REP-006` | Restart resets generation/state | `GREEN_GUARD` |
| `TEST-REP-007` | Stale boundary while continuously playing | `GREEN_GUARD` |
| `TEST-REP-007P` | Stale boundary preserved after long pause | `RED` |
| `TEST-REP-008` | First-map boundary while continuously playing | `GREEN_GUARD` |
| `TEST-REP-008P` | First-map budget survives long pause | `RED` |
| `TEST-REP-009` | In-frame boundary while continuously playing | `GREEN_GUARD` |
| `TEST-REP-010` | Cap boundary while continuously playing | `GREEN_GUARD` |
| `TEST-REP-011` | Pause with partial frame; resume preserves budget | `RED` |
| `TEST-REP-012` | Pause before first map; resume preserves budget | `RED` |
| `TEST-REP-013` | AUX/trajectory never reset freshness | `GREEN_GUARD` |
| `TEST-REP-014` | Event-boundary precedence without scheduler advance | `GREEN_GUARD` |
| `TEST-REP-014P` | Event-boundary precedence after long pause | `RED` |
| `TEST-REP-015` | EOF with map → `COMPLETED`, retained | `GREEN_GUARD` |
| `TEST-REP-016` | Zero-map EOF → `FAILED` | `GREEN_GUARD` |
| `TEST-REP-017` | Malformed before/after map | `GREEN_GUARD` |
| `TEST-REP-018` | Command idempotence; play-while-playing keeps generation | `RED` |
| `TEST-REP-019` | Paused identity for `STALE`/`CONNECTING`/`WAITING_FOR_MAP` | `RED` |
| `TEST-REP-020` | Source badge, no positive `LIVE` | `GREEN_GUARD` |
| `TEST-REP-021` | Map-age label frozen during pause | `RED` |
| `TEST-REP-022` | Rotation while playing preserves state | `GREEN_GUARD` |
| `TEST-REP-023` | Rotation while paused preserves frozen age | `RED` |
| `TEST-REP-024` | Background/screen-exit implicit pause freezes age | `RED` |
| `TEST-REP-027E` | Live stale exact equality at 10,000 ms | `GREEN_GUARD` |
| `TEST-REP-032` | Zero simulator/cloud/LAN invocation | `GREEN_GUARD` |
| `TEST-REP-033` | Live rejects `pauseReplay`; all live deadlines stay armed | `GREEN_GUARD` |
| `TEST-REP-034` | Pause entered from `STALE` freezes age and keeps paused label | `RED` |
| `TEST-REP-035` | Paused label in `CONNECTING` / `WAITING_FOR_MAP` | `RED` |
| `TEST-REP-036` | Repository rejects stream events while `PAUSED` | `RED` |
| `TEST-REP-037` | No bare state label while paused | `RED` |
| `TEST-REP-038` | No valid map at cap evaluation → earlier `FIRST_MAP_TIMEOUT`, replay `FAILED` | `GREEN_GUARD` |
| `TEST-REP-039` | Stale recovery on a new map | `GREEN_GUARD` |
| `TEST-REP-040` | Restart from `STALE` | `GREEN_GUARD` |
| `TEST-REP-041` | `FIRST_MAP`/`IN_FRAME` tie keeps `FIRST_MAP_TIMEOUT` | `GREEN_GUARD` |
| `TEST-REP-042` | Asset failure never becomes `CONNECT_TIMEOUT` | `GREEN_GUARD` |
| `TEST-REP-043` | No auto-restart after terminal state | `GREEN_GUARD` |
| `TEST-REP-044` | Backwards clock never extends playback time | `GREEN_ONLY` |
| `TEST-REP-046` | `Connected` accepted while paused; anchors installed, zero playback time | `GREEN_GUARD` |
| `TEST-REP-047` | Resume after long pause still reaches cap at correct budget | `RED` |
| `TEST-REP-048` | Resume before first map preserves exact remaining budget | `RED` |
| `TEST-REP-045` | Mutation audit (process gate) | `NOT_APPLICABLE` |

### 3.2 Existing tests that must pass unchanged

These are **reference checks, not new files**. They must remain byte-identical.

| ID | Existing file | Coverage |
|---|---|---|
| `TEST-REP-025` | `LocalTimeoutAndEofTest.kt` | Live connect 4,999 / 5,000 (test uses 5,999 / 6,000 anchors) |
| `TEST-REP-026` | `LocalTimeoutAndEofTest.kt` | Live first map (31,999 accepted / 32,000 rejected) |
| `TEST-REP-027` | `LocalTimeoutAndEofTest.kt`, `LocalMapRepositoryTest.kt` | Live stale at 10,001 / 11,500 / 12,000 — **not** an exact 10,000 equality |
| `TEST-REP-028` | `LocalTimeoutAndEofTest.kt` | Live in-frame 14,999 / 15,000 (54,999 / 55,000 anchors) and trickle |
| `TEST-REP-029` | `LocalTimeoutAndEofTest.kt` | Live cap 179,999 / 180,000 (181,999 / 182,000 anchors) |
| `TEST-REP-030` | `LocalTimeoutAndEofTest.kt` | Committed error beats cap |
| `TEST-REP-031` | `LocalLifecycleTeardownTest.kt` | Live lifecycle teardown, no auto-reconnect |

The exact live `10,000` equality is **not** covered today; `TEST-REP-027E` adds it.

## 4. RED-before / GREEN-after protocol

For each row classified `RED`:

1. Check out base `68d2aea` in an isolated implementation worktree.
2. Add only the new test file (no production change).
3. Run the targeted test.
4. Capture test identity, failure message, expected vs actual, stack/line, command, exit code.
5. Confirm the failure is **behavioral**, not a compile error for a missing symbol.
6. Apply the production change in a separately authorized step.
7. Re-run the same test; capture GREEN evidence.
8. Re-run the full affected suites; capture no-regression evidence.

Rules:

- A row classified `GREEN_ONLY` that fails to compile on base is **not** RED evidence.
- A row classified `GREEN_GUARD` that passes on base is valid protection but **not** RED evidence.
- A row classified `EXISTING_TEST_REFERENCE` must never be authored or edited.

### 4.1 Expected RED signatures (only rows classified RED)

| ID | Expected base failure |
|---|---|
| `TEST-REP-002` | `expected STREAMING but was STALE` after pause + live clock advance |
| `TEST-REP-003` | state already `STALE` at resume; `map_age_ms` 70000 instead of 10000 |
| `TEST-REP-004` | `map_age_ms` tracks live elapsed; state `STALE` |
| `TEST-REP-005` | `expected PAUSED/STREAMING but was DISCONNECTED(SESSION_LIMIT_REACHED)` |
| `TEST-REP-007P` | `expected STREAMING but was STALE` at resume |
| `TEST-REP-008P` | `expected WAITING_FOR_MAP but was ERROR(FIRST_MAP_TIMEOUT)` during pause |
| `TEST-REP-011` | `IN_FRAME_TIMEOUT` during pause |
| `TEST-REP-012` | `FIRST_MAP_TIMEOUT` during pause |
| `TEST-REP-014P` | frame already timed out during pause |
| `TEST-REP-019` | label `STALE` / `CONNECTING` / `WAITING FOR FIRST MAP` instead of paused identity |
| `TEST-REP-021` | `Map Age: 65000 ms` while paused |
| `TEST-REP-023` | age advances across rotation while paused |
| `TEST-REP-034` | age advances and label is bare `STALE` |
| `TEST-REP-035` | paused label absent in `CONNECTING` / `WAITING_FOR_MAP` |
| `TEST-REP-036` | `PAUSED → COMPLETED` or `PAUSED → ERROR` on a paused event |
| `TEST-REP-037` | at least one state returns a bare label while paused |
| `TEST-REP-018` | second `Play` increments `sessionGeneration` on base |
| `TEST-REP-024` | age follows live time through background and screen exit (64000 ms instead of 4000) |
| `TEST-REP-047` | session already `SESSION_LIMIT_REACHED` before resume |
| `TEST-REP-048` | `FIRST_MAP_TIMEOUT` already fired during the pause |

### 4.2 GREEN criteria

- All targeted tests pass.
- All live suites pass unchanged.
- All existing replay/UI/activity tests pass unchanged.
- No test skipped, ignored, or deleted.
- Changed-file coverage remains at or above the project threshold (80%).

## 5. Boundary matrix (normative)

| Deadline | Just below | At boundary | Domain |
|---|---|---|---|
| Live connect | 4,999 → `CONNECTING` | 5,000 → `CONNECT_TIMEOUT` | live only |
| Stale | 9,999 → `STREAMING` | 10,000 → `STREAMING` | both |
| Stale (above) | — | 10,001 → `STALE` | both |
| Incomplete frame | 14,999 → allowed | 15,000 → `IN_FRAME_TIMEOUT` | both |
| First map | 29,999 → accepted | 30,000 → `FIRST_MAP_TIMEOUT` | both |
| Session cap | 179,999 → event commits | 180,000 → `SESSION_LIMIT_REACHED` | both |
| Paused replay | any live elapsed | no transition | synthetic only |

Notes that must survive review:

- The `15,001` / `30,001` / `180,001` / `5,001` "just above" values are **not** asserted by any
  existing or planned test. They are omitted rather than claimed.
- At exactly `10,000` the state remains `STREAMING` (strict `>`), and `TEST-REP-027E` /
  `TEST-REP-007` are the only rows that prove it.
- At exactly `15,000`, completing bytes lose to the timeout.
- At exactly `30,000`, a first valid map loses to the timeout.
- At exactly `180,000`, EOF/map/error lose to the cap unless an error was already committed.

## 6. Lifecycle, rotation, and long-pause scenarios

| Scenario | Expected |
|---|---|
| Rotation while playing | Same generation, `PLAYING`, no duplicate collection, no reconnect reason (`TEST-REP-022`) |
| Rotation while paused | `PAUSED`, frozen age, no stale, no cap (`TEST-REP-023`) |
| Background while playing | `PAUSED`, no auto-resume on foreground (`TEST-REP-024`) |
| Background while paused | Still `PAUSED` |
| Screen exit | `PAUSED`, in-process retention (`TEST-REP-024`) |
| Long pause (> 6 h simulated) at 14,999 partial | No timeout during pause; timeout only at playback 15,000 (`TEST-REP-011`) |
| Process death | Replay `IDLE`; no persistence (not directly testable in JVM tests; stated as design constraint) |

`TEST-REP-022` and `TEST-REP-023` must use `ActivityScenario.recreate()` with a container-injected
controllable clock (`OfflineAppContainer` accepts `clock` at `18-28` and wires it at `65`).
A bare repository-level `onConfigurationChanged()` call is a no-op duplicate and is not acceptable
evidence.

## 7. Verify-verifier (mutation) plan

Single-fault mutants, isolated temporary workspace, zero mutations in `main`.

| Mutant | Defect | Killers |
|---|---|---|
| `M-REP-01` | Pause does not freeze playback clock | `TEST-REP-002`, `004`, `005` |
| `M-REP-02` | Resume resets stale budget | `TEST-REP-003`, `007P` |
| `M-REP-03` | Synthetic stale uses `>=` | `TEST-REP-007`, `027E` |
| `M-REP-04` | Synthetic cap disabled | `TEST-REP-010`, `047` |
| `M-REP-05` | Resume resets cap | `TEST-REP-047`, `046` |
| `M-REP-06` | Partial-frame anchor cleared on resume | `TEST-REP-011`, `014P` |
| `M-REP-07` | First-map anchor cleared on resume | `TEST-REP-048`, `012` |
| `M-REP-08` | Freeze applied to live source | `TEST-REP-027E`, `033`, `041` |
| `M-REP-09` | Positive `LIVE` label for replay | `TEST-REP-019`, `020`, `037` |
| `M-REP-10` | Stale label beats paused identity | `TEST-REP-019`, `034`, `037` |
| `M-REP-11` | Restart does not bump generation | `TEST-REP-006`, `040` |
| `M-REP-12` | Rotation resets playback time | `TEST-REP-023` |
| `M-REP-13` | Background auto-resumes | `TEST-REP-024`, `037` |
| `M-REP-14` | Playback anchor compared to live clock | `TEST-REP-002`, `005`, `011`, `012`, `048` |
| `M-REP-15` | Old-generation callbacks processed after restart | `TEST-REP-006`, `040`, `043` |
| `M-REP-16` | Live deadlines routed through frozen clock once paused | `TEST-REP-033`, `027E`, `041` |
| `M-REP-17` | Paused stream events processed instead of rejected | `TEST-REP-036` |
| `M-REP-18` | Staleness loop `delay(1)` hot loop against frozen age | `TEST-REP-005`, `002` |

A surviving mutant requires a stronger oracle or a human-approved equivalence proof. Equivalence is
never self-certified.

## 8. Regression preservation

- No existing test file may be edited except by explicit human-approved authorization.
- No assertion may be weakened or removed (`C-008`).
- Defects found in existing tests follow the 10-step lifecycle (`C-009`).
- `TEST-REP-025..031` are the primary live guards.
- `LocalMapRepositoryTest.syntheticValidMixedReplay...` runs with a **non-advancing** injected
  clock. Playback time must derive only from injected `MonotonicClock` deltas, never from a wall or
  uptime source, or that prohibited-to-edit test breaks.

## 9. Commands (planned; not executed in this stage)

```text
./gradlew :app:testDebugUnitTest --tests 'com.weback.robot.app.local.*'
./gradlew :app:testDebugUnitTest --tests 'com.weback.robot.ui.map.*'
./gradlew :app:testLocalUnitTest --tests 'com.weback.robot.app.local.LocalTimeoutAndEofTest'
./gradlew :app:testLocalUnitTest --tests 'com.weback.robot.app.local.LocalLifecycleTeardownTest'
```

No CI rerun is authorized in this stage.

## 10. Evidence to capture at implementation

| Artifact | Content |
|---|---|
| RED log | Test ID, behavioral failure, expected vs actual, command, exit code |
| GREEN log | Same test pass, command, exit code |
| JUnit XML | Test identities and results |
| Diff | Only authorized paths |
| Coverage | Changed-file coverage ≥ 80% |
| Mutation report | Mutant killed/escaped with oracle mapping |
| Live regression | Live suite results unchanged |

## 11. Exit criteria

1. Human approval of requirements, design, validation, matrix, and allowed paths.
2. The `LOC-001` normative amendment required by `REQ-REP-012` is approved.
3. Every row classified `RED` failed on base for the stated behavioral reason.
4. Every new test passes after the fix.
5. All pre-existing tests pass unchanged.
6. Mutation plan executed with no unexplained escape.
7. No live behavior changed.
8. No policy, CI, APK, hardware, ADB, or L05-R4 interaction occurred.
9. Evidence sanitized and published only under the session directory.

## 12. Limitations

- Defines the plan; runs nothing.
- Boundary values derive from the approved normative text at base `68d2aea`.
- UI wording assertions follow the recommended freeze design and `Q-REP-06`.
- Compose tests rely on Robolectric and virtual time; real-device behavior is out of scope.
- Pre-`Connected` synthetic time is unbounded and is **not** covered by any row
  (`REQ-REP-003.6`).

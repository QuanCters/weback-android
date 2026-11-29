# REP-001 — Tasks (Specification-First Execution Plan)

| Field | Value |
|---|---|
| Change ID | `REP-001` |
| Revision | `1.1.0` (post-independent-review corrections) |
| Status | `DRAFT — HARD STOP BEFORE IMPLEMENTATION` |
| Risk tier | `T2` |
| Canonical base | `68d2aea811b554a3a9dff4f9b02fe88394fd4c80` |
| Branch | `spec/REP-001-replay-clock` |
| Production edits allowed now | **No** |
| APK / CI / ADB / hardware | **No** |

## 0. Execution rule

No task below the approval gate may start until:

1. `REP001_REQUIREMENTS.md` is human-approved.
2. `REP001_DESIGN.md` is human-approved.
3. `REP001_VALIDATION.md` and `REP001_REGRESSION_MATRIX.json` are human-approved.
4. `REP001_ALLOWED_PATHS.json` is human-approved.
5. The independent specification review verdict is closed.
6. `Q-REP-01`..`Q-REP-08` are resolved.
7. The `LOC-001` normative amendment required by `REQ-REP-012` is approved.

Implementation tasks are listed for planning completeness only. They are **not authorized**.

## Task 1 — Specification baseline and behavior audit (`S-01`)

- **Status:** `DONE` (revision `1.1.0` after independent review corrections)
- **Deliverable:** `REP001_CURRENT_BEHAVIOR_AUDIT.md`
- **Scope:** read-only reconstruction of the replay FSM, clock ownership, deadline matrix, tie rule,
  watchdog seam, label behavior, lifecycle behavior, and test coverage at base `68d2aea`.
- **Exit criteria:** every claim cites a file or normative section; `R3-FIND-02` mapped to concrete
  code locations; line references mechanically re-verified.

## Task 2 — Normative requirements (`S-02`)

- **Status:** `DONE — PENDING HUMAN APPROVAL`
- **Deliverable:** `REP001_REQUIREMENTS.md`
- **Scope:** `REQ-REP-001`..`REQ-REP-012`, `AC-REP-001`..`AC-REP-010`, open decisions
  `Q-REP-01`..`Q-REP-08`.
- **Exit criteria:** every requirement testable; every acceptance criterion maps to validation
  rows; no live behavior change; governance precondition explicit.

## Task 3 — Technical design (`S-03`)

- **Status:** `DONE — PENDING HUMAN APPROVAL`
- **Deliverable:** `REP001_DESIGN.md`
- **Scope:** two clock domains, playback clock model, deadline classification, pre-`Connected`
  residual risk, same-domain watchdog rule, orthogonal FSMs, paused-event rejection, command
  semantics, lifecycle, races, invariants, rejected alternatives.
- **Exit criteria:** implementable without further product decisions except the listed open
  questions; no protected surface touched.

## Task 4 — Validation and regression plan (`S-04`)

- **Status:** `DONE — PENDING HUMAN APPROVAL`
- **Deliverable:** `REP001_VALIDATION.md`, `REP001_REGRESSION_MATRIX.json`
- **Scope:** deterministic fake-clock tests, adjudicated RED/GREEN classification, exact boundary
  matrix, RED/GREEN protocol, mutation plan, live non-regression references.
- **Exit criteria:** every row has an independent oracle, an evaluation trigger, a literal
  expectation, and a defensible base classification.

## Task 5 — Allowed-path manifest (`S-05`)

- **Status:** `DONE — PENDING HUMAN APPROVAL`
- **Deliverable:** `REP001_ALLOWED_PATHS.json`
- **Scope:** exact files an implementation stage may touch; read-only fixtures; explicit
  protected paths; preconditions including the `LOC-001` amendment.
- **Exit criteria:** manifest covers only replay clock, repository state, view-model label
  precedence, and additive tests.

## Task 6 — Independent specification review (`S-06`)

- **Status:** `DONE` — see `REP001_INDEPENDENT_SPEC_REVIEW.md`
- **Scope:** adversarial review of requirements, design, validation, matrix, and allowed paths by
  two independent reviewers (normative/architecture and verification/tdd).
- **Findings:** round 1 — 6 blocking, 7 high, 5 medium, 4 low on revision `1.0.0`.
  Round 2 re-review confirmed 18 of 20 items closed or downgraded and raised 3 new blocking
  issues, all closed in revision `1.1.0`.
- **Exit criteria:** every blocking finding closed in revision `1.1.0` and dispositioned in
  `REP001_INDEPENDENT_SPEC_REVIEW.md`.

## Task 7 — `LOC-001` normative amendment (`S-07`)

- **Status:** `BLOCKED — AWAITING HUMAN AUTHORIZATION`
- **Deliverable:** authorized amendment PR to `specs/changes/LOC-001/` partitioning deadlines by
  source and exempting synthetic replay from live rotation teardown, or an explicit decision that
  `AC-508.1` already governs replay.
- **Entry criteria:** Task 6 closed; Lead Maintainer authorizes a spec-only amendment.
- **Exit criteria:** amendment approved, merged, and its revision hashes recorded.
- **Hard stop:** implementation cannot begin before this closes (`REQ-REP-012`).

## Task 8 — Human approval gate (`S-08`)

- **Status:** `BLOCKED — AWAITING HUMAN`
- **Required approvers:** Product Owner (scope/behavior) and Lead Maintainer (architecture/policy).
- **Entry criteria:** Tasks 1–7 complete.
- **Exit criteria:** written approval record with approved revision hashes for all artifacts.

## Task 9 — Implementation authorization and isolated worktree (`I-01`)

- **Status:** `NOT AUTHORIZED`
- **Allowed paths:** exactly `REP001_ALLOWED_PATHS.json`.
- **Scope:** new implementation worktree from the approved candidate; no L04B, R4, or L05-R4
  reuse.
- **Exit criteria:** worktree identity recorded, branch created, baseline clean.

## Task 10 — RED tests first (`I-02`)

- **Status:** `NOT AUTHORIZED`
- **Scope:** add only rows classified `RED` in `REP001_REGRESSION_MATRIX.json`. No production
  change.
- **Exit criteria:** each `RED` row fails on base for the documented behavioral reason; `GREEN_ONLY`
  rows are not counted as RED; evidence captured.

## Task 11 — Playback clock and domain binding (`I-03`)

- **Status:** `NOT AUTHORIZED`
- **Scope:** playback clock, immutable clock-domain binding, same-domain reads in the evaluator
  and every watchdog loop.
- **Exit criteria:** `TEST-REP-001`..`TEST-REP-006`, `TEST-REP-014` GREEN; live suites unchanged.

## Task 12 — Pause/resume/restart and paused-event rejection (`I-04`)

- **Status:** `NOT AUTHORIZED`
- **Scope:** freeze on pause, continue on resume, reset on restart, reject paused events, preserve
  budgets.
- **Exit criteria:** `TEST-REP-002`..`005`, `011`, `012`, `014P`, `018`, `036`, `040` GREEN.

## Task 13 — Label truthfulness (`I-05`)

- **Status:** `NOT AUTHORIZED`
- **Scope:** paused synthetic identity in `STREAMING`, `STALE`, `CONNECTING`, `WAITING_FOR_MAP`;
  frozen map age; no positive `LIVE`.
- **Exit criteria:** `TEST-REP-019`, `021`, `034`, `035`, `037` GREEN.

## Task 14 — Lifecycle preservation (`I-06`)

- **Status:** `NOT AUTHORIZED`
- **Scope:** rotation/background/screen-exit per design §7, using container-injected clock.
- **Exit criteria:** `TEST-REP-022`, `023`, `024` GREEN; live lifecycle suite unchanged.

## Task 15 — Boundary and race hardening (`I-07`)

- **Status:** `NOT AUTHORIZED`
- **Scope:** exact 9,999 / 10,000 / 15,000 / 30,000 / 180,000 behavior, preserved tie rule,
  same-domain watchdog rule.
- **Exit criteria:** `TEST-REP-007`..`010`, `013`, `014`, `027E`, `038`, `041` GREEN.

## Task 16 — Full regression and mutation verification (`I-08`)

- **Status:** `NOT AUTHORIZED`
- **Scope:** all affected suites unchanged, mutation plan in an isolated temporary workspace,
  evidence capture.
- **Exit criteria:** zero live regression, zero unexplained mutant escape, all existing tests pass,
  changed-file coverage ≥ 80%.

## Task 17 — Independent review and human merge gate (`I-09`)

- **Status:** `NOT AUTHORIZED`
- **Scope:** independent diff review, evidence audit, human G5/G6 decisions.
- **Exit criteria:** human approval record; no merge performed by an agent.

## Task 18 — Evidence publication (`E-01`)

- **Status:** `DONE` for the specification deliverables (see `REP001_CHECKPOINT.md`)
- **Scope:** sanitized deliverables only, under `sessions/50f0e8c8-d6f2-4fa9-ab82-f6d291d0723d/`,
  published to `fct-004c-candidate` without force-push.
- **Exit criteria:** fast-forward-or-merge update only; concurrent update coordinated; no unrelated
  file touched.

## Dependency graph

```mermaid
graph LR
    S01[Task 1 Audit] --> S02[Task 2 Requirements]
    S01 --> S03[Task 3 Design]
    S02 --> S04[Task 4 Validation]
    S03 --> S04
    S04 --> S05[Task 5 Allowed Paths]
    S05 --> S06[Task 6 Independent Review]
    S06 --> S07[Task 7 LOC-001 Amendment]
    S07 --> S08[Task 8 Human Approval]
    S08 --> I01[Task 9 Authorization]
    I01 --> I02[Task 10 RED]
    I02 --> I03[Task 11 Clock]
    I03 --> I04[Task 12 Pause/Reject]
    I04 --> I05[Task 13 Labels]
    I05 --> I06[Task 14 Lifecycle]
    I06 --> I07[Task 15 Boundaries]
    I07 --> I08[Task 16 Regression/Mutation]
    I08 --> I09[Task 17 Review/merge gate]
```

## Risk tiering

| Task | Tier | Reason |
|---|---|---|
| 1–6 | `T1` | Documentation only |
| 7–8 | `T3` governance | Authority, frozen-spec amendment, human gate |
| 9–15 | `T2` | Offline state/UI behavior; no network |
| 16 | `T2` | Local test execution only |
| 17 | `T3` governance | Human review/merge |
| 18 | `T1` | Sanitized evidence publication |

## Stop conditions

Stop and request a human decision if:

- A requirement conflicts with `AC-508.1` and the amendment is not authorized.
- A live test fails unexpectedly.
- A protected path (`policies/`, `verification/`) must change.
- The implementation would require APK, ADB, hardware, or network.
- A test would need to be weakened or removed.
- The evidence branch update would require a force-push or conflict resolution.
- A new test needs a source interface change to be testable.

# REP-001 — Checkpoint

| Field | Value |
|---|---|
| Change ID | `REP-001` |
| Title | Synthetic Replay Clock Semantics |
| Stage | Specification only |
| Final specification revision | `1.1.0` |
| Checkpoint timestamp | `2026-11-29T14:58Z` (session-local, informational only) |
| Canonical base | `68d2aea811b554a3a9dff4f9b02fe88394fd4c80` |
| Spec worktree | `/home/quan/workspace/project/weback-android/.worktrees/rep-001-replay-clock` |
| Spec branch | `spec/REP-001-replay-clock` |
| Evidence branch | `fct-004c-candidate` |
| Session directory | `sessions/50f0e8c8-d6f2-4fa9-ab82-f6d291d0723d/` |
| Merge into `main` | **Not performed** |
| Force-push | **Not performed** |
| Production source edits | `0` |
| Test edits | `0` |
| APK build / install / diff | `NONE` |
| ADB | `NONE` |
| Physical hardware | `NONE` |
| Network / robot connection | `NONE` |
| CI rerun | `NONE` |
| Protected policy or harness changes | `NONE` |
| L05-R4 interference | `NONE` |
| L04B / R4 worktree reuse | `NONE` |

## 1. Deliverables

All under `sessions/50f0e8c8-d6f2-4fa9-ab82-f6d291d0723d/`.

| # | File | Purpose | Status |
|---|---|---|---|
| 1 | `REP001_CURRENT_BEHAVIOR_AUDIT.md` | Read-only reconstruction of replay FSM, clock ownership, deadline matrix, tie rule, watchdog seam, labels, lifecycle, coverage | `COMPLETE` |
| 2 | `REP001_REQUIREMENTS.md` | `REQ-REP-001`..`REQ-REP-012`, `AC-REP-001`..`AC-REP-010`, `Q-REP-01`..`Q-REP-08` | `COMPLETE — PENDING HUMAN APPROVAL` |
| 3 | `REP001_DESIGN.md` | Two clock domains, playback clock, deadline classification, same-domain watchdog rule, FSMs, lifecycle, races, invariants | `COMPLETE — PENDING HUMAN APPROVAL` |
| 4 | `REP001_VALIDATION.md` | Deterministic fake-clock plan, adjudicated classifications, boundary matrix, RED/GREEN protocol, mutation plan | `COMPLETE — PENDING HUMAN APPROVAL` |
| 5 | `REP001_TASKS.md` | 18 tasks, dependency graph, risk tiers, stop conditions | `COMPLETE` |
| 6 | `REP001_REGRESSION_MATRIX.json` | 52 rows, 18 mutants, machine-readable oracle rules | `COMPLETE — PENDING HUMAN APPROVAL` |
| 7 | `REP001_ALLOWED_PATHS.json` | 10 allowed, 20 read-only, 29 prohibited paths, 8 preconditions | `COMPLETE — PENDING HUMAN APPROVAL` |
| 8 | `REP001_INDEPENDENT_SPEC_REVIEW.md` | Two-round adversarial review record and dispositions | `COMPLETE` |
| 9 | `REP001_CHECKPOINT.md` | This document | `COMPLETE` |

## 2. Substantive conclusions

1. **The defect is confirmed.** Pausing synthetic replay stops fixture emission only.
   `LocalMapRepository` continues to evaluate stale, first-map, in-frame, and session-cap deadlines
   on the live monotonic clock, so a paused replay can become `STALE` or terminate as
   `SESSION_LIMIT_REACHED` (`R3-FIND-02`).
2. **The label defect is separate and joint.** `MapViewModel` consults `replayState` only in the
   `STREAMING` branch, so paused replay renders bare `STALE`, `CONNECTING`, or
   `WAITING FOR FIRST MAP`.
3. **The normative corpus is inconsistent, not merely silent.** `AC-508.1` is source-agnostic,
   while `design.md` §3.3 is partly live-scoped and exempts synthetic from rotation teardown. A
   separately authorized `LOC-001` amendment is a hard precondition.
4. **The chosen design** binds each generation to one immutable clock domain. Live keeps the
   existing monotonic clock. Synthetic uses a playback clock that advances only in `PLAYING` and
   freezes in `PAUSED`. All four post-connect deadlines remain armed in playback time; none is
   disabled.
5. **A critical implementation seam is documented, not hand-waved.** `waitAndFire*` and
   `monitorStaleness` must read the same domain as their anchors, or deadlines either never fire or
   hot-loop on `delay(1)`.
6. **`Connected` must remain accepted while paused.** The source emits it before its pause gate;
   rejecting it would silently disarm the session cap. This was caught in review round 2.
7. **Live behavior is protected by explicit requirements and by existing tests that must not
   change.** No existing assertion is weakened.
8. **Pre-`Connected` synthetic time remains unbounded** and is recorded as an accepted residual
   risk rather than misdescribed as bounded.

## 3. Adjudicated regression matrix summary

| Classification | Count | Meaning |
|---|---|---|
| `RED` | 20 | Fails on base for a stated behavioral reason; valid RED evidence |
| `GREEN_GUARD` | 22 | Passes on base; protects against later divergence; not RED evidence |
| `GREEN_ONLY` | 2 | Needs a new API surface; may not be counted as RED |
| `EXISTING_TEST_REFERENCE` | 7 | Existing tests; must remain byte-identical |
| `NOT_APPLICABLE` | 1 | Process gate (mutation audit) |
| **Total rows** | **52** | |
| Mutants | 18 | Each mapped to at least one killer |

## 4. Review closure

| Round | Verdict | Blocking findings | Status |
|---|---|---|---|
| 1 (`1.0.0`) | `CHANGES_REQUIRED` | 7 blocking, 5 high, 5 medium, 3 low | All addressed in `1.1.0` |
| 2 (`1.1.0`) | `CHANGES_REQUIRED` | 3 new blocking | All addressed in `1.1.0` |

Residual non-blocking items: `R-01` amendment authorization, `R-02` paused-copy decision, `R-03`
pre-`Connected` window, `R-04` activity-level rotation test requirement, `R-05` unreachable mutant,
`R-06` line-reference precision.

## 5. Hard stop status

`REP-001` stops here. The following are **not** authorized and were **not** performed:

- any production source edit;
- any new or modified test;
- any APK build, install, or bytecode diff;
- any ADB or physical hardware interaction;
- any robot or network connection;
- any CI rerun;
- any change under `policies/` or `verification/`;
- any change under `specs/changes/LOC-001/`;
- any merge into `main`;
- any force-push;
- any interaction with the L05-R4 worktree, APK, environment, or execution owner.

## 6. Preconditions for implementation

1. Product Owner approves `REP001_REQUIREMENTS.md`.
2. Lead Maintainer approves `REP001_DESIGN.md` and `REP001_ALLOWED_PATHS.json`.
3. Both approve `REP001_VALIDATION.md` and `REP001_REGRESSION_MATRIX.json`.
4. `Q-REP-01`..`Q-REP-08` resolved, notably `Q-REP-06` (copy) and `Q-REP-07` (amendment).
5. `LOC-001` normative amendment approved and merged (`REQ-REP-012`).
6. RED evidence captured on base `68d2aea` in a new isolated implementation worktree.
7. Independent implementation review scheduled.

## 7. Final verdict

```
REP001_SPEC_READY_FOR_APPROVAL
```

Basis: nine deliverables complete; two independent adversarial review rounds conducted; all
blocking findings closed or explicitly carried forward as implementation preconditions; no
production, test, APK, hardware, CI, policy, or `main` change made; no interference with L05-R4.

The verdict is **for the specification only**. It does not authorize implementation.

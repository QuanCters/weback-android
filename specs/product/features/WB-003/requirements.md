# WB-003 — Synthetic replay clock semantics

The WB IDs below index product outcomes. Implement the complete [REP-001 contract](../../../../docs/engineering/REP-001/REP001_REQUIREMENTS.md) with its acceptance criteria, allowlist, oracles and review dispositions. The [adoption decisions](../../approval-register.md) govern the scoped exceptions. All detailed obligations apply, including those spanning multiple WB outcomes.

Status: PROPOSED_BATCH_SPEC · Priority: P1 · Risk: T2 · Baseline: KNOWN_DEFECT · Activation: LOCAL_ONLY

Dependencies (interface/implementation): WB-001. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Pause replay indefinitely without mislabeling it as stale live telemetry.

## Evidence and uncertainty
R3-FIND-02; AC-505.1/505.2/508.1.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-003-REQ-01
Use source-specific playback time; Pause freezes replay cursor and displayed replay age; Resume continues once from that cursor.

**Acceptance:** Pause at a known frame; advance fake wall clock across 10/15/30/180s; PAUSED and frame stay unchanged; resume next frame once. ([WB-003-VAL-01](validation.md#wb-003-val-01)).

### WB-003-REQ-02
Replay restart clears cursor/counters/old generation; clean EOF is COMPLETED only after valid MAP; malformed or zero-map replay fails.

**Acceptance:** Restart from paused and completed states; fixture with zero maps and corrupt tail gets expected terminal result. ([WB-003-VAL-02](validation.md#wb-003-val-02)).

### WB-003-REQ-03
Keep live deadlines and generation fences unchanged; replay never opens real sockets and labels NOT LIVE in all states.

**Acceptance:** A live fake-clock deadline test still fires; Compose checks playing, paused, error and completed labels and zero transport calls. ([WB-003-VAL-03](validation.md#wb-003-val-03)).

### WB-003-REQ-04
Rotation preserves replay state as existing contract; lifecycle does not convert replay to live.

**Acceptance:** Recreate paused/playing activity and verify cursor ownership and source badge. ([WB-003-VAL-04](validation.md#wb-003-val-04)).

## Non-goals
No new timeout exception for live LAN; no uncontrolled restart.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

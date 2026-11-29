# WB-027 — Cleaning schedules

Status: PROPOSED_BATCH_SPEC · Priority: P1 · Risk: T4 · Baseline: UNCONFIRMED · Activation: EVIDENCE_REQUIRED

Dependencies (interface/implementation): WB-012. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Manage actual device/cloud schedules with explicit time semantics and confirmation.

## Evidence and uncertainty
RE_BASELINE REG-01 REST countdown desired wrapper; FCT-007 roadmap; LF-013.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-027-REQ-01
Distinguish recurring schedules from countdown timers; use only supported modes, timezone/day rules and server/device time contract.

**Acceptance:** Fake clock and fixture for midnight, weekday, DST or timezone change; ambiguous schedule rejected. ([WB-027-VAL-01](validation.md#wb-027-val-01)).

### WB-027-REQ-02
List, create, edit, enable/disable and delete only documented supported operations; require explicit confirmation for movement scheduling.

**Acceptance:** Unsupported operation, cancel and duplicate taps cause zero/one sends as intended; no local automatic job substitutes. ([WB-027-VAL-02](validation.md#wb-027-val-02)).

### WB-027-REQ-03
Display saved schedule only after verified persistence/readback; distinguish local draft and remote schedule.

**Acceptance:** Mock accepted without readback, conflict and delete failure preserve correct status. ([WB-027-VAL-03](validation.md#wb-027-val-03)).

### WB-027-REQ-04
Existing receive-only build cannot schedule actions; automated tests never execute a real future cleaning task.

**Acceptance:** Simulator scheduler fake with no real network; source-set boundary test. ([WB-027-VAL-04](validation.md#wb-027-val-04)).

## Non-goals
No background autonomous dispatch, guessed REST endpoints or timer bypass.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

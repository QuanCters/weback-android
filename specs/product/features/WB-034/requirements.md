# WB-034 — Firmware / alternative local agent compatibility assessment

Status: PROPOSED_BATCH_SPEC · Priority: P3 · Risk: T4 · Baseline: OUT_OF_SCOPE_IMPLEMENTATION · Activation: RESEARCH_ONLY

Dependencies (interface/implementation): WB-001, WB-006. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Document feasibility of future local agent or firmware compatibility without modifying robot.

## Evidence and uncertainty
U01/U09/LF-015; RE_BASELINE out-of-scope MCU/SLAM firmware.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-034-REQ-01
Identify exact model/board/firmware/ABI only from authorized read-only evidence; unknown remains unknown.

**Acceptance:** Evidence register rejects a similar model or generic Linux architecture as compatibility proof. ([WB-034-VAL-01](validation.md#wb-034-val-01)).

### WB-034-REQ-02
Record licensing, safety, verified backup/restore and recovery prerequisites for any future proposal.

**Acceptance:** Checklist missing any prerequisite yields NOT_AUTHORIZED, never install-ready. ([WB-034-VAL-02](validation.md#wb-034-val-02)).

### WB-034-REQ-03
No firmware modification, shell exploitation, flashing or installation in product implementation scope.

**Acceptance:** Review change set and command log for zero firmware writes; feature remains deferred research. ([WB-034-VAL-03](validation.md#wb-034-val-03)).

## Non-goals
No Zigma Free deployment, firmware patch, exploit, root or compatibility guarantee.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

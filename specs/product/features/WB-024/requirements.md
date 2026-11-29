# WB-024 — Room selection and room cleaning

Status: PROPOSED_BATCH_SPEC · Priority: P2 · Risk: T4 · Baseline: UNCONFIRMED · Activation: EVIDENCE_REQUIRED

Dependencies (interface/implementation): WB-012, WB-019. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Allow user selection of confirmed device rooms and supported room-clean request.

## Evidence and uncertainty
LF-013/U03/U06/U08; original mission room partitioning future scope.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-024-REQ-01
Use actual supported room IDs/boundaries and map revision; no invented segmentation presented as device rooms.

**Acceptance:** Unknown room schema and uncalibrated map disable room clean; stale IDs rejected. ([WB-024-VAL-01](validation.md#wb-024-val-01)).

### WB-024-REQ-02
Selection preview is local only; explicit confirm of selected rooms and target required before dispatch.

**Acceptance:** Tap/drag/cancel room selection sends zero; confirmed synthetic contract sends exactly one action. ([WB-024-VAL-02](validation.md#wb-024-val-02)).

### WB-024-REQ-03
Validate selected IDs and map revision immediately before send; reflect reported result not optimistic action.

**Acceptance:** Duplicate, removed, wrong-map rooms and stale capability fail; accepted-but-unconfirmed remains uncertain. ([WB-024-VAL-03](validation.md#wb-024-val-03)).

## Non-goals
No guessed segmentation/control payload or autonomous room motion.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

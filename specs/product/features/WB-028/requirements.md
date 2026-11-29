# WB-028 — Cleaning history

Status: PROPOSED_BATCH_SPEC · Priority: P2 · Risk: T2 · Baseline: UNCONFIRMED · Activation: EVIDENCE_REQUIRED

Dependencies (interface/implementation): WB-010, WB-011. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Show actual cleaning runs and metrics, with privacy-aware data retention.

## Evidence and uncertainty
FCT-007 original roadmap; legacy feature catalog; LF-013.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-028-REQ-01
Read verified history source scoped to selected device; no fabricated runs from live map frames.

**Acceptance:** Mock empty, duplicate, partial, paginated and wrong-device records; history empty when source unavailable. ([WB-028-VAL-01](validation.md#wb-028-val-01)).

### WB-028-REQ-02
Show actual start/end, duration, area and outcome with known units/timezone; unknown fields stay unknown.

**Acceptance:** Malformed time, missing area and inconsistent duration display safe unknown/error. ([WB-028-VAL-02](validation.md#wb-028-val-02)).

### WB-028-REQ-03
Keep history in memory by default unless separate approved retention; deletion only for documented capability and explicit confirm.

**Acceptance:** Relaunch clears unapproved cache; cancelled deletion sends zero; failure preserves row. ([WB-028-VAL-03](validation.md#wb-028-val-03)).

## Non-goals
No raw historical map upload or invented cleaning success.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

# WB-021 — Robot position and heading

Status: PROPOSED_BATCH_SPEC · Priority: P1 · Risk: T3 · Baseline: UNRESOLVED · Activation: EVIDENCE_REQUIRED

Dependencies (interface/implementation): WB-019, WB-020. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Render actual robot pose/heading only from independently supported semantics.

## Evidence and uncertainty
LOC-001 U03/U04/U05; hoslcac body is opaque four bytes.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-021-REQ-01
Determine whether pose and heading exist in a confirmed source; last trajectory point is not automatically current robot pose.

**Acceptance:** Trajectory-only or AUX-only fixture displays pose unavailable; no derived marker. ([WB-021-VAL-01](validation.md#wb-021-val-01)).

### WB-021-REQ-02
Validate pose timestamp, source, map transform, units, axis and heading wrap only for confirmed encoding.

**Acceptance:** Independent examples for cardinal directions, wrap, stale and invalid pose; reject ambiguous semantics. ([WB-021-VAL-02](validation.md#wb-021-val-02)).

### WB-021-REQ-03
Show uncertainty and clear incompatible/stale pose; no marker from fake defaults at origin.

**Acceptance:** Map switch, stale age and invalid geometry remove or visibly mark pose per contract. ([WB-021-VAL-03](validation.md#wb-021-val-03)).

## Non-goals
No interpreting four bytes as angle by guess; no motion decisions from overlay.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

# WB-025 — Zone and spot cleaning

Status: PROPOSED_BATCH_SPEC · Priority: P2 · Risk: T4 · Baseline: UNCONFIRMED · Activation: EVIDENCE_REQUIRED

Dependencies (interface/implementation): WB-012, WB-019. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Create valid user-selected regions/points and issue supported confirmed requests.

## Evidence and uncertainty
LF-013; U03/U08; original mission zone/spot future scope.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-025-REQ-01
Geometry editor requires verified map transform/revision for real dispatch; reject invalid, degenerate, out-of-bounds and unsupported shapes.

**Acceptance:** Synthetic rectangles and points including inverted, zero-area, outside bounds and stale transform; no send. ([WB-025-VAL-01](validation.md#wb-025-val-01)).

### WB-025-REQ-02
Display preview, target and confirmation; editing never sends movement commands.

**Acceptance:** Gesture, undo and cancel produce zero transport calls; explicit confirm produces one fake action. ([WB-025-VAL-02](validation.md#wb-025-val-02)).

### WB-025-REQ-03
Encode units and coordinate order only from model-specific contract; correlate response and reported state.

**Acceptance:** Independent golden fixture with asymmetric points catches axis swaps; timeout does not resend. ([WB-025-VAL-03](validation.md#wb-025-val-03)).

## Non-goals
No guessed coordinate systems or physical test without authorization.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

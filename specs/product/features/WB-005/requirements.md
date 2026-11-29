# WB-005 — Map-first screen and accessibility

The WB IDs below index product outcomes. Implement the complete [UX-001 contract](../../../../docs/engineering/UX-001/UX001_REQUIREMENTS.md) with its acceptance criteria, allowlist, oracles and review dispositions. The [adoption decisions](../../approval-register.md) govern the scoped exceptions. All detailed obligations apply, including those spanning multiple WB outcomes.

Status: PROPOSED_BATCH_SPEC · Priority: P1 · Risk: T2 · Baseline: PARTIAL_EXISTING · Activation: LOCAL_ONLY

Dependencies (interface/implementation): WB-001, WB-002, WB-004. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Usable map-first UI with always reachable Stop Live and truthful capability affordances.

## Evidence and uncertainty
R3-FIND-03, D1/R2 scroll behavior; AC-505.2/510.1.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-005-REQ-01
Keep Stop Live reachable without scrolling during Connecting, WaitingForMap, Streaming and Stale.

**Acceptance:** Compose tests at compact portrait, landscape and enlarged fonts locate an enabled Stop action while canvas is panned. ([WB-005-VAL-01](validation.md#wb-005-val-01)).

### WB-005-REQ-02
Keep target consent and unauthenticated/unencrypted warning visible before connecting; unsupported buttons disabled/labeled.

**Acceptance:** Invalid/changed target and unchecked consent block Connect; unsupported command tap does not invoke transport. ([WB-005-VAL-02](validation.md#wb-005-val-02)).

### WB-005-REQ-03
Map gestures affect only viewport, not robot; reset restores transform; scrolling controls does not move canvas.

**Acceptance:** Synthetic raster screenshot/semantics tests for zoom, pan, reset and scroll; assert no command sends. ([WB-005-VAL-03](validation.md#wb-005-val-03)).

### WB-005-REQ-04
Expose screen-reader state, dimensions, source and freshness; do not rely on color alone; no fabricated overlays.

**Acceptance:** Semantic assertions for live, stale, disconnected, error and synthetic replay; 48dp target checks and no clipping at large font. ([WB-005-VAL-04](validation.md#wb-005-val-04)).

## Non-goals
No new robot control semantics, invented battery or map labels.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

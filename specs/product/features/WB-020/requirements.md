# WB-020 — Trajectory overlay

Status: PROPOSED_BATCH_SPEC · Priority: P1 · Risk: T3 · Baseline: OPAQUE_COUNTS_ONLY · Activation: EVIDENCE_REQUIRED

Dependencies (interface/implementation): WB-019. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Display a validated route aligned with map coordinates.

## Evidence and uncertainty
LOC-001 U04; AC-504.1/504.2; hosltraj slot layout only.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-020-REQ-01
Keep 8-byte trajectory records opaque until exact model-scoped encoding, units and time/order semantics are supported.

**Acceptance:** Arbitrary 8-byte patterns, empty frame and structural invalid length maintain existing codec behavior; no speculative float decode. ([WB-020-VAL-01](validation.md#wb-020-val-01)).

### WB-020-REQ-02
Decode only evidence-backed trajectory profile with bounded point count, invalid-value rejection and correct transform.

**Acceptance:** Independent golden bytes with signed/edge values and invalid/nonfinite points as applicable; verify exact expected coordinates. ([WB-020-VAL-02](validation.md#wb-020-val-02)).

### WB-020-REQ-03
Associate overlay with current map/session/generation and bound retention; clear on incompatible map or source change.

**Acceptance:** Feed delayed trajectory for old generation, map resize and long burst; no mismatched overlay or unbounded history. ([WB-020-VAL-03](validation.md#wb-020-val-03)).

## Non-goals
No assuming float32 from record length, no path steering or robot commands.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

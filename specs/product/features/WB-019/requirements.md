# WB-019 — Map coordinate calibration and occupancy semantics

Status: PROPOSED_BATCH_SPEC · Priority: P1 · Risk: T3 · Baseline: UNRESOLVED · Activation: EVIDENCE_REQUIRED

Dependencies (interface/implementation): WB-002. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Resolve scale, origin, orientation and grayscale semantics while retaining truthful raw raster.

## Evidence and uncertainty
LOC-001 U03/U06; AC-503.2; E-002; metadata bytes 12..27 opaque.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-019-REQ-01
Preserve raw row-major unsigned grayscale map and top-left display origin until calibrated metadata and transform are supported.

**Acceptance:** Independent 3x2 asymmetric fixture verifies pixel order, no flips, no transpose, no ZLIB on LAN. ([WB-019-VAL-01](validation.md#wb-019-val-01)).

### WB-019-REQ-02
Record a model-scoped transform with units, origin, axis directions and uncertainty only after landmark evidence and held-out validation.

**Acceptance:** Independent landmark pairs including held-out points; reject degenerate fits and transformations outside stated tolerance. ([WB-019-VAL-02](validation.md#wb-019-val-02)).

### WB-019-REQ-03
Occupancy classifications are optional and require independent free/obstacle/unknown ground truth; unclassified pixels retain grayscale.

**Acceptance:** Boundary samples with known labels; unmapped values remain unknown, not forced to obstacle/free. ([WB-019-VAL-03](validation.md#wb-019-val-03)).

### WB-019-REQ-04
Invalidate calibration when map identity/geometry changes beyond the verified contract; never use uncalibrated display coordinates for motion.

**Acceptance:** Change dimensions, origin, map ID and generation; stale calibration cannot authorize zone command. ([WB-019-VAL-04](validation.md#wb-019-val-04)).

## Non-goals
No metric inference from pixel counts; no calibration based solely on cloud map transform.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

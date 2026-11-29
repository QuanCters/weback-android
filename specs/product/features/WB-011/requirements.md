# WB-011 — Cleaning duration, area and progress

Status: PROPOSED_BATCH_SPEC · Priority: P2 · Risk: T2 · Baseline: UNCONFIRMED · Activation: EVIDENCE_REQUIRED

Dependencies (interface/implementation): WB-010. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Display actual cleaning metrics and distinguish elapsed app observation from device-reported metrics.

## Evidence and uncertainty
LF-011; original feature inventory to confirm; U07/U03.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-011-REQ-01
Report duration/area/progress only with confirmed units, ranges and source; absent remains unknown.

**Acceptance:** Fixtures with missing, negative, overflow and unknown units reject invalid values. ([WB-011-VAL-01](validation.md#wb-011-val-01)).

### WB-011-REQ-02
Do not derive metric area from raster size or progress from timer unless calibrated contract exists.

**Acceptance:** Uncalibrated map and 64 MAP updates produce no square-meter or percent estimate. ([WB-011-VAL-02](validation.md#wb-011-val-02)).

### WB-011-REQ-03
Bind metrics to device and cleaning session; reset only on confirmed new session, not reconnect.

**Acceptance:** Reconnect same session retains confirmed totals; new session and old delayed event handled deterministically. ([WB-011-VAL-03](validation.md#wb-011-val-03)).

## Non-goals
No invented cleaning completion percentages.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

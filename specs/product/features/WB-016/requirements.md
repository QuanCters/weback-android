# WB-016 — Suction power

Status: PROPOSED_BATCH_SPEC · Priority: P1 · Risk: T4 · Baseline: UNCONFIRMED · Activation: EVIDENCE_REQUIRED

Dependencies (interface/implementation): WB-012. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Read and set supported suction levels with device-confirmed feedback.

## Evidence and uncertainty
Original mission wind_power; LF-011/013; U07/U08; exact model enum unknown.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-016-REQ-01
Populate selectable levels from verified model contract, not generic ordinal assumptions; show unknown current value.

**Acceptance:** Fixture with non-contiguous enum and unknown value: invalid level never sent. ([WB-016-VAL-01](validation.md#wb-016-val-01)).

### WB-016-REQ-02
Set selected value via dispatcher; distinguish pending, reported applied and rejected; do not update confirmed preference optimistically.

**Acceptance:** Mock accepted but no reported update remains pending/uncertain; rejection preserves prior confirmed level. ([WB-016-VAL-02](validation.md#wb-016-val-02)).

### WB-016-REQ-03
Disable changes in disallowed or unknown robot states and when command channel unavailable.

**Acceptance:** Unknown mode, unsupported profile, stale identity and duplicate taps reject before send. ([WB-016-VAL-03](validation.md#wb-016-val-03)).

## Non-goals
No guessed wind_power integer or assumption all models support same levels.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

# WB-029 — Consumables and maintenance

Status: PROPOSED_BATCH_SPEC · Priority: P2 · Risk: T2 · Baseline: UNCONFIRMED · Activation: EVIDENCE_REQUIRED

Dependencies (interface/implementation): WB-010. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Show supported consumable counters and user-confirmed maintenance actions.

## Evidence and uncertainty
Original feature inventory required; U07/U08; no verified consumable fields yet.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-029-REQ-01
Display brush/filter/mop counters only when units and reset semantics are confirmed; no estimated life invented.

**Acceptance:** Missing counter, invalid range and unknown unit display unavailable; no 100% default. ([WB-029-VAL-01](validation.md#wb-029-val-01)).

### WB-029-REQ-02
Reset a maintenance counter only via documented supported mutation and explicit confirmation; readback confirms reset.

**Acceptance:** Cancel, unsupported reset, timeout and stale report do not claim reset. ([WB-029-VAL-02](validation.md#wb-029-val-02)).

### WB-029-REQ-03
Device info and maintenance guidance separate from fault severity and warranty claims.

**Acceptance:** Unknown model displays generic unavailable information, not model-specific instructions. ([WB-029-VAL-03](validation.md#wb-029-val-03)).

## Non-goals
No forced device service/reset, speculative component lifetimes.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

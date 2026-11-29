# WB-017 — Water flow and mop settings

Status: PROPOSED_BATCH_SPEC · Priority: P1 · Risk: T4 · Baseline: UNCONFIRMED · Activation: EVIDENCE_REQUIRED

Dependencies (interface/implementation): WB-012. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Control supported water flow while preventing inappropriate activation.

## Evidence and uncertainty
Original mission water_level 1/2/3 legacy proposal; U07/U08; LF-013.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-017-REQ-01
Enable only confirmed mop/tank-capable device and supported levels; unknown tank/state must not imply safe activation.

**Acceptance:** No tank capability, absent status and unsupported level result in no send. ([WB-017-VAL-01](validation.md#wb-017-val-01)).

### WB-017-REQ-02
Map values via verified model contract; OFF is offered only if supported; never assume zero semantics.

**Acceptance:** Non-contiguous level fixture, unknown OFF and out-of-range values reject. ([WB-017-VAL-02](validation.md#wb-017-val-02)).

### WB-017-REQ-03
Show actual applied setting only on correlated reported state; no resend on timeout.

**Acceptance:** Mock reject, accepted-but-unconfirmed and stale report preserve previous confirmed state. ([WB-017-VAL-03](validation.md#wb-017-val-03)).

## Non-goals
No guessed water commands, unsupervised fluid dispensing or fabricated tank sensors.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

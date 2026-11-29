# WB-012 — Command dispatch foundation

Status: PROPOSED_BATCH_SPEC · Priority: P0 · Risk: T4 · Baseline: SIMULATOR_EXISTING · Activation: EVIDENCE_REQUIRED

Dependencies (interface/implementation): WB-001, WB-006, WB-010. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Extend existing typed command architecture with explicit real/fixture boundaries and acknowledgement semantics.

## Evidence and uncertainty
FCT-002 REQ-CTRL-201..204; U08/U11; AC-510.1.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-012-REQ-01
Reuse existing RobotCommand/state machine where valid; real capabilities require model-scoped contract and trusted binding; never write to HOSLAM 9999.

**Acceptance:** Mock unknown capability, stale binding, read-only channel and wrong device all reject before transport call. ([WB-012-VAL-01](validation.md#wb-012-val-01)).

### WB-012-REQ-02
Serialize admission per device and command ID; explicit Pending, TransportAccepted, Confirmed, Rejected, UnknownOutcome; no optimistic telemetry mutation.

**Acceptance:** Double tap, timeout after send, late ACK and wrong command correlation exercise separate states. ([WB-012-VAL-02](validation.md#wb-012-val-02)).

### WB-012-REQ-03
Cancellation/timeout must not resend or claim physical stop; settle only owned generation; user can see uncertain outcome.

**Acceptance:** Cancel after accepted send; state uncertain and no new dispatch; stale completion ignored. ([WB-012-VAL-03](validation.md#wb-012-val-03)).

### WB-012-REQ-04
Actual physical actions remain explicitly owner-authorized and supervised; simulated tests never target production.

**Acceptance:** Fake dispatcher without authorization rejects movement; simulator test uses only fake transport. ([WB-012-VAL-04](validation.md#wb-012-val-04)).

## Non-goals
No guessed commands, broad remote control, automatic retry or disabling safety guards.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

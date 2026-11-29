# WB-014 — Return to dock

Status: PROPOSED_BATCH_SPEC · Priority: P0 · Risk: T4 · Baseline: SIMULATOR_EXISTING · Activation: EVIDENCE_REQUIRED

Dependencies (interface/implementation): WB-012. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Request supported docking and distinguish returning from confirmed dock/charge.

## Evidence and uncertainty
FCT-002 GoHome static evidence; U08; LF-012.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-014-REQ-01
Enable docking only when selected model, transport and state permit; handle already docked as no-op or explicit rejected per contract.

**Acceptance:** Already docked, unknown status, active command and unavailable dock capability produce no unexpected send. ([WB-014-VAL-01](validation.md#wb-014-val-01)).

### WB-014-REQ-02
Return request does not mark robot docked; reported returning and charging states are separate.

**Acceptance:** Mock accepted transport then returning then charging; absent report remains uncertain. ([WB-014-VAL-02](validation.md#wb-014-val-02)).

### WB-014-REQ-03
Docking failure/cancellation never auto-retries; user can choose next action after current state reconciled.

**Acceptance:** Timeout, rejection and stale event tests; exactly one fake command invocation. ([WB-014-VAL-03](validation.md#wb-014-val-03)).

## Non-goals
No autonomous movement, guessed docking navigation or forced power state.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

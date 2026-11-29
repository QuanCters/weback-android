# WB-009 — Cloud WebSocket and shadow transport

Status: PROPOSED_BATCH_SPEC · Priority: P1 · Risk: T4 · Baseline: PILOT_READ_ONLY · Activation: EVIDENCE_REQUIRED

Dependencies (interface/implementation): WB-006, WB-007, WB-008. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Provide approved cloud transport and reported-state mapping without conflating desired state with physical ACK.

## Evidence and uncertainty
FCT-002/003/004; RE_BASELINE REG-01 and model routing; server acceptance unresolved.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-009-REQ-01
Use approved WSS origin, session token and selected device; read-only pilot remains read-only unless separate writer approved.

**Acceptance:** Mock wrong origin, expired token and wrong thing; no outbound message or cross-device state. ([WB-009-VAL-01](validation.md#wb-009-val-01)).

### WB-009-REQ-02
Decode bounded typed reported-state events; unknown or malformed payload cannot overwrite valid status.

**Acceptance:** Golden synthetic JSON with partial, malformed, oversized and wrong-device events. ([WB-009-VAL-02](validation.md#wb-009-val-02)).

### WB-009-REQ-03
Distinguish flat outbound shadow state from REST desired wrappers; only model-confirmed fields accepted; socket send/ACK is not physical execution.

**Acceptance:** Independent literal fixture comparison, rejected update and transport-only acceptance remain distinct. ([WB-009-VAL-03](validation.md#wb-009-val-03)).

### WB-009-REQ-04
Handle close, cancellation and stale generations; no automatic cross-transport fallback or unattended command resend.

**Acceptance:** Close and late event races; verify no reconnect/send beyond authorized policy. ([WB-009-VAL-04](validation.md#wb-009-val-04)).

## Non-goals
No direct arbitrary MQTT, XMPP fallback, production WebSocket tests in CI.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

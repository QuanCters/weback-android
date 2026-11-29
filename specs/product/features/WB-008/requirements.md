# WB-008 — Device list, selection and management

Status: PROPOSED_BATCH_SPEC · Priority: P1 · Risk: T3 · Baseline: PILOT_PARTIAL · Activation: EVIDENCE_REQUIRED

Dependencies (interface/implementation): WB-001, WB-007. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Show owned devices, selected device and model capabilities; manage only supported account operations.

## Evidence and uncertainty
FCT-003/004 inventory; RE_BASELINE §3, REG-01; UNK-INV-01.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-008-REQ-01
Load typed inventory from approved account API; preserve missing/unknown fields and explicit empty state.

**Acceptance:** Mock empty, duplicate, unknown subtype, malformed record and pagination if documented; no invented robot. ([WB-008-VAL-01](validation.md#wb-008-val-01)).

### WB-008-REQ-02
Selection binds all status/map/control requests to one device; no cross-device leakage or stale results.

**Acceptance:** Switch A to B during delayed A response; B UI unaffected. ([WB-008-VAL-02](validation.md#wb-008-val-02)).

### WB-008-REQ-03
Rename, share, unbind or remove only if documented, authorized and supported; destructive action needs confirmation.

**Acceptance:** Unsupported operation does not send; confirmation cancellation sends zero; success updates only confirmed device. ([WB-008-VAL-03](validation.md#wb-008-val-03)).

### WB-008-REQ-04
Local manual target can be used independently of account sign-in, without storing IP contrary to current contract.

**Acceptance:** Cloud unavailable leaves local viewer accessible; local variant contains no cloud concrete classes. ([WB-008-VAL-04](validation.md#wb-008-val-04)).

## Non-goals
No device discovery scanning, cross-account sharing, guessed endpoints.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

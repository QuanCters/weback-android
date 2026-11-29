# WB-015 — Locate robot

Status: PROPOSED_BATCH_SPEC · Priority: P2 · Risk: T4 · Baseline: UNCONFIRMED · Activation: EVIDENCE_REQUIRED

Dependencies (interface/implementation): WB-012. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Allow an explicit supported locate action without interpreting it as map pose.

## Evidence and uncertainty
LF-012/U08; legacy feature catalog required.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-015-REQ-01
Enable locate only with confirmed model and command semantics; otherwise unavailable.

**Acceptance:** HOSLAM-only or unsupported model has disabled locate and no send. ([WB-015-VAL-01](validation.md#wb-015-val-01)).

### WB-015-REQ-02
Require one user action per request; represent duration/result only if documented; no repeated buzzer or movement.

**Acceptance:** Double tap and timeout do not duplicate command; result not fabricated. ([WB-015-VAL-02](validation.md#wb-015-val-02)).

### WB-015-REQ-03
Locate success is distinct from physical coordinates; no map marker from command ACK.

**Acceptance:** Accepted mock locate response does not update pose fields. ([WB-015-VAL-03](validation.md#wb-015-val-03)).

## Non-goals
No inferred audio playback, arbitrary movement or sound loop.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

# WB-030 — Robot settings and device information

Status: PROPOSED_BATCH_SPEC · Priority: P2 · Risk: T3 · Baseline: UNCONFIRMED · Activation: EVIDENCE_REQUIRED

Dependencies (interface/implementation): WB-001, WB-010. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Show model, firmware, capabilities and documented settings safely.

## Evidence and uncertainty
U01/U07/U08; original legacy model catalog and FCT-003 inventory.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-030-REQ-01
Display model/firmware/board only from owner or verified source, with provenance; no hardware compatibility inference from brand alone.

**Acceptance:** Missing firmware and unknown board produce unknown values; no unsupported capability unlocked. ([WB-030-VAL-01](validation.md#wb-030-val-01)).

### WB-030-REQ-02
List supported settings such as sound/language/DND only if observed model supports them; separate local UI preferences.

**Acceptance:** Unknown setting disabled; changing app language never sends device command. ([WB-030-VAL-02](validation.md#wb-030-val-02)).

### WB-030-REQ-03
For device setting mutations require WB-012 verified command path and explicit consent; show readback.

**Acceptance:** Mock unsupported value, reject, conflict and pending vs applied states. ([WB-030-VAL-03](validation.md#wb-030-val-03)).

## Non-goals
No factory reset, firmware install, unverified voice commands or serial leakage.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

# WB-018 — Cleaning mode selection

Status: PROPOSED_BATCH_SPEC · Priority: P1 · Risk: T4 · Baseline: UNCONFIRMED · Activation: EVIDENCE_REQUIRED

Dependencies (interface/implementation): WB-012. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Expose only supported automatic, spot, edge or other actual model modes.

## Evidence and uncertainty
Legacy feature inventory; U08/LF-013; exact Rapido R8S supported modes unknown.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-018-REQ-01
Capability registry defines per-model modes and preconditions; mode names are display labels, not wire values.

**Acceptance:** Unknown mode disabled, duplicate display labels do not map to same wire value accidentally. ([WB-018-VAL-01](validation.md#wb-018-val-01)).

### WB-018-REQ-02
Separate setting selection from starting movement unless contract requires combined action and user confirms.

**Acceptance:** Selecting UI mode alone sends nothing; explicit confirmed action sends one verified fake command. ([WB-018-VAL-02](validation.md#wb-018-val-02)).

### WB-018-REQ-03
Render reported active mode and errors without optimistic success.

**Acceptance:** Mock mismatched reported mode shows uncertain/rejected as defined, not applied. ([WB-018-VAL-03](validation.md#wb-018-val-03)).

## Non-goals
No assumptions of edge/spot/room support.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

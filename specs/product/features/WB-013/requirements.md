# WB-013 — Start, pause, resume and stop cleaning

Status: PROPOSED_BATCH_SPEC · Priority: P0 · Risk: T4 · Baseline: SIMULATOR_EXISTING · Activation: EVIDENCE_REQUIRED

Dependencies (interface/implementation): WB-012. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Support model-verified cleaning lifecycle with separately evidenced Stop semantics.

## Evidence and uncertainty
FCT-002 observed Clean/Pause/GoHome tokens for cloud; U08; LF-012.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-013-REQ-01
Start and Resume require fresh eligible status, explicit intent and supported transition; existing simulator threshold does not automatically define firmware policy.

**Acceptance:** Mock low battery/fault/unknown state and valid transitions; rejected commands produce zero sends. ([WB-013-VAL-01](validation.md#wb-013-val-01)).

### WB-013-REQ-02
Pause and Stop are distinct if device supports them; Stop Live never means Stop Cleaning; do not substitute Pause for undocumented Stop.

**Acceptance:** Unknown Stop disabled; Stop Live closes observer only; literal independent fixture for each confirmed action. ([WB-013-VAL-02](validation.md#wb-013-val-02)).

### WB-013-REQ-03
Each action waits for correlated reported device state or documented ACK; show pending/uncertain on timeout.

**Acceptance:** Mock transport accepted without state update stays not-confirmed; late/duplicate messages fenced. ([WB-013-VAL-03](validation.md#wb-013-val-03)).

### WB-013-REQ-04
Physical test requires owner-approved action, safe area and known stop method; one deliberate command at a time.

**Acceptance:** Offline fake end-to-end start/pause/resume/stop paths and negative unsupported checks; hardware result remains NOT_RUN. ([WB-013-VAL-04](validation.md#wb-013-val-04)).

## Non-goals
No guessed Stop token, repeated movement or commands on real hardware by default.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

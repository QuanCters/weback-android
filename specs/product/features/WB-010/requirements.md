# WB-010 — Robot status and battery telemetry

Status: PROPOSED_BATCH_SPEC · Priority: P0 · Risk: T3 · Baseline: SIMULATOR_ONLY_OR_PARTIAL · Activation: EVIDENCE_REQUIRED

Dependencies (interface/implementation): WB-001. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Show real battery, charge, operation, docking and fault status only from verified sources.

## Evidence and uncertainty
LF-011/U07; FCT-002 simulated RobotState; cloud pilot status semantics separate.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-010-REQ-01
Model battery as Unknown or a validated 0..100 percent value; charging, operational and fault enums retain unknown states.

**Acceptance:** Inputs -1, 0, 100, 101, absent and unknown status code: invalid/absent never shown as 0 or idle. ([WB-010-VAL-01](validation.md#wb-010-val-01)).

### WB-010-REQ-02
Each field carries source, selected device, age and validity; stale values visibly stale; partial updates do not clear unrelated known fields without contract.

**Acceptance:** Mock partial updates and old-device event; fake clock age threshold; no stale field used as fresh. ([WB-010-VAL-02](validation.md#wb-010-val-02)).

### WB-010-REQ-03
Use evidenced read-only adapter for local or cloud, otherwise show unavailable. AUX/TRAJ counters do not imply battery/fault.

**Acceptance:** HOSLAM-only source produces no battery/status; confirmed fixture maps exact known fields. ([WB-010-VAL-03](validation.md#wb-010-val-03)).

### WB-010-REQ-04
Fault UI shows safe known label or unknown code; no invented severity or troubleshooting claim.

**Acceptance:** Unknown fault code and error recovery render distinct states; no physical command triggered. ([WB-010-VAL-04](validation.md#wb-010-val-04)).

## Non-goals
No interpreting raster or opaque bytes as battery, no speculative telemetry endpoints.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

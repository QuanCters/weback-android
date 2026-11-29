# WB-033 — Product dashboard, navigation and integration

Status: PROPOSED_BATCH_SPEC · Priority: P1 · Risk: T2 · Baseline: PARTIAL_EXISTING · Activation: LOCAL_ONLY

Dependencies (interface/implementation): WB-001, WB-005. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Integrate coherent product navigation with truthful feature states and minimal friction.

## Evidence and uncertainty
README, FCT-002 dashboard, LOC-001, UX/OBS proposals.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-033-REQ-01
Dashboard offers local viewer and explicitly available cloud/device flows; selected source always visible.

**Acceptance:** Navigation tests with local-only, offline simulator, cloud unavailable and supported mock device profiles. ([WB-033-VAL-01](validation.md#wb-033-val-01)).

### WB-033-REQ-02
Status, control, settings, schedule, history and diagnostics screens show loading, empty, error, unavailable and confirmed states.

**Acceptance:** Compose table-driven states and navigation/back behavior; unsupported screen cannot invoke transport. ([WB-033-VAL-02](validation.md#wb-033-val-02)).

### WB-033-REQ-03
Keep Stop Live reachable during active observation; state-changing controls require their own capability and confirmation, not map consent.

**Acceptance:** Local map consent does not authorize Clean; navigating away tears down observer according to LOC-001. ([WB-033-VAL-03](validation.md#wb-033-val-03)).

### WB-033-REQ-04
Use accessible labels, responsive layouts and centralized strings; do not introduce unapproved analytics or permissions.

**Acceptance:** Compact/landscape/font tests; manifest and dependency comparison detects unexpected additions. ([WB-033-VAL-04](validation.md#wb-033-val-04)).

## Non-goals
No fake controls, marketing claims of full parity or new vendor assets.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

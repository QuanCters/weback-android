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

**TU-01 — selected clarification (2026-12-06):** Once the pilot Emergency Disconnect control has been brought fully into view, asynchronous cleanup-result insertion must preserve its full readability and operability without requiring another scroll. This applies to that already-visible control during the cleanup-result insertion transition. It does not require exact pixel-coordinate preservation, exact scroll-offset equality, a permanently fixed/sticky control, or a global no-scroll rule for all pilot controls. Existing Stop Live requirements apply independently. Pilot Emergency Disconnect, network-admission revocation and physical robot stopping are different operations and must not be conflated.

This is a prospective explicit product requirement clarification, not a retrospective finding that the earlier implementation violated an explicit continuous-visibility contract or proof of the historical canonical failure's cause. Preserve pending and completed-state usability, all original visibility/full-label/ellipsis/text-line containment (0.5 px), touch-target, nonoverlap, locale, viewport and font-scale obligations. See the TU-01 verification design under WB-033-VAL-04.

## Non-goals
No fake controls, marketing claims of full parity or new vendor assets.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

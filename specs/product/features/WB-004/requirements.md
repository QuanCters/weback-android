# WB-004 — Local diagnostic inspector

The WB IDs below index product outcomes. Implement the complete [OBS-001 contract](../../../changes/OBS-001/requirements.md) with its acceptance criteria, allowlist, oracles and review dispositions. The [adoption decisions](../../approval-register.md) govern the scoped exceptions. All detailed obligations apply, including those spanning multiple WB outcomes.

Status: PROPOSED_BATCH_SPEC · Priority: P1 · Risk: T3 · Baseline: MISSING · Activation: LOCAL_ONLY

Dependencies (interface/implementation): WB-002, WB-003. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Expose privacy-safe terminal diagnostics and explicit copy/export.

## Evidence and uncertainty
D2 terminal-state evidence; LocalDiagnosticLogger memory-only; R3 and OBS-001 proposals.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-004-REQ-01
Expose source, state, reason, typed codec/stream codes, counters, generation and monotonic duration; unavailable metrics stay Unknown.

**Acceptance:** Inject all terminal enums and verify exact display; unavailable byte count is not zero. ([WB-004-VAL-01](validation.md#wb-004-val-01)).

### WB-004-REQ-02
Bound event history to existing 200-entry limit and 512-character sanitized event contract; reject stale-generation events.

**Acceptance:** Emit 201 events and a late old event; retain newest permitted entries only; no sensitive content. ([WB-004-VAL-02](validation.md#wb-004-val-02)).

### WB-004-REQ-03
User can copy a sanitized report on explicit action; no automatic export or persistence across process death.

**Acceptance:** Clipboard fake receives only allowlisted fields after tap; startup and background produce no export. ([WB-004-VAL-03](validation.md#wb-004-val-03)).

### WB-004-REQ-04
No raw IP, SSID/MAC, auth material, raster bytes, exception text or stack trace; preserve existing memory-only privacy.

**Acceptance:** Adversarial secret/IPv4/IPv6/Unicode/exception/map inputs never appear in UI or report; inspect sandbox and logger API. ([WB-004-VAL-04](validation.md#wb-004-val-04)).

## Non-goals
No global logcat, crash uploader, silent file logging or claims of process-death recovery.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

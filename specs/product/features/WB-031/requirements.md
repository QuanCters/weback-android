# WB-031 — BLE and SoftAP provisioning

Status: PROPOSED_BATCH_SPEC · Priority: P2 · Risk: T4 · Baseline: UNCONFIRMED · Activation: EVIDENCE_REQUIRED

Dependencies (interface/implementation): WB-001, WB-006. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Provide secure supported onboarding for an owner-controlled robot, not speculative legacy provisioning.

## Evidence and uncertainty
RE_BASELINE REG-02/03; original FCT-008 roadmap; BLE 86-character legacy slicing not byte-safe.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-031-REQ-01
Identify supported provisioning transport and model; request only required runtime permissions on explicit user action.

**Acceptance:** Denied permissions, unknown model and unsupported transport give clean UI and zero network operations. ([WB-031-VAL-01](validation.md#wb-031-val-01)).

### WB-031-REQ-02
Credentials entered by user are never logged or persisted; secure transport is required or a separate explicit approved legacy risk decision.

**Acceptance:** Secret-bearing mock and exception fixtures produce redacted output; no fallback to global cleartext. ([WB-031-VAL-02](validation.md#wb-031-val-02)).

### WB-031-REQ-03
Fragmentation must be bounded by verified byte/envelope contract, not blindly by legacy UTF-16 count; preserve Unicode safely.

**Acceptance:** Independent ASCII/multibyte/boundary fixtures assert exact length and reassembly; invalid chunks reject. ([WB-031-VAL-03](validation.md#wb-031-val-03)).

### WB-031-REQ-04
Provisioning, reset or Wi-Fi changes require separate owner authorization and rollback; never automatically touch existing configured robot.

**Acceptance:** Fake state machine cancel/timeout/partial failure restores client state; no real network in CI. ([WB-031-VAL-04](validation.md#wb-031-val-04)).

## Non-goals
No automatic reprovisioning, Wi-Fi credential leakage, guessed BLE writes or legacy insecure fallback.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

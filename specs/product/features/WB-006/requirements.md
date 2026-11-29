# WB-006 — Device identity and local transport trust

Status: PROPOSED_BATCH_SPEC · Priority: P0 · Risk: T4 · Baseline: READ_ONLY_TRUST_EXISTING · Activation: EVIDENCE_REQUIRED

Dependencies (interface/implementation): WB-001. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Define a separate trusted identity binding for future physical commands.

## Evidence and uncertainty
U01/U11; AC-507.1/507.2; existing local unauthenticated TCP notice.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-006-REQ-01
Read-only identity remains operator-confirmed; IP/MAC match is not cryptographic authentication.

**Acceptance:** A matching IP with mismatching bound identity cannot unlock a real command channel. ([WB-006-VAL-01](validation.md#wb-006-val-01)).

### WB-006-REQ-02
For each real command transport define endpoint, identity evidence, authorization, freshness and invalidation; no trusted profile from a guessed model.

**Acceptance:** Expired, changed or unknown identity fails closed before dispatch; simulator still works. ([WB-006-VAL-02](validation.md#wb-006-val-02)).

### WB-006-REQ-03
Bind command permissions to selected device/session and approved capability profile; revoke on target change or disconnect.

**Acceptance:** Switch devices mid-request; old completion cannot affect new selection. ([WB-006-VAL-03](validation.md#wb-006-val-03)).

### WB-006-REQ-04
If secure local identity mechanism is unavailable, mark local physical commands BLOCKED, not magically trusted.

**Acceptance:** Registry fixture with unauthenticated HOSLAM only exposes read-only MAP; no writer is constructed. ([WB-006-VAL-04](validation.md#wb-006-val-04)).

## Non-goals
No MAC-only authentication claim, certificate bypass, LAN probing or new writes.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

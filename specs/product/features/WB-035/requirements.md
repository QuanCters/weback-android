# WB-035 — Product candidate build and final assurance

Status: PROPOSED_BATCH_SPEC · Priority: P0 · Risk: T4 · Baseline: DEFERRED_ASSURANCE · Activation: FINAL_ONLY

Dependencies (interface/implementation): WB-033. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Produce a usable candidate and later close deferred assurance before release.

## Evidence and uncertainty
Constitution C-006/C-012/C-013; AC-510.2/510.3; R2/R3/D2; existing policies.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-035-REQ-01
Candidate build reports implemented, blocked, unsupported and hardware-pending features distinctly; no all-features-done if gaps remain.

**Acceptance:** Machine-readable matrix with blocked feature fails FULL_PARITY claim but permits clearly labeled development candidate. ([WB-035-VAL-01](validation.md#wb-035-val-01)).

### WB-035-REQ-02
Run compilation and batched existing required checks for actual integration; bind commit/tree/APK hashes and actual logs.

**Acceptance:** Candidate with failing required check cannot merge; old APK evidence cannot be reattributed to new binary. ([WB-035-VAL-02](validation.md#wb-035-val-02)).

### WB-035-REQ-03
Deferred assurance register retains exact closure criteria: full L05 wire evidence, raster hashes for live-update claims, WAN evidence, intermittent failure, relevant hardware and release assurance.

**Acceptance:** Missing evidence remains DEFERRED/INCONCLUSIVE; release eligibility remains false. ([WB-035-VAL-03](validation.md#wb-035-val-03)).

### WB-035-REQ-04
After implementation, run separately authorized final HIL, risk-based full regression, security/privacy review and protected release process.

**Acceptance:** No release until applicable checks and owner approval; historical functional PASS remains scoped to old APK. ([WB-035-VAL-04](validation.md#wb-035-val-04)).

## Non-goals
No automated publish/merge, no hardening claim without evidence, no forced completion of unsupported features.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

# WB-026 — No-go zones and virtual walls

Status: PROPOSED_BATCH_SPEC · Priority: P2 · Risk: T4 · Baseline: UNCONFIRMED · Activation: EVIDENCE_REQUIRED

Dependencies (interface/implementation): WB-012, WB-019. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Edit supported boundaries without misrepresenting them as enforced safety barriers.

## Evidence and uncertainty
LF-013/U03/U08; original mission virtual forbidden walls future scope.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-026-REQ-01
Display draft vs confirmed device boundary distinctly; unverified support never claims enforcement.

**Acceptance:** Mock edit, rejected update and stale report leave prior confirmed boundary unchanged. ([WB-026-VAL-01](validation.md#wb-026-val-01)).

### WB-026-REQ-02
Validate geometry, count, revision, units and map association according to confirmed device limits.

**Acceptance:** Intersecting/zero-length/out-of-bounds/wrong-map examples are rejected as specified. ([WB-026-VAL-02](validation.md#wb-026-val-02)).

### WB-026-REQ-03
Require explicit confirmation for adding/removing/updating actual barriers; no automatic push on screen exit.

**Acceptance:** Cancel and rotate preserve draft only; confirmed command uses exact independent fixture and correct target. ([WB-026-VAL-03](validation.md#wb-026-val-03)).

## Non-goals
Never promise physical safety from unverified barriers; no arbitrary map mutation.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

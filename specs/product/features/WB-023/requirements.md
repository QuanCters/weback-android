# WB-023 — Map management and local snapshots

Status: PROPOSED_BATCH_SPEC · Priority: P2 · Risk: T3 · Baseline: UNCONFIRMED · Activation: LOCAL_ONLY

Dependencies (interface/implementation): WB-002, WB-019. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Provide explicit local map browsing and supported robot map operations without default map persistence.

## Evidence and uncertainty
Original mission long-term map management; LOC-001 privacy; model-specific map IDs unknown.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-023-REQ-01
Default live map remains memory-only; saved snapshots require separate opt-in storage policy and explicit user export, not silent cache.

**Acceptance:** Start/stop/relaunch produces no map file by default; cancellation of export creates no retained data. ([WB-023-VAL-01](validation.md#wb-023-val-01)).

### WB-023-REQ-02
Use verified map IDs and revisions for device-backed select/rename/delete; unsupported multi-floor functions remain unavailable.

**Acceptance:** Synthetic duplicate IDs, stale revisions, unknown map list and cancel delete; zero unsupported mutation. ([WB-023-VAL-02](validation.md#wb-023-val-02)).

### WB-023-REQ-03
Any explicitly approved stored snapshot has source/time, size limit, local deletion and no automatic upload; imported maps are labeled offline.

**Acceptance:** Synthetic approved export/import/delete round trip with bounds; imported map never enables movement. ([WB-023-VAL-03](validation.md#wb-023-val-03)).

## Non-goals
No automatic household-map storage, backup, cloud upload or fabricated multi-floor support.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

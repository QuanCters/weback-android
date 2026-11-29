# WB-001 — Device capabilities and feature inventory

Status: PROPOSED_BATCH_SPEC · Priority: P0 · Risk: T2 · Baseline: PARTIAL_EXISTING · Activation: LOCAL_ONLY

Dependencies (interface/implementation): None. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
A truthful per-device inventory and capability registry shared by all product screens.

## Evidence and uncertainty
RE_BASELINE §3, §7; FCT-002, FCT-003; LOC-001 AC-510.1; U01/U11.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-001-REQ-01
Inventory the frozen final/04_FEATURE_CATALOG.md and final/feature_inventory.json locally; reconcile each Rapido R8S model-specific feature, existing code and transport. Keep a row for every observed feature.

**Acceptance:** Given a legacy feature absent from the seed list, an inventory diff reports it as UNREVIEWED; no row disappears silently. ([WB-001-VAL-01](validation.md#wb-001-val-01)).

### WB-001-REQ-02
Represent capability as Supported, Unsupported or Unknown, with source, model/firmware scope, transport and evidence reference. Unknown is never enabled.

**Acceptance:** A missing model, unsupported feature and unknown capability each disable the relevant real action; simulator remains labeled. ([WB-001-VAL-02](validation.md#wb-001-val-02)).

### WB-001-REQ-03
Keep local read-only, cloud pilot, simulator and future verified command channels separate; resolve exactly one selected device and source.

**Acceptance:** Selecting another device invalidates old capability results; an unavailable local source never falls back to cloud. ([WB-001-VAL-03](validation.md#wb-001-val-03)).

### WB-001-REQ-04
Persist no credentials or raw identifiers in product evidence; publish the sanitized feature inventory with separate implementation and assurance states.

**Acceptance:** A generated matrix with an unsupported feature and deferred assurance cannot be summarized as hardware PASS. ([WB-001-VAL-04](validation.md#wb-001-val-04)).

## Non-goals
No generic vendor parity claim; no speculative local command APIs.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

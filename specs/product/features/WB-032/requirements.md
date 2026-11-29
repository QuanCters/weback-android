# WB-032 — WAN-independent operation and transport selection

Status: PROPOSED_BATCH_SPEC · Priority: P0 · Risk: T4 · Baseline: UNKNOWN · Activation: EVIDENCE_REQUIRED

Dependencies (interface/implementation): WB-001, WB-002. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Make local-first behavior explicit and determine offline support feature by feature.

## Evidence and uncertainty
LOC-001 U10/LF-014/AC-510.3; L06 deferred; local MAP reception while WAN available only.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-032-REQ-01
Classify every feature LOCAL_NATIVE, LOCAL_READ_ONLY, CLOUD_REQUIRED, LOCAL_APP_ONLY, UNSUPPORTED or UNKNOWN with evidence.

**Acceptance:** Fixture matrix never marks a cloud mock or ordinary LAN session as WAN-independent. ([WB-032-VAL-01](validation.md#wb-032-val-01)).

### WB-032-REQ-02
Without cloud, supported local features remain available; cloud features show unavailable; no hidden cloud fallback or cross-transport command.

**Acceptance:** Fake airplane/WAN-unavailable status and local reachable source: map remains accessible; cloud sends zero. ([WB-032-VAL-02](validation.md#wb-032-val-02)).

### WB-032-REQ-03
WAN independence claims require separate owner-authorized reversible device-scoped isolation preserving LAN and restoration.

**Acceptance:** Offline test plan distinguishes phone-only isolation from robot-only isolation and tests restoration; no automated physical firewall action. ([WB-032-VAL-03](validation.md#wb-032-val-03)).

### WB-032-REQ-04
Unknown local control remains disabled when cloud unavailable; no protocol guessing.

**Acceptance:** HOSLAM-only capability profile retains read-only viewer and disabled physical controls. ([WB-032-VAL-04](validation.md#wb-032-val-04)).

## Non-goals
No router-wide WAN block, forced network change or offline claim from simulator.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

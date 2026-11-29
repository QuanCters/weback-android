# WB-022 — Cloud map ingestion

Status: PROPOSED_BATCH_SPEC · Priority: P2 · Risk: T3 · Baseline: PARTIAL_OR_UNCONFIRMED · Activation: EVIDENCE_REQUIRED

Dependencies (interface/implementation): WB-009. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Support legacy cloud maps as a distinct source when approved and available.

## Evidence and uncertainty
RE_BASELINE REG-04 ZLIB cloud path; LOC-001 AC-503.2 forbids ZLIB on local HOSLAM; FCT-005 original roadmap.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-022-REQ-01
Accept only documented cloud envelope and compression format; bound encoded and decompressed size before allocation.

**Acceptance:** Independent synthetic ZLIB fixture, bad Base64, truncated stream, over-expansion, unexpected format reject safely. ([WB-022-VAL-01](validation.md#wb-022-val-01)).

### WB-022-REQ-02
Map orientation and coordinates use cloud-specific evidence; never apply cloud inversion to local HOSLAM.

**Acceptance:** Asymmetric fixture verifies expected orientation for each adapter independently. ([WB-022-VAL-02](validation.md#wb-022-val-02)).

### WB-022-REQ-03
Bind map to authorized device and cloud generation; local viewer never silently fetches cloud map.

**Acceptance:** Mock wrong device and cloud disconnect; local build excludes cloud concrete adapter. ([WB-022-VAL-03](validation.md#wb-022-val-03)).

## Non-goals
No GZIP assumption, live cloud tests in CI or implicit cloud fallback.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

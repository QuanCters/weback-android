# WB-002 — LAN map session and connection UX

Status: PROPOSED_BATCH_SPEC · Priority: P0 · Risk: T3 · Baseline: IMPLEMENTED_FUNCTIONAL · Activation: LOCAL_READ_ONLY_EXISTING

Dependencies (interface/implementation): WB-001. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Preserve accepted live LAN reception; improve recoverability and visibility only where defects are reproduced.

## Evidence and uncertainty
LOC-001 AC-502/503/506/507/508; D1/R2/D2; U02/U11.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-002-REQ-01
Preserve canonical manually confirmed RFC1918 IPv4 endpoint, TCP 9999, no DNS/proxy/writes; consent invalidated on target or lifecycle change.

**Acceptance:** Fake source rejects invalid target, wrong peer and stale consent without opening a connection; read-only boundary regression passes. ([WB-002-VAL-01](validation.md#wb-002-val-01)).

### WB-002-REQ-02
Retain 5s connect, 30s first-map, 10s stale, 15s absolute partial-frame, 180s cap; stale alone is not disconnect.

**Acceptance:** Fake clock at each deadline and before it; valid MAP cancels first-map watchdog; AUX alone never refreshes MAP age. ([WB-002-VAL-02](validation.md#wb-002-val-02)).

### WB-002-REQ-03
Expose reconnect only on explicit user action; preserve typed terminal reason, no automatic retry and no old-generation frame.

**Acceptance:** Injected EOF, invalid frame, IO failure and late callback produce correct distinct terminal state and no new socket. ([WB-002-VAL-03](validation.md#wb-002-val-03)).

### WB-002-REQ-04
Maintain accepted bounded codec and raster behavior; a 308x325 synthetic map and 64 cycles must render without speculative parser relaxation.

**Acceptance:** Independent fixture bytes for 308x325, complete/partial frames and 64-cycle playback; verify checksums and valid prefix retention. ([WB-002-VAL-04](validation.md#wb-002-val-04)).

## Non-goals
No auto reconnect, handshake, timeout relaxation or full packet capture campaign.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

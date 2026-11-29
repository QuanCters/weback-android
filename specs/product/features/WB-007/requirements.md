# WB-007 — Cloud sign-in and session recovery

Status: PROPOSED_BATCH_SPEC · Priority: P1 · Risk: T4 · Baseline: PILOT_PARTIAL · Activation: EVIDENCE_REQUIRED

Dependencies (interface/implementation): WB-001. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Problem and outcome
Reuse existing pilot auth to support legitimate owner sign-in where backend permits.

## Evidence and uncertainty
FCT-003/004 auth requirements, UNK-AUTH-01..08; RE_BASELINE; current server availability unknown.
Existing evidence is scoped; source and model support must be reconciled before enabling real behavior.

## Requirements and acceptance criteria

### WB-007-REQ-01
Handle region, account, user-entered credentials and supported challenge flow without bypassing CAPTCHA or retry loops.

**Acceptance:** Mock success, challenge, invalid response, timeout and HTTP 401/403; no automatic challenge solving or alternative login fallback. ([WB-007-VAL-01](validation.md#wb-007-val-01)).

### WB-007-REQ-02
Validate dynamic HTTPS/WSS endpoints against approved trust policy before credentials or token use; reject redirects and unknown origins.

**Acceptance:** Mock untrusted URL, redirect, malformed port and non-TLS endpoint; zero token-bearing request to target. ([WB-007-VAL-02](validation.md#wb-007-val-02)).

### WB-007-REQ-03
Keep token opaque; preserve existing expiry rules and Keystore authenticated storage; logout clears session and owned requests.

**Acceptance:** Fake clock expiry, process recreation, corrupted token storage, logout during request; no password/digest persistence. ([WB-007-VAL-03](validation.md#wb-007-val-03)).

### WB-007-REQ-04
Account recovery/registration only if documented and supported by service; manual user action for verification; no speculative server codes.

**Acceptance:** Unsupported registration/recovery renders unavailable; mocked challenge path requires explicit user input. ([WB-007-VAL-04](validation.md#wb-007-val-04)).

## Non-goals
No legacy MD5 fallback without separate security decision, bypass of CAPTCHA, automated real login or credential storage.

## Done conditions
Applicable requirements pass targeted validation; unknown/blocked requirements remain explicitly listed. A partial scaffold is not a completed real feature. Preserve existing approved boundaries and report the exact candidate identity.

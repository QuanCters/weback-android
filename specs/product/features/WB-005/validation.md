# WB-005 — Map-first screen and accessibility

The WB IDs below index product outcomes. Implement the complete [UX-001 contract](../../../../docs/engineering/UX-001/UX001_VALIDATION.md) with its acceptance criteria, allowlist, oracles and review dispositions. The [adoption decisions](../../approval-register.md) govern the scoped exceptions. All detailed obligations apply, including those spanning multiple WB outcomes.

Status: PROPOSED_BATCH_SPEC · Priority: P1 · Risk: T2 · Baseline: PARTIAL_EXISTING · Activation: LOCAL_ONLY

Dependencies (interface/implementation): WB-001, WB-002, WB-004. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Oracle rules
Predefine expected results from independent literal fixtures, fake clocks, model/contract rules and observable UI semantics; do not call the production function to calculate the expected answer. All tests run offline by default. For a defect, reproduce RED before fix; if reproduction is impossible, preserve actual evidence and classify unresolved. Existing test protection applies.

## Mandatory slice validation

### WB-005-VAL-01
**Traces:** WB-005-REQ-01.

**Scenario and oracle:** Compose tests at compact portrait, landscape and enlarged fonts locate an enabled Stop action while canvas is panned.

**Execution:** Use pure JVM, fake adapter/clock, independently authored fixtures or Compose semantics as appropriate; if requirement depends on actual protocol/authority, offline test covers negative gate and confirmed contract only, real outcome remains pending.

### WB-005-VAL-02
**Traces:** WB-005-REQ-02.

**Scenario and oracle:** Invalid/changed target and unchecked consent block Connect; unsupported command tap does not invoke transport.

**Execution:** Use pure JVM, fake adapter/clock, independently authored fixtures or Compose semantics as appropriate; if requirement depends on actual protocol/authority, offline test covers negative gate and confirmed contract only, real outcome remains pending.

### WB-005-VAL-03
**Traces:** WB-005-REQ-03.

**Scenario and oracle:** Synthetic raster screenshot/semantics tests for zoom, pan, reset and scroll; assert no command sends.

**Execution:** Use pure JVM, fake adapter/clock, independently authored fixtures or Compose semantics as appropriate; if requirement depends on actual protocol/authority, offline test covers negative gate and confirmed contract only, real outcome remains pending.

### WB-005-VAL-04
**Traces:** WB-005-REQ-04.

**Scenario and oracle:** Semantic assertions for live, stale, disconnected, error and synthetic replay; 48dp target checks and no clipping at large font.

**Execution:** Use pure JVM, fake adapter/clock, independently authored fixtures or Compose semantics as appropriate; if requirement depends on actual protocol/authority, offline test covers negative gate and confirmed contract only, real outcome remains pending.

## Regression and boundary checks
- Run the targeted tests added/changed by this slice and impacted existing tests, including common tests in relevant variants. Verify actual JUnit results, not only process exit status; no skipped expected tests.
- Compile impacted variant(s). If source-set/permission/transport boundary changes are authorized, run existing variant/DEX/manifest and security boundary checks as applicable before integration.
- Any newly discovered bug: append `templates/bug-record.md` fields to the project bug ledger; add stable regression and run it against the fix. No test weakening.

## Deferred or conditional assurance
Record hardware validation separately from fixture validation. Actual physical or cloud tests need separate authorization; full HIL, mutation campaigns, broad benchmarks and release assurance remain deferred under adopted policy. A blocked protocol or unknown result is never PASS.

## Evidence record
Test ID, test class/case, exact command, exit code, actual count/failures/skips, result, candidate SHA, artifact path, remaining limitation. Update the feature ledger only from observed outcomes.

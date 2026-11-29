# WB-035 — Product candidate build and final assurance

Status: PROPOSED_BATCH_SPEC · Priority: P0 · Risk: T4 · Baseline: DEFERRED_ASSURANCE · Activation: FINAL_ONLY

Dependencies (interface/implementation): WB-033. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Oracle rules
Predefine expected results from independent literal fixtures, fake clocks, model/contract rules and observable UI semantics; do not call the production function to calculate the expected answer. All tests run offline by default. For a defect, reproduce RED before fix; if reproduction is impossible, preserve actual evidence and classify unresolved. Existing test protection applies.

## Mandatory slice validation

### WB-035-VAL-01
**Traces:** WB-035-REQ-01.

**Scenario and oracle:** Machine-readable matrix with blocked feature fails FULL_PARITY claim but permits clearly labeled development candidate.

**Execution:** Use pure JVM, fake adapter/clock, independently authored fixtures or Compose semantics as appropriate; if requirement depends on actual protocol/authority, offline test covers negative gate and confirmed contract only, real outcome remains pending.

### WB-035-VAL-02
**Traces:** WB-035-REQ-02.

**Scenario and oracle:** Candidate with failing required check cannot merge; old APK evidence cannot be reattributed to new binary.

**Execution:** Use pure JVM, fake adapter/clock, independently authored fixtures or Compose semantics as appropriate; if requirement depends on actual protocol/authority, offline test covers negative gate and confirmed contract only, real outcome remains pending.

### WB-035-VAL-03
**Traces:** WB-035-REQ-03.

**Scenario and oracle:** Missing evidence remains DEFERRED/INCONCLUSIVE; release eligibility remains false.

**Execution:** Use pure JVM, fake adapter/clock, independently authored fixtures or Compose semantics as appropriate; if requirement depends on actual protocol/authority, offline test covers negative gate and confirmed contract only, real outcome remains pending.

### WB-035-VAL-04
**Traces:** WB-035-REQ-04.

**Scenario and oracle:** No release until applicable checks and owner approval; historical functional PASS remains scoped to old APK.

**Execution:** Use pure JVM, fake adapter/clock, independently authored fixtures or Compose semantics as appropriate; if requirement depends on actual protocol/authority, offline test covers negative gate and confirmed contract only, real outcome remains pending.

## Regression and boundary checks
- Run the targeted tests added/changed by this slice and impacted existing tests, including common tests in relevant variants. Verify actual JUnit results, not only process exit status; no skipped expected tests.
- Compile impacted variant(s). If source-set/permission/transport boundary changes are authorized, run existing variant/DEX/manifest and security boundary checks as applicable before integration.
- Any newly discovered bug: append `templates/bug-record.md` fields to the project bug ledger; add stable regression and run it against the fix. No test weakening.

## Deferred or conditional assurance
Record hardware validation separately from fixture validation. Actual physical or cloud tests need separate authorization; full HIL, mutation campaigns, broad benchmarks and release assurance remain deferred under adopted policy. A blocked protocol or unknown result is never PASS.

## Evidence record
Test ID, test class/case, exact command, exit code, actual count/failures/skips, result, candidate SHA, artifact path, remaining limitation. Update the feature ledger only from observed outcomes.

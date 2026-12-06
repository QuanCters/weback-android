# WB-033 — Product dashboard, navigation and integration

Status: PROPOSED_BATCH_SPEC · Priority: P1 · Risk: T2 · Baseline: PARTIAL_EXISTING · Activation: LOCAL_ONLY

Dependencies (interface/implementation): WB-001, WB-005. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Oracle rules
Predefine expected results from independent literal fixtures, fake clocks, model/contract rules and observable UI semantics; do not call the production function to calculate the expected answer. All tests run offline by default. For a defect, reproduce RED before fix; if reproduction is impossible, preserve actual evidence and classify unresolved. Existing test protection applies.

## Mandatory slice validation

### WB-033-VAL-01
**Traces:** WB-033-REQ-01.

**Scenario and oracle:** Navigation tests with local-only, offline simulator, cloud unavailable and supported mock device profiles.

**Execution:** Use pure JVM, fake adapter/clock, independently authored fixtures or Compose semantics as appropriate; if requirement depends on actual protocol/authority, offline test covers negative gate and confirmed contract only, real outcome remains pending.

### WB-033-VAL-02
**Traces:** WB-033-REQ-02.

**Scenario and oracle:** Compose table-driven states and navigation/back behavior; unsupported screen cannot invoke transport.

**Execution:** Use pure JVM, fake adapter/clock, independently authored fixtures or Compose semantics as appropriate; if requirement depends on actual protocol/authority, offline test covers negative gate and confirmed contract only, real outcome remains pending.

### WB-033-VAL-03
**Traces:** WB-033-REQ-03.

**Scenario and oracle:** Local map consent does not authorize Clean; navigating away tears down observer according to LOC-001.

**Execution:** Use pure JVM, fake adapter/clock, independently authored fixtures or Compose semantics as appropriate; if requirement depends on actual protocol/authority, offline test covers negative gate and confirmed contract only, real outcome remains pending.

### WB-033-VAL-04
**Traces:** WB-033-REQ-04.

**Scenario and oracle:** Compact/landscape/font tests; manifest and dependency comparison detects unexpected additions.

**Execution:** Use pure JVM, fake adapter/clock, independently authored fixtures or Compose semantics as appropriate; if requirement depends on actual protocol/authority, offline test covers negative gate and confirmed contract only, real outcome remains pending.

## TU-01 verification design — WB-033-VAL-04

Authority: Product Owner and Lead Maintainer QuanCters selected `PRESERVE_VISIBLE_EMERGENCY_CONTROL` and approved exact request `87c32369bc5a2b9259f14fca29cc4e921dc4a07862229fd7a20867ae99c9662a` on 2026-12-06. Conditional independent strategy/oracle acceptance: `038a0cbd84409c2a93d1ba3241356ed1170845b8b3473ddf2042ff78fa9685e0`. Actual implementation, compilation, workflow and runtime acceptance remain separate prerequisites.

### Independent oracle and measurement boundary

- A complete measurement transaction belongs to a declared pending or completed UI state. Preserve the original scroll/navigation, built-in visibility/click-action assertions and all original geometry predicates. Capture actual button/text/layout/line operands together using existing read-only UI-owned access; never perform nested synchronizing Compose operations inside that capture callback.
- Reuse `WeBackApplication.replaceContainerForTesting`, exact Debug factory/profile and separately controlled Default-dispatcher cohort. Main, IO and simulator scheduling remain normal. Prove bootstrap/companion eligibility, current controller and Activity/root identity, effective locale/configuration and actual rendered pending/completed status content. Publication/logging, unchanged gate generation, equal sampled state or observational counters alone are not a rendered-generation certificate. Unknown readiness or conflicting work is NONPASS, not a wait/retry until PASS.
- Keep cleanup held across each complete pending-state transaction. Completed-state transactions require real pending/result transition, the existing post-publication completion event and positively bound rendered completion. Do not hide invalid pending UI by testing only completed cleanup.
- A: actual completion before the original emergency-button scroll/target capture. C: complete pending-state emergency measurement before real completion. B1: release after the original target receipt and before the original visibility boundary. B2: release after the original text-layout receipt and before the original text-node geometry boundary. B1/B2 are transition probes, not one coherent state transaction. Evaluate the already-visible emergency control after real completion at the same scroll position: it must remain displayed, operable, at least the original 48 px input-target bounds, full-label readable, unellipsized and within original 0.5 px text-line tolerance. No rescue scrolling or replacement of an earlier failed observation.
- Preserve all 18 predecessor test identities and all 22 protected assertion mappings. The approved 90-row identity trace explicitly renames the 36 prospective B identities; prior R4 B1/B2 failures retain their original identities, operands, exceptions and verdicts. Preserve the nine existing actual-path control obligations and six additional state/render/binding controls from the exact request. A deliberately expected control rejection is not an unexpected product failure, and an unrelated assertion or cleanup error can never satisfy that control.

### Staged tasks and qualification

1. Commit selected specification; obtain independent selected-spec/readiness and exact oracle acceptance before implementation. Protected predecessor and diagnostic-workflow modifications retain their separately identified scope and review/isolation procedures.
2. Under the approved TU01-ORACLE-SEQUENCE-CLARIFICATION-001 amendment (SHA-256 709eebf3a32de3690b85c7c006b75814a31a86dbb19dfe1c632a25c0140958c0), prepare the complete correct state-bound measurement oracle and all 15 actual-path controls before production RED. Obtain independent concrete-oracle/G3 acceptance; freeze exact test/oracle bytes, source/workflow, identities and independently established expected RED outcomes. Execute actual Android compilation and meaningful RED against the unchanged production layout. No intentionally unchecked receipt consumer or weakened safeguard may be introduced to create six failures. Missing compilation, wrong failures, errors/skips or uncertain cleanup is unqualified RED.
3. After meaningful production RED, apply ONLY the minimal selected presentation correction: move the existing disconnect-status/result surface below the existing emergency button. Preserve identical state-bound test and independent oracle bytes in RED and GREEN. No screen redesign, production seam, scheduling or cleanup-semantic changes. Stop if that reorder cannot satisfy the transition oracle.
4. Obtain genuine independent implementation/workflow/lineage/trigger acceptance. GREEN controls (15 identities) must qualify before GREEN matrix (90 identities including all 18 predecessors). Verify affected Pilot UI behavior because the production sheet is shared. Archive raw XML, HTML, operands, receipts and cleanup before later commands can overwrite output.
5. Production RED can double as inverse-fix sensitivity only if identical test/oracle bytes, relevant configuration/procedure and exact frozen corrective-source correspondence prove that the application delta is solely the presentation reorder. Assess verifier sensitivity independently using all 15 actual-path controls, exact deliberate fault reasons, unexpected-failure propagation and owned cleanup. Preserve historical R4 measurement failures without claiming six legacy receipt-acceptance failures. If either sensitivity obligation is unsatisfied within the four approved Gradle invocations, report it as outstanding; no extra build or unsupported mutation credit is implied.
6. Independently audit actual results, cleanup, evidence manifest and resource accounting, close the allocation and prepare the separate exact-candidate canonical integration request. Targeted success provides no canonical G4/merge/policy-synchronization/T4-resumption credit.

No sleeps, assertion retries, forced layouts, clock advancement, threshold changes, hidden state transitions or discarded failures are permitted. Native Goal, eight operational holds and live-operation boundaries remain unchanged.

## Regression and boundary checks
- Run the targeted tests added/changed by this slice and impacted existing tests, including common tests in relevant variants. Verify actual JUnit results, not only process exit status; no skipped expected tests.
- Compile impacted variant(s). If source-set/permission/transport boundary changes are authorized, run existing variant/DEX/manifest and security boundary checks as applicable before integration.
- Any newly discovered bug: append `templates/bug-record.md` fields to the project bug ledger; add stable regression and run it against the fix. No test weakening.

## Deferred or conditional assurance
Record hardware validation separately from fixture validation. Actual physical or cloud tests need separate authorization; full HIL, mutation campaigns, broad benchmarks and release assurance remain deferred under adopted policy. A blocked protocol or unknown result is never PASS.

## Evidence record
Test ID, test class/case, exact command, exit code, actual count/failures/skips, result, candidate SHA, artifact path, remaining limitation. Update the feature ledger only from observed outcomes.

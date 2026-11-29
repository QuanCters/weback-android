# Validation and self-repair policy

## Fast feedback now; expensive assurance later
For each feature, derive actual tests from its VAL IDs. Pure domain: JVM unit tests; state/concurrency: fake clock and coroutine test scheduler; protocols: independent known bytes/JSON and malformed/oversized/partial/late events; UI: Compose semantics/Robolectric; transport: MockWebServer or local fake server with no physical contact; permissions/variant: existing source and APK checks when impacted. Run targeted tests plus relevant existing ones. At integration run existing mandatory protected checks on candidate, not fabricated CI. Never weaken or remove tests, thresholds or fixture assertions to force green. No blind full test reruns after every minor edit.

## Defect-to-regression workflow (mandatory for confirmed bugs)
1. Detect and record symptom, severity, expected vs actual, feature/requirement and candidate.
2. Reproduce in minimal deterministic test or fixture. Capture actual failure and relevant state without sensitive data.
3. Isolate cause; distinguish product defect, spec gap, invalid test oracle, environment, unknown protocol. Test bug requires independent evidence and authorized correction, not weakening.
4. Write RED regression that fails for the intended reason before fix (not compilation failure masquerading as RED).
5. Fix minimally inside approved scope; no unrelated refactor.
6. GREEN: new regression passes; run impacted old tests and compilation.
7. Generalize at meaningful boundaries (empty/malformed/limit/cancel/race/late generation) and check oracle independently. Where feasible show the regression fails against pre-fix code or a narrowly targeted negative control.
8. Record test location, commands, output counts, candidate SHA and residual risk. Reopen if new regression appears.

## Automated loop bounds
- Agent may self-correct ordinary in-scope bugs; do not seek human approval for every fix after batch adoption.
- At most three materially different repair attempts for the same failing slice before marking BLOCKED and moving to independent work. A transient infrastructure failure may receive one justified rerun; do not loop blindly.
- If a confirmed critical safety/privacy defect affects shared contract, quarantine dependent activation; independent offline work may continue. Existing unexpectedly failing regression must be investigated, never bypassed. Existing governance stop requirements remain until adoption formally changes them.
- Never modify specs merely to match broken output. A spec gap needs scoped amendment and approval if it changes observable behavior/security/contract; clarify non-material implementation detail in plan.
- If a hardware-only intermittent defect cannot reproduce, preserve terminal evidence, add relevant deterministic negative cases only when grounded, and record UNRESOLVED. Do not invent a root cause or label it fixed.

## Status contract
Record actual test commands, exit codes, JUnit test identities/counts, failures/skips and artifacts. `NOT_RUN`, `SKIP`, `ERROR`, `TIMEOUT`, `INCONCLUSIVE`, `DEFERRED` do not pass a mandatory gate. Basic tests and hardware assurance are distinct. Existing protected CI requirements stay binding for actual merge/release.

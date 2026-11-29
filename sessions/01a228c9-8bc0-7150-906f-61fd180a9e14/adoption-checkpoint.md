# Feature-First adoption handoff

**AWAITING_AUTHORIZED_ACTION.** PO and Lead decisions are pending. The review target is the local `spec/feature-first-adoption` commit `96eaf78e0cfc55158fcf3fed30619aa16b924da5` based on `68d2aea811b554a3a9dff4f9b02fe88394fd4c80`. The single register is `specs/product/approval-register.md` at that target. It records eight replay, six diagnostics and six UX proposals, the governance scope, LOC amendments, shared-path boundaries and both signature fields. The standalone constitutional amendment is [draft PR 24](https://github.com/QuanCters/weback-android/pull/24).

## Adoption diff

| Scope | Delta |
|---|---|
| Governance | Conditional C-002/006/012 batch execution, preserved human gates, AGENTS and roadmap handoff. Constitution-only commit ff4fa53e; LOC-only commit 7bceef7. |
| LOC | Partition replay deadlines and lifecycle by source; permit scoped offline work while Task 7 remains inconclusive. OBS proposes 12 fields and no LOC accessor. The conditional two-field T4 amendment remains available for explicit selection. |
| Contracts | Full reviewed REP, OBS and UX packs mapped to WB-003, WB-004 and WB-005. Per-WB alias crosswalks, native oracles, historical reviews, ownership and sequencing are in the local proposal. |
| Progress | One feature index, one active progress ledger, one deferred assurance register. All 35 feature results remain NOT_RUN in this batch. |
| Application / tests / policy / harness | Zero changes. No candidate, merge, hardware action or release approval. |

The complete local diff is reproducible with `git diff --binary 68d2aea8 96eaf78e` in the shared repository. Its SHA-256 is `05035107266074b4e8ebaa62fd39fba3293472d0335f364025d0fbaec156b6f1`. Evidence publication is limited to this checkpoint and the artifact hash manifest.

## Verification

- Compared all 33 reviewed files against their session copies: REP 9, OBS 14, UX 10. The REP and OBS copies also matched their remote evidence commit blobs. The UX session matches the local reviewed commit 47f8fcb9; its original publication directory was absent from remote evidence history at 57f93dc7. See [recovery manifest](recovery.json).
- Existing spec_validator.py passed on 237 Markdown files and the active change specs. Product check_pack.py passed for 35 features, 123 WB REQ/VAL pairs and an acyclic graph. The progress tracker validated against its schema. All 38 original OBS baseline file hashes matched.
- Executed the canonical local-android-unit-tests adapter argv with baseline application sources. Fresh testLocalUnitTest XML contained 180 passed, 0 failed, 0 errored, 0 skipped. All four LocalLifecycleTeardownTest cases ran, including connectingTeardownWithin1000msConsentResetsOnIdleOrDisconnectedTransitionsAndReplayPlayDisabledWhilePlaying (contains the line 493 Stop Live action). Shared replay and map truthfulness suites were also discovered. The historical UX two-run manual workaround for local discovery is superseded. The standalone build took 3m18s; the 180-second harness gate and future candidate were not certified by this run.
- No repeated adversarial spec reviews. The hardware owner still needs to confirm R4 restoration. Formal L05 is INCONCLUSIVE; WAN isolation is NOT_RUN. Extended assurance remains open.

Once signed governance and applicable amendments take effect, resume the product agent-runbook at WB-001. It schedules independent slices, preserves per-feature gates and runs confirmed defects through RED, fix, GREEN and permanent protection.

# WeBack offline candidate handoff

Continue with `$poteto-mode` and `$verify-weback-android`, then read [the checkpoint](pstack-checkpoint.json), [the candidate matrix](pstack-offline-candidate.md), and the existing feature's approved specification. Scenario 7 migration is installed; Scenario 5 operates on approved, documented reverse-engineered scope. A new session needs no custom active-owner or session-ID enrollment.

## Qualified source and documentation subject

The source tested by the completed offline runs is `c1872cabe9ab373f41dfa2edb48150ff12c528dc`, tree `3dfc1b102ba024766777fecc01972fefa2e4bf42`, against base `e05e0d8cb11b6462a22b0f332ae779d98926416c`. The product parent is `c7984d6eaff5d1eba9947f3b32c409f0eefebf2c`. Candidate and base were observed from Git; future work must resolve them again.

PR [#45](https://github.com/QuanCters/weback-android/pull/45) contains the existing candidate and pstack migration. The source branch is `chore/pstack-migration-c7984d6e`; status/ledger corrections are prepared on `chore/pstack-offline-closeout-c1872ca`. The documentation commit has a distinct identity and must obtain its own required candidate evidence. The source proof does not automatically qualify that later HEAD or rename its APKs.

## Observed offline evidence

- G4-002: all 15 required checks PASS under unchanged policy `47afc3fff1602ef172bb84ca8791d2b1353e51b6a4c22505d53380ca641967da`. Debug 1,052/1,052; Pilot 762/762; Local 537/537. No failures, errors or skips. Root audit checks all 2,384 manifest entries, exact critical test identities, logs and APK hashes. Native process scope and build slot cleanup are proven.
- The existing supplemental Release unit suite passed 481/481, including the three common WBMAP codec identities. It provides no Release APK or hardware witness. Local encrypted-store tests remain Local-only.
- The 105 Debug UI receipts match 105 exact archived JUnit identities. Audit covers state, geometry, transaction ordering and negative controls; the fixture emits JSON rather than screenshots. Actual object references remain assertions in the pinned fixture.
- GitHub Actions [48970090729](https://github.com/QuanCters/weback-android/actions/runs/48970090729) passed on c1872cabe. Downloaded artifact 16615617215 passed the native authoritative evidence auditor against that candidate, base and policy.
- Independent whole-candidate source and evidence review accepted G5 for exact c1872cabe with no unresolved P0/P1. Final receipt SHA-256 is `5bd3ea5e58903ef34633aa1d844f5d509939c9f774cae9b39000dfe31d40e57c`. This is same-model review, without a cross-vendor claim or GitHub self-approval.

Native report SHA-256: `3262be6f7f084602ebb9b06dbdb7a6a36bf53120eb5b8243248e869b8fb63393`. The machine-readable candidate record contains APK subjects and additional hashes. Private native reports, XML, HTML, receipts and audits remain under `sessions/01a26395-68aa-7cb1-9704-3b46cf179355/pstack-wb035/` in the primary checkout; preserve that directory when transferring the workspace. Do not publish raw session history or captures to Git.

## Scope still requiring external evidence or human action

The matrix covers all 35 catalog features and preserves requirement-specific limits. A passing host lane does not establish complete robot parity. WB-023 device map IDs, revisions, catalog and mutations remain BLOCKED; the app-local encrypted snapshot subset has separate evidence. Hardware-backed Keystore and OS process-death persistence have no host substitute. WB-034 remains research-only. Model capabilities, trajectory encoding, L05/full-wire and live-update raster hashes, WAN/HIL-06 and the remaining final assurance requirements retain their original unknown or unexecuted states.

The next human actions are whole-PR assessment, G6 merge authorization and any separately authorized live/device campaign. Release remains human-controlled. Continue offline only when a concrete existing approved defect or unmet offline requirement is identified. Do not invent protocol behavior to remove a documented unknown.

## Historical results remain intact

G4-001 remains FAIL: Debug had 105 failures caused by missing `WE_BACK_DETERMINISTIC_EVIDENCE_DIR`; G4-002 supplies that existing fixture environment without changing production code or tests. The first migration canary environment failure is also retained. Historical runner deadlines and old PASS/FAIL reports keep their original subjects.

R8S-030 remains expired/resource FAIL with zero Gradle invocations. R8S-031 remains technical PASS/resource UNVERIFIED/NONPASS; its acceptance covers only its source and paired RED/GREEN evidence. The old 300-minute allocation remains NOT_ADMITTED with its clock unstarted. Subsequent continuous pstack work uses the user's separate authorization.

Legacy execution utility, owner events, transaction receipts, holds, tokens, checkpoint and journal remain historical evidence with their original bytes. The pstack checkpoint records work status and is not an executable permission gate. Main merge, release, policy exceptions and physical/live activation remain human gates. Scenario 6 automation remains disabled.

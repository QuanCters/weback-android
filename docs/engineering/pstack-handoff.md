# WeBack offline candidate handoff

Continue with `$poteto-mode` and `$verify-weback-android`, then read [the checkpoint](pstack-checkpoint.json), [the candidate matrix](pstack-offline-candidate.md), [the requirement evidence audit](requirement-evidence-audit.md), and the existing feature's approved specification. Scenario 7 migration is installed; Scenario 5 operates on approved, documented reverse-engineered scope. A new session needs no custom active-owner or session-ID enrollment.

PR [#45](https://github.com/QuanCters/weback-android/pull/45) is merged. Main is at `6fe44e1bc4a5832dbf26e6ce39fed8bfcca194c3`, tree `9ba1ecc54ed3d497420063e35692e2cd38484a6b`. Post-merge CI run [48997912742](https://github.com/QuanCters/weback-android/actions/runs/48997912742) passed all 15 required checks. This post-merge result confirms the merge subject. It does not transfer source-candidate G4 or G5 credit.

## Qualified source and documentation subject

The source tested by the completed offline runs is `c1872cabe9ab373f41dfa2edb48150ff12c528dc`, tree `3dfc1b102ba024766777fecc01972fefa2e4bf42`, against base `e05e0d8cb11b6462a22b0f332ae779d98926416c`. The product parent is `c7984d6eaff5d1eba9947f3b32c409f0eefebf2c`. Candidate and base were observed from Git; future work must resolve them again.

The source branch is `chore/pstack-migration-c7984d6e`. The merged documentation parent was `2d1b3be5f0a56196075528551dacfafad4942dd2`. The source G4/G5 record remains bound to `c1872cabe9ab373f41dfa2edb48150ff12c528dc`. Neither the merge commit nor a later documentation commit inherits that source qualification. The source APK evidence remains bound to its original hashes.

## Observed offline evidence

- G4-002: all 15 required checks PASS under unchanged policy `47afc3fff1602ef172bb84ca8791d2b1353e51b6a4c22505d53380ca641967da`. Debug 1,052/1,052; Pilot 762/762; Local 537/537. No failures, errors or skips. Root audit checks all 2,384 manifest entries, exact critical test identities, logs and APK hashes. Native process scope and build slot cleanup are proven.
- The existing supplemental Release unit suite passed 481/481, including the three common WBMAP codec identities. It provides no Release APK or hardware witness. Local encrypted-store tests remain Local-only.
- The 105 Debug UI receipts match 105 exact archived JUnit identities. Audit covers state, geometry, transaction ordering and negative controls; the fixture emits JSON rather than screenshots. Actual object references remain assertions in the pinned fixture.
- GitHub Actions [48970090729](https://github.com/QuanCters/weback-android/actions/runs/48970090729) passed on c1872cabe. Downloaded artifact 16615617215 passed the native authoritative evidence auditor against that candidate, base and policy.
- Independent whole-candidate source and evidence review accepted G5 for exact c1872cabe with no unresolved P0/P1. Final receipt SHA-256 is `5bd3ea5e58903ef34633aa1d844f5d509939c9f774cae9b39000dfe31d40e57c`. This is same-model review, without a cross-vendor claim or GitHub self-approval.

Native report SHA-256: `3262be6f7f084602ebb9b06dbdb7a6a36bf53120eb5b8243248e869b8fb63393`. The machine-readable candidate record contains APK subjects and additional hashes. Private native reports, XML, HTML, receipts and audits remain under `sessions/01a26395-68aa-7cb1-9704-3b46cf179355/pstack-wb035/` in the primary checkout; preserve that directory when transferring the workspace. Do not publish raw session history or captures to Git.

## Scope still requiring external evidence or human action

The [requirement evidence matrix](requirement-evidence-matrix.json) has one row for each of the 123 approved requirements. It separates progress-ledger records, exact-candidate G4 XML matches, research-only evidence, blocked work, physical tests that did not run, and full acceptance. It claims full acceptance for zero requirements. The audit found 115 requirements with a standalone ID mapping in `progress.json`, four with composite-only labels, and four without a test row. The WB-035 criteria are recorded separately. The ledger has 217 test rows: 216 scoped results are recorded as PASS, none are missing a result, and one physical plan remains not run.

The older per-feature `traceability.json` files remain proposal templates. All 35 say `PROPOSED`, all 123 rows say `NOT_RUN`, and 122 rows have no test case. The new matrix records that mismatch. It does not rewrite the historical templates or promote their result fields.

The offline candidate matrix covers all 35 catalog features and preserves requirement-specific limits. A passing host lane does not establish complete robot parity. WB-023 device map IDs, revisions, catalog and mutations remain BLOCKED; the app-local encrypted snapshot subset has separate evidence. Hardware-backed Keystore and OS process-death persistence have no host substitute. WB-034 remains research-only. Model capabilities, trajectory encoding, L05/full-wire and live-update raster hashes, WAN/HIL-06 and the remaining final assurance requirements retain their original unknown or unexecuted states.

The PR assessment and G6 merge are complete. Offline work can continue against a concrete approved defect or evidence gap. Physical robot, live/cloud, and release work still needs its applicable separate approval. Do not infer protocol behavior to close an unknown.

## Historical results remain intact

G4-001 remains FAIL: Debug had 105 failures caused by missing `WE_BACK_DETERMINISTIC_EVIDENCE_DIR`; G4-002 supplies that existing fixture environment without changing production code or tests. The first migration canary environment failure is also retained. Historical runner deadlines and old PASS/FAIL reports keep their original subjects.

R8S-030 remains expired/resource FAIL with zero Gradle invocations. R8S-031 remains technical PASS/resource UNVERIFIED/NONPASS; its acceptance covers only its source and paired RED/GREEN evidence. The old 300-minute allocation remains NOT_ADMITTED with its clock unstarted. Subsequent continuous pstack work uses the user's separate authorization.

Legacy execution utility, owner events, transaction receipts, holds, tokens, checkpoint and journal remain historical evidence with their original bytes. The pstack checkpoint records work status and is not an executable permission gate. Main merge, release, policy exceptions and physical/live activation remain human gates. Scenario 6 automation remains disabled.

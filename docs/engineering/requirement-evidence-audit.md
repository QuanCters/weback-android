# Post-merge requirement evidence audit

This audit reconciles the approved WB-001 through WB-035 catalog after PR #45 merged. It has one row for each of the 123 requirement IDs. It records requirement mappings and evidence scope. It does not grant product acceptance, device approval, release approval, or new G4/G5 credit.

## Subjects and evidence

PR #45 merged as `6fe44e1bc4a5832dbf26e6ce39fed8bfcca194c3`, tree `9ba1ecc54ed3d497420063e35692e2cd38484a6b`. Post-merge CI run [48997912742](https://github.com/QuanCters/weback-android/actions/runs/48997912742) passed all 15 required checks on that merge subject. Its audit records `source_g4_g5_credit: false`.

G4-002 and G5 remain bound to source candidate `c1872cabe9ab373f41dfa2edb48150ff12c528dc`, tree `3dfc1b102ba024766777fecc01972fefa2e4bf42`. G4-002 passed all 15 required checks. Its retained JUnit XML has 1,052 Debug, 762 Pilot, and 537 Local passing cases with no failures, errors, or skips. Independent G5 acceptance covers that exact reviewed source range. Neither result transfers to the merge commit or this documentation update.

## Requirement-level findings

The catalog and approved requirement files contain 35 features and 123 unique requirement IDs. All 224 test rows in `progress.json` have a status. Of these, 223 record a scoped `PASS` and one remains `PLAN_REVIEWED_PHYSICAL_NOT_RUN`.

The ledger has standalone mappings for 119 requirements. The other four are WB-035 criteria with separate dispositions in the G4 record. The matrix retains the original combined labels for WB-006 and WB-032 beside the individual mappings. Seven new links reuse five test methods from G4-002. Row counts measure links to evidence and can include the same execution more than once.

The candidate's 2,384-entry manifest and three JUnit XML sets match 205 ledger rows to exact test methods and 12 rows to passing test classes without identifying a method. Seven rows have no JUnit class name. These include two Python tests, one `product_matrix` check, a physical test plan and three research records. The Python check confirms 35 unique feature entries and keeps WB-032 classification `UNKNOWN` and physical compatibility `NOT_EVALUATED_FOR_BATCH`.

| Requirement | What the archived tests establish | Limit |
| --- | --- | --- |
| WB-006-REQ-01 | A different identity at the same endpoint blocks the simulated command before writer creation. Confirming the IP enables Connect for observation only. | The operator's confirmation cannot authenticate a robot. |
| WB-006-REQ-04 | The local R8S registry allows map reads and rejects Pilot telemetry and cleaning. The Debug fixture constructs no writer for the read-only profile. | Registry and simulator evidence only. |
| WB-032-REQ-02 | With no active Android network, the repository receives the exact 3 by 2 raster from one synthetic local open. The viewer shows the map canvas and reports cloud unavailability. It resolves no cloud dependency and sends no command. | Physical WAN independence remains unverified. |
| WB-032-REQ-04 | The same Local run shows a read-only label and map canvas. All five physical controls stay disabled and the command count stays zero. | The fixture supplies HOSLAM bytes. It does not exercise a physical robot. |

The retained per-feature `traceability.json` files still say `PROPOSED`. Their 123 requirement rows still say `NOT_RUN`; 122 rows have no `test_case`. These values conflict with the feature progress ledger and candidate evidence. This audit leaves those original files intact and records the conflict in the matrix.

The matrix reports these scoped dispositions:

- 112 requirement rows have scoped offline PASS evidence. These results do not constitute full requirement acceptance.
- 3 belong to blocked WB-023, with local fixture evidence retained and device-side map operations still blocked.
- 4 use the recorded WB-035 criterion dispositions.
- 3 are research-only WB-034 records.
- 1 physical WAN-independence validation remains not run.

The offline results do not establish full acceptance for any requirement. WB-023 device map IDs, revisions, selection, rename, and delete remain blocked. WB-034 remains research-only. WB-035 remains `IMPLEMENTING` with terminal assurance `FAIL_RETAINED`; its full parity and release claims remain false. The matrix preserves WB-035's historical G4-002 criterion notes and states the current merge status separately. R8S-030 remains resource FAIL with zero Gradle invocations. R8S-031 remains technical PASS and resource `UNVERIFIED/NONPASS`.

The targeted Python evidence is stored under `sessions/01a26395-68aa-7cb1-9704-3b46cf179355/post-merge-requirement-evidence/` in the primary checkout. It covers the catalog-diff fixture cases and `product_matrix` classification only; it adds no Android, device, CI, or acceptance claim. The failed initial test-import attempt is retained beside the successful rerun.

## Reproduce the audit

The build script reads tracked product ledgers and the retained G4 JUnit XML and report. It also reads the post-merge CI audit. Private evidence paths are supplied locally and are not written to the report.

Set `REPO`, `G4_JUNIT_DIR`, `G4_REPORT`, `G4_MANIFEST`, and `POST_MERGE_CI_REPORT` to the checkout and retained evidence paths. Then run:

```bash
python3 -B "$REPO/specs/product/tools/build_requirement_evidence_matrix.py" \
  --root "$REPO" \
  --g4-junit-dir "$G4_JUNIT_DIR" \
  --g4-report "$G4_REPORT" \
  --g4-manifest "$G4_MANIFEST" \
  --post-merge-ci-report "$POST_MERGE_CI_REPORT" \
  --output "$REPO/docs/engineering/requirement-evidence-matrix.json"

python3 -B "$REPO/specs/product/tools/build_requirement_evidence_matrix.py" \
  --root "$REPO" \
  --g4-junit-dir "$G4_JUNIT_DIR" \
  --g4-report "$G4_REPORT" \
  --g4-manifest "$G4_MANIFEST" \
  --post-merge-ci-report "$POST_MERGE_CI_REPORT" \
  --output "$REPO/docs/engineering/requirement-evidence-matrix.json" \
  --check
```

The second command checks all 123 IDs, the source fingerprints, the policy, all 15 G4 check IDs, the G4 manifest, the retained JUnit XML hashes, and the post-merge report. It does not run Gradle, tests, builds, network calls, ADB, or device actions.

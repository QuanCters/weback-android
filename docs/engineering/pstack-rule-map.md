# Retained rules and executable checks

Scenario 7 changes execution routing. Existing approved product/specification invariants remain in place. This map records existing enforcement and gaps; a listed check is not a claim that it passed on the new candidate.

| Constitution rule | Existing mechanical protection | Remaining judgment or acceptance |
|---|---|---|
| C-001 evidence first, C-012 evidence completion | verification/checks/evidence.py; structured native reports; clean candidate checks | Assess claim scope and evidence provenance; missing proof stays NOT_RUN |
| C-002 spec first, C-003 verification design first | verification/checks/spec_validator.py; requirement/traceability records | Read approval register and independent oracle before implementation |
| C-004 independent oracle, C-008 anti-weakening | Existing regression suites and verification/selftests/test_mutations.py | Independent reviewer audits oracle derivation and test changes |
| C-005 incremental slices | Isolated named worktrees and commits, targeted regression classes | Keep each change tied to one approved outcome |
| C-006 risk gates | policies/checks.json; verification/run.py; CI evidence audit | Risk classification, full G5, human merge/release decisions remain distinct |
| C-007 authority, C-013 human decisions | Read-only reviewer role and no automatic shipping in project config | User controls main merge/release and physical/live activation |
| C-009 defect regression | Existing test suite; verification/defects.jsonl and schemas | Reproduce and retain RED/GREEN with independent expected behavior |
| C-010 security/privacy | Existing security tests, APK validator, variant/manifest checks; network-isolated local proof | Review secrets/privacy; authorize any live/device activity separately |
| C-011 pinned builds | Gradle wrapper checksum, version catalog, wrapper properties; pstack upstream pin/hash manifest | Repeatability and artifact reproducibility have separate proof scopes |
| C-014 clean-room | APK DEX/native integrity checks, frozen RE reference | Review provenance; no decompiled code or vendor binaries in deliverables |

The custom owner/session execution hooks enforced orchestration identity, not any of these application checks. They are retired. Upstream pstack skills are retained byte-for-byte; project adaptations are explicit in AGENTS.md and the workflow. No new linter, weaker policy or modified test is introduced by this mapping.

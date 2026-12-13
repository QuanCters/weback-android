# Offline development candidate handoff

**G4 and G5 PASS for the exact source candidate. Snapshot: 2026-12-12T13:46:26.097017+00:00.** The source candidate is `c1872cabe9ab373f41dfa2edb48150ff12c528dc` (tree `3dfc1b102ba024766777fecc01972fefa2e4bf42`) on `chore/pstack-migration-c7984d6e`, compared with recorded base `e05e0d8cb11b6462a22b0f332ae779d98926416c`. The source remains a development candidate. Full parity and release eligibility remain false. PR #45 is merged; post-merge evidence is recorded below.

The machine-readable [35-feature matrix](pstack-offline-candidate.json) separates the historical ledger from current candidate proof. The source passed all 15 required checks on G4-002. Current matrix entries distinguish scoped offline regression evidence from requirement acceptance, with all requirement-specific limitations retained. The 32 historical `BASIC_TEST_PASS` / `BASIC_PASS` entries belong to their recorded earlier subjects. WB-023 remains blocked, WB-034 remains research complete, and WB-035 final assurance remains unfinished.

## Current qualification

G4-001 is sealed **FAIL**: 14 required checks PASS and one FAIL, native exit 1. Debug completed 1,052 tests: 947 passed and 105 failed, with zero errors/skips. The missing `WE_BACK_DETERMINISTIC_EVIDENCE_DIR` explains the observed persistence failures, including suppressed configuration errors on 13 expected negative controls. The diagnosis preserves FAIL. Cleanup records an absent process group and released shared build slot; the candidate was clean before and after.

G4-002 is sealed **PASS**: all 15 required checks passed with native exit 0 on the exact clean source candidate. Debug passed 1,052/1,052 tests, Pilot 762/762 and Local 537/537, with zero failures/errors/skips. The native run took 814.794 seconds through sealing; process-group cleanup and shared-slot release passed. The root audit checked 2,384 manifest entries and fresh source/XML identities. Native report SHA-256: `3262be6f7f084602ebb9b06dbdb7a6a36bf53120eb5b8243248e869b8fb63393`. The corrected runtime evidence-directory binding changed no source, test, policy, required command or timeout bytes.

The required registry contains 15 checks for Debug, Pilot and Local. Supplemental `release-001` also sealed **PASS**, 481/481 JVM cases across 93 XML files, with clean source identity, 2,447 audited manifest entries and successful process/slot cleanup. This is an existing Release unit-suite result; it builds no Release APK and supplies no release authorization. Required FAIL, SKIP, ERROR, NOT_RUN, TIMEOUT or missing evidence blocks its gate. The older 300-minute allocation stays `NOT_ADMITTED` with its clock unstarted. R8S-030 retains resource FAIL and zero Gradle invocations; R8S-031 retains technical PASS with resource `UNVERIFIED/NONPASS`.

The separate deterministic UI audit passed **105/105** receipt identities against 105 archived Debug XML identities: 18 layout cases, 72 interleaving cases, two positive controls and 13 expected negative controls. Its SHA-256 is `a52984178bd1770bf89d48df709dddf38cf538439fccfe1ce59f0c390425d333`. It audits operand/state JSON and numeric geometry; the fixture emits no screenshots. Actual Activity/controller references and transaction atomicity remain assertions in the passing fixture. This same-model audit had prior fixture exposure.

Hosted CI run `48970090729` also passed all 15 required checks for the same source/base/policy. The downloaded artifact is `16615617215`; its native report and zero-exit evidence audit are retained separately from the local APK subjects. Hosted CI success supplies no human merge authorization.

Independent review accepted **G5 for the exact source candidate and complete reviewed range**, with no unresolved P0/P1. It covers correctness, security, architecture and verification integrity across 715 changed paths, with separate native and UI evidence readbacks. Final receipt SHA-256: `5bd3ea5e58903ef34633aa1d844f5d509939c9f774cae9b39000dfe31d40e57c`. The initial fresh fork inherited no conversation and did not author or previously review the candidate. Its evidence continuation retained the completed source-review context. All roles used the same model; this provides no vendor-diversity or human merge claim.

## Feature matrix

The offline scope column describes implemented or documented scope. The current evidence column reports the exact candidate’s required-check result; it does not assert that all 123 requirements or live behavior passed. Historical implementation/assurance columns are preserved exactly. Detailed requirement IDs, unknowns, blockers and hardware/live obligations are in the JSON matrix.

PR [#45](https://github.com/QuanCters/weback-android/pull/45) merged as `6fe44e1bc4a5832dbf26e6ce39fed8bfcca194c3`, tree `9ba1ecc54ed3d497420063e35692e2cd38484a6b`. Post-merge CI run [48997912742](https://github.com/QuanCters/weback-android/actions/runs/48997912742) passed all 15 required checks on the merge commit. This CI confirms the merged tree. G4 and G5 remain bound to `c1872cabe9ab373f41dfa2edb48150ff12c528dc` and do not transfer to this or a later documentation tree.

The [post-merge requirement audit](requirement-evidence-audit.md) records the mapping and evidence status for all 123 approved requirement IDs. Its machine-readable [requirement matrix](requirement-evidence-matrix.json) preserves incomplete mappings, resultless ledger rows, stale proposal traceability, blocked feature scope, physical validations that did not run, and the separate WB-035 criteria. Full acceptance is not claimed for any requirement.

| ID | Feature | Historical implementation / assurance | Offline scope and limits | Current evidence |
| --- | --- | --- | --- | --- |
| WB-001 | Device capabilities and feature inventory | BASIC_TEST_PASS / BASIC_PASS | Capability inventory and explicit missing/unknown/excluded model handling. Unknown: U01. | G4/G5 PASS; offline regression scope |
| WB-002 | LAN map session and connection UX | BASIC_TEST_PASS / BASIC_PASS | Receive-only LAN session implementation and synthetic timeout/EOF/reconnect/raster fixtures; this run opens no live session. Unknown: U02. | G4/G5 PASS; offline regression scope |
| WB-003 | Synthetic replay clock semantics | BASIC_TEST_PASS / BASIC_PASS | Synthetic replay clock, pause/resume/restart and truthful replay labels. | G4/G5 PASS; offline regression scope |
| WB-004 | Local diagnostic inspector | BASIC_TEST_PASS / BASIC_PASS | Local diagnostic inspector over existing repository data and explicit unavailable composition. Unknown: U02. | G4/G5 PASS; offline regression scope |
| WB-005 | Map-first screen and accessibility | BASIC_TEST_PASS / BASIC_PASS | Map-first Compose screen, consent/security disclosures and accessibility fixtures. | G4/G5 PASS; offline regression scope |
| WB-006 | Device identity and local transport trust | BASIC_TEST_PASS / BASIC_PASS | Synthetic device identity, trust and command-session gating. Unknown: U01, U11. | G4/G5 PASS; offline regression scope |
| WB-007 | Cloud sign-in and session recovery | BASIC_TEST_PASS / BASIC_PASS | Offline sign-in/challenge/session recovery using synthetic provider fixtures. Unknown: LIVE_PROVIDER_ACCEPTANCE. | G4/G5 PASS; offline regression scope |
| WB-008 | Device list, selection and management | BASIC_TEST_PASS / BASIC_PASS | Read-only inventory/selection and explicit unsupported device management. Unknown: DEVICE_MANAGEMENT_CONTRACT. | G4/G5 PASS; offline regression scope |
| WB-009 | Cloud WebSocket and shadow transport | BASIC_TEST_PASS / BASIC_PASS | Offline cloud WebSocket/shadow contract fixtures and synthetic readback. Unknown: LIVE_SERVICE_ACCEPTANCE, MODEL_ROUTING. | G4/G5 PASS; offline regression scope |
| WB-010 | Robot status and battery telemetry | BASIC_TEST_PASS / BASIC_PASS | Selected synthetic inventory, robot status and battery telemetry. Unknown: U07. | G4/G5 PASS; offline regression scope |
| WB-011 | Cleaning duration, area and progress | BASIC_TEST_PASS / BASIC_PASS | Synthetic duration/area/progress and uncalibrated map frame presentation. Unknown: U07. | G4/G5 PASS; offline regression scope |
| WB-012 | Command dispatch foundation | BASIC_TEST_PASS / BASIC_PASS | Simulator command dispatch, ownership, cancellation and settlement. Unknown: U08. | G4/G5 PASS; offline regression scope |
| WB-013 | Start, pause, resume and stop cleaning | BASIC_TEST_PASS / BASIC_PASS | Simulator cleaning start/pause/resume/stop semantics. Unknown: U08. | G4/G5 PASS; offline regression scope |
| WB-014 | Return to dock | BASIC_TEST_PASS / BASIC_PASS | Simulator return-to-dock behavior. Unknown: U08. | G4/G5 PASS; offline regression scope |
| WB-015 | Locate robot | BASIC_TEST_PASS / BASIC_PASS | Simulator Locate behavior. Unknown: U08. | G4/G5 PASS; offline regression scope |
| WB-016 | Suction power | BASIC_TEST_PASS / BASIC_PASS | Simulator suction levels and correlated readback. Unknown: U07, U08. | G4/G5 PASS; offline regression scope |
| WB-017 | Water flow and mop settings | BASIC_TEST_PASS / BASIC_PASS | Simulator water levels, admission and correlated readback. Unknown: U07, U08. | G4/G5 PASS; offline regression scope |
| WB-018 | Cleaning mode selection | BASIC_TEST_PASS / BASIC_PASS | Simulator cleaning mode selection and settlement. Unknown: U08. | G4/G5 PASS; offline regression scope |
| WB-019 | Map coordinate calibration and occupancy semantics | BASIC_TEST_PASS / BASIC_PASS | Synthetic coordinate/calibration/occupancy semantics; live raster remains uncalibrated. Unknown: U03, U06. | G4/G5 PASS; offline regression scope |
| WB-020 | Trajectory overlay | BASIC_TEST_PASS / BASIC_PASS | Synthetic trajectory presentation; Local device trajectory slots remain opaque. Unknown: U04. | G4/G5 PASS; offline regression scope |
| WB-021 | Robot position and heading | BASIC_TEST_PASS / BASIC_PASS | Synthetic pose and heading with provenance/coordinate checks. Unknown: U03, U05. | G4/G5 PASS; offline regression scope |
| WB-022 | Cloud map ingestion | BASIC_TEST_PASS / BASIC_PASS | Synthetic cloud map ingestion and source/geometry gating. Unknown: MODEL_GEOMETRY, DEVICE_BOUND_ACCESS. | G4/G5 PASS; offline regression scope |
| WB-023 | Map management and local snapshots | BLOCKED / NOT_RUN | App-local opt-in encrypted WBMAP v1 snapshot subset, default memory-only maps, imported offline provenance and local deletion. Robot map operations remain blocked. Unknown: DEVICE_MAP_IDS_REVISIONS. | G4 PASS for local subset; robot operations BLOCKED |
| WB-024 | Room selection and room cleaning | BASIC_TEST_PASS / BASIC_PASS | Simulator room selection, geometry, cleaning and readback. Unknown: U03, U08. | G4/G5 PASS; offline regression scope |
| WB-025 | Zone and spot cleaning | BASIC_TEST_PASS / BASIC_PASS | Simulator zone/spot editor, submission lifetime and independent readback. Unknown: U03, U08. | G4/G5 PASS; offline regression scope |
| WB-026 | No-go zones and virtual walls | BASIC_TEST_PASS / BASIC_PASS | Simulator no-go zones/virtual walls with geometry/identity/readback gates. Unknown: U03, U08. | G4/G5 PASS; offline regression scope |
| WB-027 | Cleaning schedules | BASIC_TEST_PASS / BASIC_PASS | Simulator schedule timing, revisions, ownership and cancellation. Unknown: U08, DEVICE_TIMEZONE. | G4/G5 PASS; offline regression scope |
| WB-028 | Cleaning history | BASIC_TEST_PASS / BASIC_PASS | Packaged synthetic history and in-memory removal. Unknown: REAL_HISTORY_CONTRACT. | G4/G5 PASS; offline regression scope |
| WB-029 | Consumables and maintenance | BASIC_TEST_PASS / BASIC_PASS | Simulator consumables/counters and maintenance presentation. Unknown: U07. | G4/G5 PASS; offline regression scope |
| WB-030 | Robot settings and device information | BASIC_TEST_PASS / BASIC_PASS | Simulator settings/device information with identity, consent and readback gates. Unknown: U01, U07. | G4/G5 PASS; offline regression scope |
| WB-031 | BLE and SoftAP provisioning | BASIC_TEST_PASS / BASIC_PASS | Synthetic BLE/SoftAP provisioning contracts and negative gates. Unknown: U08, VERIFIED_TRANSPORT_AUTHENTICATION. | G4/G5 PASS; offline regression scope |
| WB-032 | WAN-independent operation and transport selection | BASIC_TEST_PASS / BASIC_PASS | Synthetic transport selection and isolation boundary fixtures. Unknown: U10. | G4/G5 PASS; offline regression scope |
| WB-033 | Product dashboard, navigation and integration | BASIC_TEST_PASS / BASIC_PASS | Offline dashboard/navigation, English safety disclosures and approved Vietnamese localization. | G4/G5 PASS; offline regression scope |
| WB-034 | Firmware / alternative local agent compatibility assessment | RESEARCH_COMPLETE / NOT_RUN | Read-only compatibility research; firmware/agent implementation is outside the approved scope. Unknown: U01, U09. | Research only; no implementation claim |
| WB-035 | Product candidate build and final assurance | IMPLEMENTING / FAIL | Candidate integration reporting and offline assurance; final hardware/release assurance remains incomplete. Unknown: U02, U12. | G4 PASS; final assurance incomplete |

## Retained limitations and human gates

WB-023 has an app-local opt-in encrypted WBMAP subset, default memory-only behavior, imported offline provenance and local deletion. That subset does not close `WB-023-REQ-02`: device map IDs/revisions and robot-side select/rename/delete remain blocked. SAF import/export remains unavailable while local-only provider containment is unproven. Host tests use a test AEAD provider; AndroidKeyStore TEE/StrongBox and actual OS process-death persistence need their own authorized witness.

WB-019 physical calibration/occupancy labels, WB-020 trajectory encoding, device identity and model-specific control/settings semantics retain their unknowns. Opaque HOSLAM metadata, AUX and trajectory data remain opaque. WB-034 is research-only; firmware modification, exploitation, flashing and alternative-agent installation remain outside the implementation scope.

The [deferred assurance register](../../specs/product/deferred-assurance.md) keeps its closure criteria. Full L05 bidirectional wire evidence and live-update raster hash claims remain INCONCLUSIVE; physical close timing and intermittent disconnect cause remain unproven; HIL-06/WAN independence remains NOT_RUN. DA-06 retains only its historical synthetic replay scope. Broad HIL, mutation/adversarial/performance work, applicable security/privacy review, release assurance and publishing privacy obligations are not closed by basic tests.

This work uses synthetic fixtures, offline variants and loopback mocks. It authorizes no device/cloud access, ADB, physical robot control or live networking. Receive-only HOSLAM, variant isolation, TLS/Keystore protections and truthful simulator labels remain required. Future main merges, release, policy exceptions and physical/live activation remain human decisions. Scenario 6 overnight/swarm automation remains disabled.

## Evidence and documentation identity

Private native evidence stays under `sessions/01a26395-68aa-7cb1-9704-3b46cf179355/pstack-wb035/` in the primary checkout. Retained references in the JSON include frozen source-input hashes, both candidate attempts, native/UI/CI/Release audits, independent review, environment diagnosis and the conditional ledger proposal. No raw capture, credential, device identifier or private conversation history is copied into these documents.

The source evidence subject is the fixed source candidate `c1872cabe9ab373f41dfa2edb48150ff12c528dc`. The merged commit and this handoff update have different trees and receive **no automatic G4/G5 qualification**. Old APK evidence cannot be assigned to a new binary. The audited local APK subjects are listed below; the names identify build variants and do not authorize installation or live behavior.

| Variant | SHA-256 | Bytes |
| --- | --- | ---: |
| Debug | `b7867bee5e7bd8e5fbe60f681e0fd58ffb692b917f31030c5c2a0886848b0dcf` | 27,360,047 |
| Local | `21e2dbc80751df0f9667412d16077307bf544be5b27eeb1ee35a9d9c91f4c752` | 25,612,553 |
| Pilot | `1e7027f92062fc8b5af4689d90e7e7a57893d3ae2bb692e7a9795675d3fa04a6` | 26,693,952 |

The active ledger records exact current proof while preserving earlier adverse rows and evidence. Seventeen old defect rows have independently accepted current repair logic and regression identities. Localization proof retains exact source-set scope. WB-023 whole-feature BLOCKED and WB-035 final assurance FAIL remain unchanged.

The PR review, G6 merge, and merge-commit CI are complete. Continue from a concrete approved requirement gap or a reproduced defect. Do not rerun G4 or G5 solely to turn this evidence document into a product qualification. Release and physical/live acceptance remain separate human gates.

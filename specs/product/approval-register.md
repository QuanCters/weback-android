# Feature-First adoption — consolidated owner decision

**Approved by QuanCters in both roles on 2026-11-29. Effective on main.** This is one batch decision for ordinary offline/simulator work on WB-001..035. The owners can accept the proposed column as a unit or record exceptions by ID. An exception blocks its dependent scope until reconciled. Record the exact reviewed adoption commit, date, role and identity for each signature. Git authorship, review-ready verdicts and baseline test results confer no approval.

## Decision scope

| Sign-off | What the owner accepts |
|---|---|
| PO (G0/G1) | Product mission, roadmap, scope, risk and observable criteria. REP T2, OBS T3, UX T2 with its three elevated controls (all-state truthfulness, Stop Live reachability, accessibility tree). Select the twenty decisions below. |
| Lead (G2/G3) | Product stack, design and independent oracles for each sufficient contract. Approve the three reviewed allowlists, replay regression matrix, inspector threat model, UX accessibility matrix, verified discovery correction, sole net-positive test adaptation and the serialized path allocation. |
| Both | Constitution-only amendment under §3.1, roadmap and AGENTS transition, LOC Task 8 progression, scoped replay amendment, OBS fallback and staged UX/OBS slot. Approve the [adoption ADR](adoption-adr.md), including slice-specific diff audits and both integrated UI configurations. Actual merge, protected changes, live experiments and release retain their separate authorities. |

## Proposed decisions

| ID | Proposed owner decision |
|---|---|
| Q-REP-01 | Pause freezes freshness and presents paused synthetic identity. |
| Q-REP-02 | Foreground leaves replay paused until explicit Resume. |
| Q-REP-03 | Enforce the 180 s cap in playback time after Connected. |
| Q-REP-04 | Stale starts strictly above 10,000 ms. |
| Q-REP-05 | Retain on screen exit only in-process. Process death resets replay. |
| Q-REP-06 | Use `PAUSED (SYNTHETIC REPLAY)` also from stale, connecting and waiting for the first map. |
| Q-REP-07 | Approve the source-scoped LOC-001 AC-508.1/design §3.3 amendment below. Record its landed revision before REP production edits. |
| Q-REP-08 | Play while playing is idempotent. |
| OBS D-01 | Classify the inspector T3. |
| OBS D-02 | Use the 12-field fallback. Omit both terminal EOF totals and the LOC accessor. Preserve the conditional 14-field design and its oracle for a later explicit T4 decision. |
| OBS D-03 | Render enums in the inspector. Keep the map ViewModel label table with its existing owner. |
| OBS D-04 | Export only on an explicit clipboard gesture. |
| OBS D-05 | Use the registered checks. A dedicated obs-* policy transition is outside this batch. |
| OBS D-06 | Defer cross-process persistence (OBS001-D01) to a separate T4 proposal. |
| UX Q-01 | Echo mapAgeMs in the pinned dock without duplicating its test tag. |
| UX Q-02 | Use the explicit map interaction toggle. |
| UX Q-03 | Allow collapse of the active live card only if both original disclosures still satisfy assertIsDisplayed. Otherwise keep the card expanded. |
| UX Q-04 | Use a two-pane landscape presentation with a 180 dp raster floor. |
| UX Q-05 | Stop Live takes one tap. |
| UX Q-06 | In the pre-inspector composition reserve a visible, disabled 48 dp slot. Use the single functional OBS entry once integrated, per the ADR. |

## LOC-001 and oracle dispositions

- **Replay.** The proposed diff to AC-508.1 and design §3.3 qualifies the source-agnostic FSM. Synthetic post-connect deadlines and displayed age consume logical playback time. Live keeps 5/30/10/15/180 s connect, first-map, stale, partial-frame and cap behavior. Preserve generation fencing, socket teardown, retention and AC-505.1/505.2. REP's full oracle matrix remains binding, including Connected while paused and the unbounded pre-Connected risk. See [reviewed validation](../../docs/engineering/REP-001/REP001_VALIDATION.md).
- **Inspector, default.** For the signed D-02 fallback, AC-601.1/TEST-OBS-601 assert the exact first twelve fields through sessionElapsedMs. TEST-OBS-604 still excludes fabricated received-byte totals. AC-602.2/TEST-OBS-605 stay indexed as conditional, outside the selected scope, without a pass result. Omit both fields from the UI/export and prohibit OBS writes to LocalMapModels.kt and LocalMapRepository.kt. Keep all other criteria, privacy oracles and regression assertions. See [detailed design §3.2](../changes/OBS-001/design.md).
- **Inspector, optional T4 amendment text (unselected).** If both owners separately authorize the 14-field alternative, add to LOC design §4's projection allowlist only `terminalBytesConsumed: Long?` and `terminalFramesDelivered: Long?`, default null. Copy the existing successful HoslamFinishResult.EndOfStream totals only for clean EOF. Clear on generation reset and every other terminal path. Failed finishes and live transport byte counts are unavailable. AC-508.2 caps, closed logger, redaction and zero persistence continue to apply. Activate the original AC-601.1/602.2 and TEST-OBS-601/605 field-set and provenance oracles on that separately approved revision.
- **Progression.** Task 8 and AC-510.3 permit scoped offline preparation and separately authorized experiments before L05 closure. Preserve AC-510.1 unsupported controls and all AC-510.2 proof obligations. No physical capability activation without approved model-specific evidence, identity and safety. WAN isolation requires separate written authorization. R4 owner restoration is outstanding.
- **UX.** Accept the [corrected local check mapping](../../docs/engineering/UX-001/UX001_VALIDATION.md). Keep AC-911.2, its frozen tags, delta audit, independent review and actual candidate discovery. The conditional slot interpretation scopes AC-910 and TEST-UX-508 to inspector availability. Keep its unavailable-state inertness oracle and also verify the functional entry with the OBS navigation oracle. Screenshot, TalkBack, HIL and extended assurance keep their actual dispositions.

## Landing record

The constitution amendment became effective on main at `fd40a86f7cb7f226cce8d65f06e44728f5ff7d13` via PR #24 on 2026-11-29. QuanCters authorized a normal squash merge only for verified head ff4fa53e. The required candidate check passed. The landed tree matched the reviewed constitutional tree.

PR #25 landed at `5d7800a96378afffb7e7cb160f1707ba7baf3bdf` on 2026-11-29 under the separate conditional squash authorization from QuanCters. Its tree matches the reviewed head `816f18046187b9f8b33eb50b6e55f9153b5a86c5`. All 15 candidate checks passed in run 46303904245. Both scoped LOC amendments and the product batch are effective. Subsequent protected-main merges and release retain their own authorization requirements.

## Signature record

On 2026-11-30 QuanCters, acting as PO and Lead, approved a fixture-only correction to TEST-REP-011 in the regression matrix reviewed at `96eaf78e0cfc55158fcf3fed30619aa16b924da5`. Deliver the first partial byte at playback 0 ms, pause at playback 14,999 ms, and expect the 15,000 ms incomplete-frame timeout after one resumed millisecond. The original row delivered the first byte at 14,999 ms, leaving only 1 ms of frame age at the asserted timeout. This decision applies solely to that row's setup.

| Role | Decision | Identity | Date (UTC) | Exact adoption commit | Exceptions / limitations |
|---|---|---|---|---|---|
| Product Owner | APPROVED | QuanCters | 2026-11-29 | `96eaf78e0cfc55158fcf3fed30619aa16b924da5` | All twenty decisions as proposed. Retained boundaries below. |
| Lead Maintainer | APPROVED | QuanCters | 2026-11-29 | `96eaf78e0cfc55158fcf3fed30619aa16b924da5` | All twenty decisions as proposed. Retained boundaries below. |

The owner explicitly confirmed both roles and the approving identity in session `01a228c9-8bc0-7150-906f-61fd180a9e14`. D-02 selects twelve fields. The two EOF totals and cross-process persistence are deferred. Formal L05 remains INCONCLUSIVE. Existing safety, privacy, protocol evidence and verification integrity requirements apply. Physical experiments, firmware modifications, WAN isolation, protected-policy changes, protected-branch merge and public release require separate authorization. No further exceptions.

The scheduler starts at WB-001 under the signed batch. No additional routine per-feature approval is required within the signed scope. The scheduler uses the single feature index for dependencies and continues with independent ready features.

On 2026-11-30 QuanCters, as PO and Lead, approved correcting TEST-REP-038. With both anchors at Connected and no valid map, refresh at 180000 ms yields ERROR / FIRST_MAP_TIMEOUT and replay FAILED. The no-map session-cap branch is unreachable under these anchors. The mapped cap scenarios still require SESSION_LIMIT_REACHED.

On 2026-11-30 QuanCters approved a bounded handoff for the packaged synthetic replay source. Use a rendezvous flow. Its collector may hold one current-generation data or terminal event through pause, delivering it once under the repository lock after resume. Connected remains immediate. Stop, restart and close invalidate the handoff. Live and non-cooperative sources retain the signed rejection and fencing rules. Separate producer and consumer schedulers must demonstrate zero paused maps, a single fixture read and exact EOF or typed failure on resume.

On 2026-11-30 QuanCters, as PO and Lead, approved two read-only computed nullable integer getters on LocalMapRepositoryState for the retained frame width and height. They read dimensions from the current state snapshot and have no backing fields. The inspector's projection consumes the getters. AC-603.3 and its zero-token oracle remain in force for inspector and export sources. The summary contains the signed twelve fields. The approval grants no other OBS write to the state model.

On 2026-11-30 QuanCters approved two WB-004 review corrections against inspector candidate `55751af`. The repository may provide one internal generation-checked callback serialized through the synchronous clipboard write using its existing state lock. Format outside the lock. Verify a generation transition racing with delivery. The existing live-target consent-clear callback may move from the map screen's stop observer to activity stop handling for both map routes. Verify background and return from Diagnostics requires fresh confirmation even when idle. These amendments supplement the two computed dimension getters approved at `8cbb918`. The twelve-field selection, original privacy pins, zero raster-access scan, read-only transport and conditional terminal totals retain their signed dispositions.

On 2026-11-30 QuanCters, as PO and Lead, approved a 28-file total for WB-004. The two additional Task 7 documents are limited to `specs/changes/OBS-001/traceability.json` and `specs/changes/OBS-001/OBS001_IMPLEMENTATION_REPORT.md`, alongside the 26 application and test paths on candidate `0fdd2ce`.

On 2026-11-30 QuanCters, as PO and Lead, approved the scoped interpretation of AC-609.1 and TEST-OBS-628. Apply the signed scalar-line regex to the twelve scalar summary lines. Verify the optional operator label, history delimiters, event rows, truncation flag and conditional reason against their separate design §6 grammar. The export format and AC-609.2 bounds stay in effect.

On 2026-11-30 QuanCters approved capturing the loopback port before installing the mock dispatcher in the protected WB-007 FIX-405 test. Use that port in its two response URLs. The assertions and response timing retain their original meaning. The thread dump at candidate e1af839 shows the delayed handler waiting for the monitor held by MockWebServer.shutdown.

On 2026-11-30 QuanCters approved three bounded WB-005 resolutions.

- In STALE, DISCONNECTED and ERROR with a retained frame, show the exact resource text “STALE — last received frame retained” in the sibling indicator. The ViewModel continues to supply the separate connection-state label.
- In MapSnapshotRetentionTest.kt at line 73 and UnsupportedCleaningStopTest.kt at line 101, replace only the pinned Stop scroll step with displayed and enabled assertions before the click. These are additional protected adaptations to the original lifecycle-test approval.
- The disabled inspector reservation may ellipsize its one-line label under width pressure. Expose the complete exact label in accessibility semantics and preserve the 48 dp slot. Safety labels keep their existing visibility requirements.

On 2026-11-30 QuanCters approved nullable validated fields for WB-010 read-only pilot presentation. Missing fields are unknown. A reading is stale when its monotonic receipt age is strictly above 30,000 ms. This decision applies to presentation and retains the simulator and physical authorization contracts.

On 2026-11-30 QuanCters resolved WB-005 traversal as Back, connection state, Stop Live, then source badge. The disabled inspector is last. Disconnected and error spoken summaries may use a neutral prefix and must retain every ViewModel fact. Rerun the two original protected truthfulness assertions.

On 2026-11-30 QuanCters approved the WB-010 repair after the protected first-selection regression at `230d44d`. A listener opened before selection may bind once to its first same-epoch selection. It must reject stale deliveries after reselection. Rerun the original ReviewRegressionTest assertion intact.

On 2026-11-30 QuanCters approved an additional visible “App-level controls only” summary in the WB-005 live dock alongside the exact signed warning. Verify both across the signed windows and font sizes. At enlarged landscape sizes the dock may span the two scroll panes and the existing raster title may move below the raster to keep the full raster floor and safety controls visible.

On 2026-11-30 QuanCters approved redistributing the WB-005 dock content within the signed 64, 96, 128 and 184 dp portrait heights. Both disclosures must remain visible. Rerun all four original Ux001LayoutTest referenceDock cases unchanged.

On 2026-11-30 QuanCters approved measured growth of the compact portrait WB-005 top app bar when its labels require additional space. Preserve the full map title, Diagnostics immediately before Back when available, and at least 48 dp for both action targets.

On 2026-11-30 QuanCters approved correcting the compact portrait map bar’s traversal grouping after the two platform focus assertions at Ux001AccessibilityTest.kt line 197 failed on 9690a5c. Rerun those original assertions in both inspector configurations and the complete impacted layout matrix.

On 2026-11-30 QuanCters approved independently measured pane headers for enlarged landscape. Pin state and Stop above the map pane and source, age and both disclosures above the right pane. Start each scroll pane below its own header. Preserve the 56 dp app bar, scaled text, approved focus order and 48 dp Stop target.

On 2026-11-30 QuanCters approved measured portrait dock growth only as needed for long state text. Verify all labels, the full Stop target and the visible raster floor. The four fresh-state reference heights still apply. At 640 × 320 dp and double font scale only, an empty map after backgrounding or rotation may show part of its measured 180 dp placeholder in the first viewport. Verify the complete state label, disabled Stop and scrollable placeholder. Every populated landscape state retains the visible 180 dp floor.

On 2026-11-30 QuanCters approved one process-owned startup inspection for the encrypted session store shared by the ordinary and restricted pilot coordinators. Both must observe the result before sign-in. Verify restart and concurrent entry with offline fixtures. Startup remains OFFLINE_DEFAULT with zero cloud provider or transport calls.

On 2026-11-30 QuanCters approved applying the existing pilot JSON limits to WB-010 inventory responses. Reject duplicate object keys and nesting beyond 32 levels. Test both limits, including a valid response at the limit. Malformed inventory follows the existing AC-466.2 termination and cleanup path.

On 2026-11-30 QuanCters approved process-local credential write ownership for WB-007. A delayed cleanup must preserve a newer owner’s saved record. An unresolved clear blocks dispatch until cleanup succeeds. The latest account submission wins. Cover these cases with offline regressions and preserve the signed encrypted format and authorization gate.

On 2026-11-30 QuanCters approved counting empty arrays and empty objects in the 32-level container limit for inventory HTTP responses and pilot HTTP request envelopes. Other parser consumers retain their existing contracts.

QuanCters approved diagnosis of the interrupted WB-010 Pilot timeout at 7240359, an unchanged clean-checkout rerun of expiredTargetAuthorizationCannotDispatchMovement, and the affected matrix.

QuanCters approved scoping the joined WB-007 epoch fence to successful authentication and preserving the existing failure outcome. Rerun the unchanged protected SessionLogoutHttpTest.replacingAccountRetiresOldCallEvenWithNoEpochListeners.

QuanCters approved carrying the issuing session epoch into PilotSessionController cleanup and checking shared storage health at login HTTP-call admission in SessionHttpCalls. Cover both with offline regressions.

QuanCters approved distinct wording for the pinned WB-033 read-only inventory summary. Keep the device information dialog label and its protected assertion intact and rerun the sheet matrix.

QuanCters approved requiring a recorded simulator write before a matching mode report can settle the request as Applied. Advance virtual time before matching reports in SimulatorSettingsPanelTest and SimulatorSettingSessionTest, preserve all existing assertions and add a regression for a premature matching report. This amendment applies only to mode settlement.

On 2026-11-30 QuanCters approved replacing WB-020’s synthetic point parser with explicit parsing of the existing signed decimal grammar. Keep Ux001CompatibilityTest intact and rerun the trajectory and integrated suites after its private-LAN pattern assertion failed at efe2952.

On 2026-12-01 QuanCters approved diagnosis and scoped repair of the three WB-025 readback timeouts at `aaf641c`. Preserve the assertions and rerun the affected cases. Fixture-only `cada688` advanced the Robolectric main looper that owns the delayed simulator reply.

On 2026-12-01 QuanCters approved source-specific applicability for WB-033-REQ-02. Verify every reachable state on each of the six surfaces, record structurally unreachable cells with source evidence, and test signed editor omissions.

On 2026-12-01 QuanCters approved correcting WB-004’s device activation to `NOT_APPLICABLE`. The tracker at `f9e5578` recorded `LOCAL_ONLY` in that field. The inspector reads the existing map repository and has no independent device activation. Its signed development scope is `LOCAL_ONLY`. [WB-004 plan](features/WB-004/plan.md)


## 2026-12-02 WB-033 localization G2/G3 decision

On 2026-12-02 QuanCters, acting as Product Owner and Lead Maintainer, approved with conditions the reviewed WB-033 localization amendment design and independent oracle structure at commit `fe6f5149270a8e5160bba79efcb63da83dcfda6d`, tree `836cf72499bd9075d1947c70f451d148c38b71f0`. The approved presentation-only resource scope is the 53 identified MissingTranslation keys plus the two supplementary Vietnamese dock-summary keys (55 total). The approved proposal SHA-256 is `7be42120ff6b2dba836846b23b3386df9e315f1df7eb8262d1d3e7a68c693d24`; frozen English oracle SHA-256 is `dbba4661b8242c056e89a308f87c870502dfc778dbd7c883d4b2c11816d5a785`; proposed Vietnamese oracle SHA-256 is `145fe38e828cdf8ab575d78834d8e6a61f024f3f596dab0ebd47cc46e84a4f5e`. Independent review evidence: `sessions/01a23282-ff29-7f13-93ca-81889f13372f/wb033-fe6f514-independent-review.txt` in the primary checkout.

This decision does not establish Vietnamese linguistic correctness or authorize production implementation yet. Both independent fluent Vietnamese safety review and demonstrated bilingual layout feasibility must be documented and accepted under existing governance before implementation. Material changes to the reviewed design or oracle require independent review and exact-revision approval. Preserve default English bytes, original English warning and controls disclosures in their required locations, ViewModel verbatim source/state labels, safety, consent, privacy, source and variant boundaries and protected checks. No new transport, storage, upload, commands, physical operation, protected-main merge, release, or protected policy/harness change is authorized by this decision.

## 2026-12-02 WB-035 T4 Harness v4 & Unit-Test Deadline Landing (`fed94f1`)

On 2026-12-02 at `07:42:56Z`, QuanCters (Product Owner & Lead Maintainer) fast-forwarded `product/integration` from `681e6643095f431f82115f44cc599f442fc0a017` to joined candidate `fed94f1ed4b21d6ad0b01b84d6cb2348d4b7b755` (`tree: 93c8c34beb05b740855d411449ac3355b3fe82b1`), landing:
- **Harness v4 Patch (`wb035-protected-harness-proposed.patch`):** `SHA-256: d890a3e3851fb3475962412620a9324e84ff902ef8154e8ac9c96cbe79de1df6` (213/213 harness selftests PASS; independent audit `206361f5` CLEAR).
- **Regression Oracle Spec (`wb035-regression-oracle-spec.md`):** `SHA-256: fa0b3160f7ad512c4013f3b7f2c7e9650460fbb5dd7ccce5bfdfecb28a642a93`.
- **T4 Approval Request Package (`wb035-protected-harness-and-deadline-approval-request.md`):** `SHA-256: 063dffb2a0482ccc885f99ffc40a4db7a948d45c687741e8757018d115cce6ef` (accepted for documented cross-reference correction only from `407fd441...`).
- **Updated `policies/checks.json`:** `SHA-256: 47afc3fff1602ef172bb84ca8791d2b1353e51b6a4c22505d53380ca641967da` (`timeout_seconds: 180 -> 360` solely on `android-unit-tests`, `pilot-android-unit-tests`, `local-android-unit-tests`; `300s` lint deadlines and `--rerun-tasks` preserved).

**T4 Completeness & Remaining Gates:** T4 is **NOT** declared complete and `fed94f1` is **NOT** declared fully qualified: (1) `TRANSITION_AUTHORIZATION` and `APPROVED_POLICY_SHA256` synchronization were not persisted in disk/CI artifacts (`policies/checks.baseline.json` remains `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4`); (2) `fed94f1` candidate verification is `14/15 PASS` with `android-lint` `FAIL` (`53` pre-existing `MissingTranslation` errors pending WB-033 qualified human Vietnamese safety sign-off on `wb033-v3-human-review-table.md` `996d0065...`); and (3) `main` remains untouched at `bc7f6d6589b4962c092574d998f6dfce532b17c7`.

## 2026-12-02 WB-033 Human Vietnamese Safety Approval (`APPROVED`)

On 2026-12-02, **QuanCters** (Senior Developer, Product Owner and Lead Maintainer; fluent Vietnamese speaker with technical safety-domain qualification) explicitly reviewed and **APPROVED** all 55 Oracle v3 Vietnamese localization entries and the combined `L10N-02` bilingual layout amendment for WB-033 production implementation:
- **Reviewed Oracle v3 Commit:** `a723bd1f8256f708c0c7182e991ae84c5b821d88` (`localization-oracle-vi-proposed.json` `SHA-256: f1b7cd725b25742072de95d768dbe36672528cb98c1bc76478db8c065120ec6c`)
- **Reviewed 55-Key Human Review Table:** `sessions/e910cfa5-a928-41e3-9b04-b745bafa1821/wb033-v3-human-review-table.md` (`SHA-256: 996d006592a4160dca0b1e12c2726ab4fca3bbabe6885b4b247fd2a379cff80c`, preserved unmodified)
- **Approved Combined `L10N-02` Layout Candidate:** `bb8fedd3f338c03b1a856ed5d02df28d6ab7f392` (`wb033-l10n02-layout-amendment-proposed.md` `SHA-256: 693fffca3be12842f66211cfd584863abd872c117a8ae37cf83539e5e4ffa10d`)
- **Decision / Signature / Date:** `APPROVED` — `QuanCters` (`2026-12-02`)
- **Authorized Scope:** Implement all 55 localization resources, combined `L10N-02` layout, all four production-wiring caveats, permanent regression tests, independent implementation review, and full offline qualification while preserving WB-023 local storage boundaries, original English safety disclosures, `WB-023-REQ-02 = BLOCKED`, `WB-034 = RESEARCH_COMPLETE`, `L05 = INCONCLUSIVE`, `HIL-06 = NOT_RUN`, and untouched `main`.



## 2026-12-06 TU-01 selected requirement and scoped correction approval

QuanCters, acting as Product Owner and Lead Maintainer, selected `TU-01: PRESERVE_VISIBLE_EMERGENCY_CONTROL` and approved the corresponding branch of request SHA-256 `87c32369bc5a2b9259f14fca29cc4e921dc4a07862229fd7a20867ae99c9662a`, bound to conditional independent strategy/oracle acceptance `038a0cbd84409c2a93d1ba3241356ed1170845b8b3473ddf2042ff78fa9685e0` and baseline candidate `0d664155fc6859fb8e07c177e14131a5fafa49f3` (existing corrective PR #35).

Once the pilot Emergency Disconnect control has been brought fully into view, asynchronous cleanup-result insertion must preserve full readability and operability without another scroll. Exact pixel/scroll-offset equality, sticky/global no-scroll behavior and a conflation with Stop Live, network revocation or physical robot stopping are expressly excluded. This prospective clarification neither proves an earlier explicit-contract violation nor establishes the historical canonical cause.

The owner approved the four named WB-033 contract files; protected predecessor and additive deterministic test paths; the single `PilotReadinessSheet.kt` status/result reorder; and a separately isolated `.github/workflows/ci.yml` diagnostic scope. Written Lead approval is subject to genuine readiness, independent source/oracle/workflow/lineage/trigger acceptance and protected-asset isolation. Preserve all 18 predecessor identities, 22 protected assertion mappings, nine existing and six additional controls, the 90-row trace and every historical failure. Commit this selected specification before implementation.

Prospective caps: 180 minutes total, 45 minutes source/static, 35 minutes independent review, 15 minutes evidence reconciliation; two serialized hosted jobs/one attempt each with 25-minute hard timeouts; four serialized Gradle invocations at most 360 seconds each (RED, GREEN controls, GREEN matrix, Pilot impact), two workers and unchanged 2 GiB heap. Zero local Gradle, retries, canonical attempts, variable mutations or merges. Stop conditions in the exact request remain binding. PR #35, both repository variables, event 12, ownership, eight holds, T4 suspension, blocked native Goal, release/live boundaries and historical accounting remain unchanged. No canonical G4, merge, synchronization, retirement, hold clearance or live activity is authorized.

## 2026-12-06 TU-01 oracle-sequence clarification approval

QuanCters, acting as Product Owner and Lead Maintainer, approved exact amendment SHA-256 `709eebf3a32de3690b85c7c006b75814a31a86dbb19dfe1c632a25c0140958c0`. TU-01 and accepted specification `8e14357b698a7f811abc288d058a094522f5f183` remain valid. Prepare and independently accept the complete correct state-bound oracle and all 15 actual-path controls before production RED; freeze identical test/oracle bytes through RED/GREEN. RED uses unchanged production layout; GREEN changes only the approved status/result-surface reorder. Production inverse-fix proof requires exact source correspondence; verifier sensitivity is independently assessed through the 15 controls. Do not manufacture six legacy receipt failures or weaken captureCoherent. Preserve all historical findings and qualified evidence.

Prospective completion uses only recorded unconsumed caps: 2,197 seconds source/static, 1,818 seconds independent review, 600 seconds evidence reconciliation, two hosted jobs/one attempt each and four serialized Gradle invocations at most; original per-command/job limits, two workers/2 GiB heap and all prohibitions remain binding. The original allocation stays closed with its actual accounting. No canonical qualification, merge, variable mutation, T4/Goal resumption, hold clearance or live activity is granted.

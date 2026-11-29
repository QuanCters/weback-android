# REP-001 — Independent Specification Review (Consolidated Record)

| Field | Value |
|---|---|
| Change ID | `REP-001` |
| Reviewed revision | `1.0.0` (round 1), `1.1.0` (round 2 re-review) |
| Final reviewed revision | `1.1.0` |
| Canonical base | `68d2aea811b554a3a9dff4f9b02fe88394fd4c80` |
| Review mode | Read-only, adversarial, independent of document authorship |
| Reviewers | Two independent review passes: normative/architecture, and verification/test-integrity |
| Production edits during review | `0` |
| Tests / builds / ADB / hardware during review | `NONE` |
| Review verdict (round 1) | `CHANGES_REQUIRED` |
| Review verdict (round 2) | `CHANGES_REQUIRED` — 3 new blocking issues |
| Closure state after revision `1.1.0` | All round-1 and round-2 blockers addressed; see §4 |

## 1. Purpose and method

The review existed to test whether the `REP-001` specification set could be approved and handed to
an implementation stage without later rework, without changing live behavior, and without
weakening verification.

Method:

1. Read every deliverable in the session directory.
2. Cross-check every factual claim against the actual base source at `68d2aea`.
3. Cross-check every normative statement against
   `specs/changes/LOC-001/{requirements,design,validation,tasks}.md`.
4. Cross-check every test row against the existing test suite to adjudicate whether it can actually
   fail on base.
5. Re-review after corrections, specifically hunting for issues introduced by the corrections.

Reviewers did not author the documents and did not edit any file.

## 2. Round 1 findings and disposition

Round 1 returned `CHANGES_REQUIRED` with the findings below. Disposition refers to revision
`1.1.0`.

### 2.1 Blocking

| ID | Finding | Disposition |
|---|---|---|
| `R1-B1` | Requirements declared an amendment to `LOC-001` while the allowed-path manifest forbade touching `LOC-001`. The two deliverables contradicted each other on the central governance question. | **CLOSED.** Header now states `Modifies in this stage: Nothing`; §1 states REP-001 "does not itself amend anything"; `REQ-REP-012` makes a separately authorized amendment a hard precondition; the manifest prohibits `specs/changes/LOC-001/`. |
| `R1-B2` | The audit mischaracterized `AC-508.1` as live-scoped. `AC-508.1` is scoped to `LocalMapRepository` and is source-agnostic, so REP-001 as specified is a deviation requiring an amendment. Base is already non-conformant on synthetic rotation. | **CLOSED.** Audit §5.3 rewritten as "corrected reading", quoting the source-agnostic scope, noting the internal inconsistency between `requirements.md` and `design.md` §3.3, and adding `REQ-REP-012` plus a withdrawal path. |
| `R1-B3` | `REQ-REP-009.2` mandated `SESSION_CAP > IN_FRAME > FIRST_MAP > CONNECT` on ties, but base gives `FIRST_MAP` priority over `IN_FRAME`, so the requirement contradicted `REQ-REP-010.2`. | **CLOSED.** `REQ-REP-009.2` now preserves the base rule exactly (`SESSION_CAP` wins any tie; otherwise first-considered wins, `FIRST_MAP` before `IN_FRAME`), and `TEST-REP-041` proves it. |
| `R1-B4` | `TEST-REP-008`, `009`, `010`, `014` were classified `RED` although their steps contain no pause, so base already satisfies them. | **CLOSED.** Reclassified `GREEN_GUARD`; paused equivalents added as `008P`, `011`, `014P`, `047`. |
| `R1-B5` | The primary oracle `playback_elapsed` and `byte_offset` were asserted but absent from the declared observable surfaces and nonexistent on base, producing compile failures rather than behavioral RED. | **CLOSED.** `sessionClockElapsedMs` added to observable surfaces and flagged `GREEN_ONLY on base`; `TEST-REP-001` reclassified; byte offset explicitly declared non-observable and removed from `AC-REP-003`; single naming fixed in design §9.4. |
| `R1-B6` | Design §4.2 said no stream event is processed while `PAUSED`; §8.2 said a racing event is processed; base in fact processes EOF/error while paused. | **CLOSED.** §4.2 and §8.2 now agree: `BytesChunk`/`EndOfStream`/`StreamFailure` are rejected by the repository; linearization defined by lock acquisition; `TEST-REP-036` added. |
| `R1-B7` | `REQ-REP-006.2` was unsatisfiable for pauses in `CONNECTING`/`WAITING_FOR_MAP`, where `MapViewModel` ignores `replayState`. | **CLOSED.** Requirement scoped to "every connection state in which pause is accepted"; design §10 label table adds those rows; `TEST-REP-019`, `035`, `037` added. |

### 2.2 High

| ID | Finding | Disposition |
|---|---|---|
| `R1-H1` | The `TEST-REP-019` accessibility expectation required the literal `NOT LIVE`, which the specified paused label does not contain — a test-weakening pressure vector. | **CLOSED.** `REQ-REP-006.5` and design §10 require only the source name and absence of a positive `LIVE` claim. |
| `R1-H2` | `TEST-REP-033` was simultaneously `NOT_RUN` and `RED`. | **CLOSED.** Reclassified `GREEN_GUARD`; the mutation audit is now `TEST-REP-045`, `NOT_APPLICABLE`. |
| `R1-H3` | Validation §3.1 and the matrix disagreed on `TEST-REP-007` and `TEST-REP-013`. | **CLOSED.** Both `GREEN_GUARD` in both documents; full row-by-row reconciliation performed. |
| `R1-H4` | "Synthetic deadlines remain globally bounded" was false for the pre-`Connected` window. | **CLOSED.** `REQ-REP-003.3` now says "bounded in playback time after `Connected`"; `REQ-REP-003.6` and design §3.2 record the pre-`Connected` window as an accepted residual risk that must not be described as bounded. |
| `R1-H5` | The watchdog time source was under-specified: `waitAndFire*` and `monitorStaleness` could read cross-domain and either never fire or hot-loop on `delay(1)`. | **CLOSED.** `REQ-REP-009.6`, design §3.3, invariant `I13`, and mutants `M-REP-14`/`M-REP-18` require same-domain reads in the evaluator and every watchdog loop. |

### 2.3 Medium and low

| ID | Finding | Disposition |
|---|---|---|
| `R1-M1` | Design §6.2 "pause must not cancel deadlines" conflicted with the freeze mechanism. | **CLOSED.** Replaced with "must not extend a budget or reset an anchor; suspending or clock-gating watchdogs is required". |
| `R1-M2` | The audit omitted `Play`-while-`PLAYING`, which restarts on base. | **CLOSED.** Audit §3.2 documents it; `REQ-REP-005.5` declares the intentional change; `Q-REP-08` records the decision. |
| `R1-M3` | Audit line references were systematically off. | **CLOSED.** Citations re-checked; the limitations section now states that symbol names are authoritative for multi-line ranges. |
| `R1-M4` | Matrix rows `025`–`031` duplicated existing live tests as new tests. | **CLOSED.** Reclassified `existing_test_reference` with `authoring: none`. |
| `R1-M5` | `allowed_read_only` omitted paths the new tests need. | **CLOSED.** Fixtures, `TestDispatcherProvider`, `RasterSnapshot`, `OfflineAppContainer`, `AppContainer`, and local-variant test directories added. |
| `R1-M6` | Tasks marked `REP001_INDEPENDENT_SPEC_REVIEW.md` and `REP001_CHECKPOINT.md` as done while they did not exist. | **CLOSED.** Both artifacts are now present. |
| `R1-M7` | Mutant-to-killer mappings had wrong edges and missing mutants. | **CLOSED in part** — see round 2 `R2-B3`; the table was rebuilt and later corrected again. |
| `R1-L1` | The live stale exact equality at `10_000` ms was claimed covered but was not. | **CLOSED.** `TEST-REP-027E` added; validation §3.2 explicitly states the existing gap. |

## 3. Round 2 findings and disposition

Round 2 confirmed 18 of the 20 round-1 items closed or downgraded, and raised new issues introduced
by the corrections.

| ID | Finding | Disposition |
|---|---|---|
| `R2-B1` | Pausing in `CONNECTING` would reject the `Connected` event, which `SyntheticReplayTelemetrySource` emits before its first pause gate. That would leave `connectedElapsedMs` null, so the first-map and session-cap deadlines would never be installed — a resumed session with no cap. §4.2 ("any stream event") also contradicted §8.2 ("bytes, EOF, failures"). | **CLOSED.** `REQ-REP-005.7a` makes `Connected` the sole accepted event while paused, installing anchors at the frozen playback instant with zero consumed playback time; design §4.2/§8.2 aligned; `TEST-REP-046` guards it. |
| `R2-B2` | Design §4.2 mapped the session-cap deadline to replay `FAILED`, contradicting base, the audit, and `TEST-REP-010`, which requires `COMPLETED` when a prior map exists. | **CLOSED.** §4.2 split into separate first-map/in-frame (`FAILED`) and session-cap (`COMPLETED` if a map exists, else `FAILED`) rows; `REQ-REP-005.7b` states the rule. |
| `R2-B3` | `M-REP-05` and `M-REP-07` had no killer that could fail: the named rows never resume before observing the boundary. | **CLOSED.** Killers re-pointed to `TEST-REP-047`/`046` and `TEST-REP-048`/`012`; `TEST-REP-047` and `048` added specifically to pause, resume, and then reach the boundary. |
| `R2-B4` | `REP001_INDEPENDENT_SPEC_REVIEW.md` and `REP001_CHECKPOINT.md` still did not exist; the recorded finding count was wrong. | **CLOSED.** Both artifacts exist; counts recorded in this document; `REP001_TASKS.md` corrected. |
| `R2-B5` | `TEST-REP-018` was classified `GREEN_ONLY`, but `sessionGeneration` is an observable and base increments it on a second `Play`, so the no-op contract can fail behaviorally. | **CLOSED.** Reclassified `RED` with the generation-invariance assertion. |

Round-2 minor items also closed: `TEST-REP-024` now delivers a map before backgrounding and
asserts a frozen age; `TEST-REP-013` counters corrected; requirements traceability now references
`TEST-REP-036`, `038`, `046`, `047`; `AC-REP-003` no longer asserts byte offset; `core/DispatcherProvider.kt`
added to read-only paths.

## 4. Residual items carried forward (not blocking)

| ID | Item | Disposition |
|---|---|---|
| `R-01` | The `LOC-001` amendment is not authorized yet. | Blocking **for implementation**, not for approval of this specification set. Tracked as `REQ-REP-012`, Task 7. |
| `R-02` | `Q-REP-06` (copy when pausing from `STALE`/`CONNECTING`/`WAITING_FOR_MAP`) needs a product answer. | Marked blocking for implementation. |
| `R-03` | Pre-`Connected` synthetic time remains unbounded. | Accepted residual risk, explicitly documented. |
| `R-04` | `TEST-REP-022`/`023` need an activity-level container-injected clock; a repository-only call is a no-op duplicate. | Requirement recorded in validation §6. |
| `R-05` | `M-REP-16` may be unreachable in practice. | Retained as a defence-in-depth guard; its unreachability is itself a design property worth asserting. |
| `R-06` | Line-reference precision in the audit. | Symbol names are authoritative; stated in audit limitations. |

## 5. What the review confirmed as sound

- The ownership map is correct: the repository, not the source, owns time semantics.
- `R3-FIND-02` is real and reproducible by inspection at `LocalMapRepository.kt` `236-254` and
  `MapViewModel.kt` `244`.
- The live-only connect-timeout gating claim is exactly right.
- Strict `>` for stale and `>=` for the other four deadlines are correctly characterized.
- The freeze design — a playback clock advancing only in `PLAYING` — is the right shape.
- No proposed change touches `policies/`, `verification/`, APK, CI, hardware, or `LOC-001` files.
- No existing test assertion needs to change, satisfying `C-008`.

## 6. Review verdict

| Question | Answer |
|---|---|
| Are the deliverables internally consistent after revision `1.1.0`? | Yes for all blocking dimensions. |
| Would any requirement change live LAN behavior? | No. `REQ-REP-010` and `TEST-REP-025`..`033`, `041`, `046` guard it. |
| Are synthetic deadlines accidentally disabled? | No, in playback time after `Connected`. The pre-`Connected` window is declared unbounded rather than misrepresented. |
| Are boundary semantics correct and consistent? | Yes: strict `>` at `10,000`, inclusive at `15,000`/`30,000`/`180,000`, live connect at `5,000`. |
| Is every `RED` row genuinely able to fail on base? | Yes for the 20 rows now classified `RED`; compile-only and guard rows are separated. |
| Are the oracles independent? | Yes by rule; the strongest part of the plan. |
| Is scope closed? | Yes: 10 allowed paths, 20 read-only, 29 prohibited. |
| Is governance honest? | Yes: REP-001 does not amend `LOC-001` and requires a separate authorized amendment before implementation. |

**Consolidated verdict: `REP001_SPEC_READY_FOR_APPROVAL`** subject to human resolution of `R-01`
(amendment authorization) and `R-02` (copy decision), both of which are implementation
preconditions rather than defects in this specification set.

## 7. Reviewer attestations

- No file was edited during either review round.
- No test, build, APK, ADB, network, hardware, or CI action was taken.
- No `LOC-001`, `policies/`, or `verification/` content was modified.
- The review did not consult the L05-R4 worktree.

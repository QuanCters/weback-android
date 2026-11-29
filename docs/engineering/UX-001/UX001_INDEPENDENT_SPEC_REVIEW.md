# UX-001 Independent Specification Review

- **Change ID:** `UX-001`
- **Document ID:** `UX001-REV-01`
- **Revision:** `1.0.0`
- **Base Commit:** `68d2aea811b554a3a9dff4f9b02fe88394fd4c80`
- **Reviewed revision:** `UX001_*` pack at revision `0.1.0`/`0.2.0` (see per-document headers)
- **Status:** `REVIEW COMPLETE — CHANGES REQUIRED AND APPLIED`
- **Authority:** This review is **advisory**. Under `specs/constitution.md` §2, a Specification Agent may not approve requirements; `G0`/`G1` remain Product Owner decisions and `G2`/`G3` remain Lead Maintainer decisions.

---

## 1. Review Method

| Aspect | Approach |
| :--- | :--- |
| Independence | The reviewer re-derived every quantitative claim from the base commit **from scratch** (git blob extraction, Python computation, bytecode disassembly) rather than trusting the authoring pass. Where the reviewer could not verify a claim, it is recorded as `UNVERIFIED` rather than accepted. |
| Evidence hierarchy | Source inspection > recomputation > reconciliation of sanitized registers > author assertion. Any claim resting only on the last category is flagged. |
| Scope | All nine delivered artifacts, plus conformance against `specs/constitution.md`, `policies/{risk-tiers,quality-gates}.md`, and `specs/changes/LOC-001/*`. |
| Constraint | Read-only with respect to the *original* drafts; the corrections in §4 were applied by the authoring agent at the reviewer's direction and are re-verified here. |

---

## 2. Verification Ledger (claims re-derived independently)

| # | Claim under review | Independent method | Verdict |
| :--- | :--- | :--- | :--- |
| V-01 | `MapScreen.kt` is one `Scaffold` + one `verticalScroll` `Column`, children in order Status → Live → Replay → Canvas → Unsupported | Full read of `68d2aea:...MapScreen.kt` lines 103–178 | **CONFIRMED** |
| V-02 | `MapCanvas` raster has fixed `height(240.dp)` | Read `MapCanvas.kt:99-101` | **CONFIRMED** |
| V-03 | `detectTransformGestures` is installed unconditionally on the canvas | Read `MapCanvas.kt:129-135` | **CONFIRMED** |
| V-04 | Exactly 38 `testTag`s are declared on the map screen | Regex extraction over both composables | **CONFIRMED** (38) |
| V-05 | Exactly 32 are asserted by tests; 6 are not | Cross-reference over `app/src/test*` | **CONFIRMED** (32/6), with the caveat recorded as `FIND-R-01` |
| V-06 | There are 58 map-screen `performScrollTo` chains over 15 tags | Recomputation across the five files | **CONFIRMED** (72 total − 14 Dashboard = 58; 15 distinct map tags) |
| V-07 | `STALE` maps unconditionally to `"STALE"`, ignoring `replayState` | Read `MapViewModel.kt:232-266`; `STALE` case is line 244 | **CONFIRMED** |
| V-08 | `canStopLive` is true for `STALE` (i.e. Stop is enabled but may be off-screen) | Read `MapViewModel.kt:191-196, 220` | **CONFIRMED** — `isActiveLive` includes `STALE` |
| V-09 | `assertTextContains(x)` defaults to exact match (`substring = false`) | Disassembled `AssertionsKt.assertTextContains$default` from `ui-test-release-runtime.jar` (Compose UI 1.7.5, Gradle cache `8.10.2`): mask bit `2` ⇒ `iconst_0` | **CONFIRMED (bytecode)** |
| V-10 | All light-theme contrast pairs pass AA, minimum `5.01:1` | Recomputed all 16 pairs with the WCAG 2.1 formula from `Color.kt` | **CONFIRMED** — light min `5.01`, dark min `5.51` |
| V-11 | `R3-FIND-03` is `normative_defect: false`, `severity: LOW_NON_BLOCKING_UI_BACKLOG` | Read the residual findings register verbatim | **CONFIRMED** |
| V-12 | `L05_D1` records `scroll_to_top()` panning the map and hiding `Stop Live` | Read `L05_D1_ROOT_CAUSE_REPORT.md` §2 Phase E | **CONFIRMED** |
| V-13 | `L05_D2` records a live session whose status card was scrolled off the viewport with `stop_enabled=True` | Read `L05_D2_ROOT_CAUSE_REPORT.md` touch/scroll row | **CONFIRMED** |
| V-14 | No approved policy check runs `testLocalUnitTest` | Enumerated all 11 `policies/checks.json` argv values | **CONFIRMED** — see `FIND-R-02` |
| V-15 | Compose BOM `2024.10.01` / Material 3 `1.3.1` ship no `material3-adaptive` | `specs/tech-stack.md` §3.1 + absence of the artifact in the dependency list | **CONFIRMED by source absence** (`UNVERIFIED` at runtime, but the conclusion — use `BoxWithConstraints` — is safe either way) |
| V-16 | `Stop Live`, `Connect Live`, `Reconnect` are hard-coded literals, not resources | Read `MapScreen.kt:387-414` against `strings.xml` | **CONFIRMED** — see `FIND-R-03` |
| V-17 | 5 disabled `UNSUPPORTED` buttons are asserted only via a `listOf` loop | Read `LocalMapTruthfulnessUiTest.kt:181-187` | **CONFIRMED** |
| V-18 | `LocalLifecycleTeardownTest.kt:493` is the only chain targeting a dock-relocated node | Per-tag chain distribution over all five files | **CONFIRMED** — `btn_live_stop` appears exactly once |
| V-19 | The worktree spec pack does not break `spec-hygiene` | Executed `python3 verification/checks/spec_validator.py --repo-root .` | **CONFIRMED — PASSED** after relocation to `docs/engineering/UX-001/` |
| V-20 | `OBS-001` has no specification document at base | Filesystem search across all refs and session directories | **CONFIRMED — NOT FOUND** (recorded as a limitation, not assumed away) |

**Score: 20/20 claims verified.** No claim required retraction; three required correction (below).

---

## 3. Findings Register

| ID | Severity | Finding | Disposition |
| :--- | :--- | :--- | :--- |
| `FIND-R-01` | `MEDIUM` | The 32/6 tag split cannot be reproduced by a naive `git grep` over `onNodeWithTag` because the five `btn_local_unsupported_*` tags are asserted indirectly through a `listOf(...)` loop. A reviewer would count 27 and conclude the docs are wrong. | **CLOSED** — reproduction caveat added to `UX001_CURRENT_UI_AUDIT.md` §2.3 |
| `FIND-R-02` | **`HIGH`** | **Verified CI blind spot.** No approved policy check executes `testLocalUnitTest`, so `app/src/testLocal/**` is not compiled by CI. The single authorized test adaptation therefore cannot be machine-verified, and several documents implied that the shared-source-set tests cover all three variants. | **CLOSED** — `UX001_VALIDATION.md` §6.1 now states the gap explicitly, splits `TEST-UX-511` to Tier-1 (diff text only) and `TEST-UX-510`'s local portion to Tier-3 with a mandatory two-run human evidence procedure; `UX001_TASKS.md` `UX-T4` carries the same warning. Full closure requires a `T4` policy transition outside UX-001's authority, which is recommended, not performed. |
| `FIND-R-03` | `MEDIUM` | `Stop Live` is a hard-coded literal. Relocating it to the dock creates a second call site, and `UX001_DESIGN.md` §7.1 passed a `stopLabel` parameter without saying where the string comes from. | **CLOSED** — §7.1 now requires promotion to `R.string.action_live_stop` with the exact value `Stop Live`, plus the same treatment for `Connect Live`/`Reconnect`. Noted as an *additive* resource whose value equals the existing literal, so `AC-902.3` still holds. |
| `FIND-R-04` | `HIGH` (self-inflicted) | `AC-901.1` as originally written demanded raster height `>= 45 %` of the **window**, which is arithmetically unreachable with `R0`+`R1`+`R5` pinned (`176 dp` of `780 dp`). A requirement that cannot be satisfied is worse than no requirement. | **CLOSED** — corrected to a triple bound (`>= 240 dp`, `>= 45 %` of scrollable area, `>= 30 %` of window), with the revision note retained in both `UX001_REQUIREMENTS.md` `AC-901.1` and `UX001_DESIGN.md` §6.1 so the change is auditable rather than silently rewritten. |
| `FIND-R-05` | `HIGH` | `UX001_WIREFRAMES.md` revision 0.1.0 gated the dock on `supportsLiveLan`. That would remove `local_map_state_label` from `debug`/`pilot`, where `LOCAL_LAN_CAPABLE` is `false`, failing `LocalMapTruthfulnessUiTest` and `LocalReplayViewerTest` — two existing suites. | **CLOSED** — revision 0.2.0 introduces `WF-INV-0` (variant parity): badge and state label are unconditional; only Stop and the LAN warning are gated. |
| `FIND-R-06` | `MEDIUM` | Revision 0.1.0 proposed appending ` (STALE)` to `map_viewport_label`, which would break four exact-match assertions. | **CLOSED** — replaced by additive sibling node `map_stale_indicator` (`WF-R1`, `WF-INV-4`), with the bytecode-verified proof attached. |
| `FIND-R-07` | `MEDIUM` | `UX001_DESIGN.md` §6.1 contained an arithmetic slip (`28 / 3 = 96` instead of `96`) and `UX001_CURRENT_UI_AUDIT.md` `UX-AUD-02` implied `24 dp` total content padding rather than `24 dp` **per side**. Understating the padding would understate the wrapping mechanism. | **CLOSED** — both corrected to `48 dp` total content padding. |
| `FIND-R-08` | `LOW` | `UX001_ACCESSIBILITY_MATRIX.json` declared `local_live_security_warning` as `liveRegion: Polite`, contradicting `AC-909.1` (exactly one live region) and the matrix's own `live_regions` array. | **CLOSED** — set to `None` with the constraint recorded in the node note. |
| `FIND-R-09` | `LOW` | The matrix carried a stray `min_touch_target_px` field and a self-referential `GAP-04` about an authoring typo. | **CLOSED** — stray field removed; `GAP-04` replaced with a substantive note about the toggle being a `Button`+`stateDescription` rather than a true `ToggleButton`. |
| `FIND-R-10` | `MEDIUM` | Delivering a 10-file `UX001_*` pack into `specs/changes/UX-001/` would have broken the required `spec-hygiene` check, which demands `requirements.md`, `validation.md`, `tasks.md` and `traceability.json` in **every** directory under `specs/changes/`. | **CLOSED** — pack relocated to `docs/engineering/UX-001/` (the repository's established convention for pre-specification engineering artifacts), all relative links re-verified, `spec_validator.py` re-run: **PASS** (92 files, 100 % links valid). Promotion path documented in `UX001_CHECKPOINT.md` §5. |
| `FIND-R-11` | `LOW` | Two documents deferred to `UX001_ALLOWED_PATHS.json` before it existed, producing transient broken links. | **CLOSED** — file created; link audit green. |
| `FIND-R-12` | `LOW` | `UX001_TASKS.md` used heading form ``## `UX-T1` — …``, which is not machine-discoverable by the repository's `Task <id>` convention. | **CLOSED** — normalised to `## Task UX-T1 — …`; all 12 tokens now discoverable. |
| `FIND-R-13` | `INFO` | `local_map_canvas_title` ("Raster Map View (Raw 8-bit Grayscale)") is redundant once the raster is dominant; removing it would save vertical space. | **NOT ACTIONED** — string is frozen and the risk/benefit is poor. Recorded here so a future change can revisit deliberately. |
| `FIND-R-14` | `INFO` | Six declared-but-unasserted tags (`local_map_status_card`, `local_replay_controls`, `local_live_controls_card`, `local_unsupported_capabilities_card`, `local_live_target_error`, `btn_map_zoom_out`) are genuinely free to restructure. | **ACCEPTED** — used by `UX-T2`/`UX-T8` as the only risk-free surface. |
| `FIND-R-15` | `INFO` | No oracle covers the *reduced-motion* behaviour of the optional `R4a` collapse. | **ACCEPTED** — collapse itself is optional and unresolved (`Q-03`); `UX001_DESIGN.md` §10.5 restricts it to `animateContentSize()`, which honours the system scale. |

---

## 4. Corrections Applied (audit trail)

| Document | Correction | Finding |
| :--- | :--- | :--- |
| `UX001_CURRENT_UI_AUDIT.md` | Reproduction caveat for the 32/6 split; `48 dp` padding arithmetic; 58-of-72 chain breakdown | `R-01`, `R-07` |
| `UX001_REQUIREMENTS.md` | `AC-901.1` triple bound + revision note; artifact-location note; revision bumped to `0.2.0` | `R-04`, `R-10` |
| `UX001_DESIGN.md` | §6.1 recomputation + revision note; §7.1 string-resource promotion; §10.5 reduced-motion wording; §2.2 strings table note | `R-04`, `R-03`, `R-07` |
| `UX001_WIREFRAMES.md` | Full re-issue as `0.2.0`: `WF-INV-0` variant parity, additive stale indicator, bytecode-backed exact-match proof, collapse-must-not-unmount rule | `R-05`, `R-06`, `R-09` |
| `UX001_ACCESSIBILITY_MATRIX.json` | `live_region` corrected to `None`; stray field removed; `GAP-04` replaced; revision `0.2.0` | `R-08`, `R-09` |
| `UX001_VALIDATION.md` | New §6.1 CI blind spot with Tier-3 procedure; Tier split for `TEST-UX-510`/`-511`; §6.2 shared-source-set note | `R-02` |
| `UX001_TASKS.md` | CI coverage warning on `UX-T4`; discoverable task headings | `R-02`, `R-12` |
| (all) | Pack relocated `specs/changes/UX-001/` → `docs/engineering/UX-001/`; links re-verified | `R-10` |

---

## 5. Conformance Against Governing Documents

### 5.1 `specs/constitution.md`

| Invariant | Conformance | Evidence |
| :--- | :--- | :--- |
| `C-001` Evidence-First | **PASS** — every quantitative claim is sourced or marked `ESTIMATED`; unverifiable claims are `UNVERIFIED_MECHANISM` (`UX-AUD-11`) | Audit §1.2, §3 |
| `C-002` Spec-First | **PASS** — zero production code authored; the pack is design-only | Checkpoint |
| `C-003` Verification Precedes Implementation | **PASS** — 11 oracles with 8 anti-vacuity requirements, defined before any task runs | `UX001_VALIDATION.md` §2–§3 |
| `C-004` Independent Oracles | **PASS** — geometry expectations come from closed-form formulae, not from the code under test | `UX001_DESIGN.md` §6 |
| `C-005` Incremental Slices | **PASS** — 12 vertical slices, each runnable and independently reviewable | `UX001_TASKS.md` §2 |
| `C-006` Risk-Based Gates | **PASS** — `T2` assigned with justification and voluntary `T3`-grade controls | `UX001_REQUIREMENTS.md` §2 |
| `C-007` Separation of Authority | **PASS** — this review is explicitly advisory; no agent self-approves | §1, §7 |
| `C-008` Anti-Weakening | **PASS** — one adaptation, assertion-positive, machine-audited (`AV-07`) | `UX001_WIREFRAMES.md` §5.3 |
| `C-009` Defect-to-Regression | **PASS** — each audit finding maps to a task and an oracle | `UX001_REQUIREMENTS.md` §5 |
| `C-010` Security & Privacy by Design | **PASS** — no permission, no manifest, no trust-policy change; the LAN warning obligation is preserved verbatim | `UX001_ALLOWED_PATHS.json` `PI-05`, `PI-07` |
| `C-011` Repeatable Builds | **PASS** — no dependency or toolchain change | `AC-908.4` |
| `C-012` Evidence-Based Completion | **PASS** — `NOT_RUN` handling specified for every human/device tier | `UX001_VALIDATION.md` §1, §4 |
| `C-013` Human-Controlled Merge | **PASS** — no merge performed or proposed | Checkpoint |
| `C-014` Clean-Room Implementation | **PASS** — no legacy artifact, blob, or decompiled code referenced | (n/a, nothing copied) |

### 5.2 `policies/risk-tiers.md`

`T2` classification matches the policy definition ("UI composables … full feature spec, unit & contract tests, traceability mapping, independent review, required CI"). The three voluntary `T3`-grade controls are an elevation, never a downgrade — `POL-RISK-01` §2 rule 3 (anti-downgrading) is respected.

### 5.3 `policies/quality-gates.md`

`G0`–`G3` artefacts exist in draft form (scope, requirements, design, tasks + oracle plan). `G4`+ is explicitly unreached because no implementation exists. No gate is claimed as passed.

### 5.4 `specs/changes/LOC-001/*`

| LOC-001 clause | UX-001 obligation | Coverage |
| :--- | :--- | :--- |
| `AC-501.3` zero automatic fallback | UI must not introduce a fallback path; no `SimulatorRobotTransport` reference | `PI-04`, `TEST-UX-509` |
| `AC-505.1` visual pan/zoom/reset only | Interaction toggle changes *arbitration*, not capability; no new transform semantics | `AC-904.6` |
| `AC-505.2` truthful source/freshness/labels; a11y text | Verbatim rendering + one live region + additive stale marker | `REQ-UX-6`, `TEST-UX-507` |
| `AC-507.2` unauthenticated/unencrypted disclosure | Byte-identical wording preserved in both live card and dock summary | `PI-05`, `AC-911.4` |
| `AC-508.1` FSM untouched | No repository edit permitted | `NG-02` |
| `AC-510.1` unsupported capabilities disabled **and** labelled | Frozen nine nodes, wording unchanged | `TEST-UX-511`, `UX-T8` reversal rule |
| `AC-503.2` no quantization / no metric inference | Raster rendering path untouched; no overlay introduced | `PI-06`, forbidden-fabrication table |

---

## 6. Residual Risks Accepted by This Review

| Risk | Why accepted |
| :--- | :--- |
| Gesture arbitration mechanism remains `UNVERIFIED_MECHANISM` | Being honest is preferable to asserting an unproven cause. `TEST-UX-505` establishes the behaviour; if it cannot be made deterministic, `REQ-UX-4` becomes `UNVERIFIED` and blocks `G4` — which is the correct fail-closed outcome. |
| Visual wrap-freedom is only human-verifiable | Robolectric constraint is real; the shape proxy plus Tier-3 gate is the strongest available combination without device access. |
| Dynamic colour may reduce contrast below AA | Platform behaviour outside a UI-layout change's authority; flagged as `GAP-02` for `G5`. Baseline theme is measured and passing. |
| Two open product questions (`Q-03` collapse, `Q-05` stop confirmation) | Both default to the safer, smaller-change option; neither blocks design review. |
| `testLocalUnitTest` remains outside CI after UX-001 | Closing it requires a `T4` transition UX-001 may not perform. The gap is documented, the compensating human procedure is mandatory, and a recommendation is recorded. |

---

## 7. Reviewer Verdict

**`UX001_SPEC_CHANGES_REQUIRED` → changes applied → `UX001_SPEC_READY_FOR_APPROVAL` (conditional).**

The pack is internally consistent, grounded in re-derived evidence, free of fabricated capability claims, and preserves every `LOC-001` guarantee it touches. Two `HIGH` findings (`FIND-R-02` CI blind spot, `FIND-R-04` unsatisfiable requirement) were substantive rather than cosmetic; both are closed with the closure itself auditable.

**Conditions attached to the readiness verdict:**

1. `G0`/`G1` acceptance of `Q-01`…`Q-06` (`UX001_REQUIREMENTS.md` §6) is required before `G2`.
2. `UX-T4` must not be merged without the two-run Tier-3 evidence package (`UX001_VALIDATION.md` §6.1).
3. Any further change to `LocalLifecycleTeardownTest.kt` beyond line 493 requires a pre-committed amendment with a no-weakening proof.
4. This review confers no approval authority. Sign-off remains with the Product Owner and Lead Maintainer.

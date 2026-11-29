# UX-001 Tasks — Vertical Slices

- **Change ID:** `UX-001`
- **Document ID:** `UX001-TASKS-01`
- **Revision:** `0.1.0 (Design-Only Working Draft)`
- **Risk Tier:** `T2 (Medium)` with T3-grade truthfulness verification
- **Base Commit:** `68d2aea811b554a3a9dff4f9b02fe88394fd4c80`
- **References:** [UX001_REQUIREMENTS.md](UX001_REQUIREMENTS.md) · [UX001_DESIGN.md](UX001_DESIGN.md) · [UX001_VALIDATION.md](UX001_VALIDATION.md) · [UX001_ALLOWED_PATHS.json](UX001_ALLOWED_PATHS.json)
- **Status:** `DESIGN ONLY — NO TASK IN THIS DOCUMENT IS AUTHORIZED FOR EXECUTION`

---

## 0. How to read this plan

Every task is a **vertical slice**: runnable, reviewable, and independently verifiable (`C-005`). Each has:

- **Allowed paths** — the exact files the task may touch (must be a subset of `UX001_ALLOWED_PATHS.json`).
- **Red test first** — the oracle that must fail before the change (`C-003`, `C-009`).
- **Exit condition** — the observable state that means "done".

**Sequencing rule.** Tasks are ordered so that no task can pass while an earlier task is incomplete. `UX-T1` … `UX-T3` are *structural enablers*; `UX-T4` … `UX-T7` are *the requested behaviour*; `UX-T8` … `UX-T11` are *polish and future-proofing*; `UX-T12` is *integration and no-weakening proof*.

**Hard gate.** No task may be started before `G3` (`Implementation Ready`) is granted for the accepted revision of `UX001_REQUIREMENTS.md` and `UX001_VALIDATION.md`.

---

## 1. Task Register

| Task | Title | Requirements | Oracles | Depends on |
| :--- | :--- | :--- | :--- | :--- |
| `UX-T1` | Freeze the compatibility surface | `REQ-UX-11` | `TEST-UX-511` | — |
| `UX-T2` | Map-dominant region extraction | `REQ-UX-1` | `TEST-UX-501` | `UX-T1` |
| `UX-T3` | Never-wrap control primitives | `REQ-UX-2` | `TEST-UX-502`, `TEST-UX-504` | `UX-T1` |
| `UX-T4` | Pinned source/state dock with Stop Live | `REQ-UX-3` | `TEST-UX-503` | `UX-T2` |
| `UX-T5` | Explicit map interaction mode | `REQ-UX-4` | `TEST-UX-505` | `UX-T2` |
| `UX-T6` | Portrait / landscape / compact adaptation | `REQ-UX-8` | `TEST-UX-506` | `UX-T2`, `UX-T4` |
| `UX-T7` | Truthful state presentation | `REQ-UX-6`, `REQ-UX-7` | `TEST-UX-507` | `UX-T4` |
| `UX-T8` | Unsupported-capability consolidation | `REQ-UX-11` | `TEST-UX-511` | `UX-T3` |
| `UX-T9` | Heading, summary and traversal semantics | `REQ-UX-9` | `TEST-UX-508` | `UX-T4`, `UX-T7` |
| `UX-T10` | Large-font adaptation | `REQ-UX-2`, `REQ-UX-9` | `TEST-UX-504` | `UX-T3`, `UX-T6` |
| `UX-T11` | Inert OBS-001 reserved slot | `REQ-UX-10` | `TEST-UX-508` | `UX-T2` |
| `UX-T12` | Conformance sweep and no-weakening proof | `REQ-UX-5`, `REQ-UX-11` | `TEST-UX-509`, `TEST-UX-510`, `TEST-UX-511` | all |

---

## Task UX-T1 — Freeze the compatibility surface

- **Goal:** make the 32 frozen tags and 58 `performScrollTo` chains machine-checkable *before* any layout moves, so later tasks cannot silently break them.
- **Allowed paths:**
  - `app/src/test/java/com/weback/robot/ui/map/Ux001CompatibilityTest.kt` *(new)*
- **Work:**
  1. Assert that each of the 32 frozen tags is present in the current composition, for every reachable state fixture.
  2. Assert the count of scroll-dependent tags equals the recorded baseline list.
  3. Record the 10 unasserted tags as *explicitly free* so later tasks can prove they only restructured unasserted surface.
- **RED first:** the new test must fail on base `68d2aea` for at least one deliberate omission (e.g. assert `obs_diag_reserved_slot` exists) — proving the harness detects absence rather than vacuously passing.
- **Exit condition:** the frozen-tag inventory is executable and green against the *unchanged* UI; any later regression is caught by this file.
- **Not allowed here:** any production file. This task is test-only.

---

## Task UX-T2 — Map-dominant region extraction

- **Goal:** raster becomes the dominant element; `MapCanvas` stops owning a fixed height.
- **Allowed paths:**
  - `app/src/main/java/com/weback/robot/ui/map/MapScreen.kt`
  - `app/src/main/java/com/weback/robot/ui/map/MapCanvas.kt`
  - `app/src/test/java/com/weback/robot/ui/map/Ux001LayoutTest.kt` *(new)*
- **Work:**
  1. Extract `MapRegion` as a private composable; add `mapHeight: Dp` parameter to `MapCanvas`; delete the internal `height(240.dp)`.
  2. Compute `H_map` per `UX001_DESIGN.md` §6.1 from `BoxWithConstraints`.
  3. Reorder so `MapRegion` precedes `UnsupportedDisclosure` (`AC-901.3`).
  4. Placeholder uses the same height (`AC-901.4`).
- **RED first:** `Ux001LayoutTest` asserts `map_canvas` height `>= 240 dp` and `>= 0.45 × H_scrollable`; on base the raster sits below two cards and fails the ordering assertion (`AC-901.3`) deterministically.
- **Exit condition:** `TEST-UX-501` (shape part) green at `360×780`, `320×640`, `780×360`; no frozen tag removed.
- **Explicitly out of scope:** the dock (`UX-T4`), gesture mode (`UX-T5`), orientation branch (`UX-T6`).

---

## Task UX-T3 — Never-wrap control primitives

- **Goal:** introduce the measured `FitRow` primitive and apply it to the four control rows.
- **Allowed paths:**
  - `app/src/main/java/com/weback/robot/ui/map/MapScreen.kt`
  - `app/src/main/java/com/weback/robot/ui/map/MapCanvas.kt`
  - `app/src/test/java/com/weback/robot/ui/map/Ux001LayoutTest.kt`
- **Work:**
  1. Implement `FitRow` per `UX001_DESIGN.md` §7.2 using `rememberTextMeasurer`, no hard-coded dp thresholds.
  2. Replace the four `Row { weight(1f) … }` control groups with `FitRow`.
  3. Add `〔fit_row_columns_N〕` test tag exposing the resolved column count.
- **RED first:** `Ux001LayoutTest` asserts every safety button's height is in `[48 dp, 56 dp]` at `320 dp / 2.0×`; base fails because the 3- and 4-column rows wrap (`R3-FIND-03` mechanism).
- **Exit condition:** `TEST-UX-502` green for all 10 safety buttons × 3 font scales × 3 widths.
- **Constraint:** every replacement row must stay inside the scroll host so `performScrollTo` chains survive (`UX-T1` guard).

---

## Task UX-T4 — Pinned source/state dock with Stop Live

- **Goal:** `local_map_state_label` and `btn_live_stop` become permanently visible while live (`REQ-UX-3`).
- **Allowed paths:**
  - `app/src/main/java/com/weback/robot/ui/map/MapScreen.kt`
  - `app/src/main/res/values/strings.xml`
  - `app/src/test/java/com/weback/robot/ui/map/Ux001LayoutTest.kt`
  - `app/src/test/java/com/weback/robot/ui/map/Ux001TruthfulnessTest.kt` *(new)*
  - `app/src/testLocal/java/com/weback/robot/app/local/LocalLifecycleTeardownTest.kt` *(line 493 only)*
- **Work:**
  1. Implement `SourceStateDock` per `UX001_DESIGN.md` §7.1; move `local_map_source_badge` and `local_map_state_label` into it, **unconditionally** (`WF-INV-0`).
  2. Move `btn_live_stop` into the dock, rendered only when `supportsLiveLan`, disabled when `!canStopLive` (`AC-903.4`).
  3. Add a short dock warning line for `supportsLiveLan` variants, and the replay-informational line otherwise (`AC-907.4`).
  4. Apply the single authorized test adaptation (`UX001_WIREFRAMES.md` §5.3).
- **RED first:** `Ux001LayoutTest` asserts `btn_live_stop.assertIsDisplayed()` with **no** scroll action in `STREAMING` and `STALE`; base fails because the control is the fifth block of the second card. Also `Ux001TruthfulnessTest` asserts dock label `==` detail label in every state (fails before the dock exists).
- **Exit condition:** `TEST-UX-503` green; `LocalLifecycleTeardownTest` green in fresh local-variant JUnit XML, with a net **increase** of two assertions.
- **No-weakening evidence required in the PR:** the diff for `LocalLifecycleTeardownTest.kt` must be exactly one line, shown verbatim.
- **Discovery:** Apply the corrected required-check and named-method procedure in `UX001_VALIDATION.md` §6.
- **Explicitly out of scope:** collapsing `R4a` (`Q-03` is unresolved; see `UX001_REQUIREMENTS.md` §6). Ship expanded.

---

## Task UX-T5 — Explicit map interaction mode

- **Goal:** page scroll and map pan become mutually exclusive by operator choice (`REQ-UX-4`).
- **Allowed paths:**
  - `app/src/main/java/com/weback/robot/ui/map/MapCanvas.kt`
  - `app/src/main/java/com/weback/robot/ui/map/MapScreen.kt`
  - `app/src/main/res/values/strings.xml`
  - `app/src/test/java/com/weback/robot/ui/map/Ux001GestureTest.kt` *(new)*
- **Work:**
  1. Add `interactionActive: Boolean` to `MapCanvas`; install `pointerInput` **only** when true (`UX001_DESIGN.md` §4.2).
  2. Add `〔btn_map_interact_toggle〕` to `MapRegion` with stable accessible name and changing `stateDescription`.
  3. Hold the mode in `rememberSaveable`; wire no repository call (`AC-904.5`).
- **RED first:** `Ux001GestureTest` performs a vertical `performTouchInput { swipeDown() }` starting inside `map_canvas` with mode off and asserts `map_viewport_label` is unchanged. On base this fails: the canvas consumes the drag and changes `Pan`.
- **Exit condition:** `TEST-UX-505` green; the four buttons still work in both modes.
- **Note:** if Compose's dispatch test proves unstable under Robolectric, this task may need an instrumented test. That is acceptable *only* if the alternative (`NOT_RUN` in CI) is recorded honestly in `UX001_VALIDATION.md` §4 — never silently skipped.

---

## Task UX-T6 — Portrait / landscape / compact adaptation

- **Goal:** two-pane landscape and one-column compact (`REQ-UX-8`).
- **Allowed paths:**
  - `app/src/main/java/com/weback/robot/ui/map/MapScreen.kt`
  - `app/src/test/java/com/weback/robot/ui/map/Ux001LayoutTest.kt`
- **Work:**
  1. Branch on `windowWidthDp >= 600 && width > height` (`WF-R7`).
  2. Landscape: left pane (map + dock) and right rail, each its own scroll host.
  3. Compact: force one column at `<= 320 dp` (`WF-R5`).
  4. Apply `WF-R6` pressure ladder when pinned chrome exceeds `50 %`.
- **RED first:** landscape assertion that raster, `local_map_state_label` and `btn_live_stop` are simultaneously displayed without scrolling fails on base (single column + 240 dp fixed).
- **Exit condition:** `TEST-UX-506` green for `WM-01`…`WM-05`; `AC-908.3` (rotation semantics) still green through existing lifecycle tests.
- **Constraint:** `AC-908.4` — no new dependency; verify `app/build.gradle.kts` is unmodified.

---

## Task UX-T7 — Truthful state presentation

- **Goal:** state text is provably rendered verbatim, staleness is multi-channel, and no UI-side derivation exists (`REQ-UX-6`, `-7`).
- **Allowed paths:**
  - `app/src/main/java/com/weback/robot/ui/map/MapScreen.kt`
  - `app/src/main/java/com/weback/robot/ui/map/MapCanvas.kt`
  - `app/src/main/res/values/strings.xml`
  - `app/src/test/java/com/weback/robot/ui/map/Ux001TruthfulnessTest.kt`
- **Work:**
  1. Add `〔map_stale_indicator〕` as a **sibling** in `MapRegion`; hatched draw-scope overlay.
  2. Remove any state literals from `ui/map` (there should be none; codify it).
  3. Add the failing-if-derived structural test.
- **RED first:** the structural scan for state tokens in string literals; base currently contains `"STREAMING (LIVE)"`-shaped literals only in `MapViewModel` (allowed) — the test must confirm `ui/map` is clean and must fail if a literal is introduced. To keep RED meaningful, add a **deliberate** canary literal in the test fixture and assert the scanner detects it (self-test), then assert the real files are clean.
- **Exit condition:** `TEST-UX-507` green; `TEST-UX-509` green.
- **Hard prohibition:** do **not** touch `MapViewModel.kt`. If a test cannot pass without changing label logic, stop and escalate — that is `R3-FIND-02`'s scope (`NG-04`).

---

## Task UX-T8 — Unsupported-capability consolidation

- **Goal:** reclaim vertical space without weakening `AC-510.1`.
- **Allowed paths:**
  - `app/src/main/java/com/weback/robot/ui/map/MapScreen.kt`
- **Work:** reduce vertical rhythm and, **only if** all four frozen rows and five frozen buttons remain mounted and `assertIsDisplayed()`-reachable, group them under one disclosure header.
- **RED first:** `TEST-UX-511` asserts all nine frozen unsupported nodes are present, disabled where applicable, and labelled `UNSUPPORTED`. Any unmounting fails it.
- **Exit condition:** nine nodes still asserted; no wording change.
- **Reversal rule:** if grouping breaks `assertIsDisplayed`, revert to spacing-only reduction. This task is **optional**; skipping it leaves `AC-510.1` intact and only costs map height.

---

## Task UX-T9 — Heading, summary and traversal semantics

- **Goal:** `REQ-UX-9` semantics (`AC-909.1`, `-2`, `-3`, `-6`).
- **Allowed paths:**
  - `app/src/main/java/com/weback/robot/ui/map/MapScreen.kt`
  - `app/src/main/res/values/strings.xml`
  - `app/src/test/java/com/weback/robot/ui/map/Ux001AccessibilityTest.kt` *(new)*
- **Work:**
  1. `liveRegion = Polite` on `local_map_state_label` only.
  2. Make `local_map_a11y_summary`'s `contentDescription` **distinct** from its visible text while retaining the state token (see `UX001_DESIGN.md` §7.5).
  3. `heading()` on the four card titles.
  4. Verification of focus order via `SemanticsProperties` traversal assertions where possible; otherwise documented as `DESIGN_TARGET`.
- **RED first:** `Ux001AccessibilityTest` asserts exactly one live region exists; base has zero.
- **Exit condition:** `TEST-UX-508` green.

---

## Task UX-T10 — Large-font adaptation

- **Goal:** `AC-909.7` and the font-scale ladder.
- **Allowed paths:**
  - `app/src/main/java/com/weback/robot/ui/map/MapScreen.kt`
  - `app/src/main/java/com/weback/robot/ui/map/MapCanvas.kt`
  - `app/src/main/res/values/strings.xml`
  - `app/src/test/java/com/weback/robot/ui/map/Ux001LayoutTest.kt`
- **Work:** dock height ladder, warning wrap-not-shrink, `Stop Live` full-width at `>= 2.0×`.
- **RED first:** `TEST-UX-504` at `2.0×` on base fails (buttons wrap, dock does not exist).
- **Exit condition:** `TEST-UX-504` green for `FS-01`…`FS-04`.

---

## Task UX-T11 — Inert OBS-001 reserved slot

- **Goal:** `REQ-UX-10` placement without logic.
- **Allowed paths:**
  - `app/src/main/java/com/weback/robot/ui/map/MapScreen.kt`
  - `app/src/main/res/values/strings.xml`
  - `app/src/test/java/com/weback/robot/ui/map/Ux001AccessibilityTest.kt`
- **Work:** `ObsReservedSlot(height, label)` with a disabled button; `stateDescription = "Not available"`; last in traversal.
- **RED first:** assertion that `obs_diag_reserved_slot` exists and is disabled — fails on base.
- **Exit condition:** `TEST-UX-508` (OBS section) green, including the zero-logger-entries anti-vacuity check.
- **Prohibition:** no reference to `LocalDiagnosticEvent`, `LocalDiagnosticLogger`, or any flow.

---

## Task UX-T12 — Conformance sweep and no-weakening proof

- **Goal:** prove `REQ-UX-5` and `REQ-UX-11` end to end.
- **Allowed paths:**
  - `app/src/test/java/com/weback/robot/ui/map/Ux001CompatibilityTest.kt`
- **Work:**
  1. Re-run the full frozen-tag inventory.
  2. Assert every safety guarantee `SAFE-01`…`SAFE-10` still has a live detector.
  3. Diff-audit: assert the only test file changed is `LocalLifecycleTeardownTest.kt` and the change is net-assertion-positive (parse the diff).
  4. Assert no protected path and no `app/build.gradle.kts` change.
- **Exit condition:** `TEST-UX-509` and `TEST-UX-511` green; the PR diff contains zero production files outside the allowed set.

---

## 2. Execution Order & Parallelism

```mermaid
graph LR
    T1[UX-T1 freeze] --> T2[UX-T2 map region]
    T1 --> T3[UX-T3 FitRow]
    T2 --> T4[UX-T4 dock]
    T2 --> T5[UX-T5 gestures]
    T2 --> T11[UX-T11 OBS slot]
    T2 --> T6[UX-T6 orientation]
    T4 --> T6
    T4 --> T7[UX-T7 truthfulness]
    T3 --> T8[UX-T8 unsupported]
    T3 --> T10[UX-T10 large font]
    T6 --> T10
    T4 --> T9[UX-T9 semantics]
    T7 --> T9
    T8 --> T12[UX-T12 sweep]
    T9 --> T12
    T10 --> T12
    T11 --> T12
```

`UX-T2` and `UX-T3` may run in parallel once `UX-T1` lands. `UX-T5` and `UX-T11` are independent of the dock. Everything converges on `UX-T12`.

---

## 3. Ordering Constraint vs `R3-FIND-02` (binding)

`R3-FIND-02` proposes changes to `LocalMapRepository` timing **and** to `MapViewModel.mapToUiState` label logic. UX-001 forbids both (`NG-02`, `NG-04`).

**If `R3-FIND-02` is implemented before UX-001:** `UX-T7` and `UX-T9` must re-baseline against the new label behaviour first, because `TEST-UX-507` asserts the dock and detail labels are *identical* — which remains true under either behaviour, so **no UX-001 task needs to change**. The only risk is a test that hard-codes the string `PAUSED (SYNTHETIC REPLAY)` after `> 10 s`; `UX001_WIREFRAMES.md` `WF-R3` already forbids writing such a test.

**If `R3-FIND-02` lands after UX-001:** no UX-001 assertion blocks it, because none encodes the pre-fix long-duration label.

**Conclusion:** UX-001 and `R3-FIND-02` are order-independent, provided `WF-R3` is honoured. This is recorded here so a reviewer does not have to rediscover it.

---

## 4. Definition of Done (per task)

1. RED test committed first and observed failing for the intended reason (not a compile error).
2. GREEN achieved without deleting, disabling, or weakening any existing assertion.
3. Diff confined to the task's allowed paths.
4. New strings added to `values/strings.xml`; **no existing string modified**.
5. `TEST-UX-*` oracle(s) for the task green.
6. `LocalLifecycleTeardownTest` green (only `UX-T4` may touch it, one line).
7. No change to `MapViewModel.kt`, `app/local/**`, `domain/**`, `protocol/**`, any manifest, `app/build.gradle.kts`, `policies/`, `verification/`, `.github/`.
8. Task report records the exact diff stats and the oracle IDs executed.

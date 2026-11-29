# UX-001 Current UI Audit — Local Read-Only Map Viewer

- **Change ID:** `UX-001`
- **Document ID:** `UX001-AUD-01`
- **Revision:** `0.1.0 (Design-Only Working Draft)`
- **Risk Tier:** `T2 (Medium)` — see [UX001_REQUIREMENTS.md](UX001_REQUIREMENTS.md) §1
- **Base Commit:** `68d2aea811b554a3a9dff4f9b02fe88394fd4c80`
- **Worktree / Branch:** `.worktrees/ux-001-spec` / `spec/UX-001-map-viewer`
- **Status:** `DESIGN ONLY — NO PRODUCTION IMPLEMENTATION AUTHORIZED`
- **Evidence Class:** Static source inspection + reconciliation of existing sanitized findings registers. **No runtime instrumentation, no device measurement, no APK rebuild, no ADB, no robot connection was performed for this document.**

---

## 1. Audit Method & Honesty Statement

### 1.1 What Was Actually Inspected

| Artifact | Version Inspected | Method |
| :--- | :--- | :--- |
| `app/src/main/java/com/weback/robot/ui/map/MapScreen.kt` | `68d2aea` (514 lines) | Full read of base-commit blob |
| `app/src/main/java/com/weback/robot/ui/map/MapCanvas.kt` | `68d2aea` (219 lines) | Full read of base-commit blob |
| `app/src/main/java/com/weback/robot/ui/map/MapViewModel.kt` | `68d2aea` (336 lines) | Full read of base-commit blob |
| `app/src/main/java/com/weback/robot/MainActivity.kt` | `68d2aea` (129 lines) | Full read of base-commit blob |
| `app/src/main/java/com/weback/robot/ui/theme/{Color,Theme,Type}.kt` | `68d2aea` | Full read of base-commit blobs |
| `app/src/main/res/values/strings.xml` | `68d2aea` | Read of map-related entries (lines 30–53) |
| `app/src/test/java/com/weback/robot/ui/map/*` | `68d2aea` | Full read (3 files, 1141 lines) |
| `app/src/testLocal/java/com/weback/robot/app/local/LocalLifecycleTeardownTest.kt` | `68d2aea` (516 lines) | Full read |
| `specs/changes/LOC-001/{requirements,design,validation,risk-assessment,tasks}.md` | `68d2aea` | Full read |
| `sessions/041729aa-.../L05_D1_ROOT_CAUSE_REPORT.md` | Immutable evidence | Read (§2 Phase E) |
| `sessions/041729aa-.../L05_R3_RESIDUAL_FINDINGS_REGISTER.json` | `2026-11-29T11:51:36Z` | Read all 3 findings |
| `sessions/fef3e52c-.../L05_D2_ROOT_CAUSE_REPORT.md` | Immutable evidence | Targeted read (touch/scroll row) |
| `sessions/041729aa-.../L05_R2_SYNTHETIC_REPLAY_REPORT.md` | Immutable evidence | Read (§2 items 1–3) |
| `policies/{risk-tiers,quality-gates,checks}.md/json` | `68d2aea` | Read |

### 1.2 What Was **Not** Done (and Therefore Not Claimed)

1. **No pixel measurement.** All dp/percentage figures marked `ESTIMATED` are derived analytically from Compose/Material 3 layout rules and the declared theme, not measured on a device. They are hypotheses to be confirmed by the screenshot gate (`TEST-UX-501`).
2. **No accessibility-tree capture.** TalkBack traversal order claims are design intent (`DESIGN_TARGET`), not observed behaviour.
3. **No reproduction of R3-FIND-03.** The finding is *reconciled*, not re-derived. Its own classification is `VISUAL_UI_LAYOUT_POLISH_ITEM`, `normative_defect: false`.
4. **No claim that the current UI is unsafe.** Every safety control examined is present and correctly gated in state terms. The audit's position is that safety affordances are **insufficiently *reachable***, not *incorrect*.

---

## 2. Current Composition Structure (Verified)

### 2.1 Screen Skeleton

`MapScreen.kt:103-178` renders a single `Scaffold` whose body is **one** `Column` with `Modifier.verticalScroll(rememberScrollState())` (`MapScreen.kt:130-137`). Every child is a direct member of that one scroll container, in this fixed order:

| # | Child | Source | Present when |
| :--- | :--- | :--- | :--- |
| 1 | `StatusTruthfulnessCard` | `MapScreen.kt:138` | Always |
| 2 | `LiveLanControlsCard` | `MapScreen.kt:140-149` | `uiState.supportsLiveLan == true` (i.e. `local` variant only) |
| 3 | `SyntheticReplayControlsCard` | `MapScreen.kt:151-156` | Always |
| 4 | Raster map `Card` wrapping `MapCanvas` | `MapScreen.kt:158-172` | Always |
| 5 | `UnsupportedCapabilitiesCard` | `MapScreen.kt:174` | Always |
| 6 | `Spacer(8.dp)` | `MapScreen.kt:176` | Always |

The `TopAppBar` (`MapScreen.kt:105-126`) carries the title and a single `OutlinedButton` (`btn_back_to_simulator`, `MapScreen.kt:113-120`). It is **not** a scrolling host, so it is the only permanently visible chrome.

### 2.2 Map Canvas Internals

`MapCanvas.kt:91-218` is a `Column` containing:

1. A `Surface` of **fixed** `height(240.dp)` (`MapCanvas.kt:99-101`) holding either the empty placeholder (`map_empty_placeholder`, `MapCanvas.kt:103-118`) or the raster `Canvas` (`map_canvas`, `MapCanvas.kt:122-136`).
2. A `Text` viewport readout (`map_viewport_label`, `MapCanvas.kt:174`).
3. A single `Row` of **four** equal-weight `OutlinedButton`s (`MapCanvas.kt:177-217`).

The canvas installs `detectTransformGestures` on `pointerInput(Unit)` (`MapCanvas.kt:129-135`). This call consumes **all** pointer events within the canvas bounds for pan and zoom.

### 2.3 Test Tag Inventory (Computed)

Both composables declare **38** `testTag` identifiers. Cross-referencing against all test source sets at `68d2aea`:

| Category | Count | Identifiers |
| :--- | :--- | :--- |
| Asserted by at least one test | 32 | `local_map_state_label`, `local_map_source_badge`, `local_map_a11y_summary`, `local_map_age_label`, `local_map_counters_label`, `local_map_acceptance_status`, `map_canvas`, `map_empty_placeholder`, `map_viewport_label`, `btn_map_zoom_in`, `btn_map_pan_right`, `btn_map_reset_view`, `btn_replay_play`, `btn_replay_pause`, `btn_replay_restart`, `btn_live_connect`, `btn_live_reconnect`, `btn_live_stop`, `input_live_target_ip`, `checkbox_live_confirm`, `local_live_security_warning`, `local_live_isolation_disclosure`, `unsupported_telemetry_row`, `unsupported_overlay_row`, `unsupported_rooms_row`, `unsupported_firmware_row`, `btn_local_unsupported_clean`, `btn_local_unsupported_pause`, `btn_local_unsupported_resume`, `btn_local_unsupported_dock`, `btn_local_unsupported_locate`, `btn_back_to_simulator` |
| Declared but never asserted | 6 | `btn_map_zoom_out`, `local_map_status_card`, `local_replay_controls`, `local_live_controls_card`, `local_live_target_error`, `local_unsupported_capabilities_card` |

> **Reproduction caveat (important for reviewers).** A naive `git grep -E 'onNodeWithTag\("[^"]+"\)'` yields only **27** of the 32, because the five `btn_local_unsupported_*` buttons are asserted **indirectly** — `LocalMapTruthfulnessUiTest` iterates a `listOf(...)` of tag strings and calls `onNodeWithTag(tag)` inside `forEach` (`LocalMapTruthfulnessUiTest.kt:181-187`). Any independent re-derivation must include list/constant-driven usages, or it will under-count by exactly five. The 32/6 split above is the correct one; `38 − 6 = 32`.

**Consequence (normative for UX-001):** UX-001 may freely restructure the six unasserted tags and their containers. The thirty-two asserted tags and their *presence* are a **hard compatibility surface** unless a task explicitly authorizes a test migration.

### 2.4 Scroll-Dependency Surface (Computed)

Tests chain `performScrollTo()` onto map-screen nodes in exactly five files:

| File | Map-screen `performScrollTo` chains | Distinct tags |
| :--- | ---: | :--- |
| `app/src/testLocal/.../LocalLifecycleTeardownTest.kt` | 33 | `btn_live_connect` (9), `checkbox_live_confirm` (9), `btn_live_reconnect` (6), `btn_open_local_map` (4), `btn_replay_play` (3), `input_live_target_ip` (3), `btn_live_stop` (1), `local_live_security_warning` (1), `local_live_isolation_disclosure` (1) |
| `app/src/test/.../LocalReplayViewerTest.kt` | 12 | `btn_replay_play` (4), `map_empty_placeholder` (2), `map_canvas`, `btn_map_zoom_in`, `btn_map_pan_right`, `btn_map_reset_view`, `btn_replay_pause`, `btn_replay_restart` |
| `app/src/testCloudPilot/.../LocalMapActivityNavigationTest.kt` | 6 | `map_canvas` (2), `btn_replay_play` (2), `btn_open_local_map`, `btn_clean` |
| `app/src/test/.../OfflineLocalMapActivityNavigationTest.kt` | 6 | `map_canvas` (2), `btn_replay_play` (2), `btn_open_local_map`, `btn_clean` |
| `app/src/test/.../LocalMapTruthfulnessUiTest.kt` | 1 | `map_canvas` |

`performScrollTo()` **requires an ancestor scroll container**. Any UX-001 layout that removes scrollability from a subtree containing an asserted node will fail these 58 chains. This is the single largest structural constraint on the redesign and is treated as a first-class design constraint in [UX001_DESIGN.md](UX001_DESIGN.md) §3.

> **Reproduction note.** Across the five files there are **72** total `performScrollTo` chains targeting **17** distinct tags. Fourteen of those chains target the Dashboard, not the map screen: `btn_open_local_map` (12) and `btn_clean` (2). The map-screen figure is therefore `72 − 14 = 58` chains over `17 − 2 = 15` tags. Per-tag map-screen distribution: `btn_replay_play` 15, `btn_live_connect` 9, `checkbox_live_confirm` 9, `map_canvas` 6, `btn_live_reconnect` 6, `input_live_target_ip` 3, `map_empty_placeholder` 2, and one each for `btn_replay_pause`, `btn_replay_restart`, `btn_map_zoom_in`, `btn_map_pan_right`, `btn_map_reset_view`, `btn_live_stop`, `local_live_security_warning`, `local_live_isolation_disclosure`. A reviewer who counts only the per-file map-screen rows will arrive at 58; a reviewer who counts every chain in those files will arrive at 72. Both are correct — the difference is the Dashboard.

---

## 3. Findings

Severity scale reuses `policies/quality-gates.md` gate language: `P1` = must fix before approval of the *implementation* spec; `P2` = should fix in the same slice; `P3` = backlog. None of these findings is a `CRITICAL` safety defect; none contradicts a `LOC-001` acceptance criterion.

### UX-AUD-01 — Map raster is a fixed 240 dp tile inside a vertical list

- **Location:** `MapCanvas.kt:99-101` (`Modifier.fillMaxWidth().height(240.dp)`)
- **Basis:** Source. On a `360 × 780 dp` window with a `16 dp` outer and `12 dp` card padding, the raster width is `360 − 32 − 24 = 304 dp` and its height is fixed at `240 dp`; vertical chrome above it (`TopAppBar` ≈ `64 dp`, status card ≈ `150 dp`, replay card ≈ `110 dp`, card title ≈ `32 dp`) is ≈ `356 dp`, so the raster occupies roughly **31 %** of the window height and typically the *lower* half of the screen.
- **Impact:** Contradicts goal 1 (maximize usable map area). Also means the raster is usually **partially below the fold** on first render.
- **Severity:** `P1` (primary goal)
- **Remediation:** `UX001_TASKS.md` Task `UX-T2` (map-dominant layout, adaptive raster sizing between `240 dp` and `55 %` of available height).
- **Evidence tier:** `ESTIMATED` (analytical) → to be confirmed by `TEST-UX-501`.

### UX-AUD-02 — Three- and four-column equal-weight button rows wrap labels mid-word

- **Location:** `MapScreen.kt:383-414` (`Connect Live` / `Reconnect` / `Stop Live`), `MapScreen.kt:275-311` (replay row), `MapScreen.kt:480-511` (unsupported row 2), `MapCanvas.kt:177-217` (four zoom/pan/reset buttons). Every child uses `Modifier.weight(1f)`.
- **Basis:** Reconciled from `L05_R3_RESIDUAL_FINDINGS_REGISTER.json` `R3-FIND-03` (`classification: VISUAL_UI_LAYOUT_POLISH_ITEM`, `normative_defect: false`, `severity: LOW_NON_BLOCKING_UI_BACKLOG`), with visual proof cited at `1080×2340 @ 480 dpi`. Analytical corroboration: a 3-column row on a `360 dp` window yields `(304 − 16) / 3 = 96 dp` per button; Material 3 default button horizontal content padding is `24 dp` **per side**, i.e. `48 dp` total, leaving `48 dp` for text — roughly eight average glyphs at `14 sp`. `Connect Live` is twelve characters, `Reconnect` nine, `Stop Live` nine. At `1.3×` font scale the available text width grows in demand while the `48 dp` allotment does not.
- **Impact:** Contradicts goal 2. Wrap-then-clip risk grows with font scale; label legibility is a safety property for `Stop Live`.
- **Severity:** `P1`
- **Remediation:** `UX-T3` (width-budgeted, never-wrapping label primitive: `maxLines = 1`, `softWrap = false`, container `widthIn(min = …)` measured from string resources, no hard-coded dp).
- **Evidence tier:** `RECONCILED` + `ESTIMATED`.

### UX-AUD-03 — Stop Live is not reachable without scrolling, and scrolling is contested by the canvas

- **Location:** `MapScreen.kt:140-149` (live card is child #2, above the canvas), `MapScreen.kt:383-414` (`btn_live_stop` inside a `Row` that is the **fifth** block of that card), `MapCanvas.kt:129-135`.- **Basis:** Two independent sanitized evidence items:
  1. `L05_D1_ROOT_CAUSE_REPORT.md` §2 Phase E — *"`scroll_to_top()` (`x=540`) interacted with `MapCanvas` pan (`Pan: (0, 3678)`) instead of the outer `ScrollView`, leaving `Stop Live` scrolled out of view."* Recovery required dragging at `x=120`, i.e. outside the canvas, to bring the control back before `Stop Live` could be tapped.
  2. `L05_R2_SYNTHETIC_REPLAY_REPORT.md` §2 item 2 — because `StatusTruthfulnessCard + LiveLanControlsCard + SyntheticReplayControlsCard` exceed the viewport, scrolling to the replay/canvas cards pushes `StatusTruthfulnessCard` off the top edge.
- **Impact:** Contradicts goal 3 and goal 4 together. The *stop* affordance — the primary receive-only safety control — competes with a control surface for the same gesture, in a container that can scroll it away. The consequence is not a socket leak (teardown still occurs via `BackHandler`/`System Back`, verified by `LocalLifecycleTeardownTest`), but it **degrades the operator's ability to end a live session deliberately**.
- **Severity:** `P1` (explicitly named in the change request)
- **Remediation:** `UX-T4` (persistent live-session dock, always visible in every active live state) + `UX-T5` (gesture separation, §4 below).
- **Evidence tier:** `RECONCILED` (two independent registers) + `UNVERIFIED_MECHANISM` for the scroll-vs-pan precedence claim (see `UX-AUD-11`).

### UX-AUD-04 — Live session state is rendered only inside the scrollable region

- **Location:** `MapScreen.kt:138` (`StatusTruthfulnessCard` is child #1 of the scroll container; nothing mirrors it in the `TopAppBar`).
- **Basis:** Source + `L05_D2_ROOT_CAUSE_REPORT.md` touch/scroll row — physical pinch/zoom between `20:02:50` and `20:02:58` scrolled `StatusTruthfulnessCard` **off** the `uiautomator` viewport, producing `state=UNKNOWN` for status while `stop_enabled` remained `True` (i.e. the session was live and the operator could not see the state label).
- **Impact:** Contradicts goal 3 (state + Stop must survive scrolling) and goal 6 (truthful state must be *perceivable*, not merely exist in the view model). A live session whose state label is off-screen is functionally indistinguishable from an idle screen at a glance.
- **Severity:** `P1`
- **Remediation:** `UX-T4` (dock carries a compact state chip with identical semantics/tag `local_map_state_label`) — **without** introducing a second, independent source of truth.
- **Evidence tier:** `RECONCILED`.

### UX-AUD-05 — Map pan/zoom competes with the parent scroll gesture

- **Location:** `MapCanvas.kt:129-135` — `detectTransformGestures` installed directly on the canvas `Modifier`, inside the single `verticalScroll` parent (`MapScreen.kt:135`).
- **Basis:** `L05_D1_ROOT_CAUSE_REPORT.md` §2 Phase E (`Pan: (0, 3678)` — a *vertical* drag intended as a page scroll was consumed as canvas pan) and `L05_D2_ROOT_CAUSE_REPORT.md` (physical pinch during live streaming scrolled the status card away).
- **Impact:** Contradicts goal 4. Also produces a visible side effect: `map_viewport_label` reports a large `offsetY` that the operator never intentionally requested, and any future "reset" semantics must be understood as recovery from an accidental gesture.
- **Severity:** `P1`
- **Root cause, stated with appropriate uncertainty:** gesture arbitration currently has exactly **one** consumer. Compose resolves nested pointer input by child-first dispatch; a child that consumes movement prevents the parent scroll from claiming it. UX-001 therefore treats "explicit map gesture mode" (design §4) as the fix rather than relying on an unverified assumption that `NestedScrollConnection` would suffice. The precise arbitration mechanism MUST be validated by `TEST-UX-503` rather than asserted here.
- **Remediation:** `UX-T5`
- **Evidence tier:** `RECONCILED` + `UNVERIFIED_MECHANISM` (flagged explicitly).

### UX-AUD-06 — No landscape or compact-width specialization exists

- **Location:** Whole `MapScreen` body (`MapScreen.kt:103-178`); `MapCanvas.kt:99-101`.
- **Basis:** Source — there is no `LocalConfiguration`, `BoxWithConstraints`, `WindowSizeClass`, or orientation branch anywhere in `ui/map/`. The single `Column` + `verticalScroll` structure is used unconditionally.
- **Impact:** Contradicts goal 8. In landscape (`780 × 360 dp`), `240 dp` of raster plus ≈ `356 dp` of chrome can never fit; the user is forced to scroll to see either the map or the status, never both. Toolchain note: Compose BOM `2024.10.01` / Material 3 `1.3.1` (`specs/tech-stack.md` §3.1) does **not** ship `material3-adaptive`; branching must therefore use `LocalConfiguration` + `BoxWithConstraints`, which is available.
- **Severity:** `P1`
- **Remediation:** `UX-T6`
- **Evidence tier:** `VERIFIED_BY_SOURCE` (absence) + `ESTIMATED` (landscape arithmetic).

### UX-AUD-07 — Truthful state strings are correct but untestable for several combinations

- **Location:** `MapViewModel.kt:224-321` (`mapToUiState`), specifically `connectionStateLabel` (`232-266`), `canPlayOrResume`/`canPauseReplay` (`316-318`), and `canStopLive` (`220`, computed in `buildUiState` at `184-222`).
- **Basis:** Source. Two concrete gaps:
  1. `LocalMapConnectionState.STALE` maps unconditionally to the bare string `"STALE"` (`MapViewModel.kt:244`), ignoring `replayState`; `SyntheticReplayPlaybackState.PAUSED` is only honoured inside the `STREAMING` branch (`236-243`). This is the mechanism behind `R3-FIND-02`.
  2. There is no UI-observable distinction between "stale because the robot stopped emitting" and "stale because *I* paused the replay" — both render `STALE`. `R3-FIND-02` classifies this as a real code/spec gap (`MODERATE_NON_SAFETY_DEFECT_REQUIRING_POST_L05_FIX`) whose *live* impact is `NONE` because `LIVE_LAN_READ_ONLY` exposes no pause control.
- **Impact:** Contradicts goal 6 in the sense that state *identity* is lossy. Critically, it also means **UX-001 must not paper over `R3-FIND-02` in Compose**, and must not freeze current `PAUSED`/`STALE` label text into new tests at `t > 10 s` (see `UX-AUD-12`).
- **Severity:** `P1` (as a *constraint* on UX-001), ownership of the defect stays with `R3-FIND-02`
- **Remediation:** `UX-T7` — UX-001 adds the **presentation** requirement (single owner of truth, no derivation in `MapScreen`, no colour-only differences) and explicitly delegates the repository/clock semantics to `R3-FIND-02`. `UX-T7` MUST NOT be implemented while `R3-FIND-02` is unresolved in a way that changes labels; ordering is specified in `UX001_TASKS.md` §3.
- **Evidence tier:** `VERIFIED_BY_SOURCE` + `RECONCILED`.

### UX-AUD-08 — Unsupported capabilities are verbose but correctly inert; they dominate the fold

- **Location:** `MapScreen.kt:420-512`; strings `local_unsupported_*` (`strings.xml:44-53`).
- **Basis:** Source + `L05_R2_SYNTHETIC_REPLAY_REPORT.md` §1 ("All 5 buttons present, labeled `UNSUPPORTED`, `enabled=false`" — `PASS`).
- **Assessment:** The *safety* property (`LF-012`, `AC-510.1`: disabled + visibly labelled) is satisfied and **must not be weakened**. The *layout* property is poor: four prose rows plus five disabled buttons plus a section header occupy ≈ `260 dp` of the single scroll column below the map, and every one of those strings is asserted by `LocalMapTruthfulnessUiTest` (`unsupported_telemetry_row`, `unsupported_overlay_row`, `unsupported_rooms_row`, `unsupported_firmware_row`, and the five `btn_local_unsupported_*`).
- **Impact:** Contradicts goal 1 indirectly (it is the main competitor for the space the map could use) while constraining redesign (all nine tags/texts are frozen).
- **Severity:** `P2`
- **Remediation:** `UX-T8` — collapse into a single `UNSUPPORTED` disclosure surface that is **collapsed by default but not hidden from the accessibility tree semantics contract** (rows remain discoverable and all controls remain present, disabled, and labelled). Any change to row wording is prohibited; only *presentation grouping* may change. If collapsing would make a frozen assertion's node non-existent, `UX-T8` must instead keep the nodes mounted and only reduce vertical rhythm.
- **Evidence tier:** `VERIFIED_BY_SOURCE`.

### UX-AUD-09 — Accessibility is partial: one combined summary, no focus order, no live-region semantics

- **Location:** `MapScreen.kt:242-249` (`local_map_a11y_summary` sets `contentDescription` **equal to its own visible text**, which duplicates announcements), `MapCanvas.kt:109-111` and `120-121` (canvas `contentDescription` includes width/height/generation only).
- **Basis:** Source. Additional gaps verified by absence: no `Modifier.semantics { liveRegion = … }` anywhere in `ui/map/`; no `heading()`; no `stateDescription`; no `traversalIndex`; no `mergeDescendants` on card headers; no `contentDescription` on the zoom/pan buttons beyond their text labels; no `maximum`/`progressBarRangeInfo` for staleness.
- **Impact:** Contradicts goal 9. Practically: a screen-reader user receives a long concatenated sentence on focus, cannot tell that the state changed (no live region), and cannot distinguish "state label" from "summary" (duplicated content).
- **Severity:** `P1`
- **Remediation:** `UX-T9`
- **Evidence tier:** `VERIFIED_BY_SOURCE` (absence) — TalkBack behaviour itself remains `PENDING_RUNTIME`.

### UX-AUD-10 — Large font scale has no defensive layout

- **Location:** `MapScreen.kt:134` (`padding(horizontal = 16.dp)`), `MapCanvas.kt:99-101` (`height(240.dp)`), every `weight(1f)` row (`MapScreen.kt:283,297,306,391,400,409,465,474,488,497,506`; `MapCanvas.kt:184,192,200,212`).
- **Basis:** Source. `Typography` (`Type.kt`) declares only four roles (`headlineMedium`, `titleLarge`, `bodyLarge`, `labelMedium`); the UI uses `titleMedium`, `titleSmall`, `bodyMedium`, `bodySmall` and `labelMedium` — i.e. five of the nine styles in use fall back to Material 3 defaults, whose line heights are not audited here. At `fontScale = 2.0`, `labelMedium` (`12 sp`, `16 sp` line height) renders at `24 sp`, and a `240 dp` fixed-height surface holding a title plus a raster leaves < `100 dp` for the raster.
- **Impact:** Contradicts goal 9 and goal 2 simultaneously.
- **Severity:** `P1`
- **Remediation:** `UX-T3` (never-wrap + `widthIn(min)`), `UX-T2` (`BoxWithConstraints`-driven raster height with a **floor**, not a fixed value), `UX-T10` (font-scale matrix gate).
- **Evidence tier:** `ESTIMATED` → `TEST-UX-501`/`TEST-UX-504` confirm.

### UX-AUD-11 — Gesture-arbitration mechanism is undocumented and unverified

- **Location:** `MapCanvas.kt:129-135` vs `MapScreen.kt:135`.
- **Basis:** Source inspection **cannot** determine, without execution, whether the observed behaviour is (a) child-consumes-first pointer dispatch, (b) `detectTransformGestures` claiming the gesture after slop, or (c) the automation harness's synthetic drag landing where it did. `L05_D1` itself attributes the observation to a *harness* interaction and frames it as an automation note.
- **Impact:** UX-001 must not state "the root cause is X" as fact. It must instead specify an **observable** requirement ("a vertical drag beginning inside the map surface scrolls the page unless map interaction is explicitly active") and let `TEST-UX-503` establish the mechanism.
- **Severity:** `P2` (documentation honesty)
- **Remediation:** `UX-T5` + `UX001_VALIDATION.md` `TEST-UX-503` anti-vacuity clause.
- **Evidence tier:** `UNVERIFIED_MECHANISM`.

### UX-AUD-12 — UX-001 must not entangle itself with `R3-FIND-02` or `OBS-001`

- **Location:** N/A (cross-change constraint).
- **Basis:**
  1. `R3-FIND-02` proposes a `LocalMapRepository` timing change (`pauseReplay` / `monitorStaleness` / `sessionCapJob`). UX-001 is a presentation change; it must not modify repository timing, and must not assert exact `PAUSED (SYNTHETIC REPLAY)` text at `t > 10_000 ms` in *new* tests. Note that the **existing** `LocalLifecycleTeardownTest` already couples to `btn_replay_play` enablement during `STREAMING` (`LocalLifecycleTeardownTest.kt:494-501`), which is `R3-FIND-02`-adjacent; UX-001 must leave that assertion untouched.
  2. `OBS-001` diagnostics semantics are not specified on this base; this audit located no `OBS-001` specification document. Goal 10 therefore requires **only a reserved, inert region** — no diagnostics domain logic, no event model, no data source.
- **Impact:** Prevents the redesign from becoming a smuggled behavioural change.
- **Severity:** `P1` (constraint)
- **Remediation:** `UX-T11` (OBS-001 placeholder) and the explicit exclusion list in `UX001_REQUIREMENTS.md` §4.
- **Evidence tier:** `VERIFIED_BY_SOURCE` (for the timing mechanism) / `NOT_FOUND` (for the OBS-001 spec).

---

## 4. Safety & Truthfulness Affordance Inventory (Baseline — Must Not Regress)

These are the mechanisms that exist **today** and that UX-001 must preserve. Each row states the current guarantee, its enforcing source, and the verification that would detect a regression.

| ID | Guarantee today | Enforcing source | Regression detector (existing) |
| :--- | :--- | :--- | :--- |
| `SAFE-01` | Live target is an explicit operator-entered canonical RFC1918 IPv4 literal on port `9999` | `LocalLanTrustPolicy` (in `src/local/`), surfaced by `input_live_target_ip` | `TEST-LOCAL-515` (`LocalLanTrustPolicyTest`) |
| `SAFE-02` | Every live session requires a **fresh** manual confirmation that is invalidated on any host edit and on any terminal transition | `MapViewModel.onTargetHostChanged` (`148-155`), `onToggleTargetConfirmed` (`157-168`), consent reset block (`76-94`) | `TEST-LOCAL-519`, assertions `localhost:255/276/459-468` in `LocalLifecycleTeardownTest` |
| `SAFE-03` | The unauthenticated/unencrypted LAN warning is always rendered in the live card and is plain text | `MapScreen.kt:339-344` (`local_live_security_warning`) | asserted at `LocalLifecycleTeardownTest.kt:242` |
| `SAFE-04` | The "application-level control, not kernel isolation" disclosure is always rendered | `MapScreen.kt:345-350` (`local_live_isolation_disclosure`) | asserted at `LocalLifecycleTeardownTest.kt:243` |
| `SAFE-05` | Receive-only semantics: zero outbound application bytes | `ReceiveOnlyTcpSource` (structural) | `TEST-LOCAL-516`; `HIL-03` |
| `SAFE-06` | Session teardown on Stop / Back / Screen exit / Background / Rotation within `<= 1_000 ms`, map cleared | `LocalMapRepository` FSM (`design.md` §3.1) | `TEST-LOCAL-519` |
| `SAFE-07` | Retained raster is never labelled live after EOF/error | `MapViewModel.kt:247-267` | `TEST-LOCAL-513` |
| `SAFE-08` | Synthetic replay never claims `LIVE`; source badge distinguishes `SYNTHETIC REPLAY` / `LOCAL READ-ONLY` / simulator | `MapViewModel.mapToUiState`, `strings.xml`, `LocalTelemetrySourceKind.displayLabel` | `TEST-LOCAL-512`, `TEST-LOCAL-513` |
| `SAFE-09` | Unverified capabilities remain disabled **and** visibly labelled `UNSUPPORTED` | `MapScreen.kt:420-512` | `TEST-LOCAL-513` (`unsupportedCapabilitiesDisabledAndVisiblyLabeledUnsupported`) |
| `SAFE-10` | Zero automatic reconnect, zero simulator/cloud fallback | `MapViewModel`, `OfflineAppContainer` | `TEST-LOCAL-514`, `TEST-LOCAL-522` |

**Rule:** Any UX-001 task that cannot demonstrate `SAFE-01`…`SAFE-10` unchanged after its diff is rejected at review.

---

## 5. Baseline State Model Summary (for wireframe truthfulness)

`LocalMapUiState` (`MapViewModel.kt:24-52`) exposes the state the redesign must render truthfully. The exhaustive label mapping is defined in `MapViewModel.mapToUiState` and must remain the **single owner** of label text.

| Connection state | Live source label | Synthetic replay label | Stop available (`canStopLive`) |
| :--- | :--- | :--- | :--- |
| `IDLE` | `IDLE` | `IDLE` | `false` |
| `CONNECTING` | `CONNECTING` | — | `true` |
| `WAITING_FOR_MAP` | `WAITING FOR FIRST MAP` | — | `true` |
| `STREAMING` | `STREAMING (LIVE)` | `PLAYING (SYNTHETIC REPLAY — NOT LIVE)` / `PAUSED (SYNTHETIC REPLAY)` | `true` |
| `STALE` | `STALE` | `STALE` *(see `R3-FIND-02`)* | `true` |
| `DISCONNECTED` | `DISCONNECTED / STALE` (+ reason variants) | same (+ reason variants) | `false` |
| `ERROR` | `ERROR / STALE (code)` or `ERROR (code)` | same | `false` |

**`SYNTHETIC REPLAY` / `LOCAL READ-ONLY` / simulator badge is orthogonal to connection state** and must remain so.

---

## 6. Non-Findings (Explicitly Considered and Rejected)

| Candidate finding | Why rejected |
| :--- | :--- |
| "`Stop Live` is missing during `STALE`" | False — `canStopLive` is `supportsLiveLan && isActiveLive`, and `isActiveLive` **includes** `STALE` (`MapViewModel.kt:209-215`). Stop is *enabled* but may be *off-screen*. Corrected framing is `UX-AUD-03`. |
| "Consent can be reused across sessions" | False — consent is cleared on host edit, on start, and on any terminal/idle transition (`MapViewModel.kt:76-94`, `148-155`, `205-207`). |
| "The security warning is buried / conditionally rendered" | False — it is unconditional inside the live card, which is itself unconditional for `supportsLiveLan` variants. Reachability, not existence, is the defect (`UX-AUD-03`). |
| "`map_canvas` semantics expose household data" | Not established. `contentDescription` contains only `width`, `height`, `frameGeneration` (`MapCanvas.kt:120-121`). Confirmed consistent with `AC-508.2` allowlisted fields. |
| "`R3-FIND-03` is a functional defect" | Contradicted by its own register entry: `normative_defect: false`, `blocks_l05_closure: false`. UX-001 elevates it to `P1` **only** because goal 3 (Stop Live accessibility) shares its mechanism. |

---

## 7. Readiness Assessment for the Remaining UX-001 Documents

| Goal | Baseline supports it? | Blocking gap | Addressed by |
| :--- | :--- | :--- | :--- |
| 1. Maximize map area | No | fixed `240 dp`, list-dominant | `UX-T2` |
| 2. No button text wrapping | No | `weight(1f)` rows | `UX-T3` |
| 3. Stop Live always reachable | Partially | scroll-dependency | `UX-T4` |
| 4. Separate map/scroll gestures | No | single gesture consumer | `UX-T5` |
| 5. Preserve target confirmation & fresh consent | Yes | — (must not regress) | `SAFE-02` conformance clause |
| 6. Truthful states | Partially | lossy `PAUSED`/`STALE` | `UX-T7` (presentation only) |
| 7. Preserve LAN safety warning | Yes | — | `SAFE-03/04` conformance clause |
| 8. Portrait + landscape | No | no orientation branch | `UX-T6` |
| 9. Accessibility + large font | Partially | duplicative summary, no live region | `UX-T9`, `UX-T10` |
| 10. OBS-001 future placement | N/A | OBS-001 spec absent on base | `UX-T11` (reserved, inert) |

**Conclusion:** The baseline is functionally correct and safety-compliant; it is structurally hostile to the three things the change request names — map area, unwrapped labels, and reachable Stop Live — and has no portrait/landscape or font-scale strategy. All ten goals are addressable **without** touching the trust boundary, the repository FSM, or any protected policy file.

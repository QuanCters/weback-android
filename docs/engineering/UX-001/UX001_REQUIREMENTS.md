# UX-001 Requirements Specification — Map-First Local Read-Only Viewer

- **Change ID:** `UX-001`
- **Document ID:** `SPEC-REQ-UX001`
- **Revision:** `0.2.0 (Design-Only Working Draft — AC-901.1 corrected, awaiting G0/G1)`
- **Risk Tier:** `T2 (Medium)` — justification in §2
- **Base Commit:** `68d2aea811b554a3a9dff4f9b02fe88394fd4c80`
- **Artifact location note:** This pack lives in `docs/engineering/UX-001/` rather than `specs/changes/UX-001/` because `verification/checks/spec_validator.py` requires every directory under `specs/changes/` to contain the four canonical files (`requirements.md`, `validation.md`, `tasks.md`, `traceability.json`). A 10-file design pack with distinct filenames would fail the required `spec-hygiene` check. Promotion to a validated change spec is a separate, approval-gated step — see `UX001_CHECKPOINT.md` §5.
- **Governing Specs:** [`specs/constitution.md`](../../../specs/constitution.md) · [`specs/tech-stack.md`](../../../specs/tech-stack.md) · [`specs/changes/LOC-001/requirements.md`](../../../specs/changes/LOC-001/requirements.md)
- **References:** [UX001_CURRENT_UI_AUDIT.md](UX001_CURRENT_UI_AUDIT.md) · [UX001_WIREFRAMES.md](UX001_WIREFRAMES.md) · [UX001_DESIGN.md](UX001_DESIGN.md) · [UX001_VALIDATION.md](UX001_VALIDATION.md) · [UX001_TASKS.md](UX001_TASKS.md)
- **Status:** `DRAFT — NO PRODUCTION IMPLEMENTATION AUTHORIZED`

---

## 1. Problem Statement & Scope

### 1.1 Problem

The local read-only map viewer (`com.weback.robot.ui.map`) is functionally correct and safety-compliant, but structurally hostile to its own primary purpose: observing a robot's HOSLAM raster on a phone.

Three independent, already-sanitized findings converge:

| Evidence | Observation |
| :--- | :--- |
| `R3-FIND-03` (L05-R3 residual register) | 3- and 4-column equal-weight button rows wrap labels mid-word at `1080×2340 @ 480 dpi`; scrolling to lower cards pushes `StatusTruthfulnessCard` off the viewport. Classified `VISUAL_UI_LAYOUT_POLISH_ITEM`, `normative_defect: false`, `severity: LOW_NON_BLOCKING_UI_BACKLOG`. |
| `L05_D1` §2 Phase E | `scroll_to_top()` at `x=540` panned the map (`Pan: (0, 3678)`) instead of scrolling the page, leaving **`Stop Live` scrolled out of view**; recovery required dragging at `x=120`, outside the canvas. |
| `L05_D2` touch/scroll row | Physical pinch/zoom scrolled `StatusTruthfulnessCard` off the `uiautomator` viewport while the session was **live** and `stop_enabled` was `True`. |

The convergence is the problem: the *state label* and the *stop control* — the two affordances that tell an operator "a socket is live and here is how you end it" — are both inside a scroll container that the map's own gesture handler fights for control of.

### 1.2 Desired Outcome

A map-first screen in which:

1. the raster is the dominant element in every supported window;
2. no control label wraps or truncates at any supported width and font scale;
3. live source + live state + `Stop Live` are **always visible** in every active live state, with no scrolling and no gesture required;
4. map gestures and page scrolling never contend — the operator chooses;
5. every existing safety, consent, trust and truthfulness guarantee is preserved unchanged;
6. `OBS-001` diagnostics has a defined, inert future home without implementing any of its logic.

### 1.3 In Scope

- Compose layout, composition, semantics, and string-resource presentation of `ui/map/*`.
- A single authorized no-weakening test adaptation (`LocalLifecycleTeardownTest.kt:493`) — see `UX001_WIREFRAMES.md` §5.3.
- New presentation-only tests in the shared `app/src/test/` source set.
- One new string resource set for the new affordances.

### 1.4 Explicit Non-Goals (binding)

| ID | Out of scope | Rationale |
| :--- | :--- | :--- |
| `NG-01` | **Production implementation.** | This change set is design-only. `UX001_CHECKPOINT.md` records `NO_PRODUCTION_IMPLEMENTATION`. |
| `NG-02` | Any change to `LocalMapRepository`, its FSM, deadlines, or generation fencing. | Owned by `LOC-001` §3.1 / `AC-508.1`. UX-001 is presentation only. |
| `NG-03` | Any change to `LocalLanTrustPolicy`, socket construction, or receive-only structure. | §`SAFE-01`, `SAFE-05`; `AC-507.1`, `AC-507.2`. |
| `NG-04` | Any change to `MapViewModel.mapToUiState` label logic, including the `PAUSED`/`STALE` gap. | Owned by `R3-FIND-02`. See `UX001_WIREFRAMES.md` `WF-R3`. |
| `NG-05` | Any change to `SecretRedactor`, `DiagnosticLogger`, diagnostic event schemas, or redaction rules. | `AC-508.2`, `FIX-05`. |
| `NG-06` | `OBS-001` diagnostics domain logic, view, retention, or export. | Goal 10 asks for *placement* only; no `OBS-001` spec exists at base. |
| `NG-07` | Real robot connections, ADB, APK install, rebuild, or HIL. | Change request hard stop. |
| `NG-08` | New Android permissions, manifest edits, network-security-config edits, or trust-policy edits. | Change request hard stop; `AC-506.1`, `AC-507.2`. |
| `NG-09` | Any change to `policies/`, `verification/`, `.github/`, or `gradle/`. | Protected assets (`C-008`, `POL-INT-01`). |
| `NG-10` | Localization beyond the existing single `values/` string set. | Not requested. Existing strings remain English and byte-identical. |
| `NG-11` | Metric scale, occupancy classes, pose, heading, battery, progress, room/zone names — rendered **or** modelled. | §3 forbidden-fabrication list; `LF-010`–`LF-015`, `AC-510.1`. |
| `NG-12` | Merging to `main`, or touching `.worktrees/loc-001-l04b`, `fct-004c-candidate`, or the `L05-R4` worktree. | Change request hard stop; `C-013`. |

---

## 2. Risk Tier

**Assigned: `T2 (Medium)`.**

`policies/risk-tiers.md` §1 defines `T2` as *"standard feature additions, internal ViewModel refactoring, UI composables, new domain use cases"* requiring *"full feature spec, unit & contract tests, traceability mapping, independent review, required CI."*

Justification:
- UX-001 touches **only** `ui/map/*` composables, one string set, and presentation tests. It adds no permission, no socket, no serializer, no storage, no crypto boundary (`T3`/`T4` triggers absent).
- It changes **no** domain, protocol, or `app/local` code (`NG-02`, `NG-03`).

**Elevated verification (voluntary, per `POL-RISK-01` §2 rule 2 "elevated default").** Three `T3`-grade controls are adopted because the change touches live-session state presentation:

| Control | Why elevated |
| :--- | :--- |
| State-truthfulness oracle over **every** `LocalMapConnectionState` × source-kind combination | Aesthetic regressions in this area can produce a false `LIVE` claim (`THREAT-506`). |
| Explicit "no-reachability-regression" oracle on `Stop Live` during `STREAMING`/`STALE` | The control is the operator's deliberate teardown path (`THREAT-503`, `THREAT-507`). |
| Accessibility-tree assertions (live region, traversal, no duplicated announcements) | Safety labels must be *perceivable*, not merely present. |

UX-001 does not self-downgrade anything; the tier is a proposal for `G0` acceptance by the Product Owner.

---

## 3. Forbidden Fabrications (must never be introduced)

These MUST remain absent from layout, semantics, strings, mock data, and wireframes. Each is listed with the owning research unknown that would have to close first.

| Fabrication | Owning unknown / clause | Prohibition |
| :--- | :--- | :--- |
| Robot battery level (numeric or icon) | `LF-011`, `AC-510.1` | MUST NOT be rendered or modelled |
| Battery / suction / water / fault telemetry | `LF-011` | Keep the `UNSUPPORTED` row verbatim |
| Robot pose, heading, or orientation | `LF-010`, `AC-504.2` | MUST NOT be rendered |
| Metric distance / scale bar / "metres per pixel" | `U03`–`U06`, `AC-503.2` | MUST NOT be derived or displayed |
| Semantic occupancy classes (free/occupied/unknown colouring) | `AC-503.2` ("zero … quantization") | Raster stays raw unsigned 8-bit grayscale |
| Trajectory / path overlay | `LF-010`, `AC-504.2` | Trajectory frames remain **opaque count only** |
| Cleaning progress / coverage / ETA | `LF-012` | MUST NOT be rendered |
| Room, zone, schedule, or map labels | `LF-013` | MUST NOT be rendered |
| Any interactive `Clean` / `Pause` / `Resume` / `Dock` / `Locate` | `LF-012`, `AC-510.1` | Remain present, `enabled = false`, labelled `UNSUPPORTED` |
| Zigma Free / firmware action | `LF-015` | Remain `UNSUPPORTED` |
| "Connected"/"secure"/"encrypted" characterisation of the LAN link | `AC-507.2` | Warning text stays as-is: unauthenticated, unencrypted, receive-only |

Additionally, UX-001 MUST NOT add any string that characterises the map as *accurate*, *calibrated*, *live-updating with a known rate*, or *complete*. Only the existing truthful vocabulary is permitted: `IDLE`, `CONNECTING`, `WAITING FOR FIRST MAP`, `STREAMING (LIVE)`, `PLAYING (SYNTHETIC REPLAY — NOT LIVE)`, `PAUSED (SYNTHETIC REPLAY)`, `STALE`, `DISCONNECTED…`, `ERROR…`, and the three source badges.

---

## 4. Traceable Requirements (`REQ-UX-1` … `REQ-UX-11`)

Each acceptance criterion is **observable** and maps to exactly one implementation task (`UX001_TASKS.md`) and one independent test oracle (`UX001_VALIDATION.md`).

---

### REQ-UX-1: Map-dominant layout, in every supported window

The raster region must be the largest single content element, must never fall below a usable floor, and must never be pushed out of the first viewport by chrome.

- **AC-901.1:** In portrait at `360 × 780 dp`, with a valid `currentSnapshot`, the raster node (`map_canvas`) height is `>= 240 dp` **and** `>= 45 %` of the **scrollable content area** (`H_scrollable`, defined in `UX001_DESIGN.md` §6.1 — i.e. window height minus top bar, pinned dock, and the OBS reserved slot), **and** `>= 30 %` of the raw window height. Its height is derived as `H_map = clamp(0.45 × H_scrollable, 240 dp, 0.55 × H_scrollable)`.

  > **Revision note (0.2.0).** Revision 0.1.0 stated `>= 45 %` of the **window**, which is arithmetically unreachable while `R0`, `R1` and `R5` are pinned: pinned chrome alone is `176 dp` of a `780 dp` window. The corrected triple bound is satisfiable (`272 dp` on the reference device: `45.0 %` of scrollable, `34.9 %` of window) and still rejects every list-dominant layout, because the base layout yields `240 dp` of a `604 dp` scrollable area with the raster **below** two cards.

- **AC-901.2:** In landscape at `780 × 360 dp`, the raster node height is `>= 180 dp`.
- **AC-901.3:** In every window, the map region precedes the unsupported-capabilities disclosure in composition (and therefore traversal) order.
- **AC-901.4:** With `currentSnapshot == null`, the placeholder node (`map_empty_placeholder`) occupies the **same** height as the raster would — no layout jump between populated and empty states.
- **AC-901.5:** No layout may reduce the raster below its floor in order to make room for chrome; instead chrome collapses per `WF-R6`.

---

### REQ-UX-2: No control label wraps, truncates, or ellipsises

- **AC-902.1:** At `320 dp` width and `fontScale = 2.0`, every safety-affecting text button (`btn_live_stop`, `btn_live_connect`, `btn_live_reconnect`, `btn_replay_play`, `btn_replay_pause`, `btn_replay_restart`, `btn_map_zoom_in`, `btn_map_zoom_out`, `btn_map_pan_right`, `btn_map_reset_view`) has height in `[48 dp, 56 dp]` — a height above `56 dp` proves a second text line exists.
- **AC-902.2:** The same bound holds at `fontScale = 1.0` and `1.3`, and at widths `360 dp` and `411 dp`.
- **AC-902.3:** Every one of those buttons reports its **full** label via `assertTextEquals` (exact match) at every combination in AC-902.1/902.2 — no ellipsis substitution.
- **AC-902.4:** No `TextOverflow.Ellipsis` is applied to any node in `ui/map/**` except the `R0` title and the `local_map_counters_label` node. Enforced by a structural source-scan test.
- **AC-902.5:** Column count is chosen by measurement, not by a hard-coded width constant: no `Modifier.weight(1f)` may appear on a text button without an accompanying `widthIn(min = …)` derived from measured text width.

---

### REQ-UX-3: `Stop Live` and live state are always reachable while live

- **AC-903.1:** For each of `CONNECTING`, `WAITING_FOR_MAP`, `STREAMING`, `STALE` with `sourceKind = LIVE_LAN_READ_ONLY`, immediately after entering the state — **with no scroll action performed** — `btn_live_stop` is `assertIsDisplayed()` and `assertIsEnabled()`.
- **AC-903.2:** `local_map_state_label` is `assertIsDisplayed()` with no scroll action in **every** `LocalMapConnectionState`, for both `LIVE_LAN_READ_ONLY` and `SYNTHETIC_REPLAY`.
- **AC-903.3:** After a map pan/zoom gesture is performed on `map_canvas`, `btn_live_stop` remains displayed and enabled (direct regression oracle for `L05_D1` Phase E and `L05_D2`).
- **AC-903.4:** In `DISCONNECTED` and `ERROR`, `btn_live_stop` remains displayed and is `assertIsNotEnabled()` — it must not be removed, because its absence would be ambiguous.
- **AC-903.5:** The pinned dock occupies `<= 25 %` of window height at `fontScale = 1.0` in portrait, so it cannot itself become the thing that crowds out the map.
- **AC-903.6:** `Stop Live` activation semantics are unchanged: one click issues `repository.stopSession()` via the existing ViewModel path; no new confirmation is introduced.

---

### REQ-UX-4: Map gestures and page scrolling are separated by explicit operator intent

- **AC-904.1:** With map interaction **off** (default), a vertical drag beginning inside the raster surface scrolls the content: the scroll host's offset changes and `map_viewport_label` is byte-identical before and after.
- **AC-904.2:** With map interaction **on**, the same drag pans the raster: `map_viewport_label` changes and the scroll host's offset is unchanged.
- **AC-904.3:** The interaction toggle is a single focusable control with a stated on/off `stateDescription`; its state survives recomposition but **not** process death (no persistence requirement).
- **AC-904.4:** `map_viewport_label` changes only as a result of an explicit user action (button press or interaction-on gesture) — never as a side effect of page scrolling.
- **AC-904.5:** Entering or leaving interaction mode never changes `btn_live_stop`, the state label, or any repository state; the interaction mode is pure presentation.
- **AC-904.6:** The four zoom/pan/reset buttons continue to work identically in both interaction modes (they are not gated by the mode).

---

### REQ-UX-5: Explicit target confirmation and fresh consent are preserved exactly

- **AC-905.1:** `btn_live_connect` is enabled **only** when `targetHostInput` is non-empty, passes `LocalLanTrustPolicy` validation, **and** `isTargetConfirmed == true`.
- **AC-905.2:** Editing the target host in any way clears `isTargetConfirmed` before the next frame — no interleaving where a stale confirmation authorises a new host.
- **AC-905.3:** Confirmation is cleared on: session start, `DISCONNECTED`/`ERROR`/`IDLE` transition, screen exit, and `ON_STOP`.
- **AC-905.4:** No automatic reconnect exists in any path: `canReconnectLive` requires a **new** confirmation after every terminal transition.
- **AC-905.5:** The trust validation source of truth remains `LocalLanTrustPolicy` reachable through `repository.validateTargetHost`; UX-001 introduces no parallel validator, no client-side regex, and no cached validity flag.

---

### REQ-UX-6: `LIVE`, `STALE`, `DISCONNECTED`, `ERROR`, replay states remain truthful

- **AC-906.1:** The pinned dock renders `uiState.connectionStateLabel` and `uiState.sourceBadgeLabel` **verbatim**. A structural test asserts that `MapScreen.kt` contains no string literal matching any state keyword (`IDLE`, `CONNECTING`, `STREAMING`, `STALE`, `DISCONNECTED`, `ERROR`, `SYNTHETIC`, `LIVE`) — i.e. no UI-side derivation.
- **AC-906.2:** When `currentSnapshot != null` and `connectionState ∈ {STALE, DISCONNECTED, ERROR}`, the composition contains **no** positive `LIVE` claim and `repository.state.value.isLive == false`.
- **AC-906.3:** Staleness is conveyed through at least **two** independent channels (text glyph **and** pattern/shape), and never by colour alone.
- **AC-906.4:** The dock label and `local_map_state_label` are the **same field**; a test asserts their text is identical in every state (no divergence between two renderings).
- **AC-906.5:** `map_viewport_label` text is unmodified by state transitions — only by explicit viewport actions (see AC-904.4).
- **AC-906.6:** `DISCONNECTED` reason variants continue to distinguish `EOF_BEFORE_FIRST_MAP`, `BACKGROUNDED`, `CONFIG_CHANGE_RECONNECT_REQUIRED`, `SESSION_LIMIT_REACHED`, and plain remote EOF, exactly as `mapToUiState` produces them.

---

### REQ-UX-7: Synthetic replay identity is unmistakable and never claims liveness

- **AC-907.1:** During any replay activity the `SYNTHETIC REPLAY` badge is present.
- **AC-907.2:** During replay, no positive `LIVE` claim appears in any text or `contentDescription`; the accessibility summary contains `NOT LIVE` while playing.
- **AC-907.3:** Composing and exercising the map screen during replay opens **zero** TCP sockets (unchanged; asserted by existing local-variant structural tests).
- **AC-907.4:** In non-live-capable variants (`debug`, `pilot`), the dock shows the replay-appropriate informational line instead of the LAN warning, and shows **no** `btn_live_stop`.

---

### REQ-UX-8: Portrait, landscape, compact width, configuration change

- **AC-908.1:** At `780 × 360 dp` the layout is two-pane: the raster, the state label, and `btn_live_stop` are all simultaneously visible with no scrolling.
- **AC-908.2:** At `320 × 640 dp` no node is clipped horizontally; the four map controls stack to one column.
- **AC-908.3:** Rotation triggers the existing canonical behaviour unchanged: a live session ends `DISCONNECTED(CONFIG_CHANGE_RECONNECT_REQUIRED)` with the map cleared and manual reconnect required; a synthetic replay survives `Activity.recreate()`.
- **AC-908.4:** The orientation branch uses only APIs available in Compose BOM `2024.10.01` — no `material3-adaptive` dependency is added.

---

### REQ-UX-9: Accessibility and enlarged-font correctness

- **AC-909.1:** The state label carries a `liveRegion` semantic so a change to `connectionStateLabel` is announced without focus movement.
- **AC-909.2:** `local_map_a11y_summary` does not duplicate its own visible text as `contentDescription`; instead it exposes a distinct summary whose content is a superset (source, state, acceptance, raster size, age, counters) — verified by asserting the two strings are not equal while both remain non-empty.
- **AC-909.3:** Card titles expose heading semantics.
- **AC-909.4:** Every interactive node has a touch target `>= 48 × 48 dp`.
- **AC-909.5:** Every foreground/background pair used for text meets WCAG 2.1 AA (`>= 4.5:1`); measured baseline values are recorded in `UX001_ACCESSIBILITY_MATRIX.json`.
- **AC-909.6:** Traversal order places the state label and `btn_live_stop` within the first three focus stops, and the OBS placeholder last.
- **AC-909.7:** At `fontScale = 2.0` no safety label is truncated (see AC-902.1/902.3), and the warning text wraps rather than shrinking.

---

### REQ-UX-10: `OBS-001` has a defined, inert future placement

- **AC-910.1:** A node with `testTag = "obs_diag_reserved_slot"` exists in every state, is `assertIsNotEnabled()`, and its text equals `Diagnostics — PLANNED (OBS-001)`.
- **AC-910.2:** The slot is **inert**: it holds no repository reference, subscribes to no flow, and a click attempt produces no state change and no diagnostic-logger entry.
- **AC-910.3:** The slot is last in traversal order and carries `stateDescription = "Not available"`; it is excluded from live-region announcements.
- **AC-910.4:** UX-001 defines no diagnostics schema, retention policy, viewer, or export.

---

### REQ-UX-11: Non-regression conformance to all existing safety guarantees

- **AC-911.1:** All ten baseline safety guarantees `SAFE-01`…`SAFE-10` (`UX001_CURRENT_UI_AUDIT.md` §4) remain enforced with **zero** assertion weakening.
- **AC-911.2:** All 32 frozen `testTag` identifiers remain present with identical text; at most the single documented adaptation in `UX001_WIREFRAMES.md` §5.3 is applied, and it must be net-assertion-positive.
- **AC-911.3:** No protected path (`policies/`, `verification/`, `.github/`, `gradle/`) is modified; `spec-hygiene` and the existing variant suites continue to pass unchanged.
- **AC-911.4:** The unauthenticated/unencrypted LAN warning and the application-level-controls disclosure remain displayed in the live card **and** summarised in the pinned dock whenever `supportsLiveLan == true`, with their original wording preserved byte-for-byte.

---

## 5. Requirement → Goal → Task → Oracle Summary

| Requirement | Change-request goal | Tasks | Primary oracles |
| :--- | :--- | :--- | :--- |
| `REQ-UX-1` | 1 (map area), 8 | `UX-T2`, `UX-T6` | `TEST-UX-501`, `TEST-UX-506` |
| `REQ-UX-2` | 2 (no wrap), 9 | `UX-T3` | `TEST-UX-502`, `TEST-UX-504` |
| `REQ-UX-3` | 3 (Stop reachable), 8 | `UX-T4`, `UX-T6` | `TEST-UX-503`, `TEST-UX-506` |
| `REQ-UX-4` | 4 (gesture separation) | `UX-T5` | `TEST-UX-505` |
| `REQ-UX-5` | 5 (confirmation/consent) | `UX-T1` (constraints only) | `TEST-UX-510` |
| `REQ-UX-6` | 6 (truthful states), 7 | `UX-T7` | `TEST-UX-507`, `TEST-UX-509` |
| `REQ-UX-7` | 6 | `UX-T7` | `TEST-UX-507` |
| `REQ-UX-8` | 8 (portrait/landscape) | `UX-T6` | `TEST-UX-506` |
| `REQ-UX-9` | 9 (accessibility, large font) | `UX-T9`, `UX-T10` | `TEST-UX-504`, `TEST-UX-508` |
| `REQ-UX-10` | 10 (OBS-001 placement) | `UX-T11` | `TEST-UX-508` |
| `REQ-UX-11` | 5, 6, 7 (preserve) | `UX-T1`, `UX-T12` | `TEST-UX-509`, `TEST-UX-511` |

---

## 6. Open Questions for `G0`/`G1` Acceptance

These are recorded honestly rather than silently resolved. None blocks design completion; each needs a Product Owner decision before implementation.

| ID | Question | Options | Default if unanswered |
| :--- | :--- | :--- | :--- |
| `Q-01` | Should the pinned dock also echo `mapAgeMs`? | (a) yes, untagged echo; (b) no, keep dock minimal | (a) — implemented in wireframes |
| `Q-02` | Is the interaction toggle acceptable, or is an explicit "lock/unlock map" affordance preferred? | (a) toggle button `〔btn_map_interact_toggle〕`; (b) long-press to enter interaction | (a) |
| `Q-03` | May `R4a` collapse to a header once a session is active? | (a) yes, children stay mounted; (b) never collapse | (b) if (a) cannot satisfy `assertIsDisplayed` for both disclosures |
| `Q-04` | Is `180 dp` an acceptable landscape raster floor, or should landscape be map-only with a bottom sheet? | (a) two-pane 180 dp; (b) map-only + sheet | (a) — smaller change surface |
| `Q-05` | Should `Stop Live` require a confirmation dialog? | (a) no — single tap, unchanged; (b) yes | (a) — adding friction to an emergency control is a regression |
| `Q-06` | Should the OBS placeholder be visible pre-`OBS-001`, or reserved-but-zero-height? | (a) visible & disabled (48 dp); (b) zero height | (a) — makes the placement reviewable |

---

## 7. Approval Gate Position

| Gate | Status for UX-001 |
| :--- | :--- |
| `G0` Scope Ready | **This document** proposes scope, non-goals, risk tier and open questions. Awaiting Product Owner. |
| `G1` Spec Approved | Requires `Q-01`…`Q-06` resolved and `AC-9xx` accepted verbatim. |
| `G2` Design Ready | Awaiting `UX001_DESIGN.md` review by Lead Maintainer. |
| `G3` Implementation Ready | Requires `UX001_ALLOWED_PATHS.json` acceptance and `UX001_VALIDATION.md` oracle sign-off. |
| `G4`+ | **NOT REACHED** — no implementation exists. |

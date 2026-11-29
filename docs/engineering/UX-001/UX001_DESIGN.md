# UX-001 Technical Design — Map-First Local Read-Only Viewer

- **Change ID:** `UX-001`
- **Document ID:** `SPEC-DES-UX001`
- **Revision:** `0.1.0 (Design-Only Working Draft)`
- **Risk Tier:** `T2 (Medium)` with T3-grade truthfulness verification
- **Base Commit:** `68d2aea811b554a3a9dff4f9b02fe88394fd4c80`
- **References:** [UX001_CURRENT_UI_AUDIT.md](UX001_CURRENT_UI_AUDIT.md) · [UX001_WIREFRAMES.md](UX001_WIREFRAMES.md) · [UX001_REQUIREMENTS.md](UX001_REQUIREMENTS.md) · [UX001_VALIDATION.md](UX001_VALIDATION.md) · [UX001_ALLOWED_PATHS.json](UX001_ALLOWED_PATHS.json)
- **Status:** `DESIGN ONLY — NO PRODUCTION IMPLEMENTATION AUTHORIZED`

---

## 1. Design Principles (in priority order)

| # | Principle | Consequence |
| :--- | :--- | :--- |
| `DP-1` | **Safety affordances outrank content.** A control that ends a live session must never depend on scroll position, gesture arbitration, or orientation. | Pinned dock (`R1`). |
| `DP-2` | **One owner of truth.** State and source text are produced by `MapViewModel.mapToUiState` and rendered verbatim. | Zero string literals for state in `ui/map`. Enforced by `TEST-UX-507`. |
| `DP-3` | **Additive, never mutating.** New affordances attach as sibling nodes; frozen nodes keep byte-identical text. | `map_stale_indicator`, dock, interaction toggle. |
| `DP-4` | **Compatibility is a design input, not cleanup.** 32 frozen tags and 58 `performScrollTo` chains constrain the structure. | Single scroll ancestor invariant; one authorized test adaptation. |
| `DP-5` | **Degrade by reducing columns, never by shrinking or truncating type.** | Container ladder `WF-R4`. |
| `DP-6` | **Nothing speculative.** No abstraction for one caller, no config surface nobody asked for, no diagnostic logic before `OBS-001`. | Inert OBS slot only. |
| `DP-7` | **Only verified-palette colors.** Every foreground/background pair used is one already present in `ui/theme/Color.kt`; no new color tokens. | Contrast values in `UX001_ACCESSIBILITY_MATRIX.json`. |

---

## 2. Architecture & File-Level Structure

### 2.1 Target composition tree

```mermaid
graph TD
    Scaffold["Scaffold"]
    Scaffold --> TopBar["TopBar (R0)"]
    Scaffold --> Body["Column / BoxWithConstraints"]

    Body --> Dock["SourceStateDock (R1) — pinned"]
    Body --> Content["ContentScroll (R2) — verticalScroll"]
    Body --> ObsSlot["ObsReservedSlot (R5) — pinned, inert"]

    Dock --> DBadge["local_map_source_badge (frozen)"]
    Dock --> DState["local_map_state_label (frozen)"]
    Dock --> DAge["untagged age echo"]
    Dock --> DStop["btn_live_stop (relocated)"]
    Dock --> DWarn["LAN warning line (live-capable only, untagged)"]

    Content --> MapRegion["MapRegion (R3)"]
    Content --> Controls["ControlStack (R4)"]
    Content --> Unsupported["UnsupportedDisclosure (R6)"]

    MapRegion --> Viewport["map_viewport_label (frozen)"]
    MapRegion --> Canvas["map_canvas / map_empty_placeholder (frozen)"]
    MapRegion --> Stale["map_stale_indicator (new, conditional)"]
    MapRegion --> Interact["btn_map_interact_toggle (new)"]
    MapRegion --> MapBtns["btn_map_zoom_in / zoom_out / pan_right / reset_view (frozen)"]

    Controls --> LiveCard["R4a LiveTargetCard"]
    Controls --> ReplayCard["R4b ReplayCard"]
    Controls --> StatusCard["R4c StatusDetailCard"]

    LiveCard --> Warn["local_live_security_warning (frozen)"]
    LiveCard --> Disc["local_live_isolation_disclosure (frozen)"]
    LiveCard --> Input["input_live_target_ip (frozen)"]
    LiveCard --> Check["checkbox_live_confirm (frozen)"]
    LiveCard --> Connect["btn_live_connect / btn_live_reconnect (frozen)"]

    StatusCard --> Acc["local_map_acceptance_status"]
    StatusCard --> Age["local_map_age_label"]
    StatusCard --> Counters["local_map_counters_label"]
    StatusCard --> A11y["local_map_a11y_summary"]
```

### 2.2 Files touched (exact — mirrors `UX001_ALLOWED_PATHS.json`)

| File | Change | Risk note |
| :--- | :--- | :--- |
| `app/src/main/java/com/weback/robot/ui/map/MapScreen.kt` | Restructure into `R0/R1/R2/R5`; extract `SourceStateDock`, `MapRegion`, `StatusDetailCard`, `LiveTargetCard`, `ReplayControlsCard`, `UnsupportedDisclosure`, `ObsReservedSlot` as **private** composables in the same file | No public API change |
| `app/src/main/java/com/weback/robot/ui/map/MapCanvas.kt` | Adaptive height; interaction gate; `map_stale_indicator`; 2×2/n×1 control grid; keep `toArgbPixels`/`toGrayscaleImageBitmap` unchanged | Bitmap caching keyed by `frameGeneration` untouched |
| `app/src/main/res/values/strings.xml` | Add new strings for dock/unsupported/obs/indicator/interaction | **Existing strings unmodified**; `Stop Live` is currently a hard-coded literal in `MapScreen.kt:412` and must be promoted to a resource because the dock relocates it (see §7.1 note) |
| `app/src/test/java/com/weback/robot/ui/map/Ux001LayoutTest.kt` | New presentation tests | Shared source set ⇒ runs in `debug`, `pilot`, `local` |
| `app/src/test/java/com/weback/robot/ui/map/Ux001AccessibilityTest.kt` | New semantics tests | Same |
| `app/src/test/java/com/weback/robot/ui/map/Ux001TruthfulnessTest.kt` | New state-matrix tests | Same |
| `app/src/testLocal/java/com/weback/robot/app/local/LocalLifecycleTeardownTest.kt` | **Line 493 only**: replace `performScrollTo()` with `assertIsDisplayed().assertIsEnabled()` | The single authorized adaptation; net `+2` assertions |

**Explicitly NOT touched:** any file under `app/src/main/java/com/weback/robot/app/`, `domain/`, `protocol/`, `security/`, `core/`; `MapViewModel.kt`; `MainActivity.kt`; `app/build.gradle.kts`; `gradle/`; `policies/`; `verification/`; `.github/`; any manifest; any `AndroidManifest.xml`; `LocalLanTrustPolicy`; `ReceiveOnlyTcpSource`.

### 2.3 Why `MapViewModel.kt` is not modified

`LocalMapUiState` already exposes everything the redesign needs: `sourceBadgeLabel`, `connectionStateLabel`, `replayState`, `mapAgeMs`, `currentSnapshot`, and the six `can*` flags. `REQ-UX-6` demands verbatim rendering, so any ViewModel edit would *increase* risk without adding capability. The two gaps identified in the audit (`UX-AUD-07`) are explicitly delegated (`NG-04`).

### 2.4 Toolchain constraint

Compose BOM `2024.10.01`, Material 3 `1.3.1` (`specs/tech-stack.md` §3.1). Consequences:

| Need | Available API | Forbidden |
| :--- | :--- | :--- |
| Window size class | `BoxWithConstraints` (`maxWidth`/`maxHeight` in dp) + `LocalConfiguration` for orientation | `material3-adaptive` (`WindowSizeClass` artifact not on classpath; adding it is `NG-09`-adjacent dependency churn and unnecessary) |
| Flow row of buttons | Custom measurement loop (§7.2) | `FlowRow` (`androidx.compose.foundation.layout.FlowRow` is `@ExperimentalLayoutApi` in this BOM; avoiding experimental APIs keeps lint clean) |
| Live region semantics | `Modifier.semantics { liveRegion = LiveRegionMode.Polite }` | `androidx.compose.ui.semantics.liveRegion` is available and stable for our use |

---

## 3. Scroll Architecture (`R2`) and the Compatibility Invariant

### 3.1 Structure

```text
BoxWithConstraints (root body)
├── Column (fillMaxSize)
    ├── SourceStateDock                ← pinned, no scroll
    ├── Box(Modifier.weight(1f))       ← the ONLY scroll host in portrait
    │    └── Column(verticalScroll)
    │         ├── MapRegion
    │         ├── LiveTargetCard
    │         ├── ReplayControlsCard
    │         ├── StatusDetailCard
    │         └── UnsupportedDisclosure
    └── ObsReservedSlot                ← pinned, inert
```

`Modifier.weight(1f)` on the scroll box is what makes the dock and the OBS slot genuinely pinned: the scroll host is *bounded* by them instead of the whole column being unbounded.

### 3.2 Compatibility proof for `performScrollTo()`

`performScrollTo()` requires an ancestor with `ScrollBy`/`ScrollToIndex`/`ScrollAxisRange` semantics. In the structure above, every frozen node except `btn_live_stop` lives inside the single `verticalScroll` column, so all 58 chains resolve.

Landscape has two scroll hosts (left pane, right rail) but each frozen node still has exactly one scrollable ancestor — the invariant is "exactly one", not "the same one".

**`btn_live_stop` is the sole exception.** It moves into the pinned dock, losing its scrollable ancestor. `UX001_WIREFRAMES.md` §5.3 documents the one-line adaptation and its no-weakening proof.

### 3.3 Nesting decision (rejected alternative)

**Rejected:** `LazyColumn`. Reasons: (a) it changes semantics for `performScrollTo` to `ScrollToIndex` and can make exact-node scrolling flaky when items are conditionally composed; (b) it would unmount `R4a` children when off-screen, breaking `assertIsDisplayed()` for the two frozen disclosure nodes; (c) it buys nothing — the content is at most six composables, not a large data set. `DP-6` (nothing speculative) forbids it.

**Rejected:** `NestedScrollConnection` to arbitrate map-vs-page. Reasons: (a) it requires a `nestedScroll` modifier on the parent and cooperative pre/post-consumption from the child; (b) `detectTransformGestures` does not participate in nested scroll at all, so a connection alone cannot resolve the conflict; (c) the mechanism is unverified (`UX-AUD-11`). `DP-4` favours explicit operator intent over an inferred arbitration heuristic, and honest uncertainty over a plausible-looking fix.

---

## 4. Gesture Separation (`REQ-UX-4`)

### 4.1 Model

```text
MapInteractionMode = Idle | Active        (UI-local state, rememberSaveable)
```

| Mode | Raster pointer input | Page scroll |
| :--- | :--- | :--- |
| `Idle` (default) | **Not installed.** No `pointerInput` gesture modifier on the canvas. | Receives the gesture normally. |
| `Active` | `detectTransformGestures` installed; consumes pan/zoom. | Cannot receive gestures that begin inside the raster. |

Entry to `Active` is an explicit press on `〔btn_map_interact_toggle〕`. Exit is another press, or navigating away.

### 4.2 Why "not installed" rather than "installed but not consuming"

Installing a `pointerInput` block that declines gestures still participates in hit-testing and slop resolution; the observable behaviour would depend on Compose's dispatch ordering — exactly the mechanism `UX-AUD-11` says is unverified. Conditionally *not installing* the modifier makes `AC-904.1` a structural certainty rather than an empirical hope: with no pointer consumer in the raster, the parent scroll is the only candidate.

### 4.3 Interaction with the four buttons

The zoom/pan/reset `OutlinedButton`s are **outside** the raster surface (siblings in `MapRegion`). They are never gated by `MapInteractionMode` (`AC-904.6`), so the accessibility path to zooming never depends on discovering a gesture.

### 4.4 Affordance honesty

`btn_map_interact_toggle` states its mode through `stateDescription` (`"Off — map gestures move the page"` / `"On — map gestures pan and zoom the map"`). The label text itself is the constant `Interact with map`; the *state* is announced, not baked into a changing label, so the accessible name stays stable.

`AC-904.5` (mode changes no repository state) is satisfied structurally: `MapInteractionMode` is a `rememberSaveable` boolean in the composable, and `MapCanvas` receives it as a parameter. There is no code path from it to `MapViewModel`.

---

## 5. Truthfulness Architecture (`REQ-UX-6`, `REQ-UX-7`)

### 5.1 Single-owner rule

```text
LocalMapRepository.state ──► MapViewModel.mapToUiState() ──► LocalMapUiState
                                                              │
                                    ┌─────────────────────────┴──────────────────┐
                                    ▼                                            ▼
                        SourceStateDock (R1)                        StatusDetailCard (R4c)
                  sourceBadgeLabel, connectionStateLabel            acceptance, age, counters
                  (verbatim, no transformation)                     (verbatim, frozen tags)
```

No composable may:
- concatenate anything onto `connectionStateLabel` or `sourceBadgeLabel`;
- map `connectionState` to a locally-defined string;
- infer liveness from `currentSnapshot != null` (a retained raster exists in `STALE`/`DISCONNECTED`/`ERROR` too).

Enforcement: `TEST-UX-507` performs a structural scan of `ui/map/MapScreen.kt` and `ui/map/MapCanvas.kt` for the literal tokens `"STREAMING`, `"IDLE"`, `"STALE"`, `"DISCONNECTED`, `"ERROR`, `"CONNECTING`, `"WAITING FOR`, `LIVE"` inside string literals, and fails on any match.

### 5.2 Dock ↔ detail consistency

The dock and `StatusDetailCard` are two *renderings* of one `LocalMapUiState`. `TEST-UX-507` asserts `text(dockStateLabel) == text(local_map_state_label)` for all seven connection states × two source kinds. If they ever diverge, one of them is lying.

### 5.3 Staleness affordance (additive)

| Channel | Implementation |
| :--- | :--- |
| Textual | `〔map_stale_indicator〕` reads `STALE — last received frame retained` (new string resource) |
| Shape/pattern | A diagonal hatch drawn in the `Canvas` draw scope over the retained raster, using `onSurfaceVariant` at low alpha |
| Semantic | `map_stale_indicator` carries `contentDescription` equal to its text, so it is discoverable without sight |

`map_viewport_label` is untouched (`WF-R1`, `AC-906.5`), because exact-match assertions at `LocalReplayViewerTest.kt:107/110/113/116` and `LocalMapTruthfulnessUiTest.kt:225` compare it verbatim.

### 5.4 Replay identity

The dock's informational line switches by `supportsLiveLan`, not by state:

| Variant | Dock line |
| :--- | :--- |
| `local` (`supportsLiveLan = true`) | `⚠ unauthenticated • unencrypted • receive-only` |
| `debug` / `pilot` (`supportsLiveLan = false`) | `ⓘ No network socket is open during replay` |

The `SYNTHETIC REPLAY` badge and `NOT LIVE` phrasing come from `connectionStateLabel`, so `AC-907.2` follows from `DP-2` rather than from new logic.

---

## 6. Layout Mathematics

All values below are **formulae**, not measurements. `TEST-UX-501` records the derived numbers; the device/screenshot gate confirms them.

### 6.1 Available-height budget (portrait)

```text
H_window      = window height in dp (780 for the reference device)
H_topbar      = 64
H_dock(f)     = 64 when f < 2.0, 96 when f = 1.3, 184 when f = 2.0   (declared ladder)
H_obs         = 48 (portrait) | 40 (landscape) | 24 (pressure)
H_scrollable  = H_window − H_topbar − H_dock − H_obs
H_map         = clamp(0.45 × H_scrollable, H_floor, 0.55 × H_scrollable)
H_floor       = 240 (portrait) | 180 (landscape)
```

Reference device (`780 dp`, `f = 1.0`): `H_scrollable = 780 − 64 − 64 − 48 = 604`; `0.45 × 604 = 272`; `0.55 × 604 = 332`; ⇒ `H_map = 272 dp`.

That is `45.0 %` of the scrollable area and `34.9 %` of the window, so it satisfies `AC-901.1 (rev. 0.2.0)`'s triple bound (`>= 240 dp`, `>= 45 %` of scrollable, `>= 30 %` of window).

**Revision note.** Revision 0.1.0 of `UX001_REQUIREMENTS.md` demanded `>= 45 %` of the **window**, which is unreachable while `R0` (`64 dp`), `R1` (`64 dp`) and `R5` (`48 dp`) are pinned: pinned chrome alone is `176 dp`, i.e. `22.6 %` of the window, and the remaining content needs room for the live card, replay card, status detail and the unsupported disclosure. The bound was corrected to a triple constraint rather than the design being contorted to satisfy a mis-specified number. The corrected bound still rejects the base layout, where the raster sits **below** two cards and is `240 dp` of `604 dp` (`39.7 %`) and `30.8 %` of the window — passing only because of the `30 %` floor, while failing the ordering and dominance tests (`AC-901.3`, `AC-902.x`).

### 6.2 Landscape

```text
H_window = 360; H_topbar = 56; H_dock' = 88 (inside left pane)
H_left_pane_content = 360 − 56 − 88 = 216
H_map = max(180, 216 − H_controls(≈56)) = max(180, 160) = 180 dp
```

`180 dp` is the declared floor (`WF-R9`); it is *equal to* the floor here, so landscape is floor-bound, which is the honest expectation at `360 dp` height.

### 6.3 Width budget for label fitting

```text
W_content(portrait)  = W_window − 2 × 16 (outer) − 2 × 12 (card) = W_window − 56
W_content(360)       = 304 dp
W_content(320)       = 264 dp
W_content(landscape) = 0.615 × W_window − 56   (weight 1.6 / (1.6 + 1.0))

W_button(χ) = (W_content − (χ − 1) × 8) / χ − 2 × 24 (Material 3 content padding)
  χ=3, W=304 → (304 − 16)/3 − 48 = 96 − 48 = 48 dp of text
  χ=2, W=304 → (304 −  8)/2 − 48 = 148 − 48 = 100 dp
  χ=4, W=272 → (272 − 24)/4 − 48 = 62 − 48 = 14 dp  ← unusable
```

`48 dp` of text width at `14 sp` holds roughly eight average glyphs, which is why `Connect Live` (12 characters) wrapped in `R3-FIND-03`. `DP-5` therefore requires measurement, not these estimates.

---

## 7. Component Contracts

### 7.1 `SourceStateDock`

```kotlin
@Composable
private fun SourceStateDock(
    sourceBadgeLabel: String,        // verbatim
    stateLabel: String,              // verbatim, liveRegion
    mapAgeMs: Long?,                 // null in non-live? no — always echo when snapshot != null
    showLiveControls: Boolean,       // = uiState.supportsLiveLan
    stopEnabled: Boolean,            // = uiState.canStopLive
    onStopLive: () -> Unit,
    stopLabel: String,               // stringResource(R.string.action_live_stop)
    warningText: String              // stringResource(R.string.local_live_dock_warning_short)
)
```

Rules:
- Badge and state label are rendered with `maxLines = 3`, `softWrap = true`, **no** ellipsis.
- `stateLabel` node carries `Modifier.semantics { liveRegion = LiveRegionMode.Polite }`.
- `showLiveControls == false` ⇒ no `btn_live_stop` node, and `warningText` is the replay-informational variant.
- `stopEnabled == false` still renders the button, disabled (`AC-903.4`).
- The dock never reads `LocalMapUiState` directly — it receives values. This keeps it a pure presentational unit and makes the truthfulness test able to render it with adversarial inputs.

> **String-resource note.** `Stop Live` and `Connect Live`/`Reconnect` are currently hard-coded literals in `MapScreen.kt` (`387-414`), unlike every other map-string. Because `UX-T4` *relocates* `Stop Live` to a second call site, it MUST be promoted to `R.string.action_live_stop` with the **exact** value `Stop Live`. That is an additive resource whose value equals the existing literal, so `AC-902.3`'s `assertTextEquals` remains satisfied and no existing string changes. The same applies to `Connect Live` (`R.string.action_live_connect`) and `Reconnect` (`R.string.action_live_reconnect`).

### 7.2 `FitRow` — the never-wrap primitive (`UX-T3`)

```kotlin
@Composable
private fun FitRow(
    minItemWidth: Dp,          // measured, not guessed
    spacing: Dp = 8.dp,
    content: @Composable (columns: Int) -> Unit
)
```

Implementation sketch (specification, not code to be pasted):

1. `BoxWithConstraints` to obtain `W_available`.
2. Compute the largest `χ ∈ 1..N` with `χ × minItemWidth + (χ − 1) × spacing <= W_available`.
3. Emit `ceil(N / χ)` rows of `χ` items.
4. Each item gets `Modifier.widthIn(min = minItemWidth).weight(1f)` **within its row**.

`minItemWidth` is supplied by each call site from a measured string width:

```kotlin
val minW = remember(labels, fontScale) {
    labels.maxOf { label ->
        textMeasurer.measure(label, style).size.width.toDp() + 2 * horizontalContentPadding
    }
}
```

using `rememberTextMeasurer()` (available in Compose UI `1.7.x` via the BOM). **Forbidden** in the implementation: any literal such as `96.dp` used as a stand-in for measurement; `Modifier.weight(1f)` outside `FitRow` for a text button.

### 7.3 `MapRegion`

```kotlin
@Composable
private fun MapRegion(
    viewportLabel: String,        // from MapCanvas (unchanged formatting)
    snapshot: RasterSnapshot?,
    mapHeight: Dp,                // computed per §6.1
    interactionActive: Boolean,
    onInteractionToggled: () -> Unit,
    isStale: Boolean,             // = connectionState in {STALE, DISCONNECTED, ERROR}
    onZoomIn/onZoomOut/onPanRight/onReset: () -> Unit,
    onBitmapCreatedForGeneration: ((Long) -> Unit)? = null
)
```

- `isStale` drives only the additive `map_stale_indicator` and the hatch; it never alters `viewportLabel`.
- `mapHeight` is passed in, so `MapCanvas` has **no** internal height constant. This is the mechanism behind `AC-901.1`/`AC-901.2` and keeps the layout math in one place.
- The raster `Surface` uses `height(mapHeight)` instead of `height(240.dp)`.

### 7.4 `ObsReservedSlot`

```kotlin
@Composable
private fun ObsReservedSlot(height: Dp, label: String)
```

- `OutlinedButton(onClick = {}, enabled = false)`.
- No parameters referencing repository, flows, or diagnostics.
- `Modifier.semantics { stateDescription = notAvailable }`.

### 7.5 `StatusDetailCard`

Preserves the four frozen tags **and their relative order** (`acceptance`, `age`, `counters`, `a11y summary`). The a11y summary change is limited to `AC-909.2`: the node keeps its text and gains a *distinct* `contentDescription`. Concretely, the visible text remains `uiState.accessibilitySummary` and the description becomes a differently-worded sentence carrying the same facts plus a `LIVE`/`NOT LIVE` cue — asserted not-equal in `TEST-UX-508`.

> **Why not remove the duplicated description?** The existing test `LocalMapTruthfulnessUiTest` reads `SemanticsProperties.ContentDescription` on that exact tag and asserts it contains the state token. Removing the description would break the suite; making it merely *distinct from the visible text* satisfies `AC-909.2` without weakening anything.

---

## 8. State Machine Impact

**None.** UX-001 introduces no repository state, no transition, and no deadline. The only new *UI* state is `MapInteractionMode`, which is inert with respect to the FSM (`AC-904.5`).

Mapping of the existing canonical FSM (`LOC-001` `design.md` §3.1) onto the new presentation:

| Canonical state | Dock badge | Dock state text | Stop | Map treatment |
| :--- | :--- | :--- | :--- | :--- |
| `Idle` | source badge | `IDLE` | disabled | placeholder |
| `Connecting` | source badge | `CONNECTING` | **enabled** | placeholder |
| `WaitingForMap` | source badge | `WAITING FOR FIRST MAP` | **enabled** | placeholder |
| `Streaming` | source badge | `STREAMING (LIVE)` / replay variants | **enabled** | normal |
| `Stale` | source badge | `STALE` | **enabled** | hatch + indicator |
| `Disconnected(*)` | source badge | `DISCONNECTED…` | disabled | hatch + indicator |
| `Error(*)` | source badge | `ERROR…` | disabled | hatch + indicator |

---

## 9. Error & Failure Handling

| Situation | Behaviour | Why |
| :--- | :--- | :--- |
| `currentSnapshot == null` but `connectionState == STREAMING` | Render placeholder at the **same** height (`AC-901.4`) — this is a real, transient repository state (first map not yet decoded into a snapshot) and must not be treated as an error | Truthfulness: absence of a raster is not an error |
| Bitmap decode throws | Not handled in the UI. `MapCanvas` already calls `Bitmap.createBitmap` on a validated `RasterSnapshot` bounded to `<= 1024×1024`; the decoder rejects invalid dimensions upstream (`AC-503.1`). Adding a try/catch here would be error handling for an impossible scenario (`CLAUDE.md` §2) | `DP-6` |
| Text measurement returns 0 (empty label) | `FitRow` treats `minItemWidth = 0` as "use all columns"; a zero-width label cannot wrap, so no protection is needed | `DP-6` |
| Window narrower than `280 dp` | Not a supported target; no special case. Documented as unsupported rather than defended against speculatively | `DP-6` |
| Font scale `> 2.0` | Supported by the same ladder; `χ = 1` is the terminal case and remains correct | `DP-5` |

No silent fallback exists anywhere: a state the UI cannot render truthfully must render the placeholder, never a fabricated raster, and never a positive `LIVE` claim.

---

## 10. Accessibility Design

Full machine-readable matrix: [UX001_ACCESSIBILITY_MATRIX.json](UX001_ACCESSIBILITY_MATRIX.json).

### 10.1 Live region policy

| Node | `liveRegion` | Rationale |
| :--- | :--- | :--- |
| Dock state label (`local_map_state_label`) | `Polite` | The one thing an operator must hear when it changes |
| `map_stale_indicator` | `None` | Redundant with the state label; announcing both would double-speak |
| `local_map_age_label` | `None` | Changes continuously; announcing it would be noise |
| `map_viewport_label` | `None` | User-initiated only |

**Rule:** at most **one** live region exists on the screen. Two would produce overlapping announcements and is the specific failure mode `AC-909.1` guards against.

### 10.2 Heading semantics

Card titles (`R4a`, `R4b`, `R4c`, `R6`) get `Modifier.semantics { heading() }`. The dock does **not** — it is not a section start; it is the persistent status bar.

### 10.3 Contrast

All pairs were computed from `ui/theme/Color.kt` using the WCAG 2.1 relative-luminance formula. Minimum observed: `5.01:1` (light `error` on `surfaceVariant`) and `5.51:1` (dark equivalents) — both pass AA for normal text. Because the theme may be overridden by dynamic colour on API 31+, values are recorded as **baseline-verified, dynamic-unverified** and the matrix marks them accordingly.

**No new colour is introduced**, so no new contrast risk is created (`DP-7`).

### 10.4 Touch targets

Every interactive node gets `Modifier.heightIn(min = 48.dp)` and `widthIn(min = 48.dp)` where its natural size could be smaller. At `<= 320 dp` the four map controls stack (`WF-R5`), which is a *consequence* of the touch-floor rule, not a separate aesthetic choice.

### 10.5 Reduced motion

The only animation UX-001 may introduce is the optional `R4a` collapse, implemented with `animateContentSize()`, which honours the system animator-duration scale and reduces to an instant transition when animations are disabled. Any other animation is out of scope.

---

## 11. Testability Design Decisions

| Decision | Enables |
| :--- | :--- |
| Dock takes scalar parameters, not `LocalMapUiState` | Truthfulness tests can feed adversarial label/flag combinations without constructing a repository |
| `mapHeight` injected into `MapRegion` | `AC-901.1`/`901.2` assert the *computed* contract without needing real window metrics in Robolectric |
| `FitRow` exposes the resolved column count via a test tag (`〔fit_row_columns_N〕`) | `AC-902.1` can assert column count directly instead of inferring it from button heights alone |
| Stale indicator is a sibling node | `WF-R1` is assertable; the "did you mutate the viewport label" regression is detectable |
| OBS slot is passed only a height and a label | Inertness is provable by construction |

### 11.1 Robolectric constraint (honest limitation)

Robolectric renders Compose with a synthetic configuration. Window size and font scale are set via `@Config(qualifiers = "w360dp-h780dp-xhdpi")` and by overriding `Configuration.fontScale`. **Actual glyph metrics may differ from a device.** Therefore:

- `AC-902.1` (button height bound) is a **shape** assertion and is reliable under Robolectric.
- `AC-902.3` (exact label text) is reliable (text is data, not rendering).
- True visual confirmation of "no mid-word wrap" is delegated to the **screenshot gate** `TEST-UX-501`, which is `NOT_RUN` in CI and requires an authorized visual review — it must never be reported as a passing automated check.

This split is recorded in `UX001_VALIDATION.md` §4 so no reader mistakes a green Robolectric run for a visual guarantee.

---

## 12. Traceability

| Design element | Requirements | Tasks | Oracles |
| :--- | :--- | :--- | :--- |
| `§3` scroll architecture | `REQ-UX-1`, `-3`, `-11` | `UX-T2`, `UX-T4` | `TEST-UX-501`, `TEST-UX-503`, `TEST-UX-511` |
| `§4` gesture separation | `REQ-UX-4` | `UX-T5` | `TEST-UX-505` |
| `§5` truthfulness | `REQ-UX-6`, `-7` | `UX-T7` | `TEST-UX-507`, `TEST-UX-509` |
| `§6` layout math | `REQ-UX-1`, `-2`, `-8` | `UX-T2`, `UX-T3`, `UX-T6` | `TEST-UX-501`, `TEST-UX-502`, `TEST-UX-506` |
| `§7.2` `FitRow` | `REQ-UX-2` | `UX-T3` | `TEST-UX-502`, `TEST-UX-504` |
| `§7.4` OBS slot | `REQ-UX-10` | `UX-T11` | `TEST-UX-508` |
| `§10` accessibility | `REQ-UX-9` | `UX-T9`, `UX-T10` | `TEST-UX-504`, `TEST-UX-508` |
| `§11` testability | `REQ-UX-11` | `UX-T12` | `TEST-UX-511` |

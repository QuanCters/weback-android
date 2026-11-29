# UX-001 Wireframes — Map-First Local Read-Only Viewer

- **Change ID:** `UX-001`
- **Document ID:** `UX001-WF-01`
- **Revision:** `0.2.0 (Design-Only Working Draft — dock scope corrected)`
- **Risk Tier:** `T2 (Medium)`
- **Base Commit:** `68d2aea811b554a3a9dff4f9b02fe88394fd4c80`
- **Companion documents:** [UX001_CURRENT_UI_AUDIT.md](UX001_CURRENT_UI_AUDIT.md) · [UX001_REQUIREMENTS.md](UX001_REQUIREMENTS.md) · [UX001_DESIGN.md](UX001_DESIGN.md) · [UX001_ACCESSIBILITY_MATRIX.json](UX001_ACCESSIBILITY_MATRIX.json)
- **Status:** `DESIGN ONLY — NO PRODUCTION IMPLEMENTATION AUTHORIZED`

---

## 0. Reading Rules (bind these before interpreting any diagram)

1. **ASCII diagrams are structural, not pixel-accurate.** Heights marked `H(...)` are *formulae*, evaluated in `UX001_DESIGN.md` §6. Numbers in `[brackets]` are CSS-like anchors used by `UX001_VALIDATION.md`, not measurements.
2. **All rasters shown are synthetic.** Authoring fixture `app/src/main/assets/synthetic_fixtures/valid_mixed.bin` contains four map frames (`2×2`, `3×1`, `2×1`, `1×1`). The `104×84` shape used to illustrate live streaming is a **declared-synthetic** grayscale buffer matching only the *dimensions* recorded in `L05_R2`; no household pixels, no captured floor plan, and no real LAN address appear in this document.
3. **Forbidden content is drawn as `░▒▓` block-glyphs, never as plausible imagery.** Battery, pose, heading, metric distance, semantic occupancy class, trajectory, cleaning progress, and room/zone labels are `UNSPECIFIED` and MUST NOT be rendered.
4. Every wireframe is followed by a **State Matrix** naming the exact `LocalMapUiState` values that produce it. If a rendering cannot be derived from those fields, it is untruthful by construction.
5. `◀tag▶` denotes a **frozen** `testTag` asserted by an existing test at base. `〔tag〕` denotes a **new or unasserted** tag UX-001 may introduce or relocate. See `UX001_CURRENT_UI_AUDIT.md` §2.3 for the computed inventory (32 asserted / 6 unasserted).

---

## 1. Region Grammar

The screen decomposes into **six** regions. Only `R2` (and its landscape equivalents) scrolls. `R0`, `R1`, `R5` are pinned.

| Region | Name | Scrolls? | Visibility rule | Contents |
| :--- | :--- | :--- | :--- | :--- |
| `R0` | `TopBar` | No | Always | Title + `◀btn_back_to_simulator▶` |
| `R1` | `SourceStateDock` | No | **Always, in every variant** | `◀local_map_source_badge▶`, `◀local_map_state_label▶`, untagged age echo, `〔btn_live_stop〕` (live-capable only), LAN warning line (live-capable only) |
| `R2` | `ContentScroll` | **Yes** | Always | Hosts `R3`–`R6` |
| `R3` | `MapRegion` | inherits `R2` | Always | `◀map_viewport_label▶`, `◀map_canvas▶` / `◀map_empty_placeholder▶`, four map controls, `〔btn_map_interact_toggle〕` |
| `R4` | `ControlStack` | inherits `R2` | Always; cards collapsible but never removed | `R4a` live target, `R4b` replay, `R4c` status detail |
| `R5` | `ObsReservedSlot` | No | Always | Inert OBS-001 placeholder (§8) |
| `R6` | `UnsupportedDisclosure` | inherits `R2` | Always | Four `UNSUPPORTED` rows + five disabled controls |

### 1.1 Binding Invariants

**WF-INV-0 — Variant parity (non-negotiable).** `R1` exists in `debug`, `pilot` and `local`. Its badge and state label are **unconditional**. Only `〔btn_live_stop〕` and the LAN warning line are gated on `supportsLiveLan`.

> **Why.** `LocalMapTruthfulnessUiTest` and `LocalReplayViewerTest` live in the shared `app/src/test/` source set, which runs under `testDebugUnitTest`, `testPilotUnitTest` **and** `testLocalUnitTest` (`specs/changes/LOC-001/design.md` §1.1). They assert `local_map_state_label` and `local_map_source_badge` unconditionally. A dock gated on `supportsLiveLan` would remove those nodes from `debug`, where `LOCAL_LAN_CAPABLE` is `false` (`app/build.gradle.kts`, `defaultConfig`), failing two existing suites.

**WF-INV-1 — Single scroll ancestor.** Every `◀tag▶` node except `btn_live_stop` has exactly one scrollable ancestor in every supported configuration, preserving all 58 existing `performScrollTo()` chains (§5.3 documents the sole exception).

**WF-INV-2 — Tag uniqueness.** No `testTag` appears twice in one composition. Where a value is useful twice (map age), only **one** node carries the tag; the other renders untagged text.

**WF-INV-3 — No derived truth.** `R1` renders `uiState.connectionStateLabel` and `uiState.sourceBadgeLabel` **verbatim**. No string is composed, re-cased, or shortened in the UI layer (`UX001_DESIGN.md` §5).

**WF-INV-4 — No text mutation of frozen nodes.** A frozen node's text may not gain prefixes, suffixes, or annotations, because `assertTextContains(x)` defaults to `substring = false` (exact match). Additive state affordances must be **separate sibling nodes**.

---

## 2. Portrait — Default Font (`360 × 780 dp`, `1.0×`)

### 2.1 `IDLE` (local variant, no session) — entry state

```text
┌───────────────────────────────────────────────────────┐ R0  TopBar (56–64 dp)
│ Local Read-Only Map Viewer       ◀btn_back_to_simulator▶│
├───────────────────────────────────────────────────────┤ R1  SourceStateDock (~64 dp, pinned)
│ ◀local_map_source_badge▶ LOCAL READ-ONLY              │
│ ◀local_map_state_label▶ IDLE            〔btn_live_stop〕│  ← disabled
│ ⚠ unauthenticated • unencrypted • receive-only        │  (live-capable only)
├───────────────────────────────────────────────────────┤
│  ┌── R3 MapRegion ──────────────────────────────────┐  │ R2 ContentScroll ▲
│  │ ◀map_viewport_label▶ Zoom: 1.0x | Pan: (0, 0)    │  │                  │
│  │ ┌─────────────────────────────────────────────┐ │  │                  │
│  │ │  ┌───────────────────────────────────────┐  │ │  │  H(map) ≥ 240 dp │
│  │ │  │    No map frame rendered              │  │ │  │  ≤ 55 % of       │
│  │ │  │      ◀map_empty_placeholder▶          │  │ │  │  (win − R0 − R1  │
│  │ │  └───────────────────────────────────────┘  │ │  │   − R5)          │
│  │ └─────────────────────────────────────────────┘ │  │                  │
│  │ 〔btn_map_zoom_in〕〔btn_map_zoom_out〕            │  │                  │
│  │ 〔btn_map_pan_right〕〔btn_map_reset_view〕        │  │                  │
│  │ 〔btn_map_interact_toggle〕 Interact with map     │  │                  │
│  └─────────────────────────────────────────────────┘  │                  │
│  ┌── R4a LiveTargetCard (EXPANDED when not active) ┐  │  ▼ scroll 1/3
│  │ Local LAN Read-Only HOSLAM Stream (Port 9999)   │  │                  │
│  │ ⚠ "…unauthenticated and unencrypted on your      │  │                  │
│  │    local LAN. This client is strictly            │  │                  │
│  │    receive-only (0 outbound command bytes)."     │  │                  │
│  │ ⓘ "…application-level controls, not kernel       │  │                  │
│  │    network isolation."                           │  │                  │
│  │              ◀local_live_security_warning▶        │  │                  │
│  │              ◀local_live_isolation_disclosure▶    │  │                  │
│  │ [ Canonical RFC1918 IPv4 (Port 9999) ]           │  │                  │
│  │              ◀input_live_target_ip▶               │  │                  │
│  │ ☐ Confirm manual RFC1918 read-only observation   │  │                  │
│  │              ◀checkbox_live_confirm▶              │  │                  │
│  │ 〔btn_live_connect〕〔btn_live_reconnect〕          │  │                  │
│  └─────────────────────────────────────────────────┘  │                  │
│  ┌── R4b ReplayCard ───────────────────────────────┐  │                  │
│  │ Synthetic Fixture Replay Controls               │  │                  │
│  │ 〔btn_replay_play〕〔btn_replay_pause〕             │  │                  │
│  │ 〔btn_replay_restart〕                            │  │                  │
│  └─────────────────────────────────────────────────┘  │                  │
│  ┌── R4c StatusDetailCard ─────────────────────────┐  │                  │
│  │ ◀local_map_acceptance_status▶ Awaiting first …   │  │                  │
│  │ ◀local_map_age_label▶ Map Age: 0 ms (0s)        │  │                  │
│  │ ◀local_map_counters_label▶ Maps: 0 | Aux: 0 |   │  │                  │
│  │                 Trajectory (opaque counts only)  │  │                  │
│  │ ◀local_map_a11y_summary▶                         │  │                  │
│  └─────────────────────────────────────────────────┘  │                  │
│  ┌── R6 UnsupportedDisclosure ─────────────────────┐  │                  │
│  │ Unsupported Capabilities (Explicitly Disabled)  │  │                  │
│  │ ◀unsupported_telemetry_row▶ … — UNSUPPORTED      │  │                  │
│  │ ◀unsupported_overlay_row▶   … — UNSUPPORTED      │  │                  │
│  │ ◀unsupported_rooms_row▶     … — UNSUPPORTED      │  │                  │
│  │ ◀unsupported_firmware_row▶  … — UNSUPPORTED      │  │                  │
│  │ [Clean—UNSUPPORTED][Robot Pause—UNSUPPORTED]    │  │  (all disabled)  │
│  │ [Robot Resume…][Dock…][Locate…]                 │  │                  │
│  └─────────────────────────────────────────────────┘  │                  │
├───────────────────────────────────────────────────────┤ R5  ObsReservedSlot (48 dp)
│ Diagnostics — PLANNED (OBS-001)           [disabled]  │
└───────────────────────────────────────────────────────┘
```

| Field | Value in 2.1 |
| :--- | :--- |
| `sourceKind` / `sourceBadgeLabel` | `LIVE_LAN_READ_ONLY` / `LOCAL READ-ONLY` |
| `connectionState` / `connectionStateLabel` | `IDLE` / `IDLE` |
| `currentSnapshot` | `null` ⇒ `map_empty_placeholder` mounted, `map_canvas` **absent** |
| `canConnectLive` / `canReconnectLive` / `canStopLive` | `false` / `false` / `false` |
| `canPlayOrResume` / `canPauseReplay` / `canRestartReplay` | `false` / `false` / `false` (live source) |

---

### 2.2 `STREAMING (LIVE)` — safety-critical state

```text
┌───────────────────────────────────────────────────────┐ R0
│ Local Read-Only Map Viewer       ◀btn_back_to_simulator▶│
├───────────────────────────────────────────────────────┤ R1  SourceStateDock (~72 dp)
│ ◀local_map_source_badge▶ LOCAL READ-ONLY    age 12 ms │  ← untagged echo
│ ◀local_map_state_label▶ STREAMING (LIVE)  〔btn_live_stop〕│  ← ENABLED
│ ⚠ unauthenticated • unencrypted • receive-only        │
├───────────────────────────────────────────────────────┤
│  ┌── R3 MapRegion ──────────────────────────────────┐  │ R2 ▲
│  │ ◀map_viewport_label▶ Zoom: 1.0x | Pan: (0, 0)    │  │    │
│  │ ┌─────────────────────────────────────────────┐ │  │    │
│  │ │ ░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░ │ │  │    │
│  │ │ ░░ ████ ██ ░░░ ██████ ░░ ███ ░░░░░░░░░░░░░ │ │  │    │ H(map)
│  │ │ ░░ ██ ░░ ██ ░░ ██ ░░ ██ ░░ ██ ░░░░░░░░░░░ │ │  │    │ dominant
│  │ │ ░░ ██████ ░░░░ ██ ░░ ██ ░░ ██████ ░░░░░░░░ │ │  │    │
│  │ │ ░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░ │ │  │    │
│  │ │      ◀map_canvas▶  raw u8, no overlay        │ │  │    │
│  │ └─────────────────────────────────────────────┘ │  │    │
│  │ 〔btn_map_zoom_in〕〔btn_map_zoom_out〕            │  │    │
│  │ 〔btn_map_pan_right〕〔btn_map_reset_view〕        │  │    │
│  │ 〔btn_map_interact_toggle〕 Interact with map     │  │    ▼ scroll 1/4
│  └─────────────────────────────────────────────────┘  │
│  ┌── R4a LiveTargetCard (COLLAPSED header) ────────┐  │
│  │ Local LAN Read-Only HOSLAM Stream (Port 9999)  ▸│  │  ← children stay
│  │  (children retained & mounted; collapse is        │  │    mounted
│  │   presentational only — see WF-R12)              │  │
│  └─────────────────────────────────────────────────┘  │
│  ┌── R4b ReplayCard ───────────────────────────────┐  │
│  │ 〔btn_replay_play〕〔btn_replay_pause〕             │  │
│  │ 〔btn_replay_restart〕                            │  │
│  └─────────────────────────────────────────────────┘  │
│  ┌── R4c StatusDetailCard ─────────────────────────┐  │
│  │ ◀local_map_acceptance_status▶ Accepted (35 map…) │  │
│  │ ◀local_map_age_label▶ Map Age: 12 ms (0s)       │  │
│  │ ◀local_map_counters_label▶ Maps: 35 | Aux: 35 |  │  │
│  │                 Trajectory (opaque counts only): 35│ │
│  │ ◀local_map_a11y_summary▶                         │  │
│  └─────────────────────────────────────────────────┘  │
│  ┌── R6 UnsupportedDisclosure ─────────────────────┐  │
│  │ …rows + five disabled controls (unchanged)…     │  │
│  └─────────────────────────────────────────────────┘  │
├───────────────────────────────────────────────────────┤ R5
│ Diagnostics — PLANNED (OBS-001)           [disabled]  │
└───────────────────────────────────────────────────────┘
```

**State matrix:** `connectionState = STREAMING`, `sourceKind = LIVE_LAN_READ_ONLY`, `currentSnapshot != null`, `canStopLive = true`, `mapAgeMs = 12`.

**One field, two renderings, zero recomputation:** the dock's `age 12 ms` and `local_map_age_label` both derive from `uiState.mapAgeMs`; only the latter carries the tag (WF-INV-2).

**Why goal 3 is met structurally:** `local_map_state_label` and `btn_live_stop` sit in `R1`, outside every scroll host. No scroll position, map pan, or pinch can displace them. This is the structural answer to `UX-AUD-03` and `UX-AUD-04`.

---

### 2.3 `STALE` — retained raster, truthfully not live

```text
├───────────────────────────────────────────────────────┤ R1  SourceStateDock
│ ◀local_map_source_badge▶ LOCAL READ-ONLY   age 14 210 ms│
│ ◀local_map_state_label▶ STALE            〔btn_live_stop〕│ ← still ENABLED
│ ⚠ unauthenticated • unencrypted • receive-only        │
├───────────────────────────────────────────────────────┤
│ ┌── R3 MapRegion ────────────────────────────────────┐ │
│ │ ◀map_viewport_label▶ Zoom: 1.0x | Pan: (0, 0)      │ │  text UNCHANGED
│ │ ┌───────────────────────────────────────────────┐  │ │
│ │ │  ⟨hatched stale treatment over retained raster⟩ │  │ │
│ │ │       ◀map_canvas▶                             │  │ │
│ │ │ 〔map_stale_indicator〕 ⊘ STALE — last received   │  │ │  ← sibling node
│ │ └───────────────────────────────────────────────┘  │ │
│ └───────────────────────────────────────────────────┘ │
```

**State matrix:** `connectionState = STALE`, `currentSnapshot` retained (never cleared, never relabelled), `canStopLive = true` — `isActiveLive` includes `STALE` (`MapViewModel.kt:191-196`).

**Rule WF-R1 — additive stale affordance.** Staleness is conveyed by a **separate sibling** `〔map_stale_indicator〕` node plus a hatched/patterned raster treatment, never by mutating `map_viewport_label`.

> **Constraint proof (bytecode-verified).** `assertTextContains(value)` defaults to `substring = false`, i.e. exact match. Verified by disassembling `androidx/compose/ui/test/AssertionsKt.assertTextContains$default` from `ui-test-release-runtime.jar` (Compose UI 1.7.5, Gradle cache `8.10.2`): mask bit `2` sets parameter index 2 to `iconst_0` (= `false`), and mask bit `4` sets `ignoreCase` to `false`. Signature confirmed as `assertTextContains(SemanticsNodeInteraction, String, boolean, boolean)`. Appending ` (STALE)` to `map_viewport_label` would therefore break `LocalReplayViewerTest.kt:107` (`"Zoom: 1.0x | Pan: (0, 0)"`), `LocalReplayViewerTest.kt:110/113/116`, and `LocalMapTruthfulnessUiTest.kt:225` (`"Zoom: 1.5x | Pan: (24, 0)"`). Additive-only is mandatory, not stylistic.

Staleness must use at least **two** channels (text glyph + pattern/shape); colour alone fails WCAG 1.4.1. No claim about the age of the *underlying* data beyond `mapAgeMs`, which is already shown.

---

### 2.4 `DISCONNECTED` / `ERROR` — terminal

```text
├───────────────────────────────────────────────────────┤ R1
│ ◀local_map_source_badge▶ LOCAL READ-ONLY              │
│ ◀local_map_state_label▶ DISCONNECTED / STALE          │
│ 〔btn_live_stop〕 ← DISABLED (socket already closed)   │
│ ⚠ unauthenticated • unencrypted • receive-only        │
├───────────────────────────────────────────────────────┤
│  R3: retained raster + 〔map_stale_indicator〕          │
│  R4a LiveTargetCard EXPANDED (reconnect path)         │
│      ☐ ◀checkbox_live_confirm▶ ← unchecked; fresh consent required
```

**State matrix:** `connectionState ∈ {DISCONNECTED, ERROR}`, `canStopLive = false`, `canReconnectLive = hasValidConfirmedTarget`, which is `false` until a new confirmation is given.

**Rule WF-R2 — a disabled Stop is truthful, and must be *shown*.** The socket is already closed by the canonical FSM (`design.md` §3.1). Hiding the button would make "is my session over?" ambiguous; showing it disabled next to the terminal state label answers that in one glance.

---

### 2.5 `SYNTHETIC REPLAY` (all variants; `supportsLiveLan = false` ⇒ no Stop, no LAN warning)

```text
┌───────────────────────────────────────────────────────┐ R0
├───────────────────────────────────────────────────────┤ R1 (~48 dp)
│ ◀local_map_source_badge▶ SYNTHETIC REPLAY             │
│ ◀local_map_state_label▶ PLAYING (SYNTHETIC REPLAY — NOT LIVE)│
│ ⓘ No network socket is open during replay             │ ← replaces LAN warning
├───────────────────────────────────────────────────────┤
│  R3: raster + controls + interact toggle              │
│  R4b: Play ✗ / Pause ✓ / Restart ✓                     │
```

| Replay sub-state | `local_map_state_label` (verbatim) | Stop | Play | Pause | Restart |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `PLAYING` + `STREAMING` | `PLAYING (SYNTHETIC REPLAY — NOT LIVE)` | n/a | ✗ | ✓ | ✓ |
| `PAUSED` + `STREAMING` | `PAUSED (SYNTHETIC REPLAY)` | n/a | ✓ "Resume Replay" | ✗ | ✓ |
| post-EOF | `DISCONNECTED / STALE` (+ badge retained) | n/a | ✓ | ✗ | ✓ |
| codec error | `ERROR (INVALID_CHECKSUM)` etc. | n/a | ✓ | ✗ | ✓ |
| `IDLE` | `IDLE` | n/a | ✓ | ✗ | ✗ |

**Hard constraint WF-R3 (from `R3-FIND-02`).** This table describes **base** labelling. `R3-FIND-02` (`REAL_CODE_BEHAVIOR_AND_SPEC_GAP`) establishes that replay paused `> 10 s` currently decays to bare `STALE` because `MapViewModel.kt:244` ignores `replayState` outside the `STREAMING` branch. UX-001 therefore:

1. **MUST NOT** change `mapToUiState` label logic — that is `R3-FIND-02`'s remediation.
2. **MUST NOT** freeze the `PAUSED` row into a new test that advances the clock past `10 s`.
3. **MUST** render whatever label the ViewModel produces, verbatim, in `R1`.

The existing coupling at `LocalLifecycleTeardownTest.kt:494-501` (`btn_replay_play` disabled while replay is `PLAYING`) is **untouched**.

---

## 3. Portrait — Enlarged Font (`1.3×`, `2.0×`)

Font scale changes **layout**, never truncates a safety label.

```text
     1.3× font scale                       2.0× font scale
┌────────────────────────────────┐    ┌────────────────────────────────┐
│ Local Read-Only Map Viewer   ◀▶│    │ Local Read-Only Map Viewer   ◀▶│ R0
├────────────────────────────────┤    ├────────────────────────────────┤
│ LOCAL READ-ONLY    age 12 ms   │    │ LOCAL READ-ONLY                │ R1
│ STREAMING (LIVE)   [Stop Live] │    │ age 12 ms                      │
│ ⚠ unauthenticated • unencrypt  │    │ STREAMING (LIVE)               │
│   • receive-only               │    │ ┌────────────────────────────┐ │
├────────────────────────────────┤    │ │        Stop Live           │ │ full
│ ┌────────────────────────────┐ │    │ └────────────────────────────┘ │ width
│ │  raster (H ≥ 240 dp)       │ │    │ ⚠ unauthenticated •            │
│ └────────────────────────────┘ │    │   unencrypted • receive-only   │
│ [Zoom +][Zoom −]               │    ├────────────────────────────────┤
│ [Pan +][Reset View]            │    │ ┌────────────────────────────┐ │ R3
└────────────────────────────────┘    │ │  raster (H ≥ 240 dp)       │ │
  χ = 2 columns, no wrap              │ └────────────────────────────┘ │
                                      │ [Zoom +]                       │
                                      │ [Zoom −]     ← 1 column,       │
                                      │ [Pan +]        stacked         │
                                      │ [Reset View]                   │
                                      └────────────────────────────────┘
  Dock 72 → 96 dp                     Dock 72 → 184 dp
```

### 3.1 Rule WF-R4 — width-budgeted labels

```text
W_text = W_container − 2 × padding_horizontal − 2 × border
```

Reduce the column count `χ` until `W_text ≥ measuredTextWidth(label, style, fontScale)`; at `χ = 1`, use a full-width block.

**Forbidden:** `Modifier.weight(1f)` on a text button without a `widthIn(min = …)` floor derived from the measured label width **at the current `fontScale`**; `maxLines > 1` on a safety label; any hard-coded `sp`/`dp` threshold instead of measurement.

### 3.2 Container ladder

| Row | `1.0×` | `1.3×` | `2.0×` |
| :--- | :--- | :--- | :--- |
| Dock `Stop Live` | inline right of state | own row, right-aligned | own row, **full width** |
| Map controls (4) | 2 × 2 | 2 × 2 | 1 × 4 stacked |
| Replay (3) | 1 × 3 | 1 × 3 | stacked |
| Live connect/reconnect (2) | 1 × 2 | 1 × 2 | stacked |
| Unsupported (5, disabled) | 2 + 3 | 2 + 3 | stacked |

Degradation **only** reduces columns. Type size is never reduced; `Stop Live` is never ellipsised; the `48 dp` touch floor is never violated (`UX001_DESIGN.md` §7).

---

## 4. Compact Width (`320 dp`) — smallest supported window

```text
┌────────────────────────────────────┐ 320 dp
│ Local Read-Only Map Viewer      ◀▶ │ R0 — title ellipsises (not a safety string)
├────────────────────────────────────┤
│ LOCAL READ-ONLY                    │ R1
│ STREAMING (LIVE)                   │
│ ┌────────────────────────────────┐ │
│ │           Stop Live            │ │ 48 dp min, full width
│ └────────────────────────────────┘ │
│ ⚠ unauthenticated • unencrypted •  │
│   receive-only                     │
├────────────────────────────────────┤
│ ┌────────────────────────────────┐ │ R3 — raster width =
│ │  raster, H ≥ 240 dp            │ │ 320 − 24 (outer) − 24 (card) = 272 dp
│ └────────────────────────────────┘ │
│ [Zoom +]                           │ 1 column at ≤ 320 dp regardless of
│ [Zoom −]                           │ font scale: 4 columns ⇒ 62 dp each,
│ [Pan +]                            │ below the 48 dp touch floor after
│ [Reset View]                       │ Material 3 content padding
└────────────────────────────────────┘
```

**Rule WF-R5 — compact column floor.** At `≤ 320 dp` the four map controls stack to one column at **every** font scale: `(272 − 3×8) / 4 = 62 dp` already violates the `48 dp` touch-target floor after Material 3 button content padding. This is a WCAG 2.5.8 failure independent of text length.

**Rule WF-R6 — vertical pressure ladder.** If pinned height (`R0 + R1 + R5`) would exceed `50 %` of the window, apply in order: (1) `R5` collapses `48 → 24 dp`; (2) `R1`'s warning line wraps to more lines rather than shrinking; (3) `Stop Live` never drops below `48 dp`. Only `R0`'s title may ellipsise.

---

## 5. Landscape (`780 × 360 dp`) — Two-Pane

```text
┌───────────────────────────────────────────────┬────────────────────────┐
│ Local Read-Only Map Viewer      ◀btn_back▶    │ R0 spans full width    │
├───────────────────────────────────────────────┴────────────────────────┤
│ LEFT PANE (weight 1.6, own scroll host)       │ RIGHT RAIL (weight 1.0, │
│                                               │ own scroll host)        │
│ ┌── R1′ dock ───────────────────────────────┐ │ ┌ R4a LiveTargetCard ─┐ │
│ │ ◀source_badge▶ LOCAL READ-ONLY            │ │ │ (expanded when not  │ │
│ │ ◀state_label▶ STREAMING (LIVE)            │ │ │  active)            │ │
│ │                      〔btn_live_stop〕      │ │ ├ R4b ReplayCard      │ │
│ │ ⚠ unauthenticated • unencrypted •         │ │ ├ R4c StatusDetail    │ │
│ │   receive-only                            │ │ ├ R6 Unsupported      │ │
│ ├── R3 map ─────────────────────────────────┤ │ └ R5 ObsReservedSlot  │ │
│ │ ◀map_viewport_label▶ Zoom 1.0x | Pan (0,0)│ │                       │ │
│ │ ┌───────────────────────────────────────┐ │ │                       │ │
│ │ │  raster  H = pane − controls          │ │ │                       │ │
│ │ │  landscape floor 180 dp               │ │ │                       │ │
│ │ └───────────────────────────────────────┘ │ │                       │ │
│ │ [Zoom+][Zoom−][Pan+][Reset]               │ │                       │ │
│ │ 〔btn_map_interact_toggle〕                 │ │                       │ │
│ └───────────────────────────────────────────┘ │                       │ │
└───────────────────────────────────────────────┴────────────────────────┘
```

**Rule WF-R7 — orientation branch.** Two-pane iff `windowWidthDp ≥ 600` **and** `windowWidthDp > windowHeightDp`; otherwise portrait grammar. Implemented with `BoxWithConstraints` + `LocalConfiguration` — Compose BOM `2024.10.01` / Material 3 `1.3.1` ships **no** `material3-adaptive` artifact (`specs/tech-stack.md` §3.1).

**Rule WF-R8 — independent scroll hosts.** Left pane and right rail scroll independently. `map_canvas` and the four map controls are in the left host; every `R4` control is in the right host. **WF-INV-1 holds in landscape too**, including `LocalReplayViewerTest`'s chains on `btn_map_zoom_in`, `btn_map_pan_right`, `btn_map_reset_view`.

**Rule WF-R9 — landscape raster floor.** `180 dp`, not `240 dp`: `360 − R0(56) − R1′(≈88) = 216 dp`; a `240 dp` floor would clip the map or make the pane unscrollable. The floor is a declared constant.

### 5.1 Landscape state coverage

| State | Left pane | Right rail | Dock Stop |
| :--- | :--- | :--- | :--- |
| `IDLE` | placeholder + controls | `R4a` **expanded** | disabled |
| `STREAMING` | raster + controls | `R4a` collapsed header | **enabled** |
| `STALE` | stale-marked raster + indicator | `R4a` collapsed | **enabled** |
| `ERROR` | stale-marked retained raster | `R4a` expanded (reconnect) | disabled |
| Replay `PLAYING` | raster + controls | `R4b` active | n/a (no live) |

### 5.2 What does not change in landscape

All 32 frozen tags remain present with **identical text**. Only position and column count change. The five `UNSUPPORTED` controls remain present, disabled, and labelled.

### 5.3 The single authorized test adaptation

Relocating `btn_live_stop` into pinned `R1` removes its scrollable ancestor. Exactly one chain is affected:

| File | Line | Current | Required |
| :--- | ---: | :--- | :--- |
| `app/src/testLocal/java/com/weback/robot/app/local/LocalLifecycleTeardownTest.kt` | 493 | `onNodeWithTag("btn_live_stop").performScrollTo().performClick()` | `onNodeWithTag("btn_live_stop").assertIsDisplayed().assertIsEnabled().performClick()` |

**No-weakening proof (mandatory at review):**
1. It **removes** a capability (`performScrollTo`) and **adds** two assertions the original did not make ⇒ net `+2` assertions.
2. The new chain fails in every case where the old chain passed *while the control was off-screen* — exactly the defect UX-001 exists to fix.
3. Assertions at lines 492–501 (socket closed `≤ 1_000 ms`, `state == IDLE`, `btn_replay_play` enabled afterwards) are untouched.
4. No other `performScrollTo` chain targets a dock-relocated node (verified: the 58 chains touch 15 tags; `btn_live_stop` appears exactly once).

Any second adaptation requires a documented amendment to this table **before** application. `UX001_ALLOWED_PATHS.json` permits only the line-493 region of this file.

---

## 6. Degenerate States (all synthetic)

### 6.1 Zero-map replay — must fail acceptance

```text
│ ◀local_map_source_badge▶ SYNTHETIC REPLAY                        │
│ ◀local_map_state_label▶ DISCONNECTED — No valid map received     │
│ ◀local_map_acceptance_status▶ Map View Not Accepted (0 valid maps received)│
│ ┌──────────────────────────────┐                                  │
│ │  No map frame rendered       │  ◀map_empty_placeholder▶          │
│ └──────────────────────────────┘                                  │
│  ◀map_canvas▶ ABSENT — no blank or black canvas may be drawn      │
```

### 6.2 Malformed fixture

```text
│ ◀local_map_state_label▶ ERROR (INVALID_CHECKSUM)                 │
│ ◀local_map_acceptance_status▶ Map View Failed (INVALID_CHECKSUM)  │
│ ◀map_empty_placeholder▶ mounted, ◀map_canvas▶ absent              │
```

### 6.3 Codec error after a valid map

```text
│ ◀local_map_state_label▶ ERROR / STALE (INVALID_CHECKSUM)         │
│ ◀map_canvas▶ present + 〔map_stale_indicator〕                     │
```

---

## 7. Focus / Traversal Order (`DESIGN_TARGET`, not runtime-verified)

1. `R0` title → `◀btn_back_to_simulator▶`
2. `R1` `◀source_badge▶` → **`◀state_label▶`** → untagged age → **`〔btn_live_stop〕`** → dock warning
3. `R3` `◀map_viewport_label▶` → `◀map_canvas▶`/`◀map_empty_placeholder▶` → interact toggle → four map controls
4. `R4a` warning → disclosure → input → checkbox → connect → reconnect
5. `R4b` play → pause → restart
6. `R4c` acceptance → age → counters → summary
7. `R6` four rows → five disabled controls
8. `R5` OBS placeholder (disabled, `stateDescription = "Not available"`)

**Rule WF-R10.** `R5` is **last**; diagnostics never precede a safety affordance. No `traversalIndex` reordering beyond natural composition order.

**Rule WF-R11.** The map surface is a **single** focusable node whose `contentDescription` is limited to `width × height × generation`; it must not trap focus and must not require the interaction toggle to be announced.

**Rule WF-R12 — collapse must not unmount.** When `R4a` collapses to a header, its children — including both frozen disclosure tags, the input and the checkbox — **remain in the composition** (height-only animation, or an always-mounted `Column` that is clipped). Reason: `LocalLifecycleTeardownTest` asserts `local_live_security_warning` and `local_live_isolation_disclosure` are `assertIsDisplayed()`, which fails for an unmounted node. If a compliant collapse cannot guarantee visibility, `R4a` **must stay expanded**: collapse is optional, never required.

---

## 8. OBS-001 Reserved Slot — placement only (goal 10)

```text
┌───────────────────────────────────────────────────────┐ R5, pinned, 48 dp
│ Diagnostics — PLANNED (OBS-001)           [ disabled ]│ 〔obs_diag_reserved_slot〕
└───────────────────────────────────────────────────────┘
```

| Aspect | UX-001 decision |
| :--- | :--- |
| Position | Pinned below `R2`, above the system gesture inset |
| Height | `48 dp` portrait / `40 dp` landscape; `24 dp` only under WF-R6 pressure |
| Interaction | Single disabled `TextButton`; `enabled = false`; text exactly `Diagnostics — PLANNED (OBS-001)` |
| `testTag` | `obs_diag_reserved_slot` |
| Accessibility | `stateDescription = "Not available"`; excluded from live-region announcements |
| Traversal | Last (WF-R10) |

**Explicitly out of scope:** diagnostics event model, retention, redaction, viewer, export, and any use of `LocalDiagnosticEvent` / `LocalDiagnosticLogger`. No `OBS-001` specification document exists at base commit `68d2aea` (see `UX001_CURRENT_UI_AUDIT.md` `UX-AUD-12`). The slot must be **inert**: no repository read, no flow subscription, no appearance in any state matrix above.

**Anti-vacuity requirement.** `TEST-UX-508` must assert the slot exists, is disabled, produces no side effect on click attempt, and that composing `MapScreen` does not increase diagnostic-logger entries — proving the placeholder has zero domain wiring.

---

## 9. Wireframe → Requirement Map

| Wireframe | Demonstrates | Requirements |
| :--- | :--- | :--- |
| §2.1 IDLE | map-first order, expanded target card, pinned disabled Stop | `UX-REQ-1`, `-2`, `-3`, `-5` |
| §2.2 STREAMING | pinned dock, dominant raster, interact gate, one-field-two-renderings | `UX-REQ-1`, `-2`, `-3`, `-4`, `-6` |
| §2.3 STALE | additive non-colour marker, Stop remains enabled | `UX-REQ-6`, `-9` |
| §2.4 terminal | truthful disabled Stop, fresh-consent reconnect | `UX-REQ-5`, `-6` |
| §2.5 replay | replay identity preserved, no socket, no LIVE claim | `UX-REQ-6`, `-7` |
| §3 font scale | column ladder, no wrap, no ellipsis on safety text | `UX-REQ-2`, `-9` |
| §4 compact | 1-column controls, full-width Stop, touch floor | `UX-REQ-2`, `-8`, `-9` |
| §5 landscape | two-pane, independent hosts, 180 dp floor, sole test adaptation | `UX-REQ-1`, `-4`, `-8` |
| §6 degenerate | truthful empty/error rendering | `UX-REQ-6` |
| §7 traversal | safety-first order, collapse-must-not-unmount | `UX-REQ-9`, `-3` |
| §8 OBS slot | reserved inert region | `UX-REQ-10` |

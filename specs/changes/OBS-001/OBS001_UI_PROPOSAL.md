# OBS-001 — UI Proposal

The [batch approval register](../../product/approval-register.md) proposes the reviewed §3.2 fallback. On acceptance, apply the 12-field scope, enum-only labels and clipboard delivery. The 14-field table and EOF oracle below describe the conditional T4 alternative.

- **Document ID:** `SPEC-UI-OBS001`
- **Risk Tier:** `Proposed T3 (High)`
- **Base:** `68d2aea8` — Compose Material 3, existing `ui/map/` package
- **Status:** `PROPOSAL_ONLY` — zero composables implemented in this stage.

---

## 1. Design Intent

The Inspector is **an instrument, not a dashboard**. Its user is an operator or a verification agent
standing next to a robot, mid-failure, possibly with 20 seconds before something goes wrong. Three
consequences shape every decision below:

1. **Legibility under stress beats density.** Large, unambiguous state text. No icons carrying meaning
   alone. No colour-only encoding.
2. **The terminal moment must be un-scrollable-away.** The `L05-D2` failure was partly a *layout* failure
   (`L05_D2_ROOT_CAUSE_REPORT.md` §5: the status card scrolled off the `uiautomator` viewport during
   pinch/zoom, producing `state=UNKNOWN`). A diagnostics screen that can be scrolled away repeats the bug.
3. **No decoration that implies capability.** No charts, no sparklines, no "health score", no colour
   gradient implying good/bad. The Inspector reports classifications; it does not assess.

Deliberate anti-patterns rejected: a card grid of equal-weight metrics (hides the one field that
matters — `terminalReason`); a live-updating sparkline (implies trend inference the data cannot support);
a "share" button with a system chooser as the primary action (invites accidental transmission); a
collapsible "advanced" section for the enum table (hides the discriminator).

---

## 2. Entry Point

`MapScreen`'s top app bar gains exactly **one** action, present in all states:

| Property | Value |
| :--- | :--- |
| Label | `Diagnostics` |
| `testTag` | `btn_open_diagnostic_inspector` |
| Placement | `TopAppBar` actions, immediately before the existing `btn_back_to_simulator` |
| Enabled | Always (the summary is meaningful even in `IDLE`) |
| Destination | `DiagnosticInspectorScreen` via a new `showInspector` `rememberSaveable` boolean in `MainActivity`, following the existing `showLocalMapViewer` idiom |

No badge, no dot, no count. A notification badge would imply urgency the Inspector cannot justify.

---

## 3. Screen Anatomy

```text
┌──────────────────────────────────────────────────────────────┐
│ ← Back to Map            DIAGNOSTICS                         │  TopAppBar (fixed)
├──────────────────────────────────────────────────────────────┤
│  [LOCAL READ-ONLY]        DISCONNECTED / STALE                │  ← HEADER (non-scrolling)
│                                                              │
│  TERMINAL REASON                                             │
│  REMOTE_EOF                                                  │  ← largest text on screen
│                                                              │
│  ┌──────────────────────┐  ┌──────────────────────┐          │
│  │ Copy summary         │  │ Export details       │          │  ← actions, always visible
│  └──────────────────────┘  └──────────────────────┘          │
│                                                              │
│  ⓘ Memory-only. Erased when the app's process ends.          │  ← disclosure (2 lines)
│    Nothing is uploaded. Nothing is saved.                    │
├──────────────────────────────────────────────────────────────┤
│  CLASSIFICATION                                              │  ← BODY (scrollable)
│  connection_state      DISCONNECTED                          │
│  terminal_reason       REMOTE_EOF                            │
│  codec_error_code      NONE                                  │
│  stream_error_code     NULL                                  │
│                                                              │
│  SESSION                                                     │
│  session_generation    8                                     │
│  session_elapsed_ms    140793                                │
│  terminal_bytes_consumed   8388608                           │
│  terminal_frames_delivered 192                               │
│                                                              │
│  FRAME COUNTS  (session-scoped)                              │
│  map_count             64                                    │
│  aux_count             64   (opaque counts only)             │
│  traj_count            64   (opaque counts only)             │
│  last_frame_dimensions 308 x 325                             │
│                                                              │
│  TRANSITION HISTORY  (200 max, 512 chars per line)           │
│  cat=SESSION_START state=CONNECTING gen=8 t=0 map=0 …        │
│  cat=SOURCE_CONNECTED state=WAITING_FOR_MAP gen=8 t=568 …    │
│  …                                                           │
│                                                              │
│  Operator label (optional, ≤64 chars)                        │
│  [__________________________]                                │
├──────────────────────────────────────────────────────────────┤
│  NOT A PROTOCOL ANALYZER · NOT A CAPTURE TOOL · NOT A FIX     │  ← footer (fixed)
└──────────────────────────────────────────────────────────────┘
```

### 3.1 Header — the part that survives panic

Composition order in the header is **fixed** and asserted:

1. Source badge — `LOCAL READ-ONLY` / `SYNTHETIC REPLAY` (reuses `sourceKind.displayLabel`).
2. Connection state label — the existing truthful label from `MapViewModel`'s derivation (§ design 4.2).
3. `TERMINAL REASON` label + the raw enum name, at `headlineSmall`.
4. Export actions.
5. Disclosure (two lines).

The header is **not** inside any `verticalScroll`. `AC-610.2`'s oracle asserts the export action node's
ancestor chain contains no scrollable container.

### 3.2 Body — classification first

`CLASSIFICATION` is the first body section and always shows **all four** classification rows, including
`NONE` and `NULL`. Hiding a `NONE` row is the single easiest way to make an export ambiguous
(design §4.3).

---

## 4. Copy Deck (Normative Strings)

These strings are asserted verbatim by `AC-610.1`/`AC-610.3` oracles. Changing them is a specification
change, not a wording tweak.

### 4.1 Disclosure (must contain all of)

```text
Memory-only. These diagnostics live in RAM and are erased when the app's process ends.
Nothing is uploaded and no telemetry is collected. Nothing is written to disk.
Raw frames, map images, IP addresses, Wi-Fi names, and error messages are never captured.
```

### 4.2 Non-capability footer

```text
NOT A PROTOCOL ANALYZER · NOT A CAPTURE TOOL · DOES NOT DIAGNOSE OR FIX THE ROBOT
```

### 4.3 `IO_FAILURE` honesty (shown when `streamErrorCode == IO_FAILURE`)

```text
IO_FAILURE does not identify a cause. It covers remote close, local close, and read errors
indistinguishable at this privacy level.
```

This is the load-bearing honesty statement of the whole feature (audit §5.1). Without it, a reader will
over-read `STREAM_ERROR / IO_FAILURE` as a diagnosis.

### 4.4 Session-scoped counter warning (shown whenever `connectionState == IDLE`)

```text
Counters are session-scoped and reset on Stop. Copy the summary before stopping the session.
```

This is the mitigation for residual risk `R-03` (audit §5.2).

### 4.5 Stale-generation rejection

```text
The session changed while this summary was open. Reopen Diagnostics to read the current session.
```

---

## 5. The `L05-D2` Scroll-Away Hazard and Its Mitigation

### 5.1 What actually happened

`L05_D2_ROOT_CAUSE_REPORT.md` §5 records, at `59,101..105,824 ms`, owner multi-touch pinch/zoom and
scroll on the map screen. The consequence: `StatusTruthfulnessCard` left the `uiautomator` viewport and
the dump showed `state=UNKNOWN` with `stop_enabled=True`. Adjudication was only possible because a later
touch at `20:03:36` restored visibility.

The map screen's `Column` is `verticalScroll(rememberScrollState())`
(`app/src/main/java/com/weback/robot/ui/map/MapScreen.kt:129-136`), and the status card is its **first
child** (`MapScreen.kt:138`). So the card is at the *top* of a scroller that is also the gesture target
for map pan/zoom. Any downward content grows the scroll extent; any pan gesture can move it.

### 5.2 Mitigations, in priority order

| # | Mitigation | Enforced by |
| :--- | :--- | :--- |
| M1 | Inspector is a **separate screen**, not a region of the scrollable map screen | `AC-610.2` |
| M2 | Export actions live in the **non-scrolling header** | `AC-610.2` |
| M3 | Export content is bounded so a **single action** produces the whole artefact | `AC-609.2` |
| M4 | Export is a **pure function**, so the same artefact can be produced again after a reopen | `AC-609.3` |
| M5 | No raster rendering, so no pan/zoom gesture exists inside the Inspector | `AC-603.3` |

`M5` deserves emphasis: because the Inspector never renders a `RasterSnapshot`, there is no
`MapCanvas`-style gesture surface inside it, and therefore no gesture that can scroll the content away.
The screen is a read-only text instrument.

### 5.3 Accepted residual

`R-01` stands: if the process is killed while the user is elsewhere, nothing is recoverable. No UI
decision can fix that without persistence (`design.md` §7). The UI must therefore never imply durability
it does not have — hence the disclosure's first sentence.

---

## 6. State Matrix

| `connectionState` | Header emphasis | Export | Terminal-only fields | Extra copy |
| :--- | :--- | :---: | :--- | :--- |
| `IDLE` | neutral surface | enabled | all `NULL` | §4.4 counter warning |
| `CONNECTING` | neutral surface | enabled | `NULL` | — |
| `WAITING_FOR_MAP` | neutral surface | enabled | `NULL` | — |
| `STREAMING` | neutral surface | enabled | `NULL` | — |
| `STALE` | `secondaryContainer` | enabled | `NULL` | — |
| `DISCONNECTED` | `secondaryContainer` | enabled | populated only for `REMOTE_EOF` / `EOF_BEFORE_FIRST_MAP` | — |
| `ERROR` (`CODEC_ERROR`) | `errorContainer` | enabled | `NULL` | `codec_error_code` row emphasised |
| `ERROR` (`STREAM_IO_ERROR`) | `errorContainer` | enabled | `NULL` | §4.3 `IO_FAILURE` honesty |
| `ERROR` (timeouts) | `errorContainer` | enabled | `NULL` | — |
| export rejected (stale gen) | unchanged | re-enabled after reopen | — | §4.5 |

Colour is used as a **secondary** signal only; every state is legible from text alone
(`AC-610.1`-adjacent accessibility requirement, see §7).

---

## 7. Accessibility

1. **One summary `contentDescription`** on the header, matching the existing
   `local_map_a11y_summary` pattern: `"Diagnostics, LOCAL READ-ONLY, DISCONNECTED, terminal reason
   REMOTE_EOF, 64 map frames, generation 8"`.
2. **Per-row semantics** in the classification table: each row is a single semantic node with
   `contentDescription = "terminal_reason REMOTE_EOF"`, so TalkBack reads field and value together
   instead of two disconnected nodes.
3. **No colour-only meaning.** `ERROR` states are labelled `ERROR` in text; container colour is
   decoration.
4. **Touch targets** `>= 48.dp` for both export actions.
5. **No icon-only buttons** carrying meaning; icons (if any) are paired with text.
6. **Text scale**: the terminal-reason line uses a scalable style; a `>= 1.3x` font scale must not clip
   the enum name (it fits: the longest reason, `CONFIG_CHANGE_RECONNECT_REQUIRED`, is 32 characters, so
   the header line must allow wrapping rather than ellipsis).

---

## 8. Test Tags (contract for the Compose oracles)

| Tag | Node |
| :--- | :--- |
| `btn_open_diagnostic_inspector` | map-screen entry action |
| `diagnostic_inspector_screen` | screen root |
| `diagnostic_header` | non-scrolling header container |
| `diagnostic_source_badge` | source kind |
| `diagnostic_state_label` | connection state |
| `diagnostic_terminal_reason` | terminal reason enum |
| `btn_diagnostic_copy_summary` | copy action |
| `btn_diagnostic_export_details` | expanded export action |
| `diagnostic_disclosure` | disclosure block |
| `diagnostic_classification_row_{field}` | one per row (`connection_state`, `terminal_reason`, `codec_error_code`, `stream_error_code`) |
| `diagnostic_session_row_{field}` | one per session field |
| `diagnostic_counters_row_{field}` | one per counter |
| `diagnostic_history_list` | history section |
| `diagnostic_operator_label_input` | optional label field |
| `diagnostic_io_failure_notice` | §4.3 notice (conditional) |
| `diagnostic_counter_reset_notice` | §4.4 notice (conditional) |
| `diagnostic_stale_generation_notice` | §4.5 notice (conditional) |
| `diagnostic_non_capability_footer` | footer |

Existing tags (`local_map_status_card`, `local_map_source_badge`, etc.) are **unchanged**; the Inspector
does not rename or move any existing node.

---

## 9. Deliberately Absent From the UI

| Not shown | Why |
| :--- | :--- |
| Map image, thumbnail, or size-of-image preview | Household data; `AC-603.3` |
| Raster hash / fingerprint | Cross-session linking surface; threat model AC-1 |
| Any IP, port, SSID, MAC | `AC-508.2`, `AC-603.2` |
| Raw exception text or stack trace | `AC-508.2`, `AC-603.1` |
| Wall-clock or UTC time | Linking surface; `AC-602.3` |
| Device model, Android version, app version, build id | Fingerprinting; `AC-603.4`, `AC-609.3` |
| "Retry", "Reconnect", "Clear", "Send report" | Would add session control or egress; `AC-601.2`, `AC-607.2` |
| Health/quality score, sparkline, chart | Implies inference the data cannot support |
| Live-updating counters with animation | Implies liveness durability; and animations fight the terminal-moment use case |
| Collapsible "advanced" enum section | Hides the discriminator; design §4.3 |

---

## 10. Implementation-Blocking Questions (for `G2`)

The Lead Maintainer must confirm these before implementation; each is a design choice with a compliance
consequence.

1. **Shared label extraction vs. enum-only fallback.** `design.md` §4.2 proposes extracting the pure
   `when` blocks out of `MapViewModel.mapToUiState` into `LocalDiagnosticLabels`. That touches a file with
   existing test coverage (`LocalMapTruthfulnessUiTest`). Alternative: Inspector shows only enum names.
   **Recommendation:** extract, with the existing UI test as the regression gate. The alternative
   degrades the operator experience for the exact audience this feature exists to serve.
2. **Clipboard vs. share sheet.** `design.md` §6.2 chooses clipboard-to-`ClipboardManager` (no
   permission, no file). If the PO judges clipboard retention unacceptable, the alternative is
   `ACTION_SEND` + `EXTRA_TEXT` — still no permission and no file, but it introduces a chooser and an
   implicit-Intent surface.
3. **Where the two additive `LocalMapRepositoryState` fields live.** They must be added to a file that
   `LOC-001` owns (`LocalMapModels.kt`). This is the only edit OBS-001 makes to an `LOC-001` model type,
   and it is additive-nullable only. If the Lead Maintainer prefers zero edits to `LocalMapModels.kt`,
   `terminalBytesConsumed`/`terminalFramesDelivered` must be dropped from the Inspector (they are
   `DERIVABLE`, not `AVAILABLE_NOW`, and dropping them costs only the clean-EOF byte total).

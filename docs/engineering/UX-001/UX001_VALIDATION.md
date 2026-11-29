# UX-001 Validation Plan & Independent Test Oracles

- **Change ID:** `UX-001`
- **Document ID:** `SPEC-VAL-UX001`
- **Revision:** `0.1.0 (Design-Only Working Draft)`
- **Risk Tier:** `T2 (Medium)` with T3-grade truthfulness verification
- **Base Commit:** `68d2aea811b554a3a9dff4f9b02fe88394fd4c80`
- **References:** [UX001_REQUIREMENTS.md](UX001_REQUIREMENTS.md) · [UX001_DESIGN.md](UX001_DESIGN.md) · [UX001_TASKS.md](UX001_TASKS.md) · [UX001_ACCESSIBILITY_MATRIX.json](UX001_ACCESSIBILITY_MATRIX.json)
- **Status:** `DESIGN ONLY — NO ORACLE IN THIS DOCUMENT HAS BEEN EXECUTED`

---

## 1. Evidence Tiers (non-substitutable)

Following the four-tier separation of `LOC-001/validation.md` §1, UX-001 keeps evidence classes apart and never lets a weaker class stand in for a stronger one.

| Tier | Class | What it can prove | What it **cannot** prove |
| :--- | :--- | :--- | :--- |
| `Tier-1` | **Specification evidence** | Link validity, ID uniqueness, requirement traceability, allowed-path conformance, document consistency. | Nothing about runtime UI behaviour. |
| `Tier-2` | **Automated implementation evidence** | Robolectric/Compose shape assertions, text assertions, semantics assertions, state-matrix truthfulness, frozen-tag presence, structural source scans. | Real glyph metrics, real TalkBack announcements, real device rendering. |
| `Tier-3` | **Human visual/perceptual evidence** | Mid-word wrapping, actual colours under dynamic theming, real traversal order under TalkBack, reduced-motion behaviour. | Nothing automatable; must not be reported as a CI result. |
| `Tier-4` | **Physical device evidence** | Behaviour on the reference `1080×2340 @ 480 dpi` device. | Out of scope: the change request forbids ADB, install, and HIL. |

**Rule `VAL-R1`:** a `Tier-3` or `Tier-4` claim may never be recorded as `PASS` unless the human evidence actually exists. Absent evidence is `NOT_RUN`, never `PASS` (`C-012`).

**Rule `VAL-R2`:** every oracle states which tier it lives in. An oracle that mixes tiers must split into sub-assertions with separate verdicts.

---

## 2. Oracle Catalog (`TEST-UX-501` … `TEST-UX-511`)

| Oracle | Tier | Requirements | Execution | Independent oracle & expected result |
| :--- | :--- | :--- | :--- | :--- |
| `TEST-UX-501` | Tier-2 + Tier-3 | `REQ-UX-1` | Robolectric shape assertions **plus** a human screenshot review | **Shape (automated):** with a synthetic `currentSnapshot`, `map_canvas` height `>= 240 dp` and `>= 0.45 × H_scrollable` and `>= 0.30 × H_window` at `360×780`; `>= 180 dp` at `780×360`; `map_empty_placeholder` height `==` `map_canvas` height; `MapRegion` precedes `unsupported_firmware_row` in traversal. **Visual (human, `NOT_RUN` in CI):** at `320/360/411 dp` and `1.0×/1.3×/2.0×`, no mid-word wrap and no clipped glyph. |
| `TEST-UX-502` | Tier-2 | `REQ-UX-2` | Robolectric | For each of the 10 safety buttons × widths `{320, 360, 411}` × scales `{1.0, 1.3, 2.0}`: node height ∈ `[48 dp, 56 dp]` **and** `assertTextEquals(fullLabel)`. Button height is the *independent* proxy for "one line of text" — a second line necessarily exceeds `56 dp`. |
| `TEST-UX-503` | Tier-2 | `REQ-UX-3` | Robolectric, no scroll calls | For `LIVE_LAN_READ_ONLY` in `{CONNECTING, WAITING_FOR_MAP, STREAMING, STALE}`: immediately after state entry, **with zero `performScrollTo` calls**, `btn_live_stop` is displayed and enabled, and `local_map_state_label` is displayed. Then perform `map_canvas.performTouchInput { swipe(...) }` and re-assert both. In `{DISCONNECTED, ERROR}`: `btn_live_stop` displayed **and** disabled. |
| `TEST-UX-504` | Tier-2 | `REQ-UX-2`, `REQ-UX-9` | Robolectric with `Configuration.fontScale` override | `FS-01`…`FS-04` from the accessibility matrix: at each scale the dock height equals the declared ladder value, no safety label is truncated (`assertTextEquals`), and the map keeps its floor. |
| `TEST-UX-505` | Tier-2 | `REQ-UX-4` | Robolectric touch injection | Mode **off**: `swipeDown()` starting inside `map_canvas` changes the scroll host offset and leaves `map_viewport_label` text identical. Mode **on**: the same swipe changes `map_viewport_label` and leaves the scroll offset identical. Assert `stateDescription` changes and the accessible *name* does not. Assert no repository field changed in either mode. |
| `TEST-UX-506` | Tier-2 | `REQ-UX-8` | Robolectric `@Config(qualifiers=…)` | `WM-01`…`WM-05`: for each window, raster + state label + Stop are simultaneously displayed in landscape without scrolling; no horizontal clipping at `320 dp`; map controls resolve to 1 column at `<= 320 dp`. Rotation semantics asserted through the existing lifecycle suite (`AC-908.3`), not re-implemented. |
| `TEST-UX-507` | Tier-2 | `REQ-UX-6`, `REQ-UX-7` | Robolectric state matrix + structural source scan | 7 connection states × 2 source kinds: dock state text `==` `local_map_state_label` text `==` `uiState.connectionStateLabel`; no positive `LIVE` token when `isLive == false`; `map_viewport_label` byte-identical across every state transition; stale indicator present iff `currentSnapshot != null && state ∈ {STALE, DISCONNECTED, ERROR}`. Structural scan: `ui/map/*.kt` contains no state keyword inside a string literal (canary self-test proves the scanner fires). |
| `TEST-UX-508` | Tier-2 | `REQ-UX-9`, `REQ-UX-10` | Robolectric semantics inspection | Exactly one `liveRegion` on screen and it is `local_map_state_label`; `local_map_a11y_summary` `contentDescription` is non-empty **and** `!=` its visible text **and** contains the state token; four card titles carry `heading()`; every interactive node has height and width `>= 48 dp`; `obs_diag_reserved_slot` exists, is disabled, carries `stateDescription = "Not available"`, is last in traversal, and a click attempt produces zero state changes and zero `LocalDiagnosticLogger` entries. |
| `TEST-UX-509` | Tier-2 | `REQ-UX-11`, `REQ-UX-6` | Existing suites + new conformance assertions | Every `SAFE-01`…`SAFE-10` guarantee still has a *live* detector: the mapping in `UX001_CURRENT_UI_AUDIT.md` §4 is re-asserted, and each detector's oracle file is confirmed present and unmodified except where explicitly allowed. Failure of any detector is a `FAIL`, not a `SKIP`. |
| `TEST-UX-510` | Tier-2 | `REQ-UX-5` | Existing `LocalLifecycleTeardownTest` + new assertions | `btn_live_connect` enabled only with valid host **and** fresh confirmation; host edit clears confirmation in the same frame; confirmation cleared on start/terminal/idle/exit/`ON_STOP`; no auto-reconnect path; no parallel validator introduced (structural scan for RFC1918 regex outside `LocalLanTrustPolicy`). |
| `TEST-UX-511` | Tier-1 + Tier-2 | `REQ-UX-11` | Diff audit + frozen-tag inventory | Exactly `32` frozen tags present with identical text; exactly `1` test file modified (`LocalLifecycleTeardownTest.kt`) with a **net-positive** assertion delta; zero modifications under `policies/`, `verification/`, `.github/`, `gradle/`, `app/build.gradle.kts`, any `AndroidManifest.xml`, `MapViewModel.kt`, `app/local/**`, `domain/**`, `protocol/**`; every changed file is inside `UX001_ALLOWED_PATHS.json`. |

---

## 3. Anti-Vacuity Requirements (mandatory for each oracle)

An oracle that cannot fail is not an oracle. Each of the following is a **build-blocking** requirement on the test author.

| ID | Anti-vacuity requirement | Why it is needed |
| :--- | :--- | :--- |
| `AV-01` | `TEST-UX-501` must also assert that a deliberately height-reduced variant **fails** the `>= 240 dp` bound (negative control in the same file). | Otherwise a hard-coded `assertTrue(true)`-shaped test passes. |
| `AV-02` | `TEST-UX-502`'s height proxy must be validated by a negative control: a deliberately `2`-line label at `320 dp / 2.0×` must exceed `56 dp`. If it does not, the proxy is invalid and the oracle must switch to `getUnclippedBoundsInRoot`. | The proxy is an inference, not a direct measurement. |
| `AV-03` | `TEST-UX-503` must assert `btn_live_stop` is **absent from the scroll host's subtree** (i.e. it has no scrollable ancestor). Merely being visible could be an accident of scroll position `0`. | This is the actual requirement; visibility at offset 0 is insufficient. |
| `AV-04` | `TEST-UX-505` must assert that a *control* interaction (button press) still changes the viewport label — proving the assertion is not stuck. | Guards against a permanently-unchanged label passing the "unchanged" half. |
| `AV-05` | `TEST-UX-507`'s literal scanner must demonstrate a positive detection on an injected canary before asserting cleanliness of the real files. | Otherwise a broken regex silently reports "clean". |
| `AV-06` | `TEST-UX-508`'s live-region count must be `1`, not `>= 1`; a second live region must be shown to fail the assertion via a temporary injected test composable. | Two live regions is the specific failure mode being prevented. |
| `AV-07` | `TEST-UX-511`'s assertion-delta computation must be tested against a synthetic diff that *removes* an assertion and must report a negative delta. | A delta calculator that always returns `+2` proves nothing. |
| `AV-08` | Every oracle that asserts "unchanged" must have a paired assertion that "changed when it should". | The generic guard against vacuously-true negative assertions. |

---

## 4. What Cannot Be Verified Here (honest limits)

| Limitation | Consequence | Mitigation & verdict handling |
| :--- | :--- | :--- |
| Robolectric synthesises font metrics | True mid-word wrapping cannot be detected automatically | Shape proxy (`TEST-UX-502`) plus human screenshot gate (`TEST-UX-501` Tier-3). The Tier-3 part is `NOT_RUN` in CI and must be reported as such. |
| No TalkBack instrumentation permitted | Real announcement wording/ordering unverified | `TEST-UX-508` asserts *semantic properties*, not speech. Traversal claims remain `DESIGN_TARGET`. |
| Dynamic colour (API 31+, default on) replaces the verified palette | Contrast cannot be guaranteed under user theming | Baseline contrast is measured and AA-passing with margin (`>= 5.01:1`); dynamic colour flagged as `GAP-02`, non-blocking, for `G5`. |
| No device, no ADB, no APK install | No physical confirmation at all | Entire `Tier-4` is `NOT_RUN`. This is a hard stop from the change request, not a choice. |
| Touch injection may be unstable under Robolectric | `TEST-UX-505` could be flaky | If it cannot be made deterministic, it must be recorded `NOT_RUN` (not `SKIP`, not `PASS`) with an instrumented-test follow-up; `AC-904.1`/`904.2` would then be `UNVERIFIED`, blocking `G4`. |

---

## 5. Requirement → Oracle Coverage

| Requirement | Oracles | Coverage |
| :--- | :--- | :--- |
| `REQ-UX-1` | `TEST-UX-501` | Full (shape) + partial (visual, human) |
| `REQ-UX-2` | `TEST-UX-502`, `TEST-UX-504` | Full for shape/text; visual partial |
| `REQ-UX-3` | `TEST-UX-503` | Full |
| `REQ-UX-4` | `TEST-UX-505` | Full *if* touch injection is deterministic (§4) |
| `REQ-UX-5` | `TEST-UX-510` | Full (existing + new) |
| `REQ-UX-6` | `TEST-UX-507`, `TEST-UX-509` | Full (state matrix) |
| `REQ-UX-7` | `TEST-UX-507` | Full |
| `REQ-UX-8` | `TEST-UX-506` | Full (shape) |
| `REQ-UX-9` | `TEST-UX-504`, `TEST-UX-508` | Partial: semantics yes, speech no |
| `REQ-UX-10` | `TEST-UX-508` | Full (inertness provable) |
| `REQ-UX-11` | `TEST-UX-509`, `TEST-UX-511` | Full |

**No requirement is covered by zero oracles.** `REQ-UX-9` is the only one with a knowingly partial coverage class, recorded as `GAP-01` in the accessibility matrix.

---

## 6. Policy check mapping and test discovery (adoption erratum)

At `68d2aea811b554a3a9dff4f9b02fe88394fd4c80`, required `local-android-unit-tests` invokes the Gradle adapter for `testLocalUnitTest`. Shared JVM oracles run in the existing debug, pilot and local variant tasks. Local-only lifecycle and consent behavior in `TEST-UX-510` runs in the local task. For `TEST-UX-511`, audit the diff for the positive assertion delta and verify execution of the enclosing method on the exact candidate.

The standalone invocation of the registered argv on the baseline application produced 180 passing tests, zero failed, errored or skipped. Fresh JUnit XML reported all four cases in `com.weback.robot.app.local.LocalLifecycleTeardownTest`, including `connectingTeardownWithin1000msConsentResetsOnIdleOrDisconnectedTransitionsAndReplayPlayDisabledWhilePlaying`, which contains the line 493 Stop Live action. The local task also discovered shared `LocalMapTruthfulnessUiTest` and `LocalReplayViewerTest`. XML SHA-256 for the lifecycle suite was `6826bf7c90a678e2231b1746db0556ff3fca40d9f5a851b63fe4812f937cd6ad`.

On the implementation candidate, retain the existing required check, require the named case in fresh XML and the +2 assertion diff, and keep independent review. Missing discovery blocks the claim. The superseded two-run manual workaround and policy transition have no basis. Human visual and TalkBack evidence remains separately scoped in §§2–4. This baseline discovery run took 3m18s outside the harness. The registered check has a 180 s timeout. Candidate gate execution remains outstanding.

## 7. Verification Integrity Statement

1. No existing assertion is deleted, disabled, `@Ignore`d, or commented out. The **single** permitted modification is `LocalLifecycleTeardownTest.kt:493`, and it is **assertion-positive** (`UX001_WIREFRAMES.md` §5.3, enforced by `TEST-UX-511` + `AV-07`).
2. No golden fixture or snapshot is updated.
3. No oracle computes its expectation by re-invoking the code under test (`C-004`): geometry expectations come from the formulae in `UX001_DESIGN.md` §6, label expectations from `LocalMapUiState` field values, and tag expectations from the static inventory at `68d2aea`.
4. `SKIP`, `ERROR`, `NOT_RUN`, `TIMEOUT` are recorded as such and block `G4` (`C-012`). A dirty worktree blocks candidate verification.
5. The verification agent for UX-001 must be independent of the implementation agent (`C-007`); the author of this plan cannot sign off its own implementation.

---

## 8. Exit Criteria for `G4` (when implementation is eventually authorized)

- `TEST-UX-501` shape assertions green; Tier-3 visual review recorded with reviewer identity.
- `TEST-UX-502` … `TEST-UX-508` green, including every `AV-01`…`AV-08` negative control.
- `TEST-UX-509`, `TEST-UX-510`, `TEST-UX-511` green.
- All pre-existing suites green, with `LocalLifecycleTeardownTest` showing a **net-positive** assertion count.
- Zero files outside `UX001_ALLOWED_PATHS.json` modified.
- Any `NOT_RUN` item listed explicitly in the evidence report and blocking the gate rather than being waived.

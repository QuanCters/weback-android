# UX-001 Checkpoint — Design Deliverable Status

- **Change ID:** `UX-001`
- **Document ID:** `UX001-CHK-01`
- **Revision:** `1.0.0`
- **Base Commit:** `68d2aea811b554a3a9dff4f9b02fe88394fd4c80`
- **Branch:** `spec/UX-001-map-viewer`
- **Worktree:** `.worktrees/ux-001-spec`
- **Date:** 2026-11-29
- **Status:** `SPEC COMPLETE — AWAITING G0/G1`

---

## 1. Final Verdict

```text
UX001_SPEC_READY_FOR_APPROVAL
```

**The adoption erratum in §6 corrects condition 3. Qualified by four binding conditions** (§6). Without them the verdict reverts to `UX001_SPEC_CHANGES_REQUIRED`.

---

## 2. What Was Delivered

All ten requested deliverables, plus the two machine-readable companions they depend on. Ten in the pack, one of which is JSON, plus the JSON scope file — i.e. the requested set is complete and nothing extra was invented beyond what the artifacts require.

| # | Deliverable | Location | Lines / size | Purpose |
| ---: | :--- | :--- | ---: | :--- |
| 1 | `UX001_CURRENT_UI_AUDIT.md` | `docs/engineering/UX-001/` | 12 findings + evidence ledger | Grounded audit of the current viewer, with a source line citation for every claim |
| 2 | `UX001_WIREFRAMES.md` | same | 11 wireframes, 6 window configurations | Structural wireframes with per-state field matrices |
| 3 | `UX001_REQUIREMENTS.md` | same | 11 requirements, 56 acceptance criteria | Traceable requirements + explicit non-goals + forbidden fabrications |
| 4 | `UX001_DESIGN.md` | same | 12 sections | Architecture, gesture model, truthfulness model, layout mathematics, component contracts |
| 5 | `UX001_ACCESSIBILITY_MATRIX.json` | same | 36 nodes, 16 contrast pairs, 4 font scales, 5 windows | Machine-readable accessibility contract |
| 6 | `UX001_VALIDATION.md` | same | 11 oracles, 8 anti-vacuity rules | Independent oracle plan with four-tier evidence separation |
| 7 | `UX001_TASKS.md` | same | 12 vertical slices | Task register with allowed paths, RED-first requirement, exit conditions |
| 8 | `UX001_ALLOWED_PATHS.json` | same | 9 allowed, 22 forbidden, 8 invariants | Closed scope allowlist |
| 9 | `UX001_INDEPENDENT_SPEC_REVIEW.md` | same | 20 verified claims, 15 findings | Independent review with a verification ledger and audit trail |
| 10 | `UX001_CHECKPOINT.md` | same | this file | Status, verdict, evidence index |

### 2.1 Why `docs/engineering/UX-001/` rather than `specs/changes/UX-001/`

Not a convenience choice — a verified constraint. `verification/checks/spec_validator.py` requires **every** directory under `specs/changes/` to contain `requirements.md`, `validation.md`, `tasks.md` and `traceability.json`, and exits non-zero otherwise. The required check `spec-hygiene` runs this validator. Placing a ten-file `UX001_*` pack with distinct filenames there would have **broken a required check** on any branch.

`docs/engineering/` is the repository's established home for pre-specification engineering artifacts (precedent: the `L01F*`, `L04A_S_*` and `INIT-001_*` documents already there).

**Verified:** `python3 verification/checks/spec_validator.py --repo-root .` → `Spec Hygiene Validation PASSED: 100% links valid, requirements traced.` (93 markdown files audited.)

---

## 3. Hard-Stop Compliance

Every prohibition in the change request, and how it was respected:

| Hard stop | Status | Evidence |
| :--- | :--- | :--- |
| No production implementation | **HONOURED** | `git diff --stat` on the branch touches zero `app/**` files |
| No real robot connections | **HONOURED** | No network call of any kind was made |
| No ADB | **HONOURED** | No `adb` invocation exists in this session |
| No APK installation or rebuild | **HONOURED** | No Gradle task executed; no artifact produced |
| No changes to trust policy | **HONOURED** | `LocalLanTrustPolicy`, `EndpointTrustPolicy`, manifests and `network_security_config` untouched; `PI-07` |
| No new permissions | **HONOURED** | No manifest edited |
| No changes to the `L05-R4` worktree | **HONOURED** | `sessions/27ece653-…` read for context only; no write |
| No merge | **HONOURED** | No merge performed; `main` untouched |

**Additional restraint:** no protected path (`policies/`, `verification/`, `.github/`, `gradle/`), no `MapViewModel.kt`, no `app/local/**`, no `domain/**`, no `protocol/**` was modified. `UX001_ALLOWED_PATHS.json` records these as `forbidden` with reasons, not merely as "not done this time".

---

## 4. Scope of Change Made (actual, not proposed)

```text
branch  : spec/UX-001-map-viewer
base    : 68d2aea811b554a3a9dff4f9b02fe88394fd4c80
files added   : 10 (all under docs/engineering/UX-001/)
files modified: 0
files deleted : 0
production code touched: none
```

The only pre-existing file this session touched was the creation of an isolated worktree (`.worktrees/ux-001-spec`). The primary working tree at `repository root` was never modified.

---

## 5. Approval Path Forward

```mermaid
graph LR
    A["G0 Scope<br/>Q-01..Q-06 resolved<br/>T2 tier accepted"] --> B["G1 Spec<br/>AC-901..911 accepted"]
    B --> C["G2 Design<br/>architecture + a11y approved"]
    C --> D["G3 Implementation Ready<br/>oracles + allowed paths signed"]
    D --> E["Tasks UX-T1..T12"]
    E --> F["G4 Verification<br/>11 oracles + Tier-3 packages"]
```

### 5.1 Promotion to a validated change spec (required before implementation)

The proposed adoption ADR recognizes this complete detailed contract directly. The following is the historical pre-adoption promotion route.

To become an implementable `specs/changes/UX-001/` change spec, the pack must be restructured into the validator's canonical shape:

| Canonical file | Derived from |
| :--- | :--- |
| `requirements.md` | `UX001_REQUIREMENTS.md` (verbatim; `REQ-UX-*` / `AC-9xx.y` IDs unchanged) |
| `design.md` | `UX001_DESIGN.md` |
| `tasks.md` | `UX001_TASKS.md` (already uses `Task UX-Tn` headings, discoverable by the validator) |
| `validation.md` | `UX001_VALIDATION.md` (already declares 11 `TEST-UX-*` tokens) |
| `traceability.json` | **New.** Must map all 56 `AC-9xx.y` IDs to `task_id`, `verification_check_id` and `validation_test_id`. Only `PLANNED` status is permissible — `VERIFIED` is impossible before implementation and would be a fabricated claim. |
| `proposal.md`, `risk-assessment.md` | Adapt from `UX001_REQUIREMENTS.md` §1–§2 |
| `regression-backlog.md` | From `UX001_CURRENT_UI_AUDIT.md` §3 |

Because `UX001_TASKS.md` and `UX001_VALIDATION.md` already emit the tokens the validator scans for, and the requirement/AC ID blocks are already collision-free (`REQ-UX-*` is unused; `AC-901`…`AC-911` is above the highest existing block, `AC-467`), promotion is mechanical rather than semantic. It is nevertheless a **separate, approval-gated step** and was deliberately not performed here: creating `specs/changes/UX-001/` now would add an unapproved change spec to the repository's active set and change what `spec-hygiene` audits.

---

## 6. Binding Conditions on the Verdict

| # | Condition | Owner | If unmet |
| ---: | :--- | :--- | :--- |
| 1 | Resolve `Q-01`…`Q-06` (`UX001_REQUIREMENTS.md` §6) | Product Owner | `G1` cannot be granted |
| 2 | Accept `T2` with the three voluntary `T3`-grade controls | Product Owner | Tier ambiguity blocks `G0` |
| 3 | Require fresh candidate XML for the adapted lifecycle method and the assertion-positive diff (corrected validation §6) | Implementer + independent verifier | Missing discovery blocks the local evidence for AC-911.2 |
| 4 | Any test change beyond `LocalLifecycleTeardownTest.kt:493` requires a pre-committed amendment with a no-weakening proof | Lead Maintainer | Reverts verdict to `CHANGES_REQUIRED` |

---

## 7. Known Limitations (stated, not hidden)

| Limitation | Class | Consequence |
| :--- | :--- | :--- |
| No pixel measurement; all dp values are analytic | `ESTIMATED` | `TEST-UX-501` Tier-3 must confirm before any claim of "no wrapping" is made |
| Gesture-arbitration mechanism unproven | `UNVERIFIED_MECHANISM` | `UX-AUD-11`, `TEST-UX-505` establishes behaviour rather than asserting cause |
| No accessibility tree captured; traversal is design intent | `DESIGN_TARGET` | `GAP-01`; a human TalkBack pass is a `G5` activity |
| Dynamic colour contrast unverified | `GAP-02` | Baseline theme AA-passing at `>= 5.01:1`; dynamic theming is platform behaviour |
| `OBS-001` specification does not exist at base | `NOT_FOUND` | `UX-T11` defines only an inert reserved slot; no diagnostics logic is specified |
| No device/ADB evidence at all | `Tier-4 NOT_RUN` | By instruction, not by omission |

---

## 8. Evidence Index

| Evidence | How to reproduce |
| :--- | :--- |
| Current layout structure | `git show 68d2aea:app/src/main/java/com/weback/robot/ui/map/MapScreen.kt \| sed -n '103,178p'` |
| Fixed raster height | `git show 68d2aea:…/MapCanvas.kt \| sed -n '99,101p'` |
| 38 declared / 32 asserted / 6 unasserted tags | regex extraction over `MapScreen.kt` + `MapCanvas.kt`, cross-referenced with `app/src/test*` |
| 58 map-screen scroll chains over 15 tags | per-file `performScrollTo` extraction (72 total − 14 Dashboard) |
| `STALE` label masking | `git show 68d2aea:…/MapViewModel.kt \| sed -n '232,266p'` |
| `canStopLive` true during `STALE` | same file, lines `191-196` and `220` |
| Exact-match assertion default | `javap` on `AssertionsKt.assertTextContains$default` (Compose UI 1.7.5) |
| Contrast ratios | WCAG 2.1 formula applied to `ui/theme/Color.kt`; all 16 pairs listed in the matrix |
| `R3-FIND-03`, `R3-FIND-02` classifications | `sessions/041729aa-…/L05_R3_RESIDUAL_FINDINGS_REGISTER.json` |
| `Stop Live` unreachable evidence | `sessions/041729aa-…/L05_D1_ROOT_CAUSE_REPORT.md` §2 Phase E |
| Live session with status off-screen | `sessions/fef3e52c-…/L05_D2_ROOT_CAUSE_REPORT.md` touch/scroll row |
| CI local discovery | Required local-android-unit-tests and fresh baseline JUnit XML, recorded in corrected validation §6 |
| Spec hygiene | `python3 verification/checks/spec_validator.py --repo-root .` → `PASSED` |

---

## 9. Publication

Sanitized copies of this pack are published to the session artifact directory:

```text
sessions/0f178ac3-de55-4b79-a362-05311f369010/fct-004c-candidate/
```

**Sanitization applied before publication:**

- No credentials, tokens, keys, or account identifiers.
- No real LAN addresses. The only IPv4 literals in the pack are repository test fixtures (`192.168.10.20`, `192.168.1.252`, `10.0.0.1`, `172.16.0.1`, `8.8.8.8` as an *invalid* example) and loopback-free doc placeholders.
- No household raster, floor plan, pcap, or capture bytes. All raster depictions are `░▒▓` block glyphs; the `104×84` dimension reference is synthetic and carries no pixels.
- No raw `Throwable`, socket message, SSID, or BSSID.
- No production source excerpts beyond short, necessary line citations from public repository files.

A scan for IPv4-shaped strings across the pack returned only repository-sanctioned fixtures and version numbers.

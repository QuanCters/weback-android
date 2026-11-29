# OBS-001 — Independent Specification Review

- **Document ID:** `SPEC-REVIEW-OBS001`
- **Subject:** `specs/changes/OBS-001/` at revision `1.0.0`, base commit
  `68d2aea811b554a3a9dff4f9b02fe88394fd4c80`
- **Review type:** Independent specification review (`G5`-style, pre-implementation)
- **Required by:** the OBS-001 change brief ("Obtain independent specification review"),
  [Constitution C-003/C-007](../../constitution.md), and [policies/quality-gates.md](../../../policies/quality-gates.md) §2 `G5`.

---

## 1. Review Method and Independence

**Independence statement.** The review was performed by three separate review passes that did not author
the specification. Pass 1 produced the adversarial fact-check and privacy findings; Pass 2 verified the
remediation of Pass 1's findings and searched for defects introduced by those fixes; Pass 3 (this record)
re-verified every numeric and traceability invariant programmatically against the base tree.

**What the reviewers could and could not do:**
- Read every file in `specs/changes/OBS-001/`, the base source tree, `specs/constitution.md`,
  `specs/changes/LOC-001/`, and `policies/`.
- Execute `python3 verification/checks/spec_validator.py` and `sha256sum`.
- **Not** modify any file (read-only mandate).
- **Not** execute any build, test, APK step, ADB command, or hardware interaction (hard stop honoured).

**Basis for factual verification.** Every `AVAILABLE_NOW` / `DERIVABLE` / `REQUIRES_FUTURE_INSTRUMENTATION`
verdict was checked against the actual file content at the cited line. No claim was accepted on the
author's assertion.

---

## 2. Findings and Dispositions

### 2.1 Pass 1 — findings raised

| ID | Severity | Finding | Disposition |
| :--- | :--- | :--- | :--- |
| `P1-1` | **P1** | `AC-603.5` omitted `AC-508.2`'s `FIX-05` clause requiring `SecretRedactor.kt` and `SecretRedactorTest.kt` to be completely unmodified; `SecretRedactor.kt` was neither hash-pinned nor forbidden, so the spec's claim that it "relaxes none of it" was false | **FIXED** — `AC-603.5` now requires byte-identity of both files; both are SHA-256 pinned in `validation.md` §3; both are in `OBS001_ALLOWED_PATHS.json` `forbidden_paths`; a non-waivable escalation rule was added |
| `P1-2` | **P1** | `AC-508.2`'s raster retention caps (`1` `RasterSnapshot` `<= 1_048_576` B, `1` in-progress frame `<= 2_097_152` B, `1` `ImageBitmap` per frame generation) had no OBS-001 criterion or oracle | **FIXED** — new `AC-603.6` + `TEST-OBS-635`; `domain/map/` and `MapCanvas.kt` (the tree's only per-generation `ImageBitmap` cache) are now `forbidden_paths` and hash-pinned |
| `P1-3` | **P1** | Adding `terminalBytesConsumed`/`terminalFramesDelivered` to `LocalMapRepositoryState` was presented as an OBS-001 clarification, but `LOC-001/design.md:287` ("Allowed Fields Only") enumerates no byte/frame total, making it an `LOC-001` amendment | **FIXED** — `design.md` §3.2 is now headed `LOC-001 AMENDMENT REQUIRED`, cites the exact `LOC-001` line, states the `T4` dual-approval requirement, and specifies the `12`-field fallback |
| `P1-4` | **P1** | `AC-602.2` said the oracle asserts values "exactly as delivered by `HoslamFinishResult.EndOfStream`", which derives the expectation from the system under test — a `C-004` violation | **FIXED** — `AC-602.2` now requires a hand-built byte stream with self-computed length/frame constants and explicitly forbids reading the golden from `HoslamFramer`/`HoslamFinishResult` |
| `P1-5` | **P1** | `sessions/<own_conversation_id>/` was allowed with `artifact_publish_only` while escalation rule 1 escalated "any disk persistence of diagnostics" to `T4` — a direct contradiction | **FIXED** — `escalation_rules_precedence_note`, a `clause_precedence` field on the `sessions/` entry, and the entry's rationale now state unambiguously that the path governs specification artifacts only and does not authorize runtime diagnostic data |
| `P2-1` | P2 | Design table cited nonexistent fields `state.terminalByteCount` / `state.terminalFrameCount` | **FIXED** |
| `P2-2` | P2 | `AC-603.2` probe set omitted IPv6 and header classes that `LOC-001/design.md:280,283` prohibit | **FIXED** — prohibited classes now name IPv6 and headers explicitly; the requirement states exactly where it is stricter and where it restates rather than duplicates |
| `P2-3` | P2 | `sessionGeneration` was a correlating value not carved out of `AC-603.4`'s identifier prohibition | **FIXED** — explicit carve-out with a stated rationale (per-process monotonic counter that resets on process death) plus an oracle assertion |

### 2.2 Pass 2 — defects introduced by, or surviving, the Pass 1 remediation

| ID | Severity | Finding | Disposition |
| :--- | :--- | :--- | :--- |
| `N-1` | **P1** | `SecretRedactor` entries had been added to `validation.md` and `requirements.md` but **not** to `OBS001_ALLOWED_PATHS.json` `forbidden_paths` | **FIXED** — both entries present; verified by programmatic check |
| `N-2` | P2 | `OBS001_ALLOWED_PATHS.json` `verification_bindings` still reported `34`/`34` | **FIXED** — now `35`/`35` |
| `N-3` | P2 | `tasks.md` said `20` hash constants and `22` pinned files while `validation.md` said `22` / then `34`+`4` | **FIXED** — both now `38` hash rows (`34` immutable + `4` diff-audited base hashes) |
| `N-4` | P2 | `tasks.md` T7 said the full suite is `TEST-OBS-601`..`634`, excluding the new `TEST-OBS-635` | **FIXED** — `..635` |
| `N-5` | **P1** | `TEST-OBS-625` claimed `5` manifest/security hash values but only `3` were pinned — the oracle was unsatisfiable | **FIXED** — all `5` pinned, and `AC-608.1` now enumerates them |
| `N-6` | **P1** | `AC-603.6`'s claimed proof was false: the `ImageBitmap` cache lives in `MapCanvas.kt`, which was not forbidden; `domain/map/` was forbidden as a directory but had only `1` of `4` files hash-pinned | **FIXED** — `MapCanvas.kt` forbidden + pinned; all `4` `domain/map/` files pinned; `AC-603.6` now names all three independent facts |
| `N-7` | P2 | `AC-604.2` named `4` files but prescribed a directory-level diff covering `8` unpinned files | **FIXED** — `AC-604.2` now enumerates all `13` files with individual recorded hashes |
| `N-8` | P2 | `AC-601.2` listed `12` mutator tokens; `forbidden_tokens.mutators` carried `10` | **FIXED** — token list now `12` |
| `N-9` | **P1** | `TEST-OBS-626` (the sole enforcer of `AC-608.2`, the allowlist, and the `P1-1`/`P1-5` controls) appeared in no task's scope; `DiagnosticExportContractTest.kt` was not in `allowed_write_paths` | **FIXED** — `TEST-OBS-626` assigned to T1 (created) and T7 (re-run); the test file added to the allowlist; T6 re-runs the audit |
| `N-10` | P2 | `tasks.md` aggregate counts stale (`12` test files vs `16`; `<= 22` total vs `27`) | **FIXED** — recomputed programmatically: `17` new test files, `<= 27` (`<= 29` with both conditionals) |
| `N-11` | P2 | `proposal.md` §7 asserted `spec_validator.py` exits `0`, which was untrue while the two last-written deliverables were absent | **FIXED** — now scopes the permitted residual to those two self-references |
| `N-12` | P3 | `OBS001_UI_PROPOSAL.md` rendered `terminal_bytes` / `terminal_frames`, diverging from the export contract | **FIXED** — now `terminal_bytes_consumed` / `terminal_frames_delivered` |
| `N-13` | P2 | 8 acceptance criteria had `Stage Owner` disagreeing with `traceability.json.implementation_task` | **FIXED** — all `35` now agree; verified programmatically |
| `N-14` | P3 | Heading typo "Task Grapes" | **FIXED** — "Task Graph" |

### 2.3 Pass 3 — final invariant verification (all programmatic, on the committed tree)

| Invariant | Result |
| :--- | :--- |
| Acceptance criteria in `requirements.md` | `35` |
| `traceability.json` `acceptance_criteria` entries | `35` |
| Distinct `TEST-OBS-*` ids in `validation.md` | `35` |
| `AC` set equals traceability set, both directions | **PASS** |
| Traceability `validation_test_id` set equals declared test set | **PASS** |
| `Stage Owner` per AC equals `traceability.json.implementation_task` | **PASS**, `0` mismatches |
| Every `implementation_task` is a task declared in `tasks.md` | **PASS** (`OBS001-T1`..`T7`) |
| Every `verification_check_id` exists in `policies/checks.json` | **PASS** (`android-unit-tests`, `local-android-unit-tests`, `pilot-android-unit-tests`, `spec-hygiene`) |
| `spec_validator.py` traceability / ID-collision / link errors | **`0` traceability errors, `0` cross-spec ID collisions**; the only link errors are the two self-references to this document and `OBS001_CHECKPOINT.md`, which cannot exist before they are written |
| SHA-256 hash rows in `validation.md` §3 | `38` (`34` immutable + `4` diff-audited base) |
| Hash literals match `sha256sum` on the base tree | **PASS** (spot-verified on `SecretRedactor.kt`, `SecretRedactorTest.kt`, and all `4` `domain/map/` files) |
| `allowed_write_paths` file entries | `16` files across `2` directories + `10` single files |
| `forbidden_paths` entries | `28` |
| `escalation_rules` | `10` |
| `forbidden_tokens` group sizes | raster `7`, live-byte `5`, wall-clock `8`, identifier `10`, persistence `17`, network `11`, telemetry `8`, mutators `12` |
| Every audit `path:line` citation | **PASS** after `2` corrections (see §2.4) |

### 2.4 Citation corrections found and applied

The audit document contained `32` distinct `path:line` citations. `30` were exact on first writing; `2`
were wrong and were corrected:

| Citation | Original | Corrected | Why |
| :--- | :--- | :--- | :--- |
| `LocalDiagnosticSanitizer.kt` `when` mapping | `:13-18` | `:11-14` | The file is `15` lines; the cited span ran past EOF |
| `LocalDiagnosticSink` interface | `:16-21` | `:6-10` | `:16-21` is the `LocalDiagnosticLogger` constructor, not the interface |

A third range (`MapScreen.kt`) was adjusted from `:130-135` to `:129-136` for exactness.

### 2.5 Reviewer challenge accepted but not actioned

Pass 1 argued that `sessionGeneration` is a correlation identifier and therefore should be prohibited
outright. The author's counter-position — accepted by the reviewer — is that `sessionGeneration` is the
**only** mechanism by which a reader can tell whether a terminal reason belongs to the session being
inspected, and it resets to `0` on every process start, so it cannot link two sessions or two devices.
The carve-out in `AC-603.4` plus its oracle assertion is the compromise; the reviewer accepted it as
sound. This is recorded because a future reader may re-raise it.

---

## 3. Review Verdict Summary

| Perspective | Verdict | Notes |
| :--- | :--- | :--- |
| **Correctness** | **PASS** | All `32` citations exact after `2` corrections; all `AVAILABLE_NOW` verdicts match the base tree; the eight-way terminal discrimination (§7 of the audit) is complete for all `8` candidate reasons |
| **Privacy / security** | **PASS** | `REQ-OBS-603` is now verified to relax no `AC-508.2` clause; it is strictly stronger on `4` clauses and restates the raster caps explicitly |
| **Architecture** | **PASS** | Single projection, single sink, single label table; no second store; no new observation point in the stream pipeline |
| **Verification integrity** | **PASS** | `35` independent oracles, `1:1` with `35` criteria; bounds asserted as literals; expected values hand-authored; no existing test may be edited |
| **Scope / governance** | **PASS** | `28` forbidden paths, `10` escalation rules, `1` non-waivable rule; persistence explicitly deferred with an approval gate |

---

## 4. Residual Items Carried Forward to the Implementation Stage

These are **not** blockers for specification approval; they are conditions the implementer must respect.

1. **`LOC-001` amendment decision** (`design.md` §3.2) must be made before Task `T2` begins. Default if
   undecided: **drop** the two fields and implement `12`.
2. **Label-table extraction approval** (`design.md` §4.2) must be made before Task `T6`. Default if
   undecided: **enum-only rendering**.
3. **Export delivery channel** (`design.md` §6.2): clipboard is the default; a share-sheet variant needs
   explicit approval.
4. **`R-01`/`RR-13`** must remain visible in the product's own disclosure copy. If implementation softens
   the disclosure wording, the reviewer must be recalled.
5. **Token scans are tripwires**, not proofs. This limitation is declared in `validation.md` §7.1 and
   accepted; it must not be upgraded to a stronger claim in any implementation report.

---

## 5. Sign-off

**Verdict: `OBS001_SPEC_READY_FOR_APPROVAL`**

Conditions:
- No unresolved `P0` findings: **none were raised**.
- No unresolved `P1` findings: **all `8` P1 findings (`P1-1`..`P1-5`, `N-1`, `N-5`, `N-6`, `N-9`) fixed
  and re-verified**.
- All `P2`/`P3` findings fixed **except** the three items in §4, which are carried forward as
  implementation preconditions rather than specification defects.

**Authority note.** This review is an AI-agent review performed under
[Constitution C-007](../../constitution.md). It **cannot** approve the specification, grant a waiver, or
authorize implementation. Approval remains with the Product Owner (`G0`/`G1`) and Lead Maintainer
(`G2`/`G3`).

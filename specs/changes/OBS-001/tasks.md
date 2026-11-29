# OBS-001 — Implementation Tasks

The [batch approval register](../../product/approval-register.md) proposes the reviewed §3.2 fallback. On acceptance, apply the 12-field scope, enum-only labels and clipboard delivery. The 14-field table and EOF oracle below describe the conditional T4 alternative.

- **Document ID:** `SPEC-TASKS-OBS001`
- **Risk Tier:** `Proposed T3 (High)`
- **Status:** `PLANNED` — **zero tasks are authorized for execution by this document.**
  Each task requires `G2` (design) and `G3` (implementation-ready) exit plus the Lead Maintainer's
  go-ahead ([policies/quality-gates.md](../../../policies/quality-gates.md)).
- **Slicing rule:** every task is a vertical slice producing runnable, independently verifiable code
  ([Constitution C-005](../../constitution.md)). No task is a horizontal layer.
- **Precondition for every task below:** the `LOC-001` amendment in [design.md §3.2](design.md#32-the-one-additive-accessor-terminal-byteframe-counts-loc-001-amendment-required)
  is either approved (`T4`, Product Owner + Lead Maintainer) or explicitly dropped. If dropped, tasks
  `T2`/`T4` and the oracles `TEST-OBS-605` are rescoped to `12` summary fields.

---

## 1. Task Graph

```mermaid
flowchart LR
    T1["Task OBS001-T1<br/>Baseline immutability oracles"] --> T2["Task OBS001-T2<br/>DiagnosticSummary + from()"]
    T2 --> T3["Task OBS001-T3<br/>Privacy oracles + reflection contract"]
    T2 --> T4["Task OBS001-T4<br/>Export formatter + determinism"]
    T3 --> T5["Task OBS001-T5<br/>Generation fencing + export integration"]
    T4 --> T5
    T5 --> T6["Task OBS001-T6<br/>Inspector UI + disclosure + bounds"]
    T6 --> T7["Task OBS001-T7<br/>Full verification + review package"]
```

`T1` first is deliberate: the immutability oracles must exist **before** any source is touched, so a
later accidental edit to `ReceiveOnlyTcpSource`, `SecretRedactor`, or `MapCanvas` fails immediately rather
than being discovered in review.

---

## Task OBS001-T1 — Baseline Immutability Oracles

**Goal:** make the "no change to live TCP / codec / replay / privacy redactor / raster cache" claim
machine-checkable before any production code exists.

**Scope (write):**
- `app/src/test/java/com/weback/robot/security/OBS001BaselineImmutabilityTest.kt` (new)
- `app/src/testLocal/java/com/weback/robot/security/OBS001AllowedPathsAuditTest.kt` (new — the
  `AC-608.2` path audit, created here so the allowlist is enforced from the first task onward)

**Content:**
- `38` hand-recorded SHA-256 constants from
  [`validation.md` §3](validation.md#3-baseline-hashes-immutable-reference): `34` immutable files plus `4`
  base hashes for the diff-audited files.
- One `@Test` per file group: `AC-604.1` (`src/local` trio), `AC-604.2` (`protocol/local` +
  `domain/map`, `13` files), `AC-608.1` (`5` manifest/security surfaces), `AC-603.5`
  (`SecretRedactor.kt` + `SecretRedactorTest.kt`), `AC-603.6` (`domain/map` quartet + `MapCanvas.kt`).
- A `uses-permission` count assertion on `app/src/local/AndroidManifest.xml` equal to literal `1`.
- The path audit reads `OBS001_ALLOWED_PATHS.json` and asserts every file changed since the base commit
  matches an `allowed_write_paths` entry and no `forbidden_paths` entry — except where an explicit
  `path_except` clause applies.

**Oracle:** `TEST-OBS-611` (hash half), `TEST-OBS-612`, `TEST-OBS-613`, `TEST-OBS-625`, `TEST-OBS-626`,
`TEST-OBS-635` (hash half).
**Exit criteria:** all pass on the **untouched** base tree; every hash literal matches `sha256sum` output
exactly; the path audit reports `0` violations when no file has changed.

**Explicit non-scope:** no production edit, no Gradle edit, no manifest edit.

---

## Task OBS001-T2 — `DiagnosticSummary` and `from()`

**Goal:** the pure, closed, read-only projection.

**Scope (write):**
- `app/src/main/java/com/weback/robot/app/local/diagnostics/DiagnosticSummary.kt` (new)
- `app/src/main/java/com/weback/robot/app/local/diagnostics/DiagnosticExports.kt` (new — holds
  `enum class DiagnosticExportRejection { STALE_GENERATION, EMPTY_SUMMARY }`)
- `app/src/main/java/com/weback/robot/app/local/LocalMapModels.kt` (**only if the §3.2 amendment is
  approved**): `+ val terminalBytesConsumed: Long? = null`, `+ val terminalFramesDelivered: Long? = null`
- `app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt` (**only if approved**): populate
  the two fields in the existing `HoslamFinishResult.EndOfStream` branch of `handleEndOfStreamLocked`;
  leave every other branch and every transition method untouched
- `app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticSummaryContractTest.kt` (new)
- `app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticSummaryTerminalCoverageTest.kt` (new)

**Content:**
- The `14`-field data class exactly as [design.md §3.1](design.md#31-diagnosticsummary-the-closed-allowlist)
  (`12` fields if §3.2 is dropped).
- `DiagnosticSummary.Companion.from(state, sessionAnchorMs, nowMs)` exactly as
  [design.md §4.1](design.md#41-diagnosticsummaryfrom).

**Oracle:** `TEST-OBS-601`, `TEST-OBS-603`, `TEST-OBS-604`, `TEST-OBS-605`, `TEST-OBS-606`.
**Exit criteria:**
- Field-set equality oracle passes (`14` or `12` names, per the amendment decision).
- `14`-row terminal table passes, with `terminalBytesConsumed`/`terminalFramesDelivered` `null` on `12`
  of `14` rows and non-null only on `REMOTE_EOF` and `EOF_BEFORE_FIRST_MAP`, with expected values
  **hand-computed** from a hand-built byte stream (`AC-602.2`).
- **`LocalMapRepositoryTest` and `LocalTimeoutAndEofTest` still pass with unmodified assertion bodies** —
  the gate proving the additive fields are behaviour-neutral.

**Risk note:** the two `LocalMapModels.kt`/`LocalMapRepository.kt` edits are the highest-risk part of
OBS-001 because they touch `LOC-001`-owned types. See
[design.md §3.2](design.md#32-the-one-additive-accessor-terminal-byteframe-counts-loc-001-amendment-required).

---

## Task OBS001-T3 — Privacy Oracles and Reflection Contract

**Goal:** prove the projection cannot carry prohibited data, by construction.

**Scope (write):**
- `app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticSummaryPrivacyReflectionTest.kt` (new)
- `app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticInspectorSensitiveDataExclusionTest.kt` (new)
- `app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticInspectorNoRasterAccessTest.kt` (new)
- `app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticInspectorNoIdentifiersTest.kt` (new)

**Content:**
- Reflection predicate set: `String`, `Throwable`-assignable, `ByteArray`, `CharArray`, `ByteBuffer`,
  `InetAddress`-assignable, `SocketAddress`-assignable, `RasterSnapshot`, `RawHoslamFrame`, `HoslamFrame`,
  `LocalCodecError`, `java.io.File`.
- `6` probe literals injected into the driving fixture: an RFC1918 address, an `ip:port` form, a MAC, an
  SSID, a JWT, a password.
- `sessionGeneration` carve-out assertion (`AC-603.4`): two independently constructed repositories must
  both begin at the same generation value, proving it is not a stable identifier.
- Token lists exactly as enumerated in `OBS001_ALLOWED_PATHS.json` `forbidden_tokens`.

**Oracle:** `TEST-OBS-607`, `TEST-OBS-608`, `TEST-OBS-609`, `TEST-OBS-610`, `TEST-OBS-635` (reflection
half).
**Exit criteria:** all pass; the probe-literal test drives the repository through **every**
`LocalMapConnectionState` and **every** `LocalMapTerminalReason`, asserting zero occurrences in both the
rendered summary text and the export text.

---

## Task OBS001-T4 — Export Formatter and Determinism

**Goal:** the bounded, deterministic, user-initiated export.

**Scope (write):**
- `app/src/main/java/com/weback/robot/app/local/diagnostics/DiagnosticSummaryFormatter.kt` (new)
- `app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticExportFormatTest.kt` (new)
- `app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticExportContractTest.kt` (new)
- `app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticNoPersistenceScanTest.kt` (new)
- `app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticNoNetworkInitiationTest.kt` (new)
- `app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticInspectorReadOnlyScanTest.kt` (new)

**Content:**
- `OBS001-EXPORT-V1` header, key-tagged lines, closed-enum/integer/`NULL` values
  ([design.md §6.1](design.md#61-form)).
- Total cap `131_072` chars, history `200` lines x `512` chars, deterministic oldest-first truncation
  with `truncated=true`.
- Operator-label normalisation: `<= 64` chars, `[A-Za-z0-9 _.-]`, newline removal, `_` substitution.
- Formatter signature accepts **only** `DiagnosticSummary` and `List<String>` — no `Context`.

**Oracle:** `TEST-OBS-602`, `TEST-OBS-620`, `TEST-OBS-621`, `TEST-OBS-622`, `TEST-OBS-623`,
`TEST-OBS-624`, `TEST-OBS-628`, `TEST-OBS-629`, `TEST-OBS-630`, `TEST-OBS-631`.
**Exit criteria:**
- Hand-written expected export for a hand-built state matches byte-for-byte (`TEST-OBS-628`).
- `100` invocations byte-identical (`TEST-OBS-630`).
- All four hostile labels normalised without line-structure break (`TEST-OBS-631`).
- `17` persistence token results, `11` network tokens, `8` telemetry tokens, `12` mutator tokens, `7`
  raster tokens, `8` wall-clock tokens, `5` live-byte tokens, and `10` identifier tokens all report `0`.

---

## Task OBS001-T5 — Generation Fencing and Export Integration

**Goal:** guarantee a summary is never attributed to the wrong generation.

**Scope (write):**
- `app/src/main/java/com/weback/robot/ui/map/DiagnosticInspectorViewModel.kt` (new)
- `app/src/test/java/com/weback/robot/ui/map/DiagnosticGenerationIsolationTest.kt` (new)

**Content:**
- ViewModel holds the captured `sessionGeneration` alongside the summary.
- Export request path: re-read live generation, compare, reject with
  `DiagnosticExportRejection.STALE_GENERATION` on mismatch (`AC-605.2`).
- **No** repository mutator is called (`AC-601.2`).

**Oracle:** `TEST-OBS-615`, `TEST-OBS-616`, `TEST-OBS-617`.
**Exit criteria:** all three pass; `TEST-OBS-617`'s scripted sequence produces exactly one terminal field
with `NONE` and the generation-1 reason appears only in `gen=1`-tagged history.

---

## Task OBS001-T6 — Inspector UI, Disclosure, and Bounds

**Goal:** the screen, its non-scrolling header, its normative copy, and its memory hygiene.

**Scope (write):**
- `app/src/main/java/com/weback/robot/ui/map/DiagnosticInspectorScreen.kt` (new)
- `app/src/main/java/com/weback/robot/ui/map/LocalDiagnosticLabels.kt` (**conditional** — only if the
  [design.md §4.2](design.md#42-label-derivation-must-not-create-a-second-truth) extraction is approved)
- `app/src/main/java/com/weback/robot/ui/map/MapViewModel.kt` (**conditional**, delegation only)
- `app/src/main/java/com/weback/robot/ui/map/MapScreen.kt` (one action + one callback parameter)
- `app/src/main/java/com/weback/robot/MainActivity.kt` (one `rememberSaveable` + one branch)
- `app/src/main/res/values/strings.xml` (new string resources only; zero edits to existing strings)
- `app/src/test/java/com/weback/robot/ui/map/DiagnosticInspectorScreenTest.kt` (new)
- `app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticMemoryBoundsTest.kt` (new)

**Content:**
- Screen anatomy, tags, and copy exactly as [OBS001_UI_PROPOSAL.md](OBS001_UI_PROPOSAL.md) §3, §4 and §8.
- Header outside any scrollable container (`AC-610.2`).
- Zero raster rendering (`AC-603.3`).
- `ClipboardManager` copy action; **no** `FileProvider`, **no** `ACTION_SEND` file, **no** permission.

**Oracle:** `TEST-OBS-618`, `TEST-OBS-619`, `TEST-OBS-632`, `TEST-OBS-633`, `TEST-OBS-634`.
**Exit criteria:** all pass; `LocalMapTruthfulnessUiTest` and `OfflineLocalMapActivityNavigationTest` still
pass with unmodified assertion bodies; the `AC-608.2` path audit (`TEST-OBS-626`) re-run here reports `0`
violations for the four edited existing files.

**Explicit non-scope:** no theme change, no colour token change, no existing `testTag` rename.

---

## Task OBS001-T7 — Full Verification and Review Package

**Goal:** produce the `G4`/`G5` evidence bundle.

**Scope (write):** **documentation only**, under `specs/changes/OBS-001/` and the session artifact
directory. Zero source edits.

**Content:**
- Traceability status promotion (`PLANNED` -> `VERIFIED`) as each oracle lands.
- `OBS001_IMPLEMENTATION_REPORT.md` (new) with actual hashes, actual test identities from JUnit XML, and
  the actual changed-file list re-audited by `TEST-OBS-626`.
- Diff inspection record for the `4` diff-audited files, confirming added lines match the approved
  exceptions exactly.

**Oracle:** the full suite `TEST-OBS-601`..`TEST-OBS-635` (including the `AC-608.2` path audit
`TEST-OBS-626`) plus `python3 verification/run.py --lane candidate`.
**Exit criteria:**
- `15/15` policy checks pass (the current `policies/checks.json` set).
- `spec-hygiene` passes with zero link errors and zero untraced criteria.
- Diff scope audit passes: zero files outside `allowed_write_paths`, zero `forbidden_paths` touched.

**Explicit non-scope:** no merge, no release, no APK distribution decision.

---

## 2. Aggregate Scope Guard

| Category | Files | Note |
| :--- | :--- | :--- |
| New production Kotlin | `5` | `DiagnosticSummary.kt`, `DiagnosticExports.kt`, `DiagnosticSummaryFormatter.kt`, `DiagnosticInspectorViewModel.kt`, `DiagnosticInspectorScreen.kt` (+ `LocalDiagnosticLabels.kt` conditionally = `6`) |
| New test Kotlin | `17` | `T1`..`T7` oracles |
| Edited existing production | `4` | `LocalMapModels.kt` (+`2` nullable fields, **conditional**), `LocalMapRepository.kt` (one branch, **conditional**), `MapScreen.kt` (one action), `MainActivity.kt` (one branch) — plus `MapViewModel.kt` only if label extraction is approved |
| Edited existing resources | `1` | `app/src/main/res/values/strings.xml` (additive) |
| Edited existing tests | **`0`** | Hard rule (`C-008`) |
| Edited manifests / Gradle / `policies/` / `verification/` | **`0`** | Hard rule |
| **Total touched files** | **`<= 27`** (`<= 29` if both conditional label changes are approved) | Bounded, auditable |

If implementation discovers it needs more than `27` files, or any file in `forbidden_paths`, work
**stops** and this specification is amended rather than stretched
([`OBS001_ALLOWED_PATHS.json`](OBS001_ALLOWED_PATHS.json) `escalation_rules`).

---

## 3. Tasks Explicitly Not Created

Recorded so a reviewer can confirm the absence is intentional:

| Not a task | Why |
| :--- | :--- |
| Persist diagnostics across process death | Separate policy decision; [design.md §7](design.md#7-persistence-policy-decision-locked-default-off) `OBS001-D01` |
| Add a live received-byte counter | `REQUIRES_FUTURE_INSTRUMENTATION`; audit §6.1 |
| Refine `IO_FAILURE` into subtypes | Would touch `LocalDiagnosticSanitizer` privacy classifier; audit §6.2 |
| Add a dedicated policy check | `T4` protected-policy transition; `OBS001_ALLOWED_PATHS.json` |
| Add a share-sheet/file export | Requires `FileProvider`; rejected in [design.md §6.2](design.md#62-delivery) |
| Add a logcat bridge | Prohibited; `REQ-OBS-606` |
| Add a diagnostics endpoint | Prohibited; `REQ-OBS-607` |
| Fix the `L05-D2` disconnects | `L05_D2_ISSUE_NOT_REPRODUCED`; outside scope |
| Add correlation to router captures | `L05-R4` interference; hard stop |

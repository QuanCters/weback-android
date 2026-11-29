# OBS-001 — Technical Design

The [batch approval register](../../product/approval-register.md) proposes the reviewed §3.2 fallback. On acceptance, apply the 12-field scope, enum-only labels and clipboard delivery. The 14-field table and EOF oracle below describe the conditional T4 alternative.

- **Document ID:** `SPEC-DES-OBS001`
- **Risk Tier:** `Proposed T3 (High)`
- **Base Commit:** `68d2aea811b554a3a9dff4f9b02fe88394fd4c80`
- **Inputs:** [requirements.md](requirements.md) | [OBS001_CURRENT_OBSERVABILITY_AUDIT.md](OBS001_CURRENT_OBSERVABILITY_AUDIT.md) | [OBS001_THREAT_MODEL.md](OBS001_THREAT_MODEL.md)
- **Status:** `DESIGN_PROPOSED` — not implemented, not buildable in this stage.

---

## 1. Design Principle: Add a Reader, Not a Probe

OBS-001 introduces **zero** new observation points in the stream pipeline. Everything the Inspector
shows already flows through `LocalMapRepository.state` and `LocalDiagnosticSink.snapshotEntries()`.
The design is therefore entirely about **three pure adapters plus one UI surface**:

```mermaid
flowchart TB
    subgraph EXISTING["Existing (byte-identical after OBS-001)"]
        RS["ReceiveOnlyTcpSource<br/>src/local"]
        FR["HoslamStreamFramer<br/>HoslamFrameDecoder"]
        REPO["LocalMapRepository<br/>state: StateFlow"]
        SINK["LocalDiagnosticSink<br/>snapshotEntries(): List&lt;String&gt;"]
        VM["MapViewModel<br/>mapToUiState()"]
    end
    subgraph NEW["New (OBS-001)"]
        SUM["DiagnosticSummary<br/>pure model + from()"]
        EXP["DiagnosticSummaryFormatter<br/>pure export"]
        INSP["DiagnosticInspectorScreen<br/>Compose, read-only"]
        VMX["DiagnosticInspectorViewModel<br/>projects repo state"]
    end
    RS --> REPO
    FR --> REPO
    REPO --> VM
    REPO --> SUM
    SINK --> SUM
    REPO --> VMX
    SINK --> VMX
    VMX --> SUM
    SUM --> INSP
    SUM --> EXP
    INSP -->|"user gesture"| EXP
    EXP -->|"bounded text<br/>in memory only"| INSP
```

The only new edges are read edges. No existing edge is redirected, removed, or made conditional.

---

## 2. Source-Set Placement

Placement is dictated by `LOC-001`'s variant topology
([t4-transition-proposal.md §2](../LOC-001/t4-transition-proposal.md)) and by the fact that
`LocalDiagnosticSanitizer`/`LocalLanTrustPolicy` live in `src/local` while `LocalMapRepository` lives in
`src/main`.

| New unit | Source set | Reason |
| :--- | :--- | :--- |
| `DiagnosticSummary` (+ `from`) | `app/src/main/java/com/weback/robot/app/local/diagnostics/` | Depends only on `LocalMapRepositoryState` and `List<String>`; both are `src/main` types. Must be testable from common `app/src/test/` and visible to all variants' UI code paths without importing `src/local`. |
| `DiagnosticSummaryFormatter` | `app/src/main/java/com/weback/robot/app/local/diagnostics/` | Pure Kotlin; no `android.*`. Keeps `DomainPurityTest` unaffected because it is not in `com.weback.robot.domain`. |
| `DiagnosticInspectorViewModel` | `app/src/main/java/com/weback/robot/ui/map/` | Sibling of `MapViewModel`; same package, same `ViewModelProvider.Factory` idiom, same `collectAsStateWithLifecycle` usage. |
| `DiagnosticInspectorScreen` | `app/src/main/java/com/weback/robot/ui/map/` | Compose UI colocated with `MapScreen.kt`; reuses `WeBackTheme` and existing `testTag` conventions. |
| Tests | `app/src/test/java/com/weback/robot/app/local/diagnostics/` and `app/src/test/java/com/weback/robot/ui/map/` | Common source set runs in **all three** of `testDebugUnitTest`, `testPilotUnitTest`, `testLocalUnitTest`. This is deliberate: the inspector has zero `src/local` dependency, so its purity is provable in the offline variant too. |

**Explicitly not placed in `src/local`:** nothing in OBS-001 requires `java.net` or a trust policy, so no
new class enters the `LOCAL_LIVE_DEX_RULES` set. This keeps `apk_validator.py`'s offline/pilot DEX
policy satisfied without any policy edit.

**Explicitly not placed in `com.weback.robot.domain`:** `DomainPurityTest` forbids `androidx.*`/`kotlinx.*`
imports there; the Inspector ViewModel necessarily imports `androidx.lifecycle`.

---

## 3. Data Model

### 3.1 `DiagnosticSummary` — the closed allowlist

```kotlin
package com.weback.robot.app.local.diagnostics

import com.weback.robot.app.local.LocalCodecErrorCode
import com.weback.robot.app.local.LocalMapConnectionState
import com.weback.robot.app.local.LocalMapRepositoryState
import com.weback.robot.app.local.LocalMapTerminalReason
import com.weback.robot.protocol.local.LocalStreamFailureCode
import com.weback.robot.protocol.local.LocalTelemetrySourceKind

/**
 * Read-only, structurally bounded projection of one local session generation.
 * Field set is closed and asserted by reflection (AC-601.1): closed enums,
 * Int/Long, and their nullable forms only.
 */
data class DiagnosticSummary(
    val sourceKind: LocalTelemetrySourceKind,
    val connectionState: LocalMapConnectionState,
    val terminalReason: LocalMapTerminalReason,
    val codecErrorCode: LocalCodecErrorCode,
    val streamErrorCode: LocalStreamFailureCode?,
    val sessionGeneration: Long,
    val mapCount: Long,
    val auxCount: Long,
    val trajCount: Long,
    val lastFrameWidth: Int?,
    val lastFrameHeight: Int?,
    val sessionElapsedMs: Long,
    val terminalBytesConsumed: Long?,
    val terminalFramesDelivered: Long?
)
```

**Property-by-property justification** (each maps to an audit verdict):

| Field | Source expression | Audit verdict |
| :--- | :--- | :--- |
| `sourceKind` | `state.sourceKind` | `AVAILABLE_NOW` |
| `connectionState` | `state.connectionState` | `AVAILABLE_NOW` |
| `terminalReason` | `state.terminalReason` | `AVAILABLE_NOW` |
| `codecErrorCode` | `state.codecErrorCode` | `AVAILABLE_NOW` |
| `streamErrorCode` | `state.streamErrorCode` | `AVAILABLE_NOW` |
| `sessionGeneration` | `state.sessionGeneration` | `AVAILABLE_NOW` |
| `mapCount` / `auxCount` / `trajCount` | `state.mapCount` / `auxCount` / `trajectoryCount` | `AVAILABLE_NOW` |
| `lastFrameWidth` / `lastFrameHeight` | `state.currentSnapshot?.width` / `?.height` | `AVAILABLE_NOW` (integers only) |
| `sessionElapsedMs` | `elapsedMs() - sessionAnchorMs` | `DERIVABLE_WITHOUT_NEW_INSTRUMENTATION` |
| `terminalBytesConsumed` / `terminalFramesDelivered` | the two additive fields of §3.2 (names are `terminalBytesConsumed` / `terminalFramesDelivered` on `LocalMapRepositoryState`) | `DERIVABLE_WITHOUT_NEW_INSTRUMENTATION` |

**Deliberate omissions** and why:

- No `frameGeneration`. It duplicates `mapCount` for map frames and would create a second counter truth.
- No `mapAgeMs`. It is a *live* freshness value; the Inspector is a *terminal* artefact. Including it
  invites the reader to treat an old export as a live indicator.
- No `replayState`. It is meaningful only for synthetic replay, and the Inspector's motivating use case
  is live LAN. Including it would force the export schema to explain a second source kind's semantics.
- No `replayState`/`isLive`/`isStale` derived flags. They are presentation concerns derived from
  `(sourceKind, connectionState, replayState)` and belong in the label layer (§4.2), not in the model.

### 3.2 The one additive accessor: terminal byte/frame counts — **LOC-001 AMENDMENT REQUIRED**

> **Governance status: `ESCALATED_PENDING_LOC_001_AMENDMENT`.**
> `LocalMapRepositoryState` is an `LOC-001`-owned type whose field allowlist is enumerated normatively
> in `specs/changes/LOC-001/design.md:287` ("**Allowed Fields Only:** …"), and that enumeration does
> **not** include a byte or frame total. Adding one is therefore an **`LOC-001` acceptance-criterion
> amendment**, not an `OBS-001` clarification — even though it is additive, nullable, and
> behaviour-neutral. Per `OBS001_ALLOWED_PATHS.json` `escalation_rules`, it requires **`T4` dual
> approval (Product Owner + Lead Maintainer)** and lands as an `LOC-001` amendment.
>
> **If that approval is not granted, drop this section entirely.** The Inspector then has `12` summary
> fields instead of `14`; `AC-601.1`'s set loses `terminalBytesConsumed`/`terminalFramesDelivered`;
> `AC-602.2` and `TEST-OBS-605` are removed; `TEST-OBS-601` is rescoped; `traceability.json` is updated.
> The rest of OBS-001 is unaffected. This is the recommended default if approval is uncertain, because
> the two values are `DERIVABLE`, not `AVAILABLE_NOW` — losing them costs only the clean-EOF byte total.

`HoslamFinishResult.EndOfStream(framesDelivered, bytesConsumed)` already exists and is currently
discarded by `LocalMapRepository.handleEndOfStreamLocked`. If the amendment is approved, OBS-001 requires
an **additive** carrier:

```
LocalMapRepositoryState:
  + val terminalBytesConsumed: Long? = null
  + val terminalFramesDelivered: Long? = null
```

Populated in exactly one place — the `HoslamFinishResult.EndOfStream` branch of
`handleEndOfStreamLocked` — and reset to `null` everywhere a fresh state is constructed
(`startSessionWithActiveSourceLocked`, `transitionToIdleLocked`, `disconnectAndClearSnapshotLocked`,
`selectLiveLan`, `selectSyntheticReplay`, `transitionToCodecErrorLocked`,
`handleStreamFailureLocked`, `transitionToInFrameTimeoutLocked`, `transitionToFirstMapTimeoutLocked`,
`transitionToSessionCapReachedLocked`).

**Why this is not "new instrumentation":** the value is already produced by the framer and already
delivered to the repository; OBS-001 only stops throwing it away. No new read, no new counter, no new
call into `ReceiveOnlyTcpSource`, no timing change.

**Constraint:** these two fields must default to `null` and must **never** be set from a failed finish
(`HoslamFinishResult.Failed`), because a failed finish has no trustworthy byte total.

### 3.3 History is passed through, never re-serialized

`DiagnosticSummary.from` takes `entries: List<String>` **separately**. The summary does not contain the
history, so the history never becomes part of the reflection-checked field set, and the Inspector cannot
accidentally gain a `String` field that would fail `AC-603.1`.

---

## 4. Projection and Label Semantics

### 4.1 `DiagnosticSummary.from`

Signature:

```kotlin
fun DiagnosticSummary.Companion.from(
    state: LocalMapRepositoryState,
    sessionAnchorMs: Long,
    nowMs: Long
): DiagnosticSummary
```

Rules:

1. Every field is read from the **same** `state` argument (single-read discipline; `AC-605.1`).
2. `sessionElapsedMs = (nowMs - sessionAnchorMs).coerceAtLeast(0L)`. Both are monotonic.
3. If §3.2 is approved: `terminalBytesConsumed`/`terminalFramesDelivered` are copied only when
   `state.connectionState == DISCONNECTED &&
   (state.terminalReason == REMOTE_EOF || state.terminalReason == EOF_BEFORE_FIRST_MAP)`;
   otherwise `null` (`AC-602.2`). If §3.2 is **not** approved, these fields are absent from the model.
4. No branching on `sourceKind` for availability. A synthetic replay terminal is summarized the same
   way; only its label layer differs.

### 4.2 Label derivation must not create a second truth

`MapViewModel.mapToUiState` already owns the human label for `connectionStateLabel`,
`acceptanceStatusLabel`, `countersLabel`, `ageLabel`, and `accessibilitySummary`. The Inspector must not
fork those rules.

**Design decision:** extract the pure `when` blocks from `MapViewModel.mapToUiState` into a sibling
`internal object LocalDiagnosticLabels` in the **same package** (`com.weback.robot.ui.map`), have
`MapViewModel` delegate to it (behaviour-preserving), and have the Inspector call it too. Existing
`LocalMapTruthfulnessUiTest` assertions are the regression gate for the extraction.

*Fallback if the extraction is judged too invasive:* the Inspector renders **only enum names** and no
human sentences. This is strictly less useful but strictly safer. The spec permits either, and
`AC-605.3` is the discriminator: if a divergence oracle fails, the fallback is mandatory.

### 4.3 The eight discriminators are the product

The Inspector's value is that a reader can resolve, from the export alone, which of the eight candidate
terminal causes occurred (audit §7). The rendering must therefore always show all four classification
fields **simultaneously and adjacently** — `terminalReason`, `codecErrorCode`, `streamErrorCode`, plus
`mapCount` — never conditionally hiding `NONE` values. Hiding `NONE` is how a reader loses the ability to
distinguish "no codec error" from "codec field not captured".

---

## 5. UI Composition (see `OBS001_UI_PROPOSAL.md` for the full proposal)

Contract-level requirements only:

1. A dedicated `DiagnosticInspectorScreen`, reached from `MapScreen` by a single labelled action.
2. **Non-scrolling header** contains the source badge, connection state, terminal reason, the export
   affordance, and the disclosure. This directly answers the `L05-D2` scroll-away failure and is asserted
   by `AC-610.2`.
3. Scrolling body contains classification table, counters, dimensions, generation, timing, and the
   bounded history list.
4. Accessibility: a single `contentDescription` summarising the terminal classification, plus per-row
   semantics so TalkBack reads field names with values.
5. Zero `MapCanvas`, zero raster rendering, zero thumbnail, zero histogram.

---

## 6. Export Contract

### 6.1 Form

Line-oriented, key-tagged, versioned:

```text
OBS001-EXPORT-V1
source_kind=LIVE_LAN_READ_ONLY
connection_state=DISCONNECTED
terminal_reason=REMOTE_EOF
codec_error_code=NONE
stream_error_code=NULL
session_generation=8
map_count=64
aux_count=64
traj_count=64
last_frame_width=308
last_frame_height=325
session_elapsed_ms=140793
terminal_bytes_consumed=8388608
terminal_frames_delivered=192
operator_label=NULL
history_begin
cat=SESSION_START state=CONNECTING gen=8 t=0 map=0 aux=0 traj=0
...
history_end
truncated=false
```

Rules:

- Header literal `OBS001-EXPORT-V1` is mandatory and first (`AC-609.1`).
- Values are closed enum names, decimal integers, or the literal `NULL`. Note `IO_FAILURE` and `NONE`
  are already enum names, so no sentinel collision is possible.
- `stream_error_code` is `NULL` when `state.streamErrorCode == null`, never the string `NONE`.
- `operator_label` is the only user-authored line; see §6.3.
- History lines are emitted **verbatim** as returned by `snapshotEntries()`. They are already bounded and
  already format-checked by construction.
- `truncated=true` plus a `truncated_reason=` line replaces silent loss (`AC-609.2`).
- Total length cap `131_072` characters; on overflow, whole history lines are dropped from the **oldest**
  end and `truncated=true` is set.

### 6.2 Delivery

Three options were considered. The chosen default requires **zero** permission and **zero** file write:

| Option | Permission | File write | Verdict |
| :--- | :--- | :--- | :--- |
| In-app read-only text + explicit "Copy to clipboard" | none | none | **CHOSEN** (default) |
| `ACTION_SEND` with `EXTRA_TEXT` via share chooser | none | none (text extra) | Permitted *alternative*; adds an implicit-Intent surface and a chooser UI dependency |
| `ACTION_SEND` with a `FileProvider` URI | none | **yes** (cache file) | **REJECTED** — introduces `ContentProvider` + file write, contradicting `REQ-OBS-606` `AC-606.3` |

The clipboard route is chosen because it is the only option that satisfies all of: no permission, no
file, no provider, no network, and user-initiated. Its residual risk is clipboard retention (`R-05`),
documented and accepted by the disclosure copy.

### 6.3 Operator label

The single user-authored string. Bounded to `64` characters, charset-restricted to
`[A-Za-z0-9 _.-]`, other characters replaced with `_`, newlines removed, rendered on its own
`operator_label=` line, and **never** persisted or pre-populated. It exists so a human can write
"kitchen, 20:05" if they choose; it is their deliberate act, not the app's collection (`AC-609.4`).

---

## 7. Persistence Policy Decision (LOCKED DEFAULT: OFF)

The OBS-001 brief states: *"Default design must remain memory-only. If proposing persistence across
process death, document it as a separate optional policy decision requiring explicit approval. Do not
silently introduce disk persistence."*

### 7.1 Decision Record

| Item | Value |
| :--- | :--- |
| **Decision ID** | `OBS001-D01` |
| **Decision** | Persistence across process death is **NOT** part of OBS-001 |
| **Status** | `DEFERRED_PENDING_EXPLICIT_APPROVAL` |
| **Default behaviour** | Memory-only, exactly as the base commit |
| **Authority required to change** | Product Owner **and** Lead Maintainer, as a **separate** change with its own specification, threat model, and validation |

### 7.2 Why the default is right

1. **It preserves `AC-508.2` verbatim.** `AC-508.2` already states "zero household map persistence" and
   constrains local diagnostic handling; a disk diagnostic file is a new persistence surface that the
   approved `LOC-001` text did not authorize.
2. **A diagnostic file is not a diagnostic.** A bounded `200 x 512` in-memory ring is a debugging aid. A
   persistent file is a **record** — it survives reboots, is backed up by OS mechanisms unless excluded,
   can be read by forensic tooling, and accumulates across sessions into a behavioural history of the
   household. That is a different risk class, not a bigger buffer.
3. **`allowBackup="false"` is not a data-protection guarantee.** It excludes Android Auto Backup, but does
   not exclude root access, device transfer tooling, or a user-initiated file copy.
4. **The motivated problem has a cheaper mitigation.** `OBS-001` makes capture *one tap away at the
   terminal moment*, which addresses the practical failure in `L05-D2` (the user did not know they had to
   look immediately). It does **not** address the deeper case (the user is not present). That case needs a
   policy decision, not a JSONL file.

### 7.3 If persistence is ever approved, the minimum bar

Recorded here so a future author cannot implement a weaker version and call it approved:

1. **Explicit opt-in per session**, off by default, with a visible indicator while active.
2. **Bounded**: `<= 1` file, `<= 32_768` bytes, `<= 1` session record, oldest-first overwrite.
3. **Encrypted at rest** with an Android Keystore-backed AES-256-GCM key (per `AGENTS.md` §5: no
   `EncryptedSharedPreferences`; modern Keystore primitives only). This makes it a `T4` change.
4. **Auto-purge** on a stated schedule and on app-data clear, with a user-visible "delete now" action.
5. **Content-identical to the in-memory export schema** — no additional fields.
6. **Excluded from backup** via `data_extraction_rules.xml` **and** a documented rationale, since editing
   that file is itself a manifest-adjacent change.
7. **Its own threat model** covering at-rest adversary, backup adversary, and multi-user device.
8. **Its own `AC-508.2` amendment** approved through the `LOC-001` governance path.

**None of the above is authorized by OBS-001.**

---

## 8. Interaction With Existing Invariants

| Invariant | How OBS-001 respects it |
| :--- | :--- |
| `AC-507.1` receive-only | Inspector never acquires a socket; `ReceiveOnlyTcpSource` byte-identical (`AC-604.1`) |
| `AC-508.1` FSM & deadlines | Zero edits to `LocalMapRepository` transition methods; only additive nullable state fields, plus one assignment in the existing EOF branch |
| `AC-508.2` privacy | Summary model is a strict subset of the existing allowlist plus `Long?`/`Int?`; reflection oracles assert it |
| `AC-501.3` no auto-fallback | Inspector never selects a source; it has no source-selection API |
| `AC-505.2` truthfulness | Labels delegated to one shared table (§4.2), not forked |
| `AC-510.1` unsupported honesty | Inspector is labelled a *diagnostic summary*, not a protocol analyzer, not a capture tool |
| `DomainPurityTest` | No `com.weback.robot.domain` additions |
| `LocalSourceSecurityScanTest` | Inspector sources are scanned by the same forbidden-token list and introduce none |
| `LOC-001` `TEST-LOCAL-517`..`520` | Unmodified; OBS-001 adds oracles, removes none |

---

## 9. Failure Modes and Their Handlings

| Failure mode | Handling |
| :--- | :--- |
| Inspector opened while `CONNECTING`/`WAITING_FOR_MAP` | Renders live classification; export enabled; no terminal-only fields populated (`NULL`). No session control offered. |
| Export requested after a generation advance | `DiagnosticExportRejected.STALE_GENERATION`, with a visible "summary changed, reopened" message (`AC-605.2`) |
| History longer than export budget | Oldest lines dropped, `truncated=true` recorded (`AC-609.2`) |
| `snapshotEntries()` throws (defensive) | Inspector renders the summary without history and marks `history unavailable`; never throws (the sink is `@Synchronized` and returns `toList()`, so this is hypothetical, but the UI must not crash) |
| Operator label contains newline | Newline removed before validation (`AC-609.4`) |
| Raster present but no terminal reason (e.g. `IDLE` after stop) | Summary renders `IDLE` + `USER_STOPPED` + `last_frame_width/height = NULL` because the snapshot was cleared by design (audit §5.2) |

---

## 10. What OBS-001 Deliberately Does Not Build

1. No `Log.*` bridge, no logcat reader, no `logcat -d` invocation.
2. No byte meter, no `TrafficStats`, no `NetworkStatsManager`.
3. No capture file, no PCAP, no `FileProvider`, no `ContentProvider`.
4. No remote endpoint, no uploader, no crash-reporter SDK.
5. No persistence, no `Room`, no `DataStore`, no `SharedPreferences`.
6. No new permission, no manifest change.
7. No change to `LOC-001` source semantics beyond two additive nullable fields (§3.2).
8. No change to `policies/`, `verification/`, `.github/`.
9. No correlation id, no wall-clock stamp, no device id.
10. No raster access of any kind.

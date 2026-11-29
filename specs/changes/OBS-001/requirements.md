# OBS-001 Requirements Specification — Privacy-Safe Local Diagnostic Inspector

The [batch approval register](../../product/approval-register.md) proposes the reviewed §3.2 fallback. On acceptance, apply the 12-field scope, enum-only labels and clipboard delivery. The 14-field table and EOF oracle below describe the conditional T4 alternative.

- **Change ID:** `OBS-001`
- **Revision:** `1.0.0 (Specification Handoff)`
- **Document ID:** `SPEC-REQ-OBS001`
- **Risk Tier:** `Proposed T3 (High)`
- **Base Commit:** `68d2aea811b554a3a9dff4f9b02fe88394fd4c80`
- **Provenance:** [proposal.md](proposal.md) | [design.md](design.md) | [risk-assessment.md](risk-assessment.md) | [OBS001_CURRENT_OBSERVABILITY_AUDIT.md](OBS001_CURRENT_OBSERVABILITY_AUDIT.md) | [OBS001_THREAT_MODEL.md](OBS001_THREAT_MODEL.md) | [specs/constitution.md](../../constitution.md)

---

## 0. Reading Rules

1. Every acceptance criterion is **observable by a JVM unit test** or by a **static source scan**. No
   criterion requires a device, an APK, ADB, or a robot.
2. Every criterion is **fail-closed**: `SKIP`, `ERROR`, `NOT_RUN`, or a dirty tree is a `FAIL`
   ([Constitution C-012](../../constitution.md)).
3. Numeric bounds are stated **literally**. A test must assert the literal, never a companion constant,
   so that raising a constant cannot silently raise the bound (`AC-606.2`).
4. No criterion in this document authorizes a change to `policies/`, `verification/`, `.github/`, any
   manifest, any Gradle file, or any protected asset.

---

## 1. Traceable Requirements Catalog (`REQ-OBS-601` .. `REQ-OBS-610`)

### REQ-OBS-601: Bounded Read-Only Diagnostic Projection

The Inspector must present a **single immutable projection** of already-existing session diagnostics,
computed without mutating any repository, sink, socket, framer, decoder, or source.

- **AC-601.1:** *(Stage Owner: `Task OBS001-T2`)* A pure function `DiagnosticSummary.from(state: LocalMapRepositoryState, entries: List<String>)` produces the Inspector model, and the model contains **exactly** the following `14` fields, no more: `sourceKind: LocalTelemetrySourceKind`, `connectionState: LocalMapConnectionState`, `terminalReason: LocalMapTerminalReason`, `codecErrorCode: LocalCodecErrorCode`, `streamErrorCode: LocalStreamFailureCode?`, `sessionGeneration: Long`, `mapCount: Long`, `auxCount: Long`, `trajCount: Long`, `lastFrameWidth: Int?`, `lastFrameHeight: Int?`, `sessionElapsedMs: Long`, `terminalBytesConsumed: Long?`, `terminalFramesDelivered: Long?`. A reflection oracle enumerates declared instance fields and asserts the set equals this allowlist exactly, so neither omission nor addition can pass silently.
- **AC-601.2:** *(Stage Owner: `Task OBS001-T4`)* The Inspector source set exposes **zero** mutating calls into the repository: a token scan over the Inspector/export sources reports `0` occurrences of `startSession`, `startLiveSession`, `stopSession`, `onScreenExit`, `updateTargetHost`, `startReplay`, `playOrResumeReplay`, `pauseReplay`, `restartReplay`, `refreshClock`, `.clear()`, and `close()` applied to `LocalMapRepository`/`LocalDiagnosticSink`.
- **AC-601.3:** *(Stage Owner: `Task OBS001-T2`)* `DiagnosticSummary.from(...)` is referentially transparent: invoking it `1_000` times over an unmodified `(state, entries)` pair returns `1_000` values that are all `equals`-identical and no input object reports a changed `hashCode()` before/after.

### REQ-OBS-602: Truthful Metric Provenance (No Invented Metrics)

Every metric the Inspector displays or exports must be traceable to a class `AVAILABLE_NOW` or
`DERIVABLE_WITHOUT_NEW_INSTRUMENTATION` in [OBS001_CURRENT_OBSERVABILITY_AUDIT.md](OBS001_CURRENT_OBSERVABILITY_AUDIT.md) §4, with a `path:line` citation.

- **AC-602.1:** *(Stage Owner: `Task OBS001-T2`)* The Inspector/export source set contains **zero** live received-byte counter: a token scan reports `0` occurrences of `bytesReceived`, `totalBytesRead`, `rxBytes`, `offloadedBytes`, or `TrafficStats`, and the summary model's only byte-valued field is `terminalBytesConsumed: Long?` (AC-601.1), which is populated **solely** from `HoslamFinishResult.EndOfStream.bytesConsumed` on a clean EOF.
- **AC-602.2:** *(Stage Owner: `Task OBS001-T2`)* `terminalBytesConsumed` and `terminalFramesDelivered` are `null` in every non-`REMOTE_EOF`/non-`EOF_BEFORE_FIRST_MAP` terminal state, and are the exact values delivered by `HoslamFinishResult.EndOfStream` in those two states. The oracle supplies its expected values **independently of the system under test**: it hand-builds a byte stream whose total length it computes itself and whose frame count it declares itself, feeds that stream through a loopback fake server, and asserts the exported totals equal its own computed constants (never a value read back from `HoslamFramer`/`HoslamFinishResult`). A `14`-row table drives every `LocalMapTerminalReason` and asserts the `null`/value expectation per row.
- **AC-602.3:** *(Stage Owner: `Task OBS001-T2`)* The Inspector/export source set contains **zero** wall-clock or wall-clock-derived expression: a token scan reports `0` occurrences of `System.currentTimeMillis`, `System.nanoTime`, `Instant`, `LocalDateTime`, `ZonedDateTime`, `Date(`, `Clock.system`, and `TimeZone`; all timing is `sessionElapsedMs` derived from the injected `MonotonicClock`.

### REQ-OBS-603: Privacy Contract (No Raw Household or Network Data)

The Inspector must be **structurally incapable** of receiving, holding, rendering, or exporting any
prohibited datum. This requirement is at least as strict as `LOC-001` `AC-508.2` and relaxes none of it.

Prohibited: raw HOSLAM frames; raster bytes or any raster-derived digest; household maps or map
thumbnails; endpoint IP addresses or `ip:port` strings; SSIDs, BSSIDs, or MAC addresses, and any raw or
formatted private IPv4 **or IPv6** address; credentials, tokens, or headers; raw exception strings or
stack traces; arbitrary `Throwable` objects; device or build identifiers.

This requirement is **not weaker than `AC-508.2` on any clause**, and it is strictly stronger on four:
(1) it forbids `String` fields on the summary model outright rather than only forbidding known-bad
spellings; (2) it adds IPv6 to the prohibited address classes; (3) it adds headers; (4) it adds
identifier classes (`UUID`, `ANDROID_ID`, `BuildConfig`). It does **not** restate `AC-508.2`'s raster
retention caps in this requirement — those are restated verbatim and re-verified in `AC-603.6` so that
no reader mistakes the Inspector's silence on raster for permission to touch raster.

- **AC-603.1:** *(Stage Owner: `Task OBS001-T3`)* A reflection oracle over the Inspector summary model and the export model asserts that **no** declared instance field is, or is assignable to, `String`, `Throwable`, `ByteArray`, `CharArray`, `ByteBuffer`, `InetAddress`, `SocketAddress`, `RasterSnapshot`, `RawHoslamFrame`, `HoslamFrame`, `LocalCodecError`, or `java.io.File`; permitted field types are restricted to the closed enums of `AC-601.1`, `Int`, `Long`, and their boxed/nullable forms.
- **AC-603.2:** *(Stage Owner: `Task OBS001-T3`)* For a fixture session driven through every `LocalMapConnectionState` and every `LocalMapTerminalReason`, the complete rendered Inspector text and the complete export text contain **zero** occurrences of each of these probe strings, each of which is injected into the session's inputs beforehand: an RFC1918 address literal, an `ip:port` form, a 5-octet colon-separated MAC form, a Wi-Fi SSID token, a JWT-shaped token, and a credential token.
- **AC-603.3:** *(Stage Owner: `Task OBS001-T3`)* The Inspector cannot reach raster bytes: a token scan over the Inspector/export sources reports `0` occurrences of `copyPixels`, `rasterSha256`, `copyOpaqueMetadata`, `Bitmap`, `ImageBitmap`, `asImageBitmap`, and `currentSnapshot`; frame dimensions are obtained only as `Int` via `width`/`height`.
- **AC-603.4:** *(Stage Owner: `Task OBS001-T3`)* The Inspector/export sources contain **zero** correlating or device identifiers: `0` occurrences of `UUID`, `randomUUID`, `SecureRandom`, `DevicePolicyManager`, `Settings.Secure`, `ANDROID_ID`, `BuildConfig`, `Build.`, `android.os.Build`, and `getSerial`. **Carve-out (explicit, not implicit):** `sessionGeneration: Long` is permitted because it is a per-process monotonic counter that is incremented on every session start and every terminal transition and **resets to `0L` when the process dies**; it is therefore not a stable identifier and cannot link two sessions or two devices. The oracle asserts this by requiring two independently constructed repositories to both begin at the same generation value.
- **AC-603.5:** *(Stage Owner: `Task OBS001-T3`)* The pre-existing `AC-508.2` guarantees remain in force and unmodified: `testLocalUnitTest`'s `LocalPrivacyRedactionTest` and `test`'s `LocalDiagnosticLoggerTest` execute with **zero** edits to their assertion bodies, `LocalDiagnosticEvent` declared instance fields are still restricted to the pre-existing allowlist, and the `AC-508.2` `FIX-05` clause is upheld — `app/src/main/java/com/weback/robot/security/SecretRedactor.kt` and `app/src/test/java/com/weback/robot/security/SecretRedactorTest.kt` are **byte-identical** to the base commit, proven by the recorded SHA-256 values in [validation.md](validation.md#3-baseline-hashes-immutable-reference), not merely by "no one touched them".
- **AC-603.6:** *(Stage Owner: `Task OBS001-T3`)* `AC-508.2`'s **raster retention caps** are unchanged by OBS-001: ephemeral memory still retains at most `1` latest validated `RasterSnapshot` (`<= 1_048_576` B pixels), `1` in-progress frame (`<= 2_097_152` B), and `1` cached UI `ImageBitmap` per frame generation. The Inspector adds no second raster, no second bitmap, and no derived raster store — proven by three independent facts: `AC-603.3` forbids `currentSnapshot`/`Bitmap`/`ImageBitmap`/`asImageBitmap` in the Inspector and export sources; `app/src/main/java/com/weback/robot/domain/map/` (which holds `RasterSnapshot`'s retention contract) is listed in `forbidden_paths`; and `app/src/main/java/com/weback/robot/ui/map/MapCanvas.kt` — the tree's **only** per-frame-generation `ImageBitmap` cache — is listed in `forbidden_paths` and SHA-256 pinned by `TEST-OBS-635`, so the cap cannot be raised anywhere.

### REQ-OBS-604: Read-Only, Non-Interfering Integration

The Inspector must integrate without altering live TCP behaviour, replay semantics, lifecycle
handling, or session control.

- **AC-604.1:** *(Stage Owner: `Task OBS001-T1`)* `ReceiveOnlyTcpSource` and `LocalDiagnosticSanitizer` are **byte-identical** to the base commit: `git diff --exit-code 68d2aea8 -- app/src/local/java/com/weback/robot/protocol/local/ReceiveOnlyTcpSource.kt app/src/local/java/com/weback/robot/security/LocalDiagnosticSanitizer.kt app/src/local/java/com/weback/robot/security/LocalLanTrustPolicy.kt` exits `0`.
- **AC-604.2:** *(Stage Owner: `Task OBS001-T1`)* Every file under `app/src/main/java/com/weback/robot/protocol/local/` and `app/src/main/java/com/weback/robot/domain/map/` is **byte-identical** to the base commit, explicitly enumerating: `HoslamStreamFramer.kt`, `HoslamFrameDecoder.kt`, `HoslamByteUtils.kt`, `HoslamFeedResult.kt`, `HoslamDecodeResult.kt`, `HoslamFinishResult.kt`, `LocalTelemetryStreamSource.kt`, `SyntheticReplayTelemetrySource.kt`, `LocalCodecError.kt`, `RasterSnapshot.kt`, `RawHoslamFrame.kt`, `HoslamFrame.kt`, and `HoslamFrameKind.kt` — each with its own recorded SHA-256 in [validation.md](validation.md#3-baseline-hashes-immutable-reference), so a directory added later cannot silently escape the check.
- **AC-604.3:** *(Stage Owner: `Task OBS001-T7`)* Existing behavioural suites pass with unmodified assertion bodies: `LocalMapRepositoryTest`, `LocalMapTruthfulnessUiTest`, `LocalReplayViewerTest`, `OfflineLocalMapActivityNavigationTest`, `LocalLifecycleTeardownTest`, `LocalTimeoutAndEofTest`, `LocalBackpressureBoundsTest`, `ReceiveOnlyTcpBoundaryTest`, `LocalLanTrustPolicyTest`, and the `Hoslam*` codec suites report `0` failures and `0` skipped.

### REQ-OBS-605: Generation Fencing and Stale-Event Rejection

The Inspector must never present a datum from a superseded session generation as if it belonged to the
current one.

- **AC-605.1:** *(Stage Owner: `Task OBS001-T5`)* `DiagnosticSummary.from(...)` copies `sessionGeneration` verbatim from its input `state`, and every other field in the same summary is read from the **same** `state` instance; an oracle constructs two `LocalMapRepositoryState` values differing only in `sessionGeneration` (e.g. `7L` vs `8L`) and asserts no field of summary-for-`7` equals-by-accident field of summary-for-`8` in a way that would attribute `7`'s terminal reason to `8`.
- **AC-605.2:** *(Stage Owner: `Task OBS001-T5`)* The export path refuses to emit a summary whose captured `sessionGeneration` differs from the live `LocalMapRepositoryState.sessionGeneration` at emit time: an oracle snapshots at generation `N`, advances the repository to generation `N+1`, requests export, and asserts the produced text is either absent (action rejected with a typed `DiagnosticExportRejected. STALE_GENERATION`) or re-derived at `N+1` — never the stale `N` content.
- **AC-605.3:** *(Stage Owner: `Task OBS001-T5`)* Generation isolation holds end-to-end: for a scripted sequence `start -> error(gen 1) -> start -> streaming(gen 2)`, the Inspector's exported text contains exactly `1` terminal-reason field whose value is `NONE` (gen 2 is active), and contains the gen-1 terminal reason only inside the bounded transition-history lines tagged `gen=1`.

### REQ-OBS-606: Bounded Memory and Zero Persistence

The Inspector must not lengthen the lifetime or increase the size of any diagnostic buffer, must not
add a second store, and must not write anything to disk.

- **AC-606.1:** *(Stage Owner: `Task OBS001-T6`)* After `260` logged events on a `LocalDiagnosticLogger`, `snapshotEntries()` returns exactly `200` entries and every entry length is `<= 512`; the oracle asserts the literals `200` and `512` rather than the companion constants, and asserts the same bounds are reflected in the export truncation (export emits at most `200` history lines and each at most `512` characters).
- **AC-606.2:** *(Stage Owner: `Task OBS001-T6`)* Opening/refreshing the Inspector `500` times produces no growth in the number of retainable Inspector objects: the Inspector/export sources declare `0` mutable collection fields (`MutableList`, `MutableMap`, `MutableSet`, `ArrayList`, `HashMap`, `ArrayDeque`) and `0` `var` fields holding a collection type.
- **AC-606.3:** *(Stage Owner: `Task OBS001-T4`)* The Inspector/export sources contain **zero** persistence, scheduling, or export-to-disk tokens: `0` occurrences of `openFileOutput`, `FileOutputStream`, `Files.`, `java.io.File`, `getSharedPreferences`, `SharedPreferences`, `encodeToString` used with a store, `Room`, `SQLite`, `DataStore`, `WorkManager`, `JobScheduler`, `AlarmManager`, `FileProvider`, `ContentProvider`, `MediaStore`, and `getExternalFilesDir`. A CLEARTEXT-scope assertion additionally requires `0` occurrences of `android.util.Log`.

### REQ-OBS-607: Explicit User-Initiated Export With No Network Initiation

Export must be a foreground, per-action, user-initiated text production with no transmission.

- **AC-607.1:** *(Stage Owner: `Task OBS001-T4`)* The export is produced as an in-memory bounded `String`/`List<String>` value by a pure function that accepts no `Context`, no `Activity`, no `ContentResolver`, and no `File`; an oracle asserts the formatter's declared parameters are limited to the summary model and history lines.
- **AC-607.2:** *(Stage Owner: `Task OBS001-T4`)* Export cannot self-trigger: the export entry point is reachable only from an explicit user-gesture handler, and the Inspector/export sources contain `0` occurrences of `LaunchedEffect`, `DisposableEffect`, `rememberCoroutineScope` used for export, `init {` blocks that call export, and `onCreate`/`onStart`/`onResume` overrides invoking export.
- **AC-607.3:** *(Stage Owner: `Task OBS001-T4`)* Zero network initiation from the Inspector: a token scan over the Inspector/export sources reports `0` occurrences of `Socket`, `ServerSocket`, `DatagramSocket`, `URL(`, `openConnection`, `HttpURLConnection`, `okhttp3`, `getOutputStream`, `InetAddress`, `WebSocket`, and `HttpClient`; and `AC-604.1`'s byte-identity of `ReceiveOnlyTcpSource` guarantees the live path is untouched.
- **AC-607.4:** *(Stage Owner: `Task OBS001-T4`)* Zero automatic telemetry/upload: the Inspector/export sources contain `0` occurrences of `Firebase`, `Analytics`, `Crashlytics`, `Sentry`, `upload`, `POST`, `telemetry`, and `report(`.

### REQ-OBS-608: Zero Permission and Zero Variant-Surface Delta

The Inspector must add no Android permission and must not disturb variant separation.

- **AC-608.1:** *(Stage Owner: `Task OBS001-T1`)* All `5` permission/security surfaces are **byte-identical** to the base commit, each with its own recorded SHA-256: `app/src/main/AndroidManifest.xml`, `app/src/local/AndroidManifest.xml`, `app/src/pilot/AndroidManifest.xml`, `app/src/main/res/xml/network_security_config.xml`, `app/src/main/res/xml/data_extraction_rules.xml`; and `app/src/local/AndroidManifest.xml` declares exactly `1` `<uses-permission>` element, namely `android.permission.INTERNET`.
- **AC-608.2:** *(Stage Owner: `Task OBS001-T7`)* New Inspector/export production code is confined to the source roots allowed by [OBS001_ALLOWED_PATHS.json](OBS001_ALLOWED_PATHS.json); a path audit reports `0` modified or added files outside `allowed_write_paths` and `0` touched `forbidden_paths`.
- **AC-608.3:** *(Stage Owner: `Task OBS001-T6`)* `LocalBuildSeparationTest` and `LocalSourceSecurityScanTest` pass with unmodified assertion bodies, proving no cloud-pilot class family entered the `local` variant and no forbidden token entered `src/main`.

### REQ-OBS-609: Deterministic, Self-Describing Export Contract

The exported summary must be machine-readable, deterministic, bounded, and honest about its own limits.

- **AC-609.1:** *(Stage Owner: `Task OBS001-T4`)* Export format is a versioned, line-oriented, key-tagged text with a fixed leading header line carrying a literal format version `OBS001-EXPORT-V1`, and every structured value is rendered as a **closed enum name or a decimal integer**; an oracle asserts every non-header line matches `^[a-z][a-z0-9_]*=(-?[0-9]+|[A-Z][A-Z0-9_]*|NULL)$` (after optional user-label line handling per AC-609.4).
- **AC-609.2:** *(Stage Owner: `Task OBS001-T4`)* Export is bounded: total export length `<= 131_072` characters, history section `<= 200` lines with each `<= 512` characters, and exceeding inputs are truncated deterministically at a line boundary with an explicit `truncated=true` marker rather than an exception.
- **AC-609.3:** *(Stage Owner: `Task OBS001-T5`)* Export is deterministic: for a fixed `(state, entries)` input, `100` invocations produce byte-identical output, and the output contains `0` occurrences of the probe identifier classes of `AC-603.4` (no version string, build id, device id, or wall-clock value).
- **AC-609.4:** *(Stage Owner: `Task OBS001-T4`)* The optional operator label is bounded and neutralised: length `<= 64` characters, restricted to `[A-Za-z0-9 _.-]`, any other character replaced by `_`, rendered on a distinct `operator_label=` line, and absent entirely when the user supplies none; an oracle injects `<script>`, a `\n` newline, an IP literal, and a 200-character string and asserts each is either rejected or normalized with no line-structure break and no prohibited literal surviving verbatim.

### REQ-OBS-610: Truthful Operational Disclosure and Terminal Reachability

The Inspector must tell the truth about its limits and must be usable in the exact conditions where
`L05-D2` failed.

- **AC-610.1:** *(Stage Owner: `Task OBS001-T6`)* The Inspector screen renders a fixed, textually asserted disclosure containing **all** of: that diagnostics are memory-only and are erased when the Android process ends; that no data is uploaded and no telemetry is collected; that no file is written; that raw frames, rasters, IP addresses, Wi-Fi identifiers, and exception messages are never captured; and that `IO_FAILURE` does not identify a cause.
- **AC-610.2:** *(Stage Owner: `Task OBS001-T6`)* The Inspector is a **dedicated surface**, not a region of the scrollable map screen: in every terminal state (`DISCONNECTED`, `ERROR`) a single labelled action is present on the map screen to open it, and inside the Inspector the export affordance sits in the **non-scrolling header** so that no scroll gesture is ever required to reach it; a Compose test asserts the affordance node is present in the semantics tree for each terminal state and that the header is not inside a scrollable container.
- **AC-610.3:** *(Stage Owner: `Task OBS001-T6`)* The Inspector labels `auxCount` and `trajCount` with the same "opaque counts only" honesty requirement as `AC-505.2` (no pose/heading/freshness implication), and labels counters as session-scoped so that their reset on `UserStop` is not presented as data loss; an oracle asserts the strings `opaque counts only` and `session-scoped` are present in the rendered Inspector text.

---

## 2. Requirement-to-Risk Traceability

| Requirement | Primary threats addressed (`OBS001_THREAT_MODEL.md`) | Risk register rows |
| :--- | :--- | :--- |
| `REQ-OBS-601` | Tampering, DoS, EoP (§2.1) | `R-06`, `R-07` |
| `REQ-OBS-602` | Information disclosure via invented metrics (§2.2) | `R-02` |
| `REQ-OBS-603` | Information disclosure (`A1`..`A7`), abuse cases AC-1/AC-2/AC-6 | `R-04` |
| `REQ-OBS-604` | Tampering of live path (§2.4) | — |
| `REQ-OBS-605` | Spoofing, generation confusion (§2.1) | — |
| `REQ-OBS-606` | DoS, silent persistence (abuse case AC-3) | `R-01` |
| `REQ-OBS-607` | Info disclosure via upload (abuse case AC-4), Detecting | `R-05` |
| `REQ-OBS-608` | EoP via permission/variant drift (§2.4) | — |
| `REQ-OBS-609` | Repudiation, L/ID/N/D/U privacy letters (§3) | `R-04`, `R-05` |
| `REQ-OBS-610` | Unawareness, abuse case AC-5 | `R-01`, `R-03` |

---

## 3. Out-of-Scope Assertions (Explicitly Not Required)

Stating these prevents a reviewer from demanding them and prevents an implementer from adding them:

1. **Not required:** display of live received bytes, per-read timing, socket backlog, TCP RST/FIN detail,
   or any wire-level metric (`REQ-OBS-602`, audit §6.1).
2. **Not required:** wall-clock timestamps in UI or export (`REQ-OBS-602` `AC-602.3`).
3. **Not required:** persistence across process death (`REQ-OBS-606`; decision record `design.md` §7).
4. **Not required:** screenshot or file export; share-sheet delivery; `ACTION_SEND`.
5. **Not required:** display of raster pixels, thumbnails, hashes, histograms, or any raster statistic.
6. **Not required:** correlation identifiers of any kind.
7. **Not required:** automatic capture, background capture, or crash-triggered capture.
8. **Not required:** any change to `LOC-001` behaviour, timeouts, or teardown semantics.

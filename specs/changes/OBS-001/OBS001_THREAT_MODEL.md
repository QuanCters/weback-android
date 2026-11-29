# OBS-001 — Threat Model

- **Document ID:** `SPEC-TM-OBS001`
- **Risk Tier:** `T3 (High)` — Threat model mandatory per [policies/risk-tiers.md](../../../policies/risk-tiers.md).
- **Scope:** The proposed Diagnostic Inspector: its in-memory projection, its UI, its export formatter,
  and its test surface. **Out of scope:** the live TCP read path, the HOSLAM codec, the map viewer, the
  cloud pilot — all of which OBS-001 leaves byte-identical.
- **Method:** STRIDE-per-element plus a privacy-specific LINDDUN-style pass, applied to the data flow
  in §3. Controls are mapped to normative requirements in [requirements.md](requirements.md).

---

## 1. What Is Being Protected

### 1.1 Assets

| ID | Asset | Why it matters | Current owner |
| :--- | :--- | :--- | :--- |
| `A1` | **Household raster / floor plan** (HOSLAM `MAP` pixels, `<= 1_048_576` B per frame) | Discloses home geometry, room layout, furniture footprint | `RasterSnapshot` (`app/src/main/java/com/weback/robot/domain/map/RasterSnapshot.kt`) |
| `A2` | **LAN topology** (peer IPv4, port, router identity) | Discloses network layout; enables targeted attack | `LocalLanTrustPolicy` / `ReceiveOnlyTcpSource` |
| `A3` | **Wi-Fi identifiers** (SSID, BSSID) | Location inference; household linkage | Not read anywhere in local path |
| `A4` | **Credentials / tokens / headers** | Account takeover | Cloud pilot only; absent from local path |
| `A5` | **Raw HOSLAM frame bytes** | Payload could embed opaque vendor metadata (`12..27` opaque per `AC-503.2`) | `RawHoslamFrame` |
| `A6` | **Raw exception text / stack traces** | Leaks `A2`, `A3`, `A4` via `message`; leaks app internals | `Throwable` |
| `A7` | **Diagnostic classifications** (states, reasons, counters, timings) | **This is the asset OBS-001 creates and must bound** | `LocalDiagnosticEvent`, `LocalDiagnosticLogger` |
| `A8` | **Export artifact** | Aggregates `A7`; the only thing that can leave the device | New (proposed) |

`A1`..`A6` are **prohibited inputs**: the Inspector must be structurally incapable of receiving them.
`A7` is **permitted but bounded**. `A8` is **permitted only on explicit user action**.

### 1.2 Trust Boundaries

```mermaid
flowchart LR
    subgraph TZ0["TZ-0 Robot (untrusted peer)"]
        R["Rapido R8S :9999"]
    end
    subgraph TZ1["TZ-1 Android process (trusted)"]
        S["ReceiveOnlyTcpSource<br/>read-only socket"]
        F["HoslamStreamFramer + Decoder"]
        P["LocalMapRepository<br/>StateFlow + FSM"]
        L["LocalDiagnosticLogger<br/>in-memory 200x512"]
        I["Diagnostic Inspector<br/>read-only projection"]
        X["Export formatter<br/>pure function"]
    end
    subgraph TZ2["TZ-2 User-mediated channel"]
        U["Screen / clipboard<br/>/ share sheet"]
    end
    R -->|"bytes (A1,A5)"| S
    S -->|"BytesChunk"| F
    F -->|"decoded frames (A1)"| P
    P -->|"A7 events"| L
    P -->|"A7 state"| I
    L -->|"bounded opaque lines"| I
    I -->|"A7 ordered text on tap"| X
    X -->|"user-initiated"| U
    S -.->|"A2 stays here"| S
```

**Critical property (unchanged by OBS-001):** arrows `R->S->F->P->L` are **one-way**. There is no
arrow from any TZ-1 element back to `TZ-0`, and OBS-001 adds none. The existing structural guarantee is
that `ReceiveOnlyTcpSource` never calls `getOutputStream()`, verified by `TEST-LOCAL-517` /
`TEST-LOCAL-518` and by `LocalSourceSecurityScanTest`'s `getOutputStream` forbidden token.

---

## 2. STRIDE per Element

### 2.1 `Diagnostic Inspector` (read-only projection over `LocalMapRepository.state` + `LocalDiagnosticSink.snapshotEntries()`)

| Threat | Concrete abuse | Control | Requirement |
| :--- | :--- | :--- | :--- |
| **Spoofing** | A forged "session summary" is displayed as if it came from the current session | Every displayed datum is read from the current `LocalMapRepositoryState` snapshot in the same emission; export records `sessionGeneration` and the UI refuses to export a summary whose captured generation ≠ current generation | `REQ-OBS-605`, `AC-605.2` |
| **Tampering** | Inspector mutates repository state (e.g. calls `stopSession()` to "refresh") | Inspector is a **pure reader**: it exposes zero mutators; its only inputs are `StateFlow` and `snapshotEntries()` | `REQ-OBS-604`, `AC-604.1` |
| **Repudiation** | User cannot prove what the app reported | Export is deterministic and pure for a given input; identical input ⇒ byte-identical output, so a third party can re-derive it | `REQ-OBS-609`, `AC-609.3` |
| **Information disclosure** | Inspector screen renders a raster, IP, SSID, or exception message | Model is a closed allowlist; UI binds only that model; a reflection oracle asserts the model carries no `String`/`Throwable`/`ByteArray`/`InetAddress` | `REQ-OBS-603`, `AC-603.1`..`AC-603.4` |
| **Denial of service** | Opening the Inspector repeatedly grows memory | Inspector allocates no unbounded buffer; it projects a fixed-shape summary from the already-bounded sink | `REQ-OBS-606`, `AC-606.1` |
| **Elevation of privilege** | Inspector gains a capability the app did not have (start a session, change target, clear logs) | Inspector exposes no session-control calls and no `clear()`; only `snapshotEntries()` and `state` | `REQ-OBS-604`, `AC-604.2` |

### 2.2 `Export formatter` (pure function `state + entries -> bounded text`)

| Threat | Concrete abuse | Control | Requirement |
| :--- | :--- | :--- | :--- |
| **Information disclosure** | Export silently includes a raw `LocalCodecError.reasonCode` (`String`) or `RasterSnapshot` bytes | Formatter accepts **only** the closed summary model, never `LocalCodecError`, never `RasterSnapshot` | `REQ-OBS-603`, `AC-603.3` |
| **Information disclosure** | Free-form operator label smuggles secrets into export | Label is bounded length, sanitized to a safe charset, and prefixed so it is identifiable as user-authored; it never enters the structured fields | `REQ-OBS-609`, `AC-609.4` |
| **Tampering** | Export is written to a shared location implicitly | Export produces text in memory only; delivery is a user gesture. Zero file write, zero `ContentProvider` | `REQ-OBS-608`, `AC-608.1` |
| **DoS** | 200 entries x 512 chars x repeated taps blow the transaction budget | Export truncates to the same `200`/`512` bounds and caps total export length | `REQ-OBS-609`, `AC-609.2` |
| **Repudiation** | Export cannot be tied to a version | Export includes only closed enum names and invariant labels — **no** app version string, **no** build id, **no** device id (a version string is a fingerprinting surface and is deliberately omitted) | `AC-609.3` |

### 2.3 `LocalDiagnosticLogger` (reused, unchanged)

| Threat | Concrete abuse | Control | Requirement |
| :--- | :--- | :--- | :--- |
| **Information disclosure** | A future contributor adds a `String` field to `LocalDiagnosticEvent` | Reflection oracle fails the build if any field type escapes the allowlist | `REQ-OBS-603`, `AC-603.1` |
| **Tampering** | A future contributor raises `MAX_ENTRIES` to gain "more history" | Bounds are asserted against literal `200`/`512` in test, not against the companion constant | `REQ-OBS-606`, `AC-606.2` |
| **DoS** | Entry longer than 512 chars | Logger truncates before insertion (`LocalDiagnosticLogger` `MAX_ENTRY_CHARS`) | `REQ-OBS-606`, `AC-606.1` |
| **Info disclosure via ordering** | A sibling stores raw events alongside | OBS-001 adds no second store; exactly one sink, one bound | `REQ-OBS-606`, `AC-606.3` |

### 2.4 Untouched elements (asserted, not merely assumed)

| Element | Assertion | Requirement |
| :--- | :--- | :--- |
| `ReceiveOnlyTcpSource` | Byte-identical to base; zero new counters, timers, or callbacks | `REQ-OBS-607`, `AC-607.1` |
| `HoslamStreamFramer` / `HoslamFrameDecoder` | Behaviour-identical; existing codec tests unmodified | `REQ-OBS-607`, `AC-607.2` |
| `SyntheticReplayTelemetrySource` | Replay semantics identical for identical fixture bytes | `REQ-OBS-607`, `AC-607.3` |
| Manifests & permissions | Zero permission delta on all variants | `REQ-OBS-608`, `AC-608.2` |

---

## 3. Privacy Analysis (LINDDUN)

| Letter | Threat | Does OBS-001 introduce it? | Justification / control |
| :--- | :--- | :--- | :--- |
| **L**inking | Export can be linked to a household | **No new link.** Export contains zero identifiers: no IP, no SSID, no MAC, no device id, no app version, no wall-clock time. Two exports from two homes are structurally indistinguishable except by their field values, which are already-prohibited classes. If a user types a label, that is their own act. | `AC-603.2`, `AC-609.3` |
| **I**dentifying | Export identifies the person | **No.** No account, no device, no location, no timestamps. | `AC-609.3` |
| **N**on-repudiation | User cannot deny running a session | **No record exists off-device.** Nothing is transmitted; nothing is persisted; closing the process erases everything. | `REQ-OBS-606`, `AC-606.3` |
| **D**etecting | Observer can detect presence of a household | **No.** Zero network initiation means an observer on the LAN sees exactly the packets the base commit would send: none from the Inspector. | `REQ-OBS-607`, `AC-607.4` |
| **D**ata disclosure | Unauthorized read of diagnostics | **Bounded, in-process only.** The only reader is the app itself. Export requires a foreground user gesture. | `REQ-OBS-608`, `AC-608.1` |
| **U**nawareness | User does not know what is collected | **Mitigated by design:** the Inspector displays a fixed disclosure that names exactly what is and is not captured, and states that nothing is uploaded and nothing is saved. | `REQ-OBS-610`, `AC-610.1` |
| **N**on-compliance | Violates a stated privacy commitment | **No.** OBS-001 is at least as strict as `AC-508.2` and does not relax any clause. The persistence question is escalated, not assumed (§ `design.md` §7). | `AC-603.5` |

---

## 4. Abuse Cases (Adversarially Constructed)

### AC-1: "Diagnostics as a map exfiltration channel"

*Attack:* a malicious or careless change makes the Inspector display or export a downscaled raster, a
pixel histogram, or a "map thumbnail hash", under the banner of "diagnostics".

*Why it works if unguarded:* `RasterSnapshot` already exposes `rasterSha256` and `copyPixels()`, and it
is reachable from `LocalMapRepositoryState.currentSnapshot`.

*Control:* the summary model carries **`width` and `height` integers only**. `AC-603.3`'s oracle asserts
by reflection that no field is a `ByteArray` and that `RasterSnapshot` is not reachable from the export
model. A pixel **hash** is also forbidden: `rasterSha256` is a stable per-frame fingerprint and
therefore a cross-session linking surface (`AC-508.2` treats "validated frame dimensions" as allowed but
"raster pixels" as prohibited; a hash is not pixels but is also not necessary, so it is excluded on
minimisation grounds).

### AC-2: "Correlation id reintroduction"

*Attack:* a well-meaning contributor adds `sessionId = UUID` so that exports can be correlated across a
support thread.

*Why it works if unguarded:* UUIDs feel non-sensitive.

*Control:* forbidden explicitly. `sessionGeneration` is a **per-process monotonic counter that resets**,
not an identifier. `AC-603.4` forbids `UUID`/`Random`/`Instant`/`Date`/`System.currentTimeMillis`
references in the Inspector and export sources by token scan.

### AC-3: "Silent persistence to make it survive process death"

*Attack:* an implementer, reacting to the exact `L05-D2` pain, writes the ring buffer to
`filesDir`/"diagnostics.jsonl" so it survives the kill.

*Why it works if unguarded:* it directly solves the motivating problem and feels obviously right.

*Control:* this is the **single highest-probability scope violation** for OBS-001. Controls:
1. `OBS001_ALLOWED_PATHS.json` marks `Files`/`openFileOutput`/`SharedPreferences`/`Room`/`DataStore`/
   `WorkManager` as forbidden tokens for OBS-001 implementation.
2. `AC-606.3`'s oracle scans the Inspector/export source set for persistence and telemetry tokens.
3. `design.md` §7 records the decision as **`DEFERRED_PENDING_EXPLICIT_APPROVAL`**, so the implementer
   sees an explicit gate rather than an absence of instruction.
4. `OBS001_VALIDATION.md` classifies any persistence as a **fail-closed spec violation**, not a
   judgement call.

### AC-4: "Export button that is really an upload button"

*Attack:* "Copy" silently also POSTs to a diagnostics endpoint "for convenience".

*Control:* `AC-608.1` + `AC-607.4`: the oracle asserts the Inspector and export source sets contain zero
`getOutputStream`, `openConnection`, `URL(`, `Socket`, `okhttp3`, `HttpURLConnection`, and that the
`INTERNET`-bearing code path is untouched. Additionally `accepted-network-observations` require that no
new outbound socket is opened by the Inspector (asserted structurally, not empirically, since OBS-001
runs no network).

### AC-5: "Screenshot-first degradation"

*Attack:* not an attacker — an operational failure mode. The Inspector is placed below the fold, the
user pinch/zooms (exactly as in `L05-D2` §5), the card scrolls away, and the export is not reachable
before the process dies.

*Control:* `REQ-OBS-610`: the export affordance must be reachable without scrolling in the terminal
state, and the terminal summary must be a single bounded block. See
[`OBS001_UI_PROPOSAL.md` §5](OBS001_UI_PROPOSAL.md#5-the-l05-d2-scroll-away-hazard-and-its-mitigation).

### AC-6: "Exception message via enum name"

*Attack:* an implementer adds `LocalStreamFailureCode.IO_FAILURE_DETAIL` populated from
`throwable::class.simpleName`, believing a class name is safe.

*Why it is dangerous:* `simpleName` of an anonymous/obfuscated synthetic can embed caller-derived
strings in some cases, and more importantly it re-couples the diagnostic model to `Throwable`, breaking
`AC-508.2`'s "arbitrary `Throwable` objects" prohibition and the reflection oracle's structural claim.

*Control:* `AC-603.1` reflection oracle forbids any `Throwable`-assignable field and any `String` field
on `LocalDiagnosticEvent`; a new code requires a `LOC-001` amendment, not an OBS-001 change.

---

## 5. Residual Risk Register

| ID | Residual risk | Likelihood | Impact | Acceptance authority | Mitigation / tracking |
| :--- | :--- | :---: | :---: | :--- | :--- |
| `R-01` | **Process death still destroys all diagnostics** (memory-only default). OBS-001 makes capture *easy*, not *automatic*. A user who never opens the Inspector before the kill still loses everything. | High | Medium | Product Owner | Explicitly documented as the known boundary in `OBS001_UI_PROPOSAL.md` §3 and in `design.md` §7. Persistence is the separately-approved decision. **OBS-001 does not claim to eliminate this.** |
| `R-02` | `IO_FAILURE` remains an absorbing ambiguity (§ audit §5.1) | High | Medium | Lead Maintainer | Documented in UI copy (`OBS001_UI_PROPOSAL.md` §4.3). Deferred instrumentation register §6.1. |
| `R-03` | Counters reset on `UserStop`, so a post-stop export loses them | Medium | Medium | Lead Maintainer | UI copy instructs export before stop; documented hazard (§5 of UI proposal). Fixing it is a `LOC-001` amendment. |
| `R-04` | Operator-authored label could contain PII if the user types it | Low | Medium | Product Owner | Bounded length + safe charset + explicit "you typed this" framing + it is the user's own deliberate act. Not persisted. |
| `R-05` | Clipboard retention: a copied export can be read by other apps | Low | Medium | Lead Maintainer | Inherent to the user's chosen channel. Documented in disclosure. Alternative `ACTION_SEND` chooser is a future option if `FileProvider`-free delivery is not acceptable. |
| `R-06` | A future refactor of `LocalMapRepositoryState` renames or removes a field the Inspector projects | Medium | Low | Lead Maintainer | Inspector projects via an explicit adapter with a compile-time exhaustive `when`; a rename breaks compilation, not runtime truth. |
| `R-07` | Two truth surfaces diverge (Inspector label vs. `MapViewModel` label) | Medium | Low | Lead Maintainer | `REQ-OBS-605`/`AC-605.3` requires the Inspector to derive labels from the same pure function used by the map screen, or a single shared label table. |

**Zero residual risk is claimed.** `R-01` is the honest, load-bearing limitation.

---

## 6. Threat Model Conclusions

1. **The privacy boundary is already correctly drawn at the type level** by `AC-508.2`. OBS-001's job is
   to *not widen it*. Every new type in `design.md` §4 obeys the same allowlist discipline.
2. **The highest-probability failure is over-reach during implementation** (AC-3 persistence, AC-4
   upload, AC-1 raster display), not a novel attack. Controls are therefore mostly *forbidden-token
   scans* and *reflection oracles* attached to the implementation gate, not runtime defences.
3. **The Inspector adds no new externally reachable surface.** Its only egress is a user gesture, and
   its only content is closed enums plus bounded integers plus already-format-checked logger lines.
4. **Two operational hazards (`R-01`, `R-03`) are more likely to cause a repeat of `L05-D2` than any
   security failure.** They are documented prominently rather than engineered away, because engineering
   them away would require a `T4` persistence decision.

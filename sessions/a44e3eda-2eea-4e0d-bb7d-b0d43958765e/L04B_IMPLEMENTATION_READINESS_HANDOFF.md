# Stage L04B (`Task 6`) Implementation Readiness Handoff (Read-Only)

- **Change ID:** `LOC-001` (`Revision 1.3.0`, `Task 6` / `L04B`)
- **Risk Tier:** **`T4 (Critical Risk)`** per `policies/risk-tiers.md` (`POL-RISK-01`)
- **Governance Status:** **`AWAITING_L04B_G3_T4_AUTHORIZATION`** *(Read-only handoff; zero `L04B` implementation, zero live sockets, zero physical robot or ADB interaction performed)*

---

## 1. Landed Canonical Baseline & Steady-State CI Anchor

- **Canonical `origin/main` SHA:** `d52d685de768cf187d7156a925e825f17ea91111` (Tree `7f31920ee61f43219b85da753febbe5b6ad2d8b1`, Sole Parent `6f67aff9e04faa88a01f83eaf5d960802e14665a`)
- **Active Steady-State Policy (`policies/checks.json`, `15` checks):** `84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24`
- **Repository Variables:**
  - `vars.APPROVED_POLICY_SHA256` = `84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24`
  - `vars.TRANSITION_AUTHORIZATION` = `<unset>`
- **Steady-State CI Proof (`46149476856` Attempt `2`, `ci-46149476856-2`):** `is_transition = False`, `policy_file = policies/checks.json` (zero fallback to `checks.baseline.json`), `15/15 PASS`, `Evidence Audit PASSED`.

---

## 2. `L04B` (`Task 6`) Technical Implementation Readiness Contract

### 2.1 Authorized Paths (`tasks.md:86-93`)
- `app/src/local/java/com/weback/robot/protocol/local/` (`ReceiveOnlyTcpSource`)
- `app/src/local/java/com/weback/robot/security/` (`LocalLanTrustPolicy`, `LocalDiagnosticSanitizer`)
- `app/src/local/java/com/weback/robot/core/` (`VariantAppContainerFactory.kt` wiring `ReceiveOnlyTcpSource` + `LocalLanTrustPolicy` + `LocalDiagnosticSanitizer` into `OfflineAppContainer` / local container with `pilotCapabilityBridge = null`)
- `app/src/main/java/com/weback/robot/app/local/` & `app/src/main/java/com/weback/robot/ui/map/` (explicit per-session IP:9999 consent, unauthenticated LAN notice, `<= 1_000 ms` lifecycle teardown, normative FSM completions, and carry-forward fixes)
- `app/src/testLocal/java/com/weback/robot/...` (`LocalLanTrustPolicyTest`, `ReceiveOnlyTcpBoundaryTest`, `LocalPrivacyRedactionTest`, `LocalTimeoutAndEofTest`, `LocalLifecycleTeardownTest`, `LocalBackpressureBoundsTest`)
- `specs/changes/LOC-001/traceability.json` (status/evidence updates for `AC-506.2`, `AC-507.1`, `AC-507.2`, `AC-508.1`, `AC-508.2`, plus governed `MIN-L04A-01`/`AC-509.1` closure if bundled)
- **Strictly Prohibited / Untouched in `L04B`:**
  - Shared `app/src/main/java/com/weback/robot/security/SecretRedactor.kt` and `app/src/test/java/com/weback/robot/security/SecretRedactorTest.kt` MUST remain **100% unmodified** (`FIX-05`).
  - Zero edits to `src/cloudPilot/`, `src/debug/`, `src/pilot/`, `src/release/`, `policies/`, `verification/`, `.github/`, `app/build.gradle.kts`, or `AndroidManifest.xml` (unless explicitly authorized separately).

### 2.2 Core Security, Transport & Lifecycle Contracts (`REQ-LOCAL-506`..`508`)
1. **`LocalLanTrustPolicy` (`AC-507.2`, `design.md` §4):**
   - Accept strictly canonical dotted-decimal literal IPv4 (`^(0|[1-9][0-9]{0,2})(\.(0|[1-9][0-9]{0,2})){3}$`, octets `0..255`) in RFC1918 (`10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`) with last octet **`1..254`** (reject `.0` and `.255`) on fixed TCP port **`9999`**.
   - Construct raw 4-byte `InetAddress.getByAddress(fourBytes)` (**zero DNS resolution**), connect via `Socket(Proxy.NO_PROXY)` with `connect(..., 5_000)`, and verify exact connected peer 4-byte IPv4 + port `9999` after `connect()`.
   - Reject hostnames, redirects, subnet scans, discovery broadcasts, loopback, link-local, CGNAT, multicast, unspecified, broadcast, public IPv4, IPv6, IPv4-mapped IPv6, alternate IP notations (octal/hex/leading-zero), whitespace, URLs/userinfo, and port `!= 9999` before `connect()`.
   - Isolate any loopback test helper strictly under `src/test*`.
2. **Manual Per-Session User Consent & Honest Residual-Risk Notice (`AC-507.2`):**
   - Require explicit per-session operator confirmation of literal `IP:9999` target (**zero automatic reconnect** from `Disconnected` or `Error` or on rotation/background).
   - Display explicit UI notice stating raw HOSLAM TCP `9999` is unauthenticated/unencrypted and OS `INTERNET` + `LocalLanTrustPolicy` are application-level constraints, not kernel-enforced endpoint isolation.
3. **`ReceiveOnlyTcpSource` (`AC-507.1`):**
   - Implements `LocalTelemetryStreamSource` (`sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY`).
   - Structurally receive-only: **0** `sendCommand` APIs, **0** `socket.getOutputStream()` acquisitions/writes, **0** subscription probes/heartbeats, **0** discovery broadcasts, **0** cloud gateway or `SimulatorRobotTransport` calls (`0` application bytes sent on TCP peer `InputStream`).
4. **Monotonic Deadlines, Normative FSM & Lifecycle Teardown (`AC-508.1`, `design.md` §3):**
   - Use `MonotonicClock.elapsedMs()` (`SystemClock.elapsedRealtime()`): `connect = 5_000 ms`, `firstMap = 30_000 ms` (`Aux`/`Traj` increment counts only and do not satisfy `firstMap`), `stale = 10_000 ms` (`Aux`/`Traj` do not reset `lastValidMapElapsedMs`), absolute `inFrame = 15_000 ms` from first byte of frame (never extended by partial trickle), `sessionCap = 180_000 ms` (`Disconnected(SESSION_LIMIT_REACHED)`, not codec corruption; if `Error` already committed in race, `Error` wins).
   - Complete normative transitions (`design.md` §3.1): `Stale -> Streaming` (valid `MAP`), `Stale -> Error` (`15s` in-frame/codec/`IOException`), `Stale -> Disconnected` (`REMOTE_EOF` / `180s`), `WaitingForMap -> Error`, clean EOF `EOF_BEFORE_FIRST_MAP` fails map acceptance.
   - `UserStop` / `TargetChange` / `ScreenExit` -> `Idle` (increment `activeGenerationId`, close socket `<= 1_000 ms`, clear snapshot `null`).
   - `Background(!isChangingConfigurations)` -> `Disconnected(BACKGROUNDED)` (`<= 1_000 ms` close, clear snapshot `null`).
   - `Rotation` / `ConfigChange` -> `Disconnected(CONFIG_CHANGE_RECONNECT_REQUIRED)` (`<= 1_000 ms` close, clear snapshot `null`, manual reconnect only).
   - Retained snapshots in `REMOTE_EOF`, `SESSION_LIMIT_REACHED`, or post-map `Error` are never labeled live (`DISCONNECTED / STALE` or `ERROR / STALE`).
5. **`LocalDiagnosticSanitizer`, Bounded Memory, Backpressure & HOSLAM Codec Reuse (`AC-508.2`):**
   - `LocalDiagnosticSanitizer` maps `IOException` subclasses strictly to closed `LocalStreamFailureCode` enums without reading `Throwable.message`; construction-time `LocalDiagnosticEvent` + `LocalDiagnosticLogger` (`<= 200` entries, `<= 512` chars/entry) structurally forbid raw/formatted IPs, `ip:port`, SSIDs/BSSIDs, raw `Throwable` / `Throwable.message`, JWTs/credentials, raw frame bytes, and raster pixels.
   - Reuse existing `HoslamStreamFramer` and `HoslamFrameDecoder` (`0` `java.util.zip.Inflater` / ZLIB / LZ4 calls; `0` IEEE-754 float parsing on `hosltraj`).
   - Bounded memory on injected `dispatcherProvider.io`: `<= 1` latest validated `RasterSnapshot` (`<= 1_048_576` B pixels) + `<= 1` active framer buffer (`<= 2_097_152` B) + conflated latest-frame delivery + `1` cached UI `ImageBitmap` keyed by `frameGeneration`.
6. **Variant & DEX Isolation (`AC-506.2`):**
   - `ReceiveOnlyTcpSource`, `LocalLanTrustPolicy`, and `LocalDiagnosticSanitizer` match `LOCAL_LIVE_DEX_RULES` in `verification/checks/apk_validator.py` and MUST remain absent across all `.dex` files of `app-debug.apk` (`offline`) and `app-pilot.apk` (`pilot`), and absent from `src/release/`. `app-local.apk` MUST remain free of `CLOUD_PILOT_DEX_RULES`.

---

## 3. Preserved `L03A` Carry-Forward Obligations (All 4 Mandatory in `L04B`)

*(Line references verified directly on landed `d52d685de768cf187d7156a925e825f17ea91111` tree `7f31920e`)*:

1. **`G5-P2-1` — Stale codec error cleanup during live disconnect** (`LocalMapRepository.kt:524-544`, `disconnectAndClearSnapshotLocked`):
   - Clear `codecError = null` and `codecErrorCode = LocalCodecErrorCode.NONE` inside `disconnectAndClearSnapshotLocked` so background/rotation after `CODEC_ERROR` does not leak stale `codec=` tags into `SESSION_DISCONNECTED` diagnostic entries.
   - Verify in `LocalLifecycleTeardownTest` (`TEST-LOCAL-519`).
2. **`G5-P2-2` — Live `ScreenExit` teardown & unused binding cleanup** (`MainActivity.kt:70, 79-88`):
   - On `ScreenExit` (`BackHandler` at `MainActivity.kt:79-81` and `MapScreen onNavigateBack` at `MainActivity.kt:85-88`) during `LIVE_LAN_READ_ONLY`, invoke `mapViewModel.onStopSession()` to transition to `Idle`, close `ReceiveOnlyTcpSource` in `<= 1_000 ms`, and clear retained snapshot to `null` (preserving offline synthetic replay behavior where specified); remove unused `val mapUiState` binding at `MainActivity.kt:70`.
   - Verify in `LocalLifecycleTeardownTest` (`TEST-LOCAL-519`).
3. **`G5-P2-3` — Inline monotonic `STALE` evaluation after deep sleep** (`LocalMapRepository.kt:277-280, 348-378`):
   - Enforce immediate `STREAMING -> STALE` transition inline in `handleBytesChunkLocked` / `Aux` / `Trajectory` / `refreshClock()` whenever `(nowMs - lastValidMapElapsedMs) > STALE_THRESHOLD_MS` (`10_000 ms`) without resetting `lastValidMapElapsedMs`, even if coroutine `delay()` in `monitorStaleness` has not woken after device deep sleep.
   - Verify in `LocalTimeoutAndEofTest` (`TEST-LOCAL-518`).
4. **`L03A-R1-OBS-PARTIAL-FRAME` — Partial-frame boundary deadline observation** (`LocalMapRepository.kt:348-378, 385-404`):
   - Ensure completing an `AUX` or `TRAJECTORY` frame inside a coalesced chunk that immediately begins trailing partial bytes of a subsequent frame cleanly anchors `partialFrameStartedElapsedMs` at the new frame boundary so the absolute `15_000 ms` `inFrame` deadline triggers strictly per incomplete frame without extension or false freshness resets.
   - Verify in `LocalTimeoutAndEofTest` (`TEST-LOCAL-518`).

---

## 4. Required `L04B` Acceptance Tests & T4 Governance

- **New `src/testLocal/` Oracles:**
  - `TEST-LOCAL-515`: `LocalLanTrustPolicyTest` (`AC-506.2`, `AC-507.2`)
  - `TEST-LOCAL-516`: `ReceiveOnlyTcpBoundaryTest` (`AC-507.1`)
  - `TEST-LOCAL-517`: `LocalPrivacyRedactionTest` (`AC-508.2`, plus unmodified `SecretRedactorTest` in common `src/test/`)
  - `TEST-LOCAL-518`: `LocalTimeoutAndEofTest` (`AC-508.1`, incl. `G5-P2-3` & `L03A-R1-OBS-PARTIAL-FRAME`)
  - `TEST-LOCAL-519`: `LocalLifecycleTeardownTest` (`AC-508.1`, incl. `G5-P2-1` & `G5-P2-2`)
  - `TEST-LOCAL-520`: `LocalBackpressureBoundsTest` (`AC-508.1`, `AC-508.2`)
- **Preserved Multi-Variant & DEX Gates:** `TEST-LOCAL-514` (`3`-way `apk_validator.py` confirming `LOCAL_LIVE_DEX_RULES` absent from `offline`/`pilot` and `CLOUD_PILOT_DEX_RULES` absent from `local`), `TEST-LOCAL-522` (`testDebugUnitTest`, `testPilotUnitTest`, `testLocalUnitTest`, `assemblePilotAndroidTest`).
- **T4 Governance Prerequisites:**
  1. Explicit dual Human PO + Lead Maintainer **G3 T4 authorization** for `L04B` before creating the `L04B` branch or writing `L04B` code.
  2. All automated CI/local runs must verify against steady-state 15-check `policies/checks.json` (`84b500ca...`) with `is_transition = false` and zero live robot/network contact.
  3. Preserve `TEST-LOCAL-509` CI private capture `NOT_RUN` and `TEST-LOCAL-523` (`HIL-01`..`HIL-06`) `NOT_RUN`.

---

## 5. Verified Built APKs & Optional Owner Installation Guide

*(Agent performed **zero** ADB installation or physical device interaction; physical Android UAT remains `NOT_RUN`.)*

| Variant | Verified Local Path | Size (Bytes) | SHA-256 Digest | Notes |
|---|---|---:|---|---|
| **`local`** (`com.weback.robot.local`) | `/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04a/app/build/outputs/apk/local/app-local.apk` | `24,788,275` | `b83787fdb6d968bfd3c2543d4cc707e63a9f7f66521e898c8c0044bcc5457b09` | `L04A` Day-1 isolated variant (`INTERNET` only; currently offline synthetic replay until `L04B`) |
| **`debug`** (`com.weback.robot`) | `/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04a/app/build/outputs/apk/debug/app-debug.apk` | `25,707,431` | `c60f8a408f3f1883b018baabc2ae6e9d1f14f2791b5922abcf7435467376d9f4` | Offline simulator + synthetic HOSLAM replay (`INTERNET`-free) |

### Optional Owner Verification & Installation Commands (Manual Owner Execution Only)
```bash
# 1. Verify exact SHA-256 digests before installing
sha256sum \
  /home/quan/workspace/project/weback-android/.worktrees/loc-001-l04a/app/build/outputs/apk/local/app-local.apk \
  /home/quan/workspace/project/weback-android/.worktrees/loc-001-l04a/app/build/outputs/apk/debug/app-debug.apk

# 2. Optional install on authorized Android >= 12 test phone (distinct applicationIds coexist cleanly)
adb install -r /home/quan/workspace/project/weback-android/.worktrees/loc-001-l04a/app/build/outputs/apk/local/app-local.apk
adb install -r /home/quan/workspace/project/weback-android/.worktrees/loc-001-l04a/app/build/outputs/apk/debug/app-debug.apk
```

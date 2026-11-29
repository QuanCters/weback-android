# STAGE L01R2 — INDEPENDENT REMEDIATION VERIFICATION REPORT (`LOC-001` rev `1.1.0`)

- **Review Role:** Independent Principal Software Architect, Protocol Engineer, Security Reviewer, and Verification Engineer
- **Target Change:** `LOC-001` (`Revision 1.1.0`, `T4 Critical Risk`)
- **Worktree & Branch:** `/home/quan/workspace/project/weback-android/.worktrees/rapido-local-spec` (`spec/rapido-local-first`)
- **Verified Base Anchor:** `184175a14e5eb6659396c95624e2d3b08d1078a1` (`tree` `4a460199553cb237114895d105f4e20971f409d6`)
- **Verified Manifest Digest:** `016f04018555cd549ae347b02ad14a5e5663379a13a7deb31d87ca60d09074e8` (`17` sorted spec/engineering files)
- **Overall Verdict:** **`CHANGES_REQUIRED`**

---

## Executive Verdict & Summary

Stage `L01F` cleanly resolved the two original `L02A` blockers (`FIND-L01R-01` and `FIND-L01R-02`), all `P2`/`P3` traceability/oracle/asset findings (`FIND-L01R-07`, `08`, `09`, `10`), and several important `T4`/FSM details (`localImplementation` Compose dependencies, pinned `testBuildType = "pilot"`, `Proxy.NO_PROXY`, `Stale -> Error`, absolute `15s` in-frame deadline, `checks.baseline.json` update, zero fabricated digests).

**However, independent inspection against canonical `origin/main` (`184175a`) and across revised documents identified `4` P1 defects (`1` regression + `3` partially unresolved T4/FSM defects), `2` P2 defects (Workstream C & Workstream D), and `1` P3 operational omission:**

| Closure / Finding Group | Counts | Status |
|---|---|---|
| Original `FIND-L01R-01`..`10` (`0` P0, `6` P1, `3` P2, `1` P3) | `6` `CLOSED`, `3` `PARTIALLY_RESOLVED`, `0` `NOT_RESOLVED`, `1` `REGRESSION_INTRODUCED` | See [L01R2_FINDINGS_CLOSURE_REGISTER.json](file:///home/quan/.gemini/antigravity-cli/brain/259d2280-8290-413d-b9e5-d3b8515b6eb1/L01R2_FINDINGS_CLOSURE_REGISTER.json) |
| Newly identified `FIND-L01R2-01`..`07` | `0` P0, `4` P1, `2` P2, `1` P3 | See [L01R2_NEW_FINDINGS_REGISTER.json](file:///home/quan/.gemini/antigravity-cli/brain/259d2280-8290-413d-b9e5-d3b8515b6eb1/L01R2_NEW_FINDINGS_REGISTER.json) |

**Result:** `LOC-001` rev `1.1.0` is **not yet ready** for formal human `G0`–`G2` specification approval or spec-only merge. All `6` blocking items (`FIND-L01R2-01`..`06`) require a concise spec-only polish pass (`L01F2`) before human sign-off. Note that `Task 2` (`L02A`)`'s underlying pure-JVM framer protocol & oracle contract is sound (`FIND-L01R-01` & `02` closed), except test path alignment (`FIND-L01R2-02`) should be settled in `L01F2` before `LOC-001` lands.

---

## Workstream A — Baseline Integrity & Closure Summary

- **Git Anchor & Isolation Verified:**
  - `.worktrees/rapido-local-spec` (`spec/rapido-local-first`): `HEAD == 184175a14e5eb6659396c95624e2d3b08d1078a1`, `tree == 4a460199553cb237114895d105f4e20971f409d6`, `git diff --stat HEAD` empty, untracked strictly limited to the `17` spec/engineering paths (`9` in `specs/changes/LOC-001/`, `2` in `docs/engineering/L01_*`, `6` in `docs/engineering/L01F_*`).
  - Root checkout (`/home/quan/workspace/project/weback-android`, `fct-004c-candidate` `51bdd70d0314a1bdf3a13a670ec5d418fc74879b`): untouched (sole untracked path `docs/rapido_spec_pack/`).
  - Deferred performance branches (`perf/opt-a-ci-diagnostic-cache` `00a258d`, `perf/opt-b-gradle-harness-tests` `c1d0804`): untouched.
  - Protected files (`policies/checks.json` = `fd870ee6...`, `policies/checks.baseline.json` = `e688b6fe...`, `policies/*.md|*.json`, `verification/**/*.py`): byte-for-byte identical to `184175a`.
- **Closure Statuses:**
  - **`CLOSED` (`6`):** `FIND-L01R-01`, `FIND-L01R-02`, `FIND-L01R-07`, `FIND-L01R-08`, `FIND-L01R-09`, `FIND-L01R-10`.
  - **`PARTIALLY_RESOLVED` (`3`):** `FIND-L01R-04` (see `FIND-L01R2-02`, `03`, `07`), `FIND-L01R-05` (see `FIND-L01R2-04`), `FIND-L01R-06` (see `FIND-L01R2-05`).
  - **`REGRESSION_INTRODUCED` (`1`):** `FIND-L01R-03` (see `FIND-L01R2-01`).

---

## Workstream B — `L02A` Framer & HOSLAM Protocol Contract Verification

Independently verified across [design.md](file:///home/quan/workspace/project/weback-android/.worktrees/rapido-local-spec/specs/changes/LOC-001/design.md) §2 (`lines 61-111`), [requirements.md](file:///home/quan/workspace/project/weback-android/.worktrees/rapido-local-spec/specs/changes/LOC-001/requirements.md) (`AC-502.1`..`503.2`), [validation.md](file:///home/quan/workspace/project/weback-android/.worktrees/rapido-local-spec/specs/changes/LOC-001/validation.md) (`TEST-LOCAL-502`..`506`, `510`, `511`), and [tasks.md](file:///home/quan/workspace/project/weback-android/.worktrees/rapido-local-spec/specs/changes/LOC-001/tasks.md) (`Task 2`):

- **Exact Supported Magics:** `hoslmap\0` (`68 6f 73 6c 6d 61 70 00`), `hoslcac\0` (`68 6f 73 6c 63 61 63 00`), `hosltraj` (`68 6f 73 6c 74 72 61 6a`).
- **Unsigned u32 LE Decoding & Allocation Cap:** `readU32Le` decodes every byte via `(bytes[offset + i].toLong() and 0xFFL)` before shifting; checks `16L <= declaredLength <= 2_097_152L` on `Long` strictly prior to `.toInt()` or allocation (`MAX_FRAME_BYTES = 2_097_152L`, staging header = `12` bytes, zero unbounded buffering).
- **High-Bit Length Oracle (`0x80000010` & `0xFFFFFFFF`):** `TEST-LOCAL-505` requires strictly `FrameTooLarge(0L, 2_147_483_664L)` and `FrameTooLarge(0L, 4_294_967_295L)`, explicitly forbidding `InvalidLength`, and `TEST-LOCAL-511` mutant #4 verifies catching signed-`Int` length decoding bugs.
- **Chunk Ownership, Ordering & Terminal Error State:** `feed(chunk, offset, length)` validates range bounds and copies bytes synchronously without retaining `chunk`; delivers validated complete frames in order (`Frames` / `Failed(validFramesBeforeFailure, error)`); freezes on `terminalError` (no magic resync or partial trailing output) until `reset()`.
- **Clean EOF vs Truncation:** Boundary EOF in `finish()` returns non-error `HoslamFinishResult.EndOfStream(framesDelivered, bytesConsumed)`; `1..11` header bytes or incomplete body bytes emit terminal `TruncatedFrame(frameStartOffset, bytesReadInFrame)`.
- **Deterministic Multi-Fault Precedence & Error Offset:** `12` header bytes -> `InvalidMagic` -> `InvalidLength` (`<16L`) / `FrameTooLarge` (`>2_097_152L`) -> body bytes -> `InvalidChecksum`, with `frameStartOffset: Long` as 0-based session-relative frame start offset; separated cleanly from `L02B` `HoslamFrameDecoder` (`<40` -> `MAP_LENGTH_BELOW_40`, `W/H` -> `InvalidDimensions`, `totalLength != aligned + 4` -> `MAP_LENGTH_LAYOUT_MISMATCH`, nonzero pad `0..3` -> `InvalidPadding`).
- **Zero ZLIB on HOSLAM TCP & Reproducible Fixture Import:** `L02A`/`L02B` explicitly ban `java.util.zip.Inflater` / ZLIB / LZ4 (raw u8 grayscale at offset `36`). `Task 2` imports the `8` SHA-256-verified synthetic files into `app/src/test/resources/hoslam/` (subject to `FIND-L01R2-02` alignment on `testLocalShared` vs `test` directory naming).

---

## Workstream C — Trajectory `N=0`, `NaN`, and `Infinity` Assumptions (`FIND-L01R2-06`)

Inspected [hoslam-evidence-and-unknowns.md](file:///home/quan/workspace/project/weback-android/.worktrees/rapido-local-spec/specs/changes/LOC-001/hoslam-evidence-and-unknowns.md) (`lines 24-47`), [requirements.md](file:///home/quan/workspace/project/weback-android/.worktrees/rapido-local-spec/specs/changes/LOC-001/requirements.md) (`AC-504.1`..`504.2`), and [docs/rapido_spec_pack/tools/verify_capture.py](file:///home/quan/workspace/project/weback-android/docs/rapido_spec_pack/tools/verify_capture.py) (`line 46`):

- **What `L01F` got right:** Did NOT claim `N=0` is invalid from `E-002` absence (`1..144` observed; `N=0` at `L=16` permitted structurally) and explicitly banned emitting pose, heading, battery, calibration, or path overlay models (`AC-504.2`).
- **Defective epistemic framing (`FIND-L01R2-06`, P2):** `hoslam-evidence-and-unknowns.md` §2 labels the whole section `VERIFIED_CAPTURE`, yet `line 46` and `AC-504.1` refer to `hosltraj` payloads as `"candidate float32 LE pairs"` alongside `N=0` and `NaN`/`Infinity` handling. `E-002` and `verify_capture.py` (`(size-16) % 8 == 0`) do **not** establish that the 8-byte slots are IEEE-754 float32 rather than int32/fixed-point/IDs, nor whether real firmware ever emits `N=0` or non-finite values. `L02B` should check `(length - 16) % 8 == 0` strictly on raw byte length with zero float decoding or arithmetic, and §2 must cleanly partition **Capture-Verified (`E-002`)** vs **Defensive Codec Constraint** vs **Unknown Vendor Semantics (`U04`)**.

---

## Workstream D — Shared `SecretRedactor.kt` Modification Scope (`FIND-L01R2-05`)

Inspected [SecretRedactor.kt](file:///home/quan/workspace/project/weback-android/.worktrees/rapido-local-spec/app/src/main/java/com/weback/robot/security/SecretRedactor.kt), [DiagnosticLogger.kt](file:///home/quan/workspace/project/weback-android/.worktrees/rapido-local-spec/app/src/main/java/com/weback/robot/security/DiagnosticLogger.kt), [DiagnosticLoggerTest.kt](file:///home/quan/workspace/project/weback-android/.worktrees/rapido-local-spec/app/src/test/java/com/weback/robot/security/DiagnosticLoggerTest.kt), and [PilotSanitizedExporterTest.kt](file:///home/quan/workspace/project/weback-android/.worktrees/rapido-local-spec/app/src/test/java/com/weback/robot/security/PilotSanitizedExporterTest.kt):

- **Architectural Data Minimization Already Defined:** `design.md` `line 189` specifies `LocalDiagnosticEvent` accepting only safe typed metadata/counters (no IP strings, no `ByteArray`, no `RasterSnapshot`/`RawHoslamFrame`, no raw `Throwable`).
- **Why modifying shared `SecretRedactor.kt` in `Task 6` fails review (`FIND-L01R2-05`, P2):**
  1. `SecretRedactor.kt` is a **T3/T4 security-critical shared module** in `src/main/` consumed by frozen cloud pilot (`PilotSanitizedExporter`, `DiagnosticLogger`, OkHttp/WS gateways) and offline builds (`policies/risk-tiers.md`).
  2. The specified regex `\b(?:\d{1,3}\.){3}\d{1,3}(?::\d{1,5})?\b` is overly broad (matches `127.0.0.1:8080`, 4-part dotted version strings, `999.999.999.999`, and cloud `safeHostPath` diagnostics globally across all build variants).
  3. Because `SecretRedactorTest.kt` sits in `app/src/test/java/` and `Task 5` replaces `testLocal` java `srcDirs`, the test won't even run under `local-android-unit-tests`!
  - **Preference:** Keep `SecretRedactor.kt` and `SecretRedactorTest.kt` completely untouched; isolate any local exception/IP scrubber strictly inside `src/local/.../security/` alongside construction-time IP-free `LocalDiagnosticEvent`.

---

## Workstream E — T4 Architecture & Build Topology Feasibility (`FIND-L01R2-01`, `02`, `03`, `07`)

Independent check against canonical `184175a` ([WeBackApplication.kt](file:///home/quan/workspace/project/weback-android/.worktrees/rapido-local-spec/app/src/main/java/com/weback/robot/WeBackApplication.kt), [AppContainer.kt](file:///home/quan/workspace/project/weback-android/.worktrees/rapido-local-spec/app/src/main/java/com/weback/robot/core/AppContainer.kt), [MainActivity.kt](file:///home/quan/workspace/project/weback-android/.worktrees/rapido-local-spec/app/src/main/java/com/weback/robot/MainActivity.kt), [app/build.gradle.kts](file:///home/quan/workspace/project/weback-android/.worktrees/rapido-local-spec/app/build.gradle.kts), [apk_validator.py](file:///home/quan/workspace/project/weback-android/.worktrees/rapido-local-spec/verification/checks/apk_validator.py), [transition.py](file:///home/quan/workspace/project/weback-android/.worktrees/rapido-local-spec/verification/checks/transition.py), [.github/workflows/ci.yml](file:///home/quan/workspace/project/weback-android/.worktrees/rapido-local-spec/.github/workflows/ci.yml)):

- **Verified Feasible / Sound Parts:**
  - `local` buildType with `applicationIdSuffix = ".local"`, `INTERNET` only in `app/src/local/AndroidManifest.xml` (offline `debug` and `release` remain `INTERNET`-free), `localImplementation` Compose BOM + `ui-test-manifest`, pinned `testBuildType = "pilot"`, symmetric 3-way `apk_validator.py` token/path checks, `policies/checks.baseline.json` update (`e688b6... -> fd870ee6...`), and `TO_BE_COMPUTED_IN_L04A_PR` with `retired_policies`.
- **Three P1 + One P3 Defects Proven Against `184175a`:**
  1. **`FIND-L01R2-01` (`P1`):** `design.md` §1.1 strips cloud/session members and `DefaultAppContainer` out of `src/main/` `AppContainer` while claiming `157` tests in `app/src/test/java/` stay completely untouched — **compile-incompatible** with 12 existing `src/test/` files + `PilotDeviceAcceptanceInstrumentationTest.kt` (`src/androidTest/`). Also leaves `OfflineFixture*` / `SessionCoordinator` / `DeviceInventoryRepository` / `PilotReadOnlyTransportBoundary` source-set placement ambiguous.
  2. **`FIND-L01R2-02` (`P1`):** `testLocal.java.setSrcDirs(listOf("src/testLocalShared/java", "src/testLocal/java"))` excludes `app/src/test/java/`, contradicting claims that `DashboardScreenControlTest`, `DomainPurityTest`, `LocalReplayViewerTest`, and `LocalMapTruthfulnessUiTest` run in `testLocalUnitTest`, and omits `L02A`–`L03A` tests & `app/src/test/resources/hoslam/`.
  3. **`FIND-L01R2-03` (`P1`):** `apk_validator.py` line 174 `cls.startswith(prohibited)` with `;`-terminated `prohibited_dex_prefixes` (`ReceiveOnlyTcpSource;`, `LocalLanTrustPolicy;`, `CLOUD_PILOT_DEX_CLASSES`) misses `$Companion`, suspend lambdas, and anonymous DEX classes, and omits `DefaultPilotContainer`/`PilotCapabilityBridgeImpl`, `PilotCapabilityRestrictedInventoryGateway`, `PilotReadOnlyWebSocketTransport`, `AndroidKeystoreAeadCipherProvider`, and `PilotReadinessSheet`.
  4. **`FIND-L01R2-07` (`P3`):** `t4-transition-proposal.md` §4.3 omits updating `vars.APPROVED_POLICY_SHA256` after `L04A` merges (`transition.py` lines 253–287 would otherwise fall back via `checks.baseline.json` to 11 checks on `L04B` PRs).

---

## Workstream F — Lifecycle FSM & Retention Contract (`FIND-L01R2-04`)

- **Closed improvements:** Added `Stale -> Streaming`, `Stale -> Error`, `Stale -> Disconnected`, `WaitingForMap -> Error`, clean EOF from all connected states, `180 s` `SessionLimitReached`, absolute `15_000 ms` in-frame deadline from first byte, `<= 1_000 ms` close SLA, `ON_STOP` (`!isChangingConfigurations`) vs rotation manual-reconnect decision, `.1..254` conservative MVP IPv4 rule, `Socket(Proxy.NO_PROXY)` + post-connect peer check, and visible unauthenticated-TCP disclosure.
- **Blocking Defect (`FIND-L01R2-04`, P1):** In `design.md` §3, Mermaid `stateDiagram-v2` lines `123`, `128`, `133`, `138` transition `Background` and `Rotation` from active states to **`Idle`**, directly contradicting §3.2 lines `167–168` (`Disconnected(BACKGROUNDED)` and `Disconnected(CONFIG_CHANGE_RECONNECT_REQUIRED)` with explicit `"Disconnected (... Manual Reconnect Required)"` UI labels), and omits `Disconnected`/`Error` behavior on `Rotation` and `UserStart`.

---

## Workstream G — Traceability, Oracles, Mutation Protocol & Evidence Honesty

- **Cardinality & Consistency (Programmatically Verified):**
  - `10` requirements (`REQ-LOCAL-501`..`510`), `22` single-stage ACs (`AC-501.1`..`510.3`), `23` test oracles (`TEST-LOCAL-501`..`523`), zero orphan requirements, zero orphan tests, zero multi-stage ACs, zero `/home/` or `file://` leaks across all 17 files.
- **Oracle Integrity:** Independent synthetic vectors (`valid_mixed.bin` + 6 negative `.bin`s), spy provider counters (`TEST-LOCAL-513`, `516`), loopback fake server `0`-byte write checks, fake monotonic clock trickle deadlines (`TEST-LOCAL-518`), isolated temp-workspace `11`-mutant protocol (`TEST-LOCAL-511`), and defensive `copyOf()`/`equals`/`hashCode`/redacted `toString()` (`RawHoslamFrame`, `RasterSnapshot`) are solid.
- **Four-Tier Evidence Discipline:** Private capture `E-002` (`hoslmap_20261127_075438.bin`, `TEST-LOCAL-509`) and physical HIL `HIL-01`..`06` (`TEST-LOCAL-523`) are explicitly isolated as `NOT_RUN` in CI and distinct from `android_smoke_test.py`. Note minor `traceability.json` single-check schema limitation noted in `FIND-L01R2-07`.

---

## Workstream H — Independent Verification Ledger (Executed Read-Only on `.worktrees/rapido-local-spec`)

| Check | Outcome | Observed Evidence |
|---|---|---|
| Git state & protected SHA-256 | `PASS` | `HEAD=184175a14e5eb6659396c95624e2d3b08d1078a1`, `tree=4a460199553cb237114895d105f4e20971f409d6`, clean tracked tree, exact hashes on all `policies/` and `verification/` files |
| `python3 -B verification/checks/spec_validator.py --repo-root .` | `PASS` | `Auditing links across 81 markdown specification files... Spec Hygiene Validation PASSED: 100% links valid, requirements traced.` |
| `PYTHONPATH=. python3 -B -m unittest discover -s verification/selftests` | `PASS` | `Ran 195 tests in 17.980s` — `OK` (`0` failures, `0` errors, `0` skipped) |
| Synthetic fixtures + `verify_capture.py` + `manifest.json` | `PASS` | `0` manifest SHA-256 mismatches; `valid_mixed.bin` PASS (`220` B, `4` maps / `1` aux / `1` traj, pads `0..3`, `4` unique rasters); all `6` negative vectors failed with exit `1` |
| Private capture `E-002` (`TEST-LOCAL-509`) | **`NOT_RUN`** | Private BIN file absent from repository and not supplied; never fabricated or simulated as hardware proof |
| Physical HIL (`HIL-01`..`06`, `TEST-LOCAL-523`) | **`NOT_RUN`** | Explicitly prohibited prior to approved `L04B` and written PO/Lead Maintainer HIL authorization |

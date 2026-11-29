# Stage L02A — HOSLAM Stream Framer Implementation & Verification Report

- **Verdict:** `READY_FOR_L02A_INDEPENDENT_CODE_REVIEW`
- **Initiative / Task:** `LOC-001` rev `1.2.0` — `Task 2` (`L02A`), Risk Tier `T3`
- **Date (UTC):** `2026-11-27`
- **Draft Pull Request:** [`https://github.com/QuanCters/weback-android/pull/17`](https://github.com/QuanCters/weback-android/pull/17) (`OPEN`, `isDraft: true`, targeting `main`)

---

## 1. Canonical Baseline & Gate G3 Prerequisites

| Check | Verified Evidence |
|---|---|
| Canonical `origin/main` | `ddd4846ba99a6c7162f81c39a383098095030eea` (tree `a89b52b029289f1ccd07adbd3d3c8e0c1c0ef4d1`) |
| PR #16 Provenance | `MERGED` at `2026-11-27T10:38:36Z` by `QuanCters` (`L01R3`: `READY_FOR_HUMAN_SPEC_APPROVAL`, post-merge CI `45983829564` `success`) |
| Active Policy (`policies/checks.json`) | `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4` (unchanged) |
| Baseline Policy (`policies/checks.baseline.json`) | `e688b6fef22290281facf91d26f42ae53ff527ca7f6b599a750d24d66873985e` (unchanged) |
| Human Authorization (`G0`/`G1`/`G2`/`G3`) | Issued by Product Owner & Lead Maintainer (`QuanCters`) for `LOC-001` `Task 2` (`L02A`) only |
| Verification Agent `G3` Audit | Independent `verification-agent` verified `POL-GATE-01` §3.1 DoR, `spec_validator.py` (`84` md files `PASS`), `test_adapter.py` (`195/195` `PASS`), and fixture pack (`G3_ACCEPTED`) |
| Isolated Worktree & Branch | `.worktrees/loc-001-l02a` on `feature/loc-001-l02a-hoslam-framer` branched from `ddd4846ba99a6c7162f81c39a383098095030eea` |

---

## 2. Production, Test & Traceability Files Changed (`23` Files)

### Production Kotlin (`app/src/main/java/`)
- `domain/map/`:
  - [HoslamFrameKind.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02a/app/src/main/java/com/weback/robot/domain/map/HoslamFrameKind.kt) — `MAP`, `AUX`, `TRAJECTORY` enum.
  - [LocalCodecError.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02a/app/src/main/java/com/weback/robot/domain/map/LocalCodecError.kt) — envelope `sealed interface` cases (`InvalidMagic`, `InvalidLength`, `FrameTooLarge`, `TruncatedFrame`, `InvalidChecksum`) with 0-based `frameStartOffset: Long` and zero raw payload fields.
  - [RawHoslamFrame.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02a/app/src/main/java/com/weback/robot/domain/map/RawHoslamFrame.kt) — defensive `rawFrameBytes.copyOf()` on construction, `copyBytes()`, `copyBodyBytes()`, unsigned `frameByteAt()` / `bodyByteAt()`, content `equals`/`hashCode`, redacted `toString()` (zero raw bytes).
- `protocol/local/codec/`:
  - [HoslamByteUtils.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02a/app/src/main/java/com/weback/robot/protocol/local/codec/HoslamByteUtils.kt) — `readU32Le` (`(b.toLong() and 0xFFL)` shifts) and `computeAdditiveChecksum` (`mod 2^32`).
  - [HoslamFeedResult.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02a/app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFeedResult.kt) — `Frames(frames)` and `Failed(validFramesBeforeFailure, error)`.
  - [HoslamFinishResult.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02a/app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFinishResult.kt) — `EndOfStream(framesDelivered, bytesConsumed)` and `Failed(error)`.
  - [HoslamStreamFramer.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02a/app/src/main/java/com/weback/robot/protocol/local/codec/HoslamStreamFramer.kt) — incremental state machine, pre-allocation `16L..2_097_152L` check on `Long`, deterministic 5-step envelope precedence, terminal failure isolation without magic resync, explicit `reset()`.

### Unit Tests (`app/src/test/java/com/weback/robot/protocol/local/codec/`)
- [HoslamTestFixtures.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02a/app/src/test/java/com/weback/robot/protocol/local/codec/HoslamTestFixtures.kt) — independent test-only builder, SHA-256 helper, and resource loader.
- [HoslamFramerMagicChecksumTest.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02a/app/src/test/java/com/weback/robot/protocol/local/codec/HoslamFramerMagicChecksumTest.kt) — `TEST-LOCAL-502` (`6` tests).
- [HoslamFramerChunkingTest.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02a/app/src/test/java/com/weback/robot/protocol/local/codec/HoslamFramerChunkingTest.kt) — `TEST-LOCAL-503` (`8` tests).
- [HoslamFramerEofTest.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02a/app/src/test/java/com/weback/robot/protocol/local/codec/HoslamFramerEofTest.kt) — `TEST-LOCAL-504` (`7` tests).
- [HoslamFramerNegativeTest.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02a/app/src/test/java/com/weback/robot/protocol/local/codec/HoslamFramerNegativeTest.kt) — `TEST-LOCAL-505` (`5` tests).
- [RawHoslamFrameContractTest.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02a/app/src/test/java/com/weback/robot/protocol/local/codec/RawHoslamFrameContractTest.kt) — ownership, immutability, equality, redacted `toString()` (`5` tests).
- [HoslamPropertyStressTest.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02a/app/src/test/java/com/weback/robot/protocol/local/codec/HoslamPropertyStressTest.kt) — `TEST-LOCAL-510` framing stress portion (`3` tests).

### Traceability (`specs/changes/LOC-001/traceability.json`)
- Updated `AC-502.1` and `AC-502.2` `status` (`PLANNED` -> `VERIFIED`) and `evidence_ref` only; all other ACs and specification documents remain frozen.

---

## 3. Synthetic Fixture Import & `verify_capture.py` Verification (`app/src/test/resources/hoslam/`)

Strictly 8 files imported from `docs/rapido_spec_pack/fixtures/` (zero private BIN/PCAPs):

| File | Bytes | Verified SHA-256 | `verify_capture.py` | `L02A` Framer Behavior |
|---|---:|---|---|---|
| `manifest.json` | `2140` | `a7adc22e4a639f9e6a3f5e2b0c4e97b2e39821fd47e9ae86ab7e5f73ec5bec93` | Metadata reference | Verified in `HoslamFramerChunkingTest` |
| `valid_mixed.bin` | `220` | `631aa7fabc331da5b9245a193a4f00c0a242096e487db96dfca2707835a46fe5` | Exit `0` (`4` map, `1` aux, `1` traj) | Emits `6` frames + `EndOfStream(6L, 220L)` |
| `bad_checksum.bin` | `44` | `47c0c4c613ddf1ac444c8fee89234fcec7d6236efd95c64c60cd7e3a791f5c82` | Exit `1` (`checksum mismatch: 0`) | `InvalidChecksum(0L)` |
| `bad_padding.bin` | `44` | `197a8fb2ccc787dfa6ae9018cb060ab399ecab8c277c4bc507384dd8eb6d74d7` | Exit `1` (`layout/padding: 0`) | **Valid envelope** (checksum `1298L`); emits `RawHoslamFrame(MAP, 0L)` — padding rejection deferred to `L02B` |
| `truncated.bin` | `43` | `73bfe975102a62cac5e14fb2012e0176d36de4d08560bf3923760faa8e701743` | Exit `1` (`truncated body: 0`) | `finish()` -> `TruncatedFrame(0L, 43)` |
| `oversized_header.bin` | `12` | `9a27de4e74dca8188e505429a0abaf0e67bf8e46a5c8f91ce6de88ea3c4b9890` | Exit `1` (`invalid length: 0`) | `FrameTooLarge(0L, 2_097_153L)` |
| `unknown_magic.bin` | `16` | `afa798ad53b0e767064ac78da97455039e5f98db0c2777eb518c7bb4e95e6431` | Exit `1` (`invalid magic: 0`) | `InvalidMagic(0L)` |
| `zero_width.bin` | `40` | `40996e4c94c3a2d4f25cbdb24bc0f3b677b8bd5cee666329d602b5e749dc842c` | Exit `1` (`dimensions: 0`) | **Valid envelope** (checksum `907L`); emits `RawHoslamFrame(MAP, 0L)` — dimension rejection deferred to `L02B` |

---

## 4. RED / GREEN / REFACTOR & Requirements Coverage

1. **Baseline Check (`.worktrees/loc-001-l02a` pre-edit):** `./gradlew testDebugUnitTest --no-daemon` -> `BUILD SUCCESSFUL` (`157/157` baseline tests).
2. **RED Phase (minimal contract stubs + full tests):** `./gradlew testDebugUnitTest --tests "com.weback.robot.domain.DomainPurityTest" --tests "com.weback.robot.protocol.local.codec.*" --no-daemon` -> `35 tests completed, 33 failed` (`DomainPurityTest` `1/1` PASS; `HoslamFramerChunkingTest` `7/8` FAIL on framing assertions with fixture hash check passing; `HoslamFramerEofTest` `7/7` FAIL; `HoslamFramerMagicChecksumTest` `6/6` FAIL; `HoslamFramerNegativeTest` `5/5` FAIL; `HoslamPropertyStressTest` `3/3` FAIL; `RawHoslamFrameContractTest` `5/5` FAIL).
3. **GREEN Phase:** Implemented pure-JVM domain/codec logic; fixed clean frame-boundary branch in `HoslamFramerEofTest.testTruncationAtEveryRelevantByteOffsetAcrossValidMixedStream` (`prefixLen` in `{44, 64, 88, 132, 176}` asserts `EndOfStream`, all `214` non-boundary prefixes assert `TruncatedFrame`); targeted suite passed `35/35`.
4. **REFACTOR Phase:** Eliminated per-call `ArrayList` allocations in `HoslamStreamFramer.feed` when zero frames complete in a chunk (lazy allocation) and added header staging bound assertions (`0..11` bytes) in `HoslamPropertyStressTest`; re-ran targeted tests (`35/35` PASS), forbidden-token scan (`CLEAN_ZERO_FORBIDDEN_IMPORTS`), and `spec_validator.py` (`PASS`).

| Requirement / AC | Oracles & Test Classes | Executed Count | Verdict |
|---|---|---:|---|
| `REQ-LOCAL-502` / `AC-502.1` | `TEST-LOCAL-502` (`HoslamFramerMagicChecksumTest`), `TEST-LOCAL-503` (`HoslamFramerChunkingTest`), `RawHoslamFrameContractTest` | `19` (`6 + 8 + 5`) | `PASS` |
| `REQ-LOCAL-502` / `AC-502.2` | `TEST-LOCAL-504` (`HoslamFramerEofTest`), `TEST-LOCAL-505` (`HoslamFramerNegativeTest`), `TEST-LOCAL-510` framing (`HoslamPropertyStressTest`) | `15` (`7 + 5 + 3`) | `PASS` |
| Existing Domain Purity | `DomainPurityTest` | `1` | `PASS` |
| Existing Baseline Suite | All `157` pre-existing unit tests (`testDebugUnitTest` & `testPilotUnitTest`) | `157` per variant | `PASS` |

---

## 5. Error-Contract, Fragmentation, Stress & Memory Invariants

- **Error Contract & Precedence:** Verified `12`-byte header collection (`TruncatedFrame` on `1..11` bytes) -> exact 8-byte magic (`InvalidMagic`) -> unsigned `Long` length bounds (`< 16L` -> `InvalidLength`; `> 2_097_152L`, including `0x80000010L = 2_147_483_664L` and `0xFFFFFFFFL = 4_294_967_295L`, -> strictly `FrameTooLarge` prior to `.toInt()`/allocation) -> body completion (`TruncatedFrame`) -> trailing u32 LE additive checksum (`InvalidChecksum`). Multi-fault inputs preserve exact precedence and 0-based `frameStartOffset: Long`. Valid prefix frames in a failing chunk emit via `HoslamFeedResult.Failed.validFramesBeforeFailure`, and terminal error state blocks all further emission without magic resync until `reset()`.
- **Fragmentation & Stress (`HoslamFramerChunkingTest` + `HoslamPropertyStressTest`):** Verified every split point (`1..219`) across `valid_mixed.bin` and minimal `16`/`20`-byte frames, `1`-byte/`7`-byte/`12`-byte chunks, seeded PRNG chunks with `0`-byte slices, coalesced buffers, caller array mutation after `feed()`, `200` seeded multi-frame valid sessions (`0.094s` class runtime total across all 3 stress tests), `400` seeded adversarial/mutated trials, and `4` sequential `2_097_152`-byte max-frame cycles.
- **Internal Parser Buffer Bounds vs Process Memory:** Between `feed()` calls, `HoslamStreamFramer` retains solely one fixed `12`-byte `headerBuffer` (`bufferedHeaderByteCount in 0..11`) and at most one `activeFrameBuffer` (`<= 2_097_152` bytes), immediately clearing `activeFrameBuffer = null` upon frame emission, failure, or `reset()`. Returned `List<RawHoslamFrame>` collections and caller-owned input chunks reside in caller memory; no global `2 MiB` process-memory bound is claimed.

---

## 6. Candidate Provenance, Local & Remote Verification, and Protected Assets

- **Candidate Commit SHA:** `da5287f334b0a72c36d6289135c552f08a393d20`
- **Candidate Tree SHA:** `fb075ad83247c7755bbc43e591c2e0258c7aa25a`
- **Candidate Parent (`origin/main`):** `ddd4846ba99a6c7162f81c39a383098095030eea`
- **Local Full Candidate Lane (`run_id = l02a-candidate-1`, Python `3.12.3`):** `Verdict: PASS` (`11/11` required checks `PASS`), `Evidence Audit PASSED`:
  - `spec-hygiene`: `PASS` (`0.18s`)
  - `harness-selftests`: `PASS` (`17.84s`, `195/195` passed, `0` failed, `0` skipped)
  - `gradle-wrapper-validation`: `PASS` (`0.06s`)
  - `android-lint`: `PASS` (`80.14s`)
  - `android-unit-tests`: `PASS` (`109.08s`, `191/191` passed: `157` baseline + `34` new `L02A` tests, `0` skipped)
  - `android-build`: `PASS` (`34.72s`)
  - `apk-validation` (`offline`): `PASS` (`5.82s`, `app-debug.apk` `com.weback.robot`, `25,399,405` B, SHA-256 `6046dc1b31482428f6c7883b2131bedefbace5e8479d131050c0dc428ccf7583`)
  - `pilot-android-lint`: `PASS` (`128.02s`)
  - `pilot-android-unit-tests`: `PASS` (`118.69s`, `191/191` passed: `157` baseline + `34` new `L02A` tests, `0` skipped)
  - `pilot-android-build`: `PASS` (`34.26s`)
  - `pilot-apk-validation` (`pilot`): `PASS` (`6.00s`, `app-pilot.apk` `com.weback.robot.pilot`, `25,399,457` B, SHA-256 `2e091303cd93bbe76ed858657cd9e4bbc134de70f7692eb0a6a4acde9f9f0d20`)
- **Remote PR & CI Status:**
  - PR [`#17`](https://github.com/QuanCters/weback-android/pull/17) (`headRefOid == da5287f334b0a72c36d6289135c552f08a393d20`)
  - Workflow `Verification Harness CI` Run [`45990064180`](https://github.com/QuanCters/weback-android/actions/runs/45990064180) / Job [`140475325145`](https://github.com/QuanCters/weback-android/actions/runs/45990064180/job/140475325145) (`Candidate Verification Lane`, `event: pull_request`): **`COMPLETED` / `SUCCESS`** (`12m58s`).
- **Protected Assets & Untouched Worktrees:** All `policies/*`, `verification/*`, `.github/workflows/ci.yml`, `app/build.gradle.kts`, manifests, `SecretRedactor.kt`, root checkout (`51bdd70`), `.worktrees/rapido-local-spec` (`cece1e6`), `perf/opt-a-ci-diagnostic-cache` (`00a258d`), and `perf/opt-b-gradle-harness-tests` (`c1d0804`) remain completely untouched; `.worktrees/loc-001-l02a` working tree is clean.

---

## 7. Remaining Limitations & Explicit `NOT_RUN` Scope

- **Non-Cryptographic Checksum:** Additive u32 checksum (`mod 2^32`) detects accidental byte corruption only, not adversarial spoofing.
- **No Type-Specific Decoding in `L02A`:** `HoslamStreamFramer` verifies envelope framing and checksum only (`bad_padding.bin` and `zero_width.bin` frame cleanly here and await `L02B` layout/dimension rejection).
- **`NOT_RUN` / Deferred Verification Scope:**
  - `L02B` decoder (`HoslamFrameDecoder`, `RasterSnapshot`, layout validation, and `L02B` portion of `TEST-LOCAL-510`): **`NOT_RUN`** (deferred to Task 3 / `L02B`).
  - `TEST-LOCAL-511` (11-mutant isolated temporary-workspace suite): **`NOT_RUN`** (owned by Task 3 / `L02B`).
  - `TEST-LOCAL-509` (private owner capture `hoslmap_20261127_075438.bin` `E-002`): **`NOT_RUN`** (absent from repository and CI).
  - `TEST-LOCAL-523` (physical `HIL-01`..`06` hardware acceptance): **`NOT_RUN`** (prohibited before `L04B` + explicit human authorization).
  - Independent `G5` code review and Lead Maintainer `G6` merge remain pending; PR `#17` has **not** been merged.

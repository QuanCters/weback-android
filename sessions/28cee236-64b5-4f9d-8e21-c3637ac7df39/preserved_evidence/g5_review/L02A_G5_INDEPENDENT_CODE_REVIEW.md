# Stage L02A-G5 — Independent Adversarial Code Review

- **Verdict:** **`READY_FOR_L02A_G6_MERGE_APPROVAL`**
- **PR:** [`https://github.com/QuanCters/weback-android/pull/17`](https://github.com/QuanCters/weback-android/pull/17) (`OPEN`, `isDraft: true`, `mergeable: MERGEABLE`, `mergedAt: null`)
- **Branch:** `feature/loc-001-l02a-hoslam-framer` -> `main`
- **Candidate SHA:** `da5287f334b0a72c36d6289135c552f08a393d20`
- **Candidate Tree SHA:** `fb075ad83247c7755bbc43e591c2e0258c7aa25a`
- **Canonical Base / Sole Parent SHA:** `ddd4846ba99a6c7162f81c39a383098095030eea`
- **Specification Baseline:** `LOC-001` rev `1.2.0` (`Task 2` / `L02A`, Risk Tier `T3`), merged via PR `#16`
- **Active Policy SHA-256:** `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4`
- **Baseline Policy SHA-256:** `e688b6fef22290281facf91d26f42ae53ff527ca7f6b599a750d24d66873985e`
- **Remote CI Run:** [`45990064180`](https://github.com/QuanCters/weback-android/actions/runs/45990064180) (`Candidate Verification Lane`, Job `140475325145`, `COMPLETED` / `SUCCESS`)
- **Confirmed Defects:** `0` (`0` P0, `0` P1, `0` P2, `0` P3) | **Advisory Observations:** `3` non-blocking (`ADV-L02A-01`..`03`)

---

## 1. Phase 1 — Identity & Scope Preflight (`PASS`)

- **Remote & Local Git Identity:** `git ls-remote origin` confirms `refs/heads/main` = `ddd4846ba99a6c7162f81c39a383098095030eea`, `refs/heads/feature/loc-001-l02a-hoslam-framer` = `da5287f334b0a72c36d6289135c552f08a393d20`, and `refs/pull/17/head` = `da5287f334b0a72c36d6289135c552f08a393d20`. Candidate worktree `.worktrees/loc-001-l02a` has `HEAD == da5287f...`, `HEAD^{tree} == fb075ad...`, sole parent `ddd4846...`, and clean working status (`git status --short` empty).
- **Diff & Allowed-Paths Audit (`ddd4846..da5287f`):** Strictly `23` changed files (`+1749/-4`), all authorized by `tasks.md` Task 2:
  - `7` production Kotlin files under `app/src/main/java/com/weback/robot/{domain/map,protocol/local/codec}/`
  - `7` unit test Kotlin files under `app/src/test/java/com/weback/robot/protocol/local/codec/`
  - `8` synthetic fixture files under `app/src/test/resources/hoslam/`
  - `1` modified traceability file: [traceability.json](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02a/specs/changes/LOC-001/traceability.json) (`4+`/`4-`, updating only `AC-502.1` and `AC-502.2` `status` to `VERIFIED` and `evidence_ref`).
- **G3 Prerequisites & Protected Assets:** Human PO + Lead Maintainer (`QuanCters`) authorized G3/Task 2 execution and independent Verification Agent (`b737943b-8662-4c73-ae25-aa5d659e0826`) issued `G3_ACCEPTED` before branch authoring. `policies/checks.json` (`fd870ee6...`), `policies/checks.baseline.json` (`e688b6fe...`), `verification/`, `.github/workflows/ci.yml`, `app/build.gradle.kts`, `AndroidManifest.xml`, frozen spec docs, all `157` pre-existing test methods (`0` bytes diff on pre-existing tests), root checkout (`51bdd70`), and `.worktrees/rapido-local-spec` (`cece1e6`) remain untouched.
- **Synthetic Fixture Integrity (`8/8` Match):** All `8` files in `app/src/test/resources/hoslam/` match `docs/rapido_spec_pack/fixtures/` byte-for-byte via SHA-256 (`valid_mixed.bin` `631aa7fa...` exits `0`; all `6` negative binaries exit `1` under `verify_capture.py`). Zero private captures or household map pixels exist in Git.

---

## 2. Phase 2 — Production Code Review (`PASS`)

### A. Binary Arithmetic (`HoslamByteUtils.kt`, `HoslamStreamFramer.kt`)
- **Exact Magics:** [HoslamStreamFramer.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02a/app/src/main/java/com/weback/robot/protocol/local/codec/HoslamStreamFramer.kt#L22-L24) checks exact 8-byte arrays `68 6f 73 6c 6d 61 70 00` (`MAP`), `68 6f 73 6c 63 61 63 00` (`AUX`), and `68 6f 73 6c 74 72 61 6a` (`TRAJECTORY`) via `matchesPrefix8`.
- **Unsigned u32 LE & Pre-Allocation Bounds:** [HoslamByteUtils.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02a/app/src/main/java/com/weback/robot/protocol/local/codec/HoslamByteUtils.kt#L14-L22) converts each byte via `(bytes[offset + i].toLong() and 0xFFL)` before shifting (`0, 8, 16, 24`). [HoslamStreamFramer.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02a/app/src/main/java/com/weback/robot/protocol/local/codec/HoslamStreamFramer.kt#L158-L168) evaluates `declaredLength < 16L` (`InvalidLength`) and `declaredLength > 2_097_152L` (`FrameTooLarge`, covering `2_097_153L`, `0x80000010L`, and `0xFFFFFFFFL`) strictly on `Long` before `.toInt()` or `ByteArray(totalLength)` allocation.
- **Additive Checksum & Offsets:** [HoslamByteUtils.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02a/app/src/main/java/com/weback/robot/protocol/local/codec/HoslamByteUtils.kt#L27-L36) sums `(bytes[i].toLong() and 0xFFL)` over `0 until totalLength - 4` and masks `and 0xFFFF_FFFFL` (cannot overflow `Long`), comparing against `readU32Le(frameBuf, checksumOffset)` in [HoslamStreamFramer.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02a/app/src/main/java/com/weback/robot/protocol/local/codec/HoslamStreamFramer.kt#L191-L196). `bytesConsumed` and `currentFrameStartOffset` are `Long`, preventing 32-bit stream offset overflow.

### B. Incremental Parser & C. State Machine (`HoslamStreamFramer.kt`, `HoslamFeedResult.kt`, `HoslamFinishResult.kt`)
- **Slice Validation & Chunk Independence:** [HoslamStreamFramer.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02a/app/src/main/java/com/weback/robot/protocol/local/codec/HoslamStreamFramer.kt#L49-L52) checks `offset >= 0 && length >= 0 && offset <= chunk.size && length <= chunk.size - offset` without `offset + length` overflow. `consumeHeaderBytes` and `consumeBodyBytes` always advance `cursor` by `toCopy >= 1`, guaranteeing progress with zero infinite loops.
- **Precedence & Lifecycle:**
  1. Collects `12`-byte header across arbitrary splits (`finish()` on `1..11` bytes -> `TruncatedFrame(start, bufferedHeaderBytes)`).
  2. Validates 8-byte magic (`InvalidMagic`) before length bounds (`InvalidLength` / `FrameTooLarge`) before allocating and collecting `declaredLength - 12` body bytes (`TruncatedFrame` if incomplete at `finish()`), before trailing u32 LE checksum (`InvalidChecksum`).
  3. On failure inside a multi-frame chunk, previously completed valid frames return in `HoslamFeedResult.Failed.validFramesBeforeFailure`; `failWith` sets `terminalError` and clears staging buffers; all subsequent `feed()` / `finish()` calls return `Failed` with `terminalError` until `reset()`.
  4. `finish()` at clean frame boundary (including `0`-byte streams) returns `HoslamFinishResult.EndOfStream(framesDelivered, bytesConsumed)` idempotently (`design.md` §2.2).
  5. `reset()` clears buffers and resets `bytesConsumed = 0L`, `currentFrameStartOffset = 0L`, `framesDelivered = 0L`, `terminalError = null`.

### D. Memory & Resource Safety
- Retained parser state between `feed()` calls consists strictly of `headerBuffer` (`ByteArray(12)`, `bufferedHeaderByteCount in 0..11`) and `activeFrameBuffer` (`null` between frames or single `ByteArray(<= 2_097_152)` mid-frame), cleared immediately on frame emission ([HoslamStreamFramer.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02a/app/src/main/java/com/weback/robot/protocol/local/codec/HoslamStreamFramer.kt#L206)), failure (`headerBuffer.fill(0)`, `activeFrameBuffer = null` at lines 218–224), and `reset()`.
- Single-byte fragmentation performs linear $O(L)$ copying (12 bytes into `headerBuffer`, one `ByteArray(totalLength)` allocation, `totalLength - 12` direct copies into `activeFrameBuffer`), with lazy `completedFrames` allocation in `feed()`. *(See `ADV-L02A-01` regarding transient `RawHoslamFrame` defensive copy during emission.)*

### E. Domain Immutability & Purity (`RawHoslamFrame.kt`, `LocalCodecError.kt`, `HoslamFrameKind.kt`)
- [RawHoslamFrame.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02a/app/src/main/java/com/weback/robot/domain/map/RawHoslamFrame.kt#L27-L93) is `final`, enforces `frameStartOffset >= 0L` and `rawFrameBytes.size in 16..2_097_152`, copies `rawFrameBytes.copyOf()` on construction, computes `checksum` from the defensive copy, returns fresh arrays from `copyBytes()` / `copyBodyBytes()`, bounds-checks `frameByteAt()` / `bodyByteAt()` (`0..255`), implements content-consistent `equals`/`hashCode` (`kind`, `frameStartOffset`, `bytes.contentEquals`/`contentHashCode`), and omits all raw bytes/magic from `toString()`.
- `LocalCodecError` subclasses carry `frameStartOffset: Long` and scalars only (zero raw payload fields). `DomainPurityTest` passes with zero `android.`, `androidx.`, `kotlinx.`, or `okhttp3.` imports in `domain/`.

### F. Architecture & Scope Boundary
- Zero sockets, network permissions, `Inflater`/ZLIB/LZ4, raster dimension/padding interpretation, IEEE-754 float32 trajectory parsing, Compose UI, cloud fallback, or robot commands exist in PR `#17`. `bad_padding.bin` (`44` B, checksum `1298L`) and `zero_width.bin` (`40` B, checksum `907L`) cleanly emit `RawHoslamFrame(MAP, 0L)`, correctly respecting the `L02A` envelope vs `L02B` layout boundary.

---

## 3. Phase 3 — Test Effectiveness & Baseline Reconciliation (`PASS`)

| Spec Oracle / Requirement | Candidate Test Class | Count | Independent Oracle Assessment |
|---|---|---:|---|
| `TEST-LOCAL-502` (`AC-502.1`) | [HoslamFramerMagicChecksumTest.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02a/app/src/test/java/com/weback/robot/protocol/local/codec/HoslamFramerMagicChecksumTest.kt) | `6` | Literal byte frames, hand-summed checksums (`772`, `943`, `1342`, `47_487`), `2 MiB` max, `bad_padding`/`zero_width` boundary |
| `TEST-LOCAL-503` (`AC-502.1`) | [HoslamFramerChunkingTest.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02a/app/src/test/java/com/weback/robot/protocol/local/codec/HoslamFramerChunkingTest.kt) | `8` | SHA-256 fixture checks, independent manifest sequence oracle before split equality (`1..219`, `1`/`7`/`12` B, PRNG seeds `1337`/`42000`/`9876543`, caller mutation, bad slices) |
| `TEST-LOCAL-504` (`AC-502.2`) | [HoslamFramerEofTest.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02a/app/src/test/java/com/weback/robot/protocol/local/codec/HoslamFramerEofTest.kt) | `7` | `0`-B clean EOF, idempotent `EndOfStream`, `truncated.bin` `(0L, 43)`, every prefix `1..219` (`{44,64,88,132,176}` `EndOfStream`, `214` mid-frame `TruncatedFrame`), terminal isolation, `reset()` |
| `TEST-LOCAL-505` (`AC-502.2`) | [HoslamFramerNegativeTest.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02a/app/src/test/java/com/weback/robot/protocol/local/codec/HoslamFramerNegativeTest.kt) | `5` | Exact error types & offsets, `< 16` vs `16`, `2_097_153L`, `0x80000000L`, `0x80000010L`, `0xFFFFFFFFL`, 5 multi-fault precedence vectors |
| `RawHoslamFrame` Contract (`AC-502.1`) | [RawHoslamFrameContractTest.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02a/app/src/test/java/com/weback/robot/protocol/local/codec/RawHoslamFrameContractTest.kt) | `5` | Constructor & return copy mutation isolation, `equals`/`hashCode`, redacted `toString()` (ASCII & hex secret check), `bodyByteAt` bounds |
| `TEST-LOCAL-510` Framing (`AC-502.2`) | [HoslamPropertyStressTest.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02a/app/src/test/java/com/weback/robot/protocol/local/codec/HoslamPropertyStressTest.kt) | `3` | Seeded `0x5EED_5101L` (`200` sessions), `0x5EED_5102L` (`400` adversarial trials), `4 x 2 MiB` lifecycle (`0..11` header & `<= 2 MiB` buffer assertions) |
| Domain Purity (`AC-501.1`) | [DomainPurityTest.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02a/app/src/test/java/com/weback/robot/domain/DomainPurityTest.kt) | `1` | Scans `app/src/main/java/com/weback/robot/domain/` including new `domain/map/` files (`PASS`) |

- **RED -> GREEN Integrity:** Implementation transcript confirms initial RED run (`33/35` targeted failed; `DomainPurityTest` & fixture hash check passed), then pure-JVM implementation failed `1/35` (`HoslamFramerEofTest.testTruncationAtEveryRelevantByteOffsetAcrossValidMixedStream:68`) because the test initially treated exact internal frame boundaries (`44, 64, 88, 132, 176`) as truncated rather than `EndOfStream`. Updating line 87 to assert `EndOfStream` on exact boundaries and `TruncatedFrame` on all `214` non-boundary prefixes strengthened oracle accuracy per `POL-INT-01` §3.2 (`35/35` GREEN).
- **JUnit XML Reconciliation:** `testDebugUnitTest` and `testPilotUnitTest` JUnit XML inventories match 1-to-1: `70` suites, `191` test methods (`0` skipped, `0` failed, `0` errors) = `157` baseline `@Test` methods from `ddd4846` (`64` suites) + `34` new `L02A` tests (`6` suites). Zero baseline tests were removed or weakened.

---

## 4. Phase 4 & Phase 5 — Independent Verification & Challenge Summary (`PASS`)

- **Candidate Evidence Audit:** Both local candidate report (`l02a-candidate-1`) and remote CI run `45990064180` (`ci-45990064180-1`, `Authoritative Evidence Audit` via `evidence.py --require-candidate`) bind cleanly to `da5287f334b0a72c36d6289135c552f08a393d20`, base `ddd4846ba99a6c7162f81c39a383098095030eea`, tree `fb075ad83247c7755bbc43e591c2e0258c7aa25a`, and policy `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4`: `11/11` required checks `PASS`, `195/195` `harness-selftests` `PASS`, `191/191` `testDebugUnitTest` & `191/191` `testPilotUnitTest` `PASS`, both `apk-validation` (`com.weback.robot`) and `pilot-apk-validation` (`com.weback.robot.pilot`) `PASS`. *(Observed debug/pilot APK SHA-256 values differ between local workstation and GitHub runner due to per-environment debug signing/build timestamps; bit-for-bit release reproducibility is scoped to `FCT-009`.)*
- **Independent Execution & Challenge Tests:** In an isolated clone (`/tmp/l02a-g5-review/challenge-ws`) outside the repository, `spec_validator.py`, `gradle_wrapper_check.py`, `191/191` `testDebugUnitTest` + `35/35` `testPilotUnitTest` (`DomainPurityTest` + `Hoslam*`), `14/14` independently authored adversarial challenge tests (`HoslamG5ChallengeTest.kt`), and `6/6` compilable single-fault targeted mutation probes passed/killed cleanly (see [L02A_G5_EXECUTABLE_CHALLENGE_EVIDENCE.md](file:///home/quan/.gemini/antigravity-cli/brain/d3e49bc1-bc3b-4111-a374-750eafb83977/L02A_G5_EXECUTABLE_CHALLENGE_EVIDENCE.md) and [L02A_G5_FINDINGS_REGISTER.json](file:///home/quan/.gemini/antigravity-cli/brain/d3e49bc1-bc3b-4111-a374-750eafb83977/L02A_G5_FINDINGS_REGISTER.json)).
- **Explicit `NOT_RUN` Scope:** `TEST-LOCAL-509` (private capture `E-002`), `TEST-LOCAL-511` (`L02B` 11-mutant suite), and `TEST-LOCAL-523` (physical `HIL-01`..`06`) remain `NOT_RUN`.

**Final Verdict:** `READY_FOR_L02A_G6_MERGE_APPROVAL` (awaiting human Lead Maintainer `G6` merge authorization).

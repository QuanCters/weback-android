# Stage L02A-G5 — Independent Executable Challenge Evidence

- **Reviewed Candidate SHA:** `da5287f334b0a72c36d6289135c552f08a393d20`
- **Reviewed Candidate Tree SHA:** `fb075ad83247c7755bbc43e591c2e0258c7aa25a`
- **Canonical Base SHA:** `ddd4846ba99a6c7162f81c39a383098095030eea`
- **Candidate Worktree Status:** Clean before, during, and after all review actions (`/home/quan/workspace/project/weback-android/.worktrees/loc-001-l02a` unmodified).
- **Isolated Review Workspaces (Outside Candidate Repo):**
  - Untouched candidate & challenge execution: `/tmp/l02a-g5-review/challenge-ws`
  - Isolated single-fault mutation probes: `/tmp/l02a-g5-review/mutation-ws`

---

## 1. Fresh Independent Execution on Untouched Candidate (`da5287f`)

Executed in detached clone `/tmp/l02a-g5-review/challenge-ws` at exact `da5287f334b0a72c36d6289135c552f08a393d20` prior to adding challenge tests:

- **Command:**
  ```bash
  python3 verification/checks/spec_validator.py && \
  python3 verification/checks/gradle_wrapper_check.py && \
  ./gradlew testDebugUnitTest testPilotUnitTest --tests "com.weback.robot.domain.DomainPurityTest" --tests "com.weback.robot.protocol.local.codec.*" --no-daemon
  ```
- **Observed Outcome (`exit 0`):**
  - `spec_validator.py`: `Spec Hygiene Validation PASSED: 100% links valid, requirements traced.` (`84` markdown files).
  - `gradle_wrapper_check.py`: `[SUCCESS]` (Gradle `8.10.2`, wrapper JAR SHA-256 `2db75c40...`).
  - `testDebugUnitTest` JUnit XMLs: `70` suites, `191/191` passed (`0` failed, `0` errors, `0` skipped).
  - `testPilotUnitTest` JUnit XMLs: `7` targeted suites (`DomainPurityTest` + `6` `Hoslam*` classes), `35/35` passed (`0` failed, `0` errors, `0` skipped).

---

## 2. Independently Authored Challenge Tests (`HoslamG5ChallengeTest.kt`)

- **Source Location:** `/tmp/l02a-g5-review/challenge-ws/app/src/test/java/com/weback/robot/review/HoslamG5ChallengeTest.kt`
- **Oracle Independence:** Package `com.weback.robot.review` imports only public contract APIs (`HoslamFrameKind`, `LocalCodecError`, `RawHoslamFrame`, `HoslamStreamFramer`, `HoslamFeedResult`, `HoslamFinishResult`). Uses hand-computed literal vectors, independent `encodeU32Le`/`oracleChecksum` test helpers, and imported synthetic binaries; never references `HoslamByteUtils` or `HoslamTestFixtures`.
- **Deterministic PRNG Seed:** `0x65C4A11EL` (in `challenge06`).
- **Execution Command:**
  ```bash
  cd /tmp/l02a-g5-review/challenge-ws && \
  ./gradlew testDebugUnitTest --tests "com.weback.robot.review.HoslamG5ChallengeTest" --no-daemon
  ```
- **Observed Result:** `BUILD SUCCESSFUL` — `14/14` passed, `0` failed, `0` errors, `0` skipped.

| Challenge Case | Seed / Input Vector | Expected Outcome | Observed Outcome |
|---|---|---|---|
| `challenge01_validMinimumLengthEnvelopeAcrossAllThreeMagics` | Literal `16`-byte `MAP`/`AUX`/`TRAJECTORY` (`772L`/`749L`/`887L`) | `3` zero-body `RawHoslamFrame`s at `0L, 16L, 32L`; `EndOfStream(3L, 48L)` | `PASS` (`0.0s`) |
| `challenge02_maximumLengthEnvelopeAndMaxLengthPlusOne` | `2_097_152`-B `MAP` in `3` chunks + `2_097_153L` header + `oversized_header.bin` | `2_097_152` accepted (`EndOfStream`); `2_097_153L` -> `FrameTooLarge(0L, 2_097_153L)` | `PASS` (`0.037s`) |
| `challenge03_unsignedHighBitAndBelowMinLengths` | Lengths `0,1,7,12,15` and `2_097_153L, 0x7FFFFFFFL, 0x80000000L, 0x80000010L, 0xFFFFFFFFL` | `<16` -> `InvalidLength`; `>2_097_152L` -> strictly `FrameTooLarge` | `PASS` (`0.005s`) |
| `challenge04_highBitPayloadBytesAndHighBitStoredChecksums` | Payload `0x80,0x81,0xFE,0xFF`; `0x80` high-bit checksum; `0xFFA09080L` direct frame | Unsigned `128..255` sums/reads; bad high-bit checksum -> `InvalidChecksum(0L)`; `0xFFA09080L` unsigned | `PASS` (`0.0s`) |
| `challenge05_headerSplitAtEveryByte1Through11ForValidAndFailingHeaders` | Every split `1..11` on valid `20`-B `AUX` and `InvalidMagic`/`InvalidLength`/`FrameTooLarge` after `20`-B prefix | No premature failure at `1..11`; exact error at `20L` upon byte `12` | `PASS` (`0.002s`) |
| `challenge06_everySplitPositionAndSeededRandomSplitsOnRepresentativeStream` | `92`-B 4-frame stream across every split `1..91` + `50` PRNG splits (`seed=0x65C4A11EL`, incl. `0`-B chunks) | Identical `4` `RawHoslamFrame` sequence & `EndOfStream(4L, 92L)` | `PASS` (`0.013s`) |
| `challenge07_validInvalidValidSequencesSuppressTrailingFrames` | `valid1 + bad + valid2` (single chunk & split) across all 4 feed error types | Emits `[valid1]`, fails at `20L`, suppresses `valid2` on current & subsequent feeds | `PASS` (`0.001s`) |
| `challenge08_validFrameFollowedByTruncatedHeaderAndTruncatedBody` | `valid1` (`20` B) + `1..11` header bytes and `12,13,25,39` body bytes of `40`-B frame | `[valid1]` emitted; `finish()` -> `TruncatedFrame(20L, k)`; post-finish `feed()` stays failed | `PASS` (`0.001s`) |
| `challenge09_combinedMagicLengthAndChecksumDefectPrecedence` | Bad magic+bad len+bad csum; valid magic+bad len+bad csum; truncated bad csum | `InvalidMagic` > `InvalidLength`/`FrameTooLarge` > `TruncatedFrame` > `InvalidChecksum` | `PASS` (`0.001s`) |
| `challenge10_repeatedEmptyFeedsAcrossAllLifecycleStates` | Repeated `ByteArray(0)` & `length=0` slices at start, mid-header, mid-body, EOF, and post-failure | `Frames(emptyList())` before failure without state corruption; `Failed` after failure | `PASS` (`0.035s`) |
| `challenge11_callerAndReturnedArrayMutationAndRawFrameContract` | Post-`feed` buffer fill `0xAA`; `RawHoslamFrame` input/output array fills; `frameByteAt`/`bodyByteAt` bounds; `equals`/`hashCode`/`toString` | Full isolation, `IndexOutOfBoundsException` on `-1`/`totalLength`/`bodyLength`, redacted `toString()` | `PASS` (`0.031s`) |
| `challenge12_resetAfterAllFailureTypesAndCompletedSessions` | `reset()` after `EndOfStream` and all `5` failure types (`InvalidMagic`, `InvalidLength`, `FrameTooLarge`, `InvalidChecksum`, `TruncatedFrame`) | Subsequent valid frames blocked until `reset()`; after `reset()` resumes cleanly at `0L` | `PASS` (`0.006s`) |
| `challenge13_layoutInvalidButEnvelopeValidFixturesAndSyntheticFrames` | `bad_padding.bin`, `zero_width.bin`, `16`-B `MAP`, `24`-B `AUX`, `17`-B `TRAJ`, `2000x2000` `MAP` (`40` B) | All `6` envelope-valid frames emit `RawHoslamFrame` cleanly (deferred to `L02B`) | `PASS` (`0.002s`) |
| `challenge14_multiMegabyteWindowedSliceStreamingTracksExactLongOffsets` | `4 x 2_097_152`-B frames (`8_388_608` B) fed through `300_000`-B window at `offset=17` | Exact offsets `[0L, 2_097_152L, 4_194_304L, 6_291_456L]` & `EndOfStream(4L, 8_388_608L)` | `PASS` (`0.053s`) |

---

## 3. Targeted Single-Fault Mutation Probes (In Isolated `/tmp/l02a-g5-review/mutation-ws`)

Executed strictly against PR `#17`'s own test suite (`HoslamG5ChallengeTest.kt` removed) to verify test effectiveness. *Note: These probes do NOT satisfy or claim completion of the future `11`-mutant `TEST-LOCAL-511` contract owned by Task 3 (`L02B`).*

| Probe ID | Injected Single-Fault Mutant | Gradle Exit | Killed? | Candidate Tests Failing RED |
|---|---|---:|---|---|
| `M1_signed_u32_lane3` | Removed `and 0xFFL` on byte lane 3 in `HoslamByteUtils.readU32Le` | `1` | `True` (`2` failures) | `HoslamFramerMagicChecksumTest.testReadU32LeUsesUnsignedMaskingAcrossAllFourByteLanes`, `HoslamFramerNegativeTest.testUnsignedHighBitAndAboveCapLengthsEmitStrictlyFrameTooLarge` |
| `M2_signed_int_length_cast` | Checked `declaredLength.toInt() < MIN_FRAME_BYTES` before `Long` cap check | `1` | `True` (`1` failure) | `HoslamFramerNegativeTest.testUnsignedHighBitAndAboveCapLengthsEmitStrictlyFrameTooLarge` |
| `M3_checksum_bypass` | Disabled checksum mismatch branch (`false && computedChecksum != expectedChecksum`) | `1` | `True` (`3` failures) | `HoslamFramerEofTest.testTerminalFailureIsolationAcrossAllErrorKindsAndCleanResetRecovery`, `HoslamFramerNegativeTest.{testInvalidChecksumFromBodyMutationOrChecksumWordMutation, testSyntheticNegativeFixturesProduceExactErrorsAtOffset0}` |
| `M4_compilable_terminal_bypass` | Removed `terminalError` guard at entry of `HoslamStreamFramer.feed` | `1` | `True` (`3` failures) | `HoslamFramerEofTest.{testTerminalFailureIsolationAcrossAllErrorKindsAndCleanResetRecovery, testValidFrameFollowedByMalformedFramePreservesValidPrefixAndSuppressesTrailingFrames}`, `HoslamPropertyStressTest.testSeededMutatedAndAdversarialStreamsFailClosedWithBoundedInternalBuffers` |
| `M5_raw_frame_no_defensive_copy` | Assigned `private val bytes: ByteArray = rawFrameBytes` without `copyOf()` | `1` | `True` (`1` failure) | `RawHoslamFrameContractTest.testConstructorDefensivelyCopiesInputArray` |
| `M6_max_plus_one_off_by_one` | Changed frame limit check to `declaredLength > MAX_FRAME_BYTES + 1L` | `1` | `True` (`4` failures) | `HoslamFramerEofTest.testTerminalFailureIsolationAcrossAllErrorKindsAndCleanResetRecovery`, `HoslamFramerNegativeTest.{testUnsignedHighBitAndAboveCapLengthsEmitStrictlyFrameTooLarge, testDeterministicErrorPrecedenceWithMultipleSimultaneousDefects, testSyntheticNegativeFixturesProduceExactErrorsAtOffset0}` |

---

## 4. Explicit `NOT_RUN` Verification Scope

- **`TEST-LOCAL-509` (Private Capture `E-002` `hoslmap_20261127_075438.bin`):** `NOT_RUN` (absent from repository; not accessed).
- **`TEST-LOCAL-511` (`L02B` 11-Mutant Contract):** `NOT_RUN` (deferred to Task 3 / `L02B`).
- **`TEST-LOCAL-523` (Physical HIL `HIL-01`..`06`):** `NOT_RUN` (prohibited before `L04B` + explicit human authorization).

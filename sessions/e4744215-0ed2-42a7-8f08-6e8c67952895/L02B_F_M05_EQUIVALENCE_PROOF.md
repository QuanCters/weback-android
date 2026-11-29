# STAGE L02B-F — Formal Equivalence Proof for Mutant `M05` & Supplemental `M05-GUARD` Probe

- **Repository:** `/home/quan/workspace/project/weback-android` (worktree `.worktrees/loc-001-l02b`)
- **Branch:** `feature/loc-001-l02b-hoslam-decoder`
- **Canonical Main:** `563732f2b0ae4b60f304d3d275918d144e48e429`
- **Candidate Commit:** `b9c0bed06dfbfdf04cb94d356b1fef37df82ce2d` (tree `0c2388df612ff35c79bf88c9ea218284cfffa7fe`, clean working tree)
- **Active / Baseline Policy SHA-256:** `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4` / `e688b6fef22290281facf91d26f42ae53ff527ca7f6b599a750d24d66873985e`
- **Classification Verdict for Strict `M05`:** **`EQUIVALENT`** *(under unchanged `1L..1024L` dimension bounds in [HoslamFrameDecoder.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02b/app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFrameDecoder.kt#L31-L93))*
- **Independent Audit Concurrence:** Verified & endorsed read-only by `2fa76ba3-2f4e-46cb-af88-1f07a16f37c8` (`EQUIVALENT` for strict `M05`, `KILLED` for supplemental `M05-GUARD`).

> [!IMPORTANT]
> Classifying strict `M05` as **`EQUIVALENT`** does **not** by itself pass `TEST-LOCAL-511`. Per `POL-INT-01` §3.2 and the Stage L02B-F governance boundary, `TEST-LOCAL-511` remains **`BLOCKED / PENDING_APPROVAL`** until the normative specification amendment and disposition packet in [L02B_F_GOVERNED_CORRECTION_PROPOSAL.md](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/L02B_F_GOVERNED_CORRECTION_PROPOSAL.md) receive formal Product Owner, Lead Maintainer, Verification Agent, and post-amendment gate sign-offs.

---

## 1. Execution Path Inspection in `HoslamFrameDecoder.kt`

Inspecting [HoslamFrameDecoder.kt](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02b/app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFrameDecoder.kt#L31-L97) on exact commit `b9c0bed06dfbfdf04cb94d356b1fef37df82ce2d`:

1. **Bounded Domain Constants (`HoslamFrameDecoder.kt:31-33`):**
   - `MIN_DIMENSION: Long = 1L`
   - `MAX_DIMENSION: Long = 1024L`
   - `MAX_PIXEL_COUNT: Long = 1_048_576L`
2. **Entry & Minimum Length Check (`HoslamFrameDecoder.kt:53, 59-68`):**
   - `decodeMap` is `private`, invoked solely by `decode()`, with no shared mutable instance state (`HoslamFrameDecoder` has zero mutable fields).
   - If `rawFrame.totalLength < 40`, `decodeMap` returns `HoslamDecodeResult.Failed(LocalCodecError.UnsupportedLayout(..., MAP_LENGTH_BELOW_40))`.
3. **Unsigned 32-Bit Width & Height Extraction (`HoslamFrameDecoder.kt:70-72`):**
   - `val width = HoslamByteUtils.readU32Le(dimBytes, 0)`
   - `val height = HoslamByteUtils.readU32Le(dimBytes, 4)`
   - `HoslamByteUtils.readU32Le` masks every input byte via `.toLong() and 0xFFL` before little-endian shifting, constraining both `width` and `height` strictly to unsigned 32-bit integers in the closed range $[0, 2^{32}-1] = [0\text{L}, 4\_294\_967\_295\text{L}]$.
4. **Per-Axis Dimension Guard Before Multiplication (`HoslamFrameDecoder.kt:74-82`):**
   ```kotlin
   if (width !in MIN_DIMENSION..MAX_DIMENSION || height !in MIN_DIMENSION..MAX_DIMENSION) {
       return HoslamDecodeResult.Failed(
           LocalCodecError.InvalidDimensions(
               frameStartOffset = rawFrame.frameStartOffset,
               width = width,
               height = height
           )
       )
   }
   ```
   Every execution path failing $1 \le \text{width} \le 1024 \land 1 \le \text{height} \le 1024$ returns `InvalidDimensions` immediately at lines `75-81`, **before** line `84` is ever reachable.
5. **Pixel Count Multiplication & Post-Guard (`HoslamFrameDecoder.kt:84-93`):**
   ```kotlin
   val pixelCount = width * height
   if (pixelCount > MAX_PIXEL_COUNT) {
       return HoslamDecodeResult.Failed(...)
   }
   ```
   *(Note: As observed in `F-L02B-03`, line `85` is defense-in-depth behind line `74` because $1024 \times 1024 = 1\_048\_576 = \text{MAX\_PIXEL\_COUNT}$.)*

---

## 2. Exact Single-Fault Patch vs. Invalid Historical Combined Fault

### 2.1 Approved Strict Single-Fault `M05` Patch

Both preserved reconciled evidence ([M05_wh_int32_overflow_strict_under_approved_guards.patch](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_mutation_evidence/patches/M05_wh_int32_overflow_strict_under_approved_guards.patch)) and fresh `L02B-F` extraction ([M05_strict.patch](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/M05_strict.patch)) yield the identical patch (`SHA-256 = 662d4903f627646a0b69336e8e7a849964c956e320554861dee633c41025d13e`):

```diff
--- a/app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFrameDecoder.kt
+++ b/app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFrameDecoder.kt
@@ -81,7 +81,7 @@
             )
         }
 
-        val pixelCount = width * height
+        val pixelCount = (width.toInt() * height.toInt()).toLong()
         if (pixelCount > MAX_PIXEL_COUNT) {
             return HoslamDecodeResult.Failed(
                 LocalCodecError.InvalidDimensions(
```

### 2.2 Exclusion of Historical Combined-Fault Mutation (`run_l02b_mutation_test.py`)

In the earlier [run_l02b_mutation_test.py](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/run_l02b_mutation_test.py#L57-L77) (`SHA-256 = 5a97c147bd2fe542e313b57b513df8741b3afd3241b017dda526ca357239067f`), entry `M05` replaced **both** line `84` multiplication **and** lines `74-82` (`..MAX_DIMENSION` upper bound check), substituting `if (width < MIN_DIMENSION || height < MIN_DIMENSION || pixelCount > MAX_PIXEL_COUNT)`.

- That script produced failures in [task-157.log](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/.system_generated/tasks/task-157.log#L22-L26) on `1025x1` (`HoslamMapLayoutValidationTest.kt:301`) and `4294967295x4294967295` (`HoslamMapLayoutValidationTest.kt:121`).
- **Why Invalid:** Removing the approved `1..1024` upper guard alongside changing multiplication is a **multi-fault mutation** violating `POL-INT-01` §4 Step 8. Notice that even `(1025, 1)` failed in that script *because the `1024` upper bound was removed*, not because `1025 * 1` overflowed `Int32`. Accordingly, that historical run is recorded as **`SUPERSEDED`** and **excluded** from `M05` kill credit.

---

## 3. Mathematical, Control-Flow & Bytecode Equivalence Proof

### 3.1 Domain Proof (Accepted vs. Rejected Inputs)

Let $(W, H) \in \{0, 1, \dots, 2^{32}-1\}^2$ be the unsigned `Long` outputs of `readU32Le` at lines `71-72`, assuming frame length $\ge 40$.

- **Case A — Rejected Dimension Inputs ($(W, H) \notin [1, 1024]^2$):**
  Since `!(W in 1L..1024L && H in 1L..1024L)` evaluates `true` at line `74` in both the unmodified code and strict `M05`, execution returns `HoslamDecodeResult.Failed(InvalidDimensions(frameStartOffset, W, H))` at line `75` before line `84` executes. Output is bit-for-bit identical (`InvalidDimensions` with original `Long` fields).
- **Case B — Accepted Dimension Inputs ($(W, H) \in [1, 1024]^2$):**
  At line `84`, control flow strictly guarantees:
  $$1 \le W \le 1024 \quad\land\quad 1 \le H \le 1024$$
  Therefore:
  1. $W, H \le 1024 < 2^{31}-1 = \text{Int.MAX\_VALUE}$, so `W.toInt()` and `H.toInt()` are **lossless exact identities**: $\text{toInt}(W) = W$ and $\text{toInt}(H) = H$.
  2. The exact integer product satisfies:
     $$1 \le W \cdot H \le 1024 \times 1024 = 1\_048\_576 = 2^{20} < 2^{31}-1 = 2\_147\_483\_647$$
  3. Because the mathematical product lies strictly within $[1, 2^{20}] \subset [-2^{31}, 2^{31}-1]$, signed 32-bit multiplication (`imul`) cannot wrap or overflow, and sign extension back to 64-bit (`i2l`) produces the identical 64-bit `Long` value:
     $$\text{toLong}(\text{toInt}(W) \times_{\text{int32}} \text{toInt}(H)) = W \times_{\text{int64}} H$$
  4. All downstream statements from line `85` (`pixelCount > MAX_PIXEL_COUNT`, alignment, zero-padding verification, `copyOfRange`, `RasterSnapshot`, and `HoslamFrame.Map`) receive identical operand values (`W`, `H`, `pixelCount`).

### 3.2 Compiled JVM Bytecode Comparison (`javap -c -p`)

Comparing [decodeMap_baseline_javap.txt](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/decodeMap_baseline_javap.txt) (`22f85523...`) against [decodeMap_m05_javap.txt](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/decodeMap_m05_javap.txt) (`3870b4f0...`) via [decodeMap_javap.diff](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/decodeMap_javap.diff) (`31759dba...`):

- **Bytecode PCs `0..190`:** **100% identical.** PCs `106..131` enforce $1 \le \text{slot } 5\ (\text{width}) < 1025$, PCs `134..159` enforce $1 \le \text{slot } 7\ (\text{height}) < 1025$, and failures return `InvalidDimensions` via `areturn` at PC `190`.
- **Multiplication Site:**
  - **Baseline (`PC 191..196`):** `lload 5; lload 7; lmul; lstore 9`
  - **Strict `M05` (`PC 191..199`):** `lload 5; l2i; lload 7; l2i; imul; i2l; lstore 9`
- **Suffix (`PC 198..444` vs `201..447`):** Instruction-for-instruction identical (shifted uniformly by `+3` bytes due to `l2i`, `l2i`, `i2l`).

---

## 4. Reproducible Executable Evidence (`b9c0bed`)

Executed externally from `git archive b9c0bed` in an isolated temporary workspace via [run_l02b_f_probes.py](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/run_l02b_f_probes.py) (see [l02b_f_probe_summary.json](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/l02b_f_probe_summary.json), `3012139d...`):

| Check / Execution Run | Outcome | Observed Counts & Findings | Artifact & SHA-256 |
|---|---|---|---|
| **Unmodified Control (`b9c0bed`)** | **PASS** (`exit=0`) | `compile_succeeded: true`, **`217/217` passed** (`73` XML files, `0` fail, `0` err, `0` skip) in `108.41s` | [BASELINE_control.log](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/BASELINE_control.log) (`1c2c3f63...`) |
| **Strict Single-Fault `M05` Run (`L02B-F`)** | **SURVIVED / EQUIVALENT** (`exit=0`) | `compile_succeeded: true`, **`217/217` passed** (`73` XML files, `0` fail, `0` err, `0` skip) in `60.13s`; confirms [reconciled M05 log](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_mutation_evidence/logs/M05_wh_int32_overflow_strict_under_approved_guards.log) (`c75fa197...`) | [M05_strict_execution.log](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/M05_strict_execution.log) (`e8e10815...`) |
| **Python Exhaustive `[1..1024]^2` Domain Check** | **0 Mismatches** | **`1,048,576`** `(W, H)` pairs evaluated; `mismatches = 0`, `min = 1`, `max = 1,048,576 < Int.MAX_VALUE` | [m05_equivalence_check.txt](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/m05_equivalence_check.txt) (`44b4344c...`) |
| **HotSpot JVM `M05DomainCheck` (`javac`/`java`)** | **0 Mismatches** (`exit=0`) | Executed real JVM `long*long` vs `(long)((int)w*(int)h)`: `jvm_pairs=1048576`, `jvm_mismatches=0`, `jvm_min=1`, `jvm_max=1048576` | [m05_equivalence_check.txt](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/m05_equivalence_check.txt) (`44b4344c...`) |
| **Boundary `u32` Short-Circuit Matrix (`12x12=144` pairs)** | **All 140 Rejected** | `4` in-domain pairs match; all `140` out-of-domain pairs (`0`, `1025`, `46341`, `65536`, `0x10000000`, `0x7FFFFFFF`, `0x80000000`, `0xFFFFFFFF`) exit at line `74`, preventing `81` unreachable Int32 overflows | [m05_equivalence_check.txt](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/m05_equivalence_check.txt) (`44b4344c...`) |

---

## 5. Supplemental Probe `M05-GUARD` — Dimension Upper-Bound Bypass (Separate from 11 Required Mutants)

Because strict `M05` is equivalent solely due to the upstream `MIN_DIMENSION..MAX_DIMENSION` guard at `HoslamFrameDecoder.kt:74`, `run_l02b_f_probes.py` executed a **separate** isolated single-fault guard-bypass probe, `M05-GUARD`, preserving both `val pixelCount = width * height` (`lmul`) and `if (pixelCount > MAX_PIXEL_COUNT)` (`1_048_576L`):

### 5.1 Isolated `M05-GUARD` Source Patch (`SHA-256 = bab3f8ee27f30ef1febb153c77271f221994b589332edcbecb1f0b40ad7de214`)

From [M05-GUARD_dimension_upper_bound_bypass.patch](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/M05-GUARD_dimension_upper_bound_bypass.patch):

```diff
--- a/app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFrameDecoder.kt
+++ b/app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFrameDecoder.kt
@@ -71,7 +71,7 @@
         val width = HoslamByteUtils.readU32Le(dimBytes, 0)
         val height = HoslamByteUtils.readU32Le(dimBytes, 4)
 
-        if (width !in MIN_DIMENSION..MAX_DIMENSION || height !in MIN_DIMENSION..MAX_DIMENSION) {
+        if (width < MIN_DIMENSION || height < MIN_DIMENSION) {
             return HoslamDecodeResult.Failed(
                 LocalCodecError.InvalidDimensions(
                     frameStartOffset = rawFrame.frameStartOffset,
```

Compiled bytecode verification ([decodeMap_m05_guard_javap.txt](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/decodeMap_m05_guard_javap.txt), `65220e31...`) confirms PCs `106..117` retain only `< 1L`, PC `149..154` preserves `lmul`, and PC `156..193` preserves `pixelCount > 1048576L`.

### 5.2 Execution Result & Behavioral Kill (`4/217` Pure `AssertionError`s)

- **Control:** `217/217 PASS` (`exit=0`) in [BASELINE_control.log](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/BASELINE_control.log)
- **`M05-GUARD` Compilation:** **`compile_succeeded: true`** (`:app:compileDebugKotlin` & `:app:compileDebugUnitTestKotlin` succeeded cleanly)
- **`M05-GUARD` Execution:** **`KILLED` (`exit_code = 1`, `4` failures, `0` errors, `0` skipped of `217` tests in `60.72s`)** — raw output in [M05-GUARD_dimension_upper_bound_bypass.log](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/M05-GUARD_dimension_upper_bound_bypass.log) (`3b9dae24...`):

| Failing Test Case | Location | Expected Behavior | Observed Behavior Under `M05-GUARD` | Root Cause Proven |
|---|---|---|---|---|
| `testDimensionsExceeding1024FailWithInvalidDimensions` | `HoslamMapLayoutValidationTest.kt:92` | `InvalidDimensions(frameStartOffset=0, width=1025, height=1)` | `UnsupportedLayout(frameStartOffset=0, kind=MAP, reasonCode=MAP_LENGTH_LAYOUT_MISMATCH)` (`java.lang.AssertionError`) | `1025 * 1 = 1025 <= 1_048_576`, so without `<= 1024` line 74 bypasses `InvalidDimensions` and reaches line `97`. |
| `testUnsignedHighBitAndOverflowProneDimensionsEmitInvalidDimensionsWithExactLongValues` | `HoslamMapLayoutValidationTest.kt:121` | `InvalidDimensions(frameStartOffset=0, width=4294967295, height=4294967295)` | `UnsupportedLayout(frameStartOffset=0, kind=MAP, reasonCode=MAP_LENGTH_LAYOUT_MISMATCH)` (`java.lang.AssertionError`) | **Crucial invariant proven:** `(4294967295L * 4294967295L)` wraps signed 64-bit `Long` (`lmul`) to `-8,589,934,591L <= 1_048_576L`, bypassing line `85` if line `74` upper bound were removed. |
| `testMultiFaultLayoutPrecedenceAndExactFrameStartOffsetPropagation` | `HoslamMapLayoutValidationTest.kt:301` | `InvalidDimensions(frameStartOffset=0, width=1025, height=1)` | `UnsupportedLayout(frameStartOffset=0, kind=MAP, reasonCode=MAP_LENGTH_LAYOUT_MISMATCH)` (`java.lang.AssertionError`) | Proves `MAX_DIMENSION` upper-bound error precedence ahead of `MAP_LENGTH_LAYOUT_MISMATCH`. |
| `testSeededMalformedMapAuxTrajLayoutsFailDeterministicallyAcross300Trials` | `HoslamPropertyStressTest.kt:383` | `Trial 13: InvalidDimensions(frameStartOffset=20, width=4169, height=44)` | `UnsupportedLayout(frameStartOffset=20, kind=MAP, reasonCode=MAP_LENGTH_LAYOUT_MISMATCH)` (`java.lang.AssertionError`) | `4169 * 44 = 183,436 <= 1_048_576` slips past `MAX_PIXEL_COUNT` without `1..1024` per-axis check. |

---

## 6. Proof Conclusion

1. Strict single-fault **`M05`** (`(width.toInt() * height.toInt()).toLong()`) is formally **`EQUIVALENT`** across all reachable and rejected inputs on `b9c0bed06dfbfdf04cb94d356b1fef37df82ce2d`.
2. Notice the bonus engineering insight uncovered by **`M05-GUARD`**: removing the `MAX_DIMENSION = 1024L` per-axis guard would not merely admit elongated rectangles like `1025x1` (`<= 1_048_576`); it would also allow `0xFFFFFFFF x 0xFFFFFFFF` to overflow signed 64-bit `Long` (`lmul` -> `-8_589_934_591L <= MAX_PIXEL_COUNT`)! Keeping line `74`'s `MIN_DIMENSION..MAX_DIMENSION` bounds is therefore essential for **both** 32-bit and 64-bit multiplication safety, and `M05-GUARD` proves via 4 pure behavioral `AssertionError`s that those bounds are rigorously enforced by the test suite.

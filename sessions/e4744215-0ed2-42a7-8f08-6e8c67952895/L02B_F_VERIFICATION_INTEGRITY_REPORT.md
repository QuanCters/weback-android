# STAGE L02B-F — Verification Integrity & Evidence Reconciliation Report

- **Final Stage Status:** **`AWAITING_GOVERNED_CORRECTION_APPROVAL`**
- **Repository:** `/home/quan/workspace/project/weback-android` (worktree `.worktrees/loc-001-l02b`)
- **Branch:** `feature/loc-001-l02b-hoslam-decoder`
- **Canonical Main:** `563732f2b0ae4b60f304d3d275918d144e48e429`
- **Evaluated Candidate:** `b9c0bed06dfbfdf04cb94d356b1fef37df82ce2d` (tree `0c2388df612ff35c79bf88c9ea218284cfffa7fe`, **working tree clean — zero repo modifications**)
- **Active Policy (`policies/checks.json`):** `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4` *(unmodified)*
- **Baseline Policy (`policies/checks.baseline.json`):** `e688b6fef22290281facf91d26f42ae53ff527ca7f6b599a750d24d66873985e` *(unmodified)*

---

## 1. Phase 1 — Historical Evidence Preservation

All historical artifacts prior to `STAGE L02B-F` remain preserved intact and unmodified outside the repository (superseded explicitly without deletion or erasure):

| Artifact | Path & SHA-256 | Historical Disposition |
|---|---|---|
| Prior Readiness Report | [L02B_DELIVERY_AND_G5_READINESS_REPORT.md](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/L02B_DELIVERY_AND_G5_READINESS_REPORT.md) (`575bfe93cf0fdd7ba3f6b6517ec062b1ed64caf3f6915c5f47ef3b4cb8d5d30c`) | Preserved audit input identifying `F-L02B-01` (`P1`) and `F-L02B-02` (`P2`) and halting `G5`/`G6`. |
| Initial Mutation Script | [run_l02b_mutation_test.py](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/run_l02b_mutation_test.py) (`5a97c147bd2fe542e313b57b513df8741b3afd3241b017dda526ca357239067f`) | **Preserved as `SUPERSEDED`** — lines `57–77` injected an invalid multi-fault `M05` combining Int32 multiplication with upper-bound removal (`..MAX_DIMENSION`). |
| Initial `11/11` Claim Log | [task-157.log](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/.system_generated/tasks/task-157.log) (`7b9e5071e092985a8f8d124fa3246eefd8fde9a2450b4469b5db2d04be0141a1`) | **Preserved as `SUPERSEDED`** — reported `MUTATION_PROTOCOL_PASS: 11/11` using the invalid combined `M05` mutation. |
| Reconciled Mutation Set | [l02b_mutation_evidence/SHA256SUMS.txt](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_mutation_evidence/SHA256SUMS.txt) (`24/24 OK`; [mutation_results.json](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_mutation_evidence/mutation_results.json) `79dbbbd5...`) | Preserved baseline single-fault patches, logs, and strict `M05` execution log (`c75fa197...`). |
| Harness Candidate Evidence | [l02b-candidate-2/report.json](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02b/artifacts/verification/l02b-candidate-2/report.json) | Preserved `11/11` required harness checks (`195/195` selftests, `217/217` debug & `217/217` pilot tests, both APKs `PASS`) on `b9c0bed`. *(Technical G4 pass; G5/G6 remain blocked pending this governance correction.)* |
| Prior Gate G5 Reviews | `50eb1089-f54c-4175-87ef-56bbb76e8802` (`BLOCKED`) & `5b14cf6b-292f-4856-9c15-07961d0aec53` | Preserved historical review transcripts. |

---

## 2. Reconciled `TEST-LOCAL-511` Mutation Register (`b9c0bed`)

- **Current Pre-Approval State of `TEST-LOCAL-511`:** **`BLOCKED / PENDING_APPROVAL`** (must NOT be marked `PASS` prior to formal approval of [01_proposed_validation_md.patch](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/01_proposed_validation_md.patch) and [L02B_F_GOVERNED_CORRECTION_PROPOSAL.md](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/L02B_F_GOVERNED_CORRECTION_PROPOSAL.md)).
- **Baseline Controls (`217/217 PASS`, `0` fail, `0` err, `0` skip):**
  - Reconciled set: `exit=0`, `113.85s` ([BASELINE_control.log](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_mutation_evidence/logs/BASELINE_control.log), `0d37ecb6...`)
  - Stage L02B-F set: `exit=0`, `108.41s` ([l02b_f_evidence/BASELINE_control.log](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/BASELINE_control.log), `1c2c3f63...`)

### 2.1 All 11 Required `TEST-LOCAL-511` Definitions

| ID | Fault & File | Compile | Exit / JUnit | Oracle Mechanism & Key Failure Reason | Patch / Log SHA-256 | Reconciled Classification |
|---|---|---|---|---|---|---|
| `M01` | `checksum_bypass` (`HoslamStreamFramer.kt`) | `true` | `1` (`3/217` fail) | **Behavioral `AssertionError`:** `HoslamFramerEofTest:170`, `HoslamFramerNegativeTest:96,24` expected `InvalidChecksum`, got `Frames(...)`. | `5946856d...` / `234e76b8...` | **`KILLED`** |
| `M02` | `signed_byte_checksum` (`HoslamByteUtils.kt`) | `true` | `1` (`30/217` fail) | **Behavioral `AssertionError` / setup fail:** unexpected `InvalidChecksum` on valid frames (`HoslamFramerMagicChecksumTest:105,61,153,168`, etc.). | `b4a6627f...` / `cd6025ad...` | **`KILLED`** |
| `M03` | `big_endian_u32_swap` (`HoslamByteUtils.kt`) | `true` | `1` (`46/217` fail) | **Behavioral `AssertionError`:** `testReadU32LeUsesUnsignedMaskingAcrossAllFourByteLanes:19` (`16` vs `268435456`) + `FrameTooLarge`. | `1f44a2fe...` / `1e8b6b5f...` | **`KILLED`** |
| `M04` | `signed_int_frame_length_0x80000010` (`HoslamStreamFramer.kt`) | `true` | `1` (`1/217` fail) | **Behavioral `AssertionError`:** `HoslamFramerNegativeTest:68` expected `FrameTooLarge(2147483648)`, got `InvalidLength(-2147483648)`. | `35180a25...` / `354370c9...` | **`KILLED`** |
| `M05` | `wh_int32_overflow_strict` (`HoslamFrameDecoder.kt:84`) | `true` | `0` (`0/217` fail) | Passes `217/217`; proved semantically & bytecode-identical across `[1..1024]^2` (`1,048,576` pairs) and rejected inputs (`PC 0..190`) in [L02B_F_M05_EQUIVALENCE_PROOF.md](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/L02B_F_M05_EQUIVALENCE_PROOF.md). | `662d4903...` / `c75fa197...`, `e8e10815...` | **`EQUIVALENT`** *(awaiting governance acceptance)* |
| `M06` | `signed_byte_pixel_extension` (`RasterSnapshot.kt`) | `true` | `1` (`5/217` fail) | **Behavioral `AssertionError`:** `expected:<255> but was:<-1>` (`HoslamMapLayoutValidationTest:363`), `<243>` vs `<-13>`, `<128>` vs `<-128>`. | `d2248314...` / `d22818c6...` | **`KILLED`** |
| `M07` | `prealloc_cap_bypass` (`HoslamStreamFramer.kt`) | `true` | `1` (`4/217` fail) | **Behavioral `AssertionError`:** `HoslamFramerNegativeTest:68,151,30` & `HoslamFramerEofTest:170` expected `FrameTooLarge(2097153)`, got `Frames([])`. | `ad1a3092...` / `44d6e338...` | **`KILLED`** |
| `M08` | `total_length_aligned_plus_4_bypass` (`HoslamFrameDecoder.kt`) | `true` | `1` (`3/217` fail) | **Runtime domain / bounds guard failure:** `IllegalArgumentException: Map totalLength (48) must equal aligned+4 (44)` (`HoslamFrame.kt:31`) & `IndexOutOfBoundsException` (`HoslamFrameDecoder.kt:119`). | `90e6574f...` / `4fcef23a...` | **`KILLED`** |
| `M09` | `nonzero_padding_bypass` (`HoslamFrameDecoder.kt`) | `true` | `1` (`3/217` fail) | **Behavioral `AssertionError`:** expected `InvalidPadding`, got `Decoded(...)` (`HoslamMapLayoutValidationTest:220,329`, `HoslamPropertyStressTest:383`). | `4dd80327...` / `23cacdb1...` | **`KILLED`** |
| `M10` | `zlib_inflater_insertion` (`HoslamFrameDecoder.kt:119-133`) | `true` | `1` (`2/217` fail) | **Dual Kill:** (1) Behavioral decompression length mismatch `IllegalArgumentException: pixels length (64) must equal width * height (12)` at `HoslamRawRasterDecoderTest.kt:184`; (2) **Explicitly authorized structural source-scan oracle** `AssertionError` at `HoslamRawRasterDecoderTest.kt:212`. | `3282e13c...` / `284339ef...` | **`KILLED`** |
| `M11a` | `partial_or_failed_frame_publish_in_framer` (`HoslamStreamFramer.kt`) | `true` | `1` (`3/217` fail) | **Behavioral `AssertionError`:** expected `validFramesBeforeFailure=[]`, got non-empty list (`HoslamFramerEofTest:170`, `HoslamFramerNegativeTest:96,24`). | `d2a4c48e...` / `e7798a4c...` | **`KILLED`** |
| `M11b` | `LocalMapRepository` `aux`/`traj` freshness reset | — | — | `LocalMapRepository` does not exist in `L02B`; zero repository freshness claims made. | N/A | **`DEFERRED_TO_L03A`** |

### 2.2 Separate Supplemental Probe (`M05-GUARD` — Excluded from the 11 Counts)

| Probe ID | Fault & File | Compile | Exit / JUnit | Behavioral Kill Evidence | Patch / Log SHA-256 | Classification |
|---|---|---|---|---|---|---|
| `M05-GUARD` | `dimension_upper_bound_bypass` (`HoslamFrameDecoder.kt:74`, `width < 1L \|\| height < 1L` keeping `lmul` + `MAX_PIXEL_COUNT`) | `true` | `1` (`4/217` fail, `0` err, `0` skip) | `4` pure behavioral `AssertionError`s expecting `InvalidDimensions` vs observed `UnsupportedLayout(MAP_LENGTH_LAYOUT_MISMATCH)` on `1025x1`, `4169x44`, and `4294967295x4294967295` (`HoslamMapLayoutValidationTest.kt:92,121,301`, `HoslamPropertyStressTest.kt:383`). | `bab3f8ee...` / `3b9dae24...` | **`KILLED`** *(Supplemental)* |

---

## 3. Traceability Truthfulness & Explicit `NOT_RUN` Boundaries

1. **`TEST-LOCAL-511`:** Currently **`BLOCKED / PENDING_APPROVAL`**. Count breakdown across all `11` required definitions (`M01`–`M11`): **`10` killed non-equivalent** (`M01`–`M04`, `M06`–`M10`, `M11a`), **`1` formally proved `EQUIVALENT`** (`M05`), **`0` surviving non-equivalent**, plus **`M11b` deferred to `L03A`**, and supplemental **`M05-GUARD` killed** separately (`4` behavioral failures).
2. **`TEST-LOCAL-509` (Owner Private Capture `hoslmap_20261127_075438.bin`):** **`NOT_RUN`** (file absent). Synthetic raster checks (`TEST-LOCAL-507`, `4` synthetic maps in `valid_mixed.bin`) are strictly kept separate from real-device compatibility claims.
3. **`TEST-LOCAL-523` (Human-Operated Manual HIL `HIL-01`..`06`):** **`NOT_RUN`** (out of L02B scope).
4. **`AC-503.1`, `AC-504.1`, `AC-504.2`:** Accurate and backed by passing `HoslamMapLayoutValidationTest`, `HoslamAuxAndTrajectoryTest`, and `HoslamPropertyStressTest` on `b9c0bed`; **`AC-503.2`** remains `G5`-blocked on `b9c0bed` (`F-L02B-01`) until the staged correction patches in [L02B_F_GOVERNED_CORRECTION_PROPOSAL.md](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/L02B_F_GOVERNED_CORRECTION_PROPOSAL.md) are approved and landed.

---

## 4. Independent Audit Ledger & Severity Findings (`P0`–`P3`)

Independent read-only audit completed by `research` subagent `2fa76ba3-2f4e-46cb-af88-1f07a16f37c8`:

- **M05 Proof & `M05-GUARD`:** **ENDORSED / CONCUR** (verified line-by-line bytecode, `1,048,576`-pair arithmetic domain, `140` rejected boundary paths, exclusion of historical combined `M05`, and 4 behavioral kills on `M05-GUARD` including the `0xFFFFFFFF^2` 64-bit `Long` wrap-around finding).
- **Updated Spec Patches (`17/17 OK` in [SHA256SUMS.txt](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/SHA256SUMS.txt)):** Re-verified clean with earlier `P3 #3` resolved and fail-closed interim option `02a_interim_blocked_traceability_json.patch` confirmed.
- **Open Governance Blockers (`P1` / `P2` — No Unresolved Code Defects `P0`):**
  - **`F-L02B-01` (`P1`, Blocking):** Candidate `b9c0bed` `traceability.json:115-116` claims `11/11` kills / `VERIFIED`. Resolved once `02_proposed_traceability_json.patch` (post-approval) or `02a` (interim `BLOCKED`) lands.
  - **`F-L02B-02` (`P2`) + `validation.md` Path Gate (`P1` Scope Gate):** `validation.md` §3 amendment (`01_proposed_validation_md.patch`) requires formal **PO + Lead Maintainer + Verification Agent** approval (`POL-INT-01` §3.2; `tasks.md:40-44` recommends a dedicated Spec-Amendment PR on `main` first).
  - **Sequencing Gate (`P1`):** `02_proposed_traceability_json.patch` (`"status": "VERIFIED"`) MUST NOT be applied before formal approval and landing of `01_proposed_validation_md.patch`.
  - **Preserved Non-Blocking `P3` Notes:** `tasks.md:45` parenthetical phrasing (`11 mutants`), `HoslamDecodeResult.kt` sibling file in allowed `codec/` path, `F-L02B-03..05` code/doc notes from prior G5 report, and retiring unmodified `run_l02b_mutation_test.py`.

---

## 5. External Evidence & Manifest Inventory

All Stage L02B-F external artifacts are preserved and verified via [scratch/l02b_f_evidence/SHA256SUMS.txt](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/SHA256SUMS.txt) (`17/17 OK`):

- **Proof & Probe Runner:** [run_l02b_f_probes.py](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/run_l02b_f_probes.py), [l02b_f_probe_summary.json](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/l02b_f_probe_summary.json) (`3012139d...`)
- **Equivalence Check & Bytecode:** [m05_equivalence_check.txt](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/m05_equivalence_check.txt) (`44b4344c...`), [M05_strict.patch](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/M05_strict.patch) (`662d4903...`), [M05_strict_execution.log](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/M05_strict_execution.log) (`e8e10815...`), [decodeMap_baseline_javap.txt](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/decodeMap_baseline_javap.txt) (`22f85523...`), [decodeMap_m05_javap.txt](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/decodeMap_m05_javap.txt) (`3870b4f0...`), [decodeMap_javap.diff](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/decodeMap_javap.diff) (`31759dba...`)
- **Supplemental Guard Probe:** [M05-GUARD_dimension_upper_bound_bypass.patch](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/M05-GUARD_dimension_upper_bound_bypass.patch) (`bab3f8ee...`), [decodeMap_m05_guard_javap.txt](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/decodeMap_m05_guard_javap.txt) (`65220e31...`), [M05-GUARD_dimension_upper_bound_bypass.log](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/M05-GUARD_dimension_upper_bound_bypass.log) (`3b9dae24...`)
- **Proposed Spec Correction & Dry-Run:** [prepare_spec_correction_patches.py](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/prepare_spec_correction_patches.py), [01_proposed_validation_md.patch](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/01_proposed_validation_md.patch) (`b6c73962...`), [02_proposed_traceability_json.patch](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/02_proposed_traceability_json.patch) (`fcd26c8c...`), [02a_interim_blocked_traceability_json.patch](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/02a_interim_blocked_traceability_json.patch) (`944b66ad...`), [proposed_spec_correction.patch](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/proposed_spec_correction.patch) (`cc744a2d...`), [spec_validator_dry_run.log](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/spec_validator_dry_run.log) (`934f8e50...`), [spec_patch_summary.json](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/spec_patch_summary.json) (`bb352072...`)
- **Stage L02B-F Deliverable Reports:**
  - [L02B_F_M05_EQUIVALENCE_PROOF.md](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/L02B_F_M05_EQUIVALENCE_PROOF.md)
  - [L02B_F_GOVERNED_CORRECTION_PROPOSAL.md](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/L02B_F_GOVERNED_CORRECTION_PROPOSAL.md)
  - [L02B_F_VERIFICATION_INTEGRITY_REPORT.md](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/L02B_F_VERIFICATION_INTEGRITY_REPORT.md)

---

**Verdict:** **`AWAITING_GOVERNED_CORRECTION_APPROVAL`**

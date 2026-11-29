# `TEST-LOCAL-509` Oracle Semantics Correction Report (`Stage L02B-H-FIX`)

- **Stage:** `L02B-H-FIX` (Private Capture Oracle Semantics Correction)
- **Repository:** `/home/quan/workspace/project/weback-android`
- **Canonical Commit:** `f36eece7a19a4d3d1017fd88c29756f534d1e74a`
- **Canonical Tree:** `70af6aba3fb34a9b24626b7b1a91acab05976f2c`
- **Effective Specification:** `LOC-001` rev `1.2.0` + PR `#18` (`075e4054338d78d702075210278adf4f08574cb4`)
- **Independent Review Status:** `REVIEW_APPROVED` ([reviewer conversation](conversation://fffbb0ae-9d4c-44f8-8614-9bfa87cd4093))

---

## 1. Historical Execution Record (Preserved)

The original owner-executed `TEST-LOCAL-509` run using v1 runner ([run_test_local_509.py](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/test_local_509_runner/run_test_local_509.py)) is permanently recorded as **`FAIL`** due to a runner oracle-selection defect (`ORACLE_OR_DIFFERENTIAL_MISMATCH: oracle=['last_checksum'] diff_mismatches=0`, `last_frame_checksum_verified = false`). All original v1 runner files, checksum inventory ([test_local_509_SHA256SUMS.txt](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/test_local_509_SHA256SUMS.txt)), [synthetic_validation_evidence.json](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/synthetic_validation_evidence.json), and [TEST_LOCAL_509_OWNER_EXECUTION_GUIDE.md](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/TEST_LOCAL_509_OWNER_EXECUTION_GUIDE.md) remain preserved unmodified and are not retroactively relabeled as `PASS`.

Human-provided private capture execution observations:
- Capture SHA-256 precheck: `PASS`; Python reference parser: `PASS`; Kotlin production codec: `PASS`; `4,602,152` bytes consumed; `230` frames (`77` `MAP`, `77` `AUX`, `76` `TRAJECTORY`); `73` unique raster hashes; first and final raster hashes verified; all `7` chunking strategies: `PASS`; differential mismatches: `0`.
- Independent Python standard-library audit by the owner confirmed all `230` stored checksums equal independently computed additive checksums, with:
  - First stream frame: `#1`, `MAP`, offset `0`, length `59256`, checksum `9293083`
  - Last `MAP` frame: `#228`, offset `4542008`, length `59532`, checksum `9343415` (and frame `#225` `MAP` also had additive checksum `9343415`)
  - Last stream frame: `#230`, `TRAJECTORY`, offset `4601560`, length `592`, checksum `76405`

---

## 2. Phase 1 — Authoritative Oracle Semantics & Provenance of `9343415`

### Exact Normative & Provenance Statements

1. **`specs/changes/LOC-001/validation.md` (`f36eece`, lines 16 and 35):**
   > `3. **Private-Capture Oracle Evidence (\`E-002\`):** Owner-local execution of \`verify_capture.py --private-capture\` and private Kotlin oracle (\`TEST-LOCAL-509\`) against \`hoslmap_20261127_075438.bin\` (\`f31a89...\`). Strictly **\`NOT_RUN\`** whenever private BIN is absent.`
   >
   > `| \`TEST-LOCAL-509\` | \`V-P08\` | \`AC-503.2\` | Owner Private Capture (\`NOT_RUN\` when BIN absent) | Executed locally when owner supplies \`hoslmap_20261127_075438.bin\` (\`f31a89...\`): asserts \`4,602,152\` bytes consumed, \`77/77/76\` frame counts, \`28\` \`278x213\` + \`49\` \`278x214\`, \`73\` unique raster SHA-256 digests (\`68b8ed...\` first, \`cdd52f...\` last) matching independent \`verify_capture.py\`. | \`android-unit-tests\` |`

2. **`specs/changes/LOC-001/requirements.md` (`f36eece`, `AC-503.2` line 39):**
   > `...and (when owner supplies private capture \`E-002\` locally) matching \`230\` frames (\`77\`/\`77\`/\`76\`, \`28\` \`278x213\`, \`49\` \`278x214\`, \`73\` unique raster SHA-256 digests).`

3. **`specs/changes/LOC-001/hoslam-evidence-and-unknowns.md` (`f36eece`, §1 `E-002` line 15):**
   > `` `REPRODUCED_CAPTURE` in handoff pack: `4,602,152` bytes, `230` frames (`77` map, `77` aux, `76` trajectory), `28` `278x213` + `49` `278x214`, `73` unique raster SHA-256 digests (`68b8eded...` first, `cdd52f82...` final), first checksum `9,293,083`, last checksum `9,343,415`. ``

4. **`docs/rapido_spec_pack/HOSLAM_PROTOCOL_SPEC.md` (line 41):**
   > `` Observed 28 maps 278x213 (59,256 bytes, pad 2), 49 maps 278x214 (59,532 bytes, pad 0), 73 distinct raster SHA256, first raster SHA256 `68b8eded37f3c157e8741579c19e4e2fde3e7000c732a4ebcc096ae8d12e3037`, final `cdd52f8227a4143cae9278ceb9dde3458b4ace979b777f9d1869c07e51148acb`. ``

5. **`docs/rapido_spec_pack/RESEARCH_DOSSIER.md` (line 13 — original provenance of `9,343,415`):**
   > `Independent standard-library byte walk of original BIN validates all recognized frames, length, exact EOF, checksum, raw dimensions and zero padding. 4,602,152 bytes; 77 map, 77 aux, 76 trajectory; 73 distinct raster hashes. 28 278x213, 49 278x214. Map sizes 59,256/59,532 bytes; aux 20; trajectory 24..1,168 bytes. First checksum 9,293,083, last 9,343,415.`

6. **`L02B_G6_MERGE_AND_L03A_HANDOFF.md` (§6):**
   - References `validation.md` §1 (`E-002` / `TEST-LOCAL-509`) and `verify_capture.py --private-capture`; contains no alternative checksum assertion.

### Determination: **Option A**

**Conclusion:** **A — The specification correctly identifies the final `MAP` checksum (`9,343,415`), and the external v1 runner selected the wrong frame (`records.lastOrNull()` / `frames[-1]`, which is `TRAJECTORY` frame `#230`).**

**Technical Justification:**
1. **Arithmetic Proof of Provenance:** Under the HOSLAM additive byte-sum checksum (`sum(frame[0..L-5]) mod 2^32`), an `AUX` frame (`20` bytes) has a maximum possible checksum of `16 * 255 = 4,080`, and a `TRAJECTORY` frame of `1..144` slots (`24..1,168` bytes) has a maximum possible checksum of `1,164 * 255 = 296,820`. Only a `~59 KB` `MAP` frame (`59,256` or `59,532` bytes) can produce an additive checksum near `~9.3M` (`9,293,083` for `#1`, `9,343,415` for `#228`).
2. **Normative Alignment:** `validation.md` (`TEST-LOCAL-509`) and `requirements.md` (`AC-503.2`) never specify a final `TRAJECTORY`/stream-tail checksum oracle; `hoslam-evidence-and-unknowns.md` §1 (`E-002`) transcribed `RESEARCH_DOSSIER.md` line 13 directly following the first/final map raster SHA-256 digests.
3. **No Normative Spec Amendment Required:** Because `9,343,415` factually equals the final `MAP` frame (`#228`) checksum and no normative spec file contradicts this, no repository specification change or governance waiver is required. *(Editorial note: `hoslam-evidence-and-unknowns.md` §1 omits the explicit word `"map"` in `"first checksum 9,293,083, last checksum 9,343,415"`; v2 makes this distinction unambiguous in the runner and summary fields without altering any committed repo file.)*

---

## 3. Phase 2 — Root Cause in External v1 Runner

In the preserved v1 external runner ([scratch/test_local_509_runner/](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/test_local_509_runner/)), raster digests were correctly filtered by `kind == "MAP"`, whereas checksums were selected from the unfiltered full-stream collection:

1. **`OwnerDifferentialDriver.kt` (v1, lines 473–485 vs 509–510):**
   - Lines 475–484 filtered `if (rec.kind == "MAP")` for `firstRasterSha` / `finalRasterSha`.
   - Lines 509–510 selected the unfiltered first/last elements of `records`:
     ```kotlin
     sb.append("  \"first_checksum\": ").append(records.firstOrNull()?.checksum?.toString() ?: "null").append(",\n")
     sb.append("  \"last_checksum\": ").append(records.lastOrNull()?.checksum?.toString() ?: "null").append(",\n")
     ```
2. **`run_test_local_509.py` (v1, lines 464, 477–480, 567, 871–872, 904–905):**
   - Line 464 constructed `map_frames = [f for f in frames if f["kind"] == "MAP"]` and lines 477–478 selected `map_frames[0]["raster_sha256"]` / `map_frames[-1]["raster_sha256"]`.
   - Lines 479–480 selected the unfiltered full-stream list:
     ```python
     "first_checksum": frames[0]["checksum"],
     "last_checksum": frames[-1]["checksum"],
     ```
   - Both Python and Kotlin had the identical defect (`frames[-1]` / `records.lastOrNull()`), so `differential_compare` (line 567) reported `0` mismatches while `E002_ORACLE["last_checksum"]` comparison (lines 872, 911–916) failed when frame `#230` (`TRAJECTORY`, checksum `76405`) followed the final `MAP` frame `#228` (`9343415`).

---

## 4. Phase 3 & Phase 4 — TDD RED-to-GREEN Fix & Explicit Summary Fields

### Verification-First TDD Execution

Before modifying runner behavior, [test_oracle_regression.py](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/test_local_509_runner_v2/test_oracle_regression.py) was authored with 5 synthetic regression tests and executed against the untouched v1 runner ([regression_red_evidence_v1.txt](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/regression_red_evidence_v1.txt)):
- **RED against v1 (`exit 1`, `4/5` failed):**
  - `test_1_stream_ending_in_map`: `ok`
  - `test_2_map_followed_by_aux_and_trajectory`: `FAIL` (`1559 != 1023`)
  - `test_3_multiple_maps_followed_by_aux_and_trajectory`: `FAIL` (`1610 != 1079`)
  - `test_4_multiple_maps_sharing_additive_checksum`: `FAIL` (`1084 != 1047`)
  - `test_5_stream_with_no_map_frames_fails_map_oracle`: `FAIL` (v1 Kotlin driver exited `0` on `no_map_aux_traj`)

### Versioned v2 Correction

Created [scratch/test_local_509_runner_v2/](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/test_local_509_runner_v2/) ([v1_to_v2_runner.diff](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/v1_to_v2_runner.diff)):
- `OwnerDifferentialDriver.kt` (v2) and `run_test_local_509.py` (v2) select `first_map_checksum` and `last_map_checksum` strictly from validated `MAP` frames in exact stream order (never searching arbitrary frames for a target constant), reject 0-`MAP` streams in both Kotlin and Python, and separately verify `all_frame_checksums_valid` and per-frame differential parity across all frames.
- Sanitized summary explicitly exposes:
  - `first_map_checksum_verified`
  - `last_map_checksum_verified`
  - `all_frame_checksums_valid`
  - `differential_match_all_frames`
  - `differential_per_frame_mismatches`
- `E002_ORACLE["last_map_checksum"]` remains strictly `9343415` (never replaced with `76405`), and all existing capture oracles, SHA-256 pre-checks, raster checks, and chunking strategies remain intact.
- **GREEN against v2 ([regression_green_evidence_v2.txt](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/regression_green_evidence_v2.txt)):** `Ran 5 tests in 16.190s — OK` (`exit 0`).

---

## 5. Phase 5 — Complete Synthetic Verification Results (`v2`)

Full evidence JSON: [synthetic_validation_evidence_v2.json](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/synthetic_validation_evidence_v2.json) (`status = "PASS"`, `test_local_509_status = "NOT_RUN"`):
- `valid_mixed.bin` (`220` B, `6` frames: `4` `MAP`, `1` `AUX`, `1` `TRAJECTORY`): `0` differential mismatches across all `8` chunking strategies (`single_coalesced`, `fixed_1_byte`, `fixed_7_byte`, `fixed_12_byte`, `reusable_mutated_17_byte`, `seeded_prng_1337_small`, `seeded_prng_509_mixed`, `all_two_split_points`), `all_frame_checksums_valid = true`, `first_map_checksum = 1424`, `last_map_checksum = 1167`.
- All `6` negative synthetic fixtures (`bad_checksum.bin`, `bad_padding.bin`, `truncated.bin`, `oversized_header.bin`, `unknown_magic.bin`, `zero_width.bin`): rejected by `verify_capture.py` (`exit 1`) and matched exact expected Kotlin `LocalCodecError` subtypes/offsets.
- Synthetic `230`-frame scale vector (`4,623,424` B, `77` `MAP` = `28` `278x213` pad `2` + `49` `278x214` pad `0`, `73` unique rasters, `77` `AUX`, `76` `TRAJECTORY` ending on `TRAJECTORY`): `0` differential mismatches across all `7` chunking strategies (`fixed_1_byte` `4,623,426` calls in `186 ms`), `first_map_checksum_matched = true`, `last_map_checksum_matched = true`, `last_map_distinct_from_last_stream = true`, `all_frame_checksums_valid = true`.
- `5/5` MAP-vs-STREAM oracle selection regression tests passed.
- Gate negative controls passed: omitted capture -> `NOT_RUN` (`exit 2`); missing capture -> `NOT_RUN` (`exit 2`); mismatched SHA-256 -> `FAIL` (`exit 1`) before parsing (`python_reference_verdict = "NOT_RUN"`, `kotlin_codec_verdict = "NOT_RUN"`).
- Original v1 checksum inventory verified untouched (`sha256sum -c test_local_509_SHA256SUMS.txt`: 4/4 `OK`).

---

## 6. Machine-Generated v2 SHA-256 Inventory

Manifest: [test_local_509_v2_SHA256SUMS.txt](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/test_local_509_v2_SHA256SUMS.txt)

| File | SHA-256 |
|---|---|
| `scratch/test_local_509_runner_v2/run_test_local_509.py` | `fbe13108d35b6ee727ae2fc8fb7161806633b67189fccf5d27e8a68e51ee5133` |
| `scratch/test_local_509_runner_v2/OwnerDifferentialDriver.kt` | `4c59720fbd5b9ec11e2d76cfb43d8ee7c63abb51adb66c63d0aba93c4d071aa6` |
| `scratch/test_local_509_runner_v2/verify_capture.py` | `3d824265c2a07b5eb42c8941234fedd9f3ad6f343c6d58d0d9a2e3dc7ab09e3a` |
| `scratch/test_local_509_runner_v2/test_oracle_regression.py` | `b8238a9a2c26cc856b2e37ac1145ac564d47807e6cac28342f3ffe3d6f890aa7` |
| `scratch/synthetic_validation_evidence_v2.json` | `255bbdde21e2df00d156d9c2f2eb82f263b751932866993db5327f883af7b3f9` |
| `scratch/regression_red_evidence_v1.txt` | `1cf9be4fcdc82074c13f7b19d197d0f00894f5f9ab89fb99b18d5989d6938f7e` |
| `scratch/regression_green_evidence_v2.txt` | `d4dc4092724e9d90d1edc7e24100fef5b7913506d8c13f0bf98f53cd527c59be` |

---

## 7. Independent Focused Review (Phase 6)

- **Reviewer:** Read-only `Independent Verification Reviewer` subagent ([fffbb0ae-9d4c-44f8-8614-9bfa87cd4093](conversation://fffbb0ae-9d4c-44f8-8614-9bfa87cd4093))
- **Verdict:** **`REVIEW_APPROVED`**
- **Verified Criteria (7/7 PASS):**
  1. Confirmed v1 root cause (`OwnerDifferentialDriver.kt:509-510` and `run_test_local_509.py:479-480, 567, 872, 914-916`) matches the human-provided `ORACLE_OR_DIFFERENTIAL_MISMATCH: oracle=['last_checksum'] diff_mismatches=0` evidence.
  2. Confirmed `9,343,415` provenance (`RESEARCH_DOSSIER.md:13`, `hoslam-evidence-and-unknowns.md:15`) and arithmetic proof that only a `~59 KB` `MAP` frame can yield `9,343,415`; confirmed v2 preserves `9343415` and selects `MAP` frames strictly by kind and stream order.
  3. Confirmed zero verification weakening, strict 0-`MAP` rejection in both Kotlin and Python, and explicit sanitized summary fields (`first_map_checksum_verified`, `last_map_checksum_verified`, `all_frame_checksums_valid`, `differential_match_all_frames`, `differential_per_frame_mismatches`).
  4. Confirmed `test_oracle_regression.py` distinguishes all 5 cases, fails RED (`4/5` failures) against v1, and passes GREEN (`5/5 OK`) against v2.
  5. Confirmed all 11 production Kotlin files remain pinned at canonical `f36eece7a19a4d3d1017fd88c29756f534d1e74a` (blob OIDs and SHA-256 digests unchanged).
  6. Confirmed zero private BIN/PCAP data was accessed or leaked and `TEST-LOCAL-509` re-execution remains `NOT_RUN`.
  7. Confirmed original v1 runner, guides, and SHA-256 inventory (`4/4 OK`) remain preserved and `/home/quan/workspace/project/weback-android` has zero tracked modifications.

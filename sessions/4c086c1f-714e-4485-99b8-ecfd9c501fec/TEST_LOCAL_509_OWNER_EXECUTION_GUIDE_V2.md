# `TEST-LOCAL-509` Owner Verification Execution Guide (`v2` — `Stage L02B-H-FIX`)

- **Runner Version:** `2.0.0` (preserves v1 runner and v1 evidence untouched)
- **Repository:** `/home/quan/workspace/project/weback-android`
- **Canonical `origin/main` Commit:** `f36eece7a19a4d3d1017fd88c29756f534d1e74a`
- **Canonical Tree:** `70af6aba3fb34a9b24626b7b1a91acab05976f2c`
- **Effective Specification:** `LOC-001` rev `1.2.0` + PR `#18` (`075e4054338d78d702075210278adf4f08574cb4`)
- **Supersedes Procedure:** [TEST_LOCAL_509_OWNER_EXECUTION_GUIDE.md](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/TEST_LOCAL_509_OWNER_EXECUTION_GUIDE.md) (original preserved as historical v1 record)
- **`TEST-LOCAL-509` Re-execution Status:** `NOT_RUN` *(awaiting local owner rerun against the private `E-002` capture; original v1 execution recorded as `FAIL` due to runner `last_checksum` frame-selection defect)*

---

## 1. Exact WSL Command for the Human Owner to Execute

Run the corrected v2 runner with a **new sanitized summary output path** (`--summary-out`) so any previous v1 `FAIL` summary remains preserved:

```bash
python3 /home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/test_local_509_runner_v2/run_test_local_509.py \
  --capture /ABSOLUTE/PATH/TO/hoslmap_20261127_075438.bin \
  --summary-out /home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/test_local_509_v2_sanitized_summary.json
```

### Optional Local Detail Output (Strictly Private)

- Add `--local-detail-out /PRIVATE/LOCAL/PATH/test_local_509_v2_local_detail.json` only if you want to retain local 230-frame differential details outside the repo. Never commit or upload that file. By default, per-frame JSON lives only in an auto-deleted `TemporaryDirectory`.

### Exit Codes

- `0` -> `PASS`
- `1` -> `FAIL`
- `2` -> `NOT_RUN` (`--capture` omitted, empty, or absent)

---

## 2. What Changed in `v2` (`Stage L02B-H-FIX`)

1. **Exact MAP Checksum Selection:** Selects `first_map_checksum` and `last_map_checksum` strictly from validated `MAP` frames in stream order (frame `#1` -> `9293083`, frame `#228` -> `9343415`), matching the authoritative `E-002` oracle and `RESEARCH_DOSSIER.md` provenance rather than selecting trailing `TRAJECTORY` frame `#230`.
2. **Explicit Sanitized Summary Fields:** Reports:
   - `first_map_checksum_verified`
   - `last_map_checksum_verified`
   - `all_frame_checksums_valid`
   - `differential_match_all_frames`
   - `differential_frames_compared`
   - `differential_per_frame_mismatches`
3. **Zero-MAP Guard in Both Kotlin and Python:** Rejects 0-`MAP` streams in both `OwnerDifferentialDriver.kt` and `run_test_local_509.py`.
4. **Zero Weakening:** All original `E-002` oracles (`f31a89d74346ec7f9d5e74970d454cd69c3a66759dff907d6150cfaeeb41358a`, `4,602,152` bytes, `230` frames, `77/77/76`, `28` `278x213`, `49` `278x214`, `73` unique rasters, `68b8ed...` / `cdd52f...`, `9293083` / `9343415`), 7 chunking strategies, pre-parse SHA-256 gate, and pinned Kotlin `f36eece` production sources remain unchanged.

---

## 3. Pre-Run Integrity Verification & SHA-256 Inventory

Verify all v2 scripts and synthetic validation artifacts before running:

```bash
sha256sum -c /home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/test_local_509_v2_SHA256SUMS.txt
```

Manifest: [test_local_509_v2_SHA256SUMS.txt](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/test_local_509_v2_SHA256SUMS.txt)

| Artifact | SHA-256 |
|---|---|
| [run_test_local_509.py](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/test_local_509_runner_v2/run_test_local_509.py) | `fbe13108d35b6ee727ae2fc8fb7161806633b67189fccf5d27e8a68e51ee5133` |
| [OwnerDifferentialDriver.kt](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/test_local_509_runner_v2/OwnerDifferentialDriver.kt) | `4c59720fbd5b9ec11e2d76cfb43d8ee7c63abb51adb66c63d0aba93c4d071aa6` |
| [verify_capture.py](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/test_local_509_runner_v2/verify_capture.py) | `3d824265c2a07b5eb42c8941234fedd9f3ad6f343c6d58d0d9a2e3dc7ab09e3a` |
| [test_oracle_regression.py](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/test_local_509_runner_v2/test_oracle_regression.py) | `b8238a9a2c26cc856b2e37ac1145ac564d47807e6cac28342f3ffe3d6f890aa7` |
| [synthetic_validation_evidence_v2.json](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/synthetic_validation_evidence_v2.json) | `255bbdde21e2df00d156d9c2f2eb82f263b751932866993db5327f883af7b3f9` |
| [regression_red_evidence_v1.txt](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/regression_red_evidence_v1.txt) | `1cf9be4fcdc82074c13f7b19d197d0f00894f5f9ab89fb99b18d5989d6938f7e` |
| [regression_green_evidence_v2.txt](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/regression_green_evidence_v2.txt) | `d4dc4092724e9d90d1edc7e24100fef5b7913506d8c13f0bf98f53cd527c59be` |

---

## 4. Synthetic & Regression Validation Summary

- `test_oracle_regression.py`: **5/5 PASS** (`stream ending in MAP`, `MAP followed by AUX and TRAJECTORY`, `multiple MAP frames`, `multiple MAP frames sharing additive checksum`, `0-MAP rejection`).
- `run_test_local_509.py --synthetic`: **`PASS`** (`test_local_509_status = "NOT_RUN"`), confirming `valid_mixed.bin` (8 chunking strategies, `0` mismatches), 6 negative fixtures, 230-frame synthetic scale vector (7 chunking strategies, `0` mismatches), and all gate negative controls.

Full root-cause and provenance audit: [TEST_LOCAL_509_ORACLE_CORRECTION_REPORT.md](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/TEST_LOCAL_509_ORACLE_CORRECTION_REPORT.md).

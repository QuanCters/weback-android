# `TEST-LOCAL-509` Owner Verification Execution Guide (`Stage L02B-H`)

- **Stage:** `L02B-H` (`TEST-LOCAL-509` Owner Verification Preparation)
- **Repository:** `/home/quan/workspace/project/weback-android`
- **Canonical `origin/main` Commit:** `f36eece7a19a4d3d1017fd88c29756f534d1e74a`
- **Canonical Tree:** `70af6aba3fb34a9b24626b7b1a91acab05976f2c`
- **Effective Specification:** `LOC-001` rev `1.2.0` (`specs/changes/LOC-001/*` at `f36eece`) + PR `#18` (`075e4054338d78d702075210278adf4f08574cb4`)
- **Authoritative Handoff Verified:** [L02B_G6_MERGE_AND_L03A_HANDOFF.md](file:///home/quan/.gemini/antigravity-cli/brain/f35167ea-a184-40ba-9ecf-5f1e926e1713/L02B_G6_MERGE_AND_L03A_HANDOFF.md) (SHA-256 `8f556359e86066702f14dcc168667c5c7cf8f0dd39c43b52c8e73860be74572e`)
- **Preparation Status:** `READY_FOR_OWNER_TEST_LOCAL_509_EXECUTION`
- **`TEST-LOCAL-509` Execution Status:** `NOT_RUN` *(until executed locally by the human owner against the private `E-002` capture)*

---

## 1. Exact Command for the Human Owner to Execute

Supply the explicit path to your local private capture `hoslmap_20261127_075438.bin` (`E-002`) via `--capture`:

```bash
python3 /home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/test_local_509_runner/run_test_local_509.py \
  --capture /ABSOLUTE/PATH/TO/hoslmap_20261127_075438.bin
```

### Optional Output Flags (Owner Local Use Only)

- `--summary-out /path/to/test_local_509_sanitized_summary.json` — writes the minimal sanitized summary JSON (`status`, counts, dimensions, padding, unique raster count, boolean oracle checks, chunking strategy pass status, and `differential_per_frame_mismatches`). Contains **zero** private file paths, raw bytes, pixels, metadata, or per-frame tables.
- `--local-detail-out /private/path/to/test_local_509_local_detail.json` — **OPTIONAL, STRICTLY LOCAL**. Saves the 230-frame differential comparison details locally for owner inspection. **Never** commit this file to Git, CI, or shared agent logs. When omitted, detailed per-frame JSON lives only in an ephemeral `TemporaryDirectory` that is deleted automatically on exit.

### Exit Codes & Result Classification

| Exit Code | `status` Field | Meaning |
|:---:|---|---|
| `0` | `PASS` | Canonical identity verified, capture SHA-256 verified before parsing, `verify_capture.py --private-capture` passed, all 7 chunking strategies passed on exact merged Kotlin `HoslamStreamFramer` + `HoslamFrameDecoder`, 0 differential mismatches across all 230 frames, and all `E-002` contract oracle invariants matched. |
| `1` | `FAIL` | Verification failed (e.g., canonical git/source mismatch, pre-parse capture SHA-256 mismatch, Python or Kotlin codec failure, chunking divergence, differential mismatch, or oracle mismatch). |
| `2` | `NOT_RUN` | Private capture path was omitted, empty, or does not exist at the supplied path. The runner never scans disks to locate private captures. |

---

## 2. Canonical Identity & Handoff Reconciliation

1. **Canonical Git Identity:** Verified `refs/remotes/origin/main` at `f36eece7a19a4d3d1017fd88c29756f534d1e74a` with tree `70af6aba3fb34a9b24626b7b1a91acab05976f2c` inside `/home/quan/workspace/project/weback-android`. Because the working tree currently sits on `fct-004c-candidate` (`51bdd70d`) with untracked `docs/rapido_spec_pack/`, the runner leaves the repository working tree completely untouched and extracts all 11 production Kotlin files directly from commit `f36eece7a19a4d3d1017fd88c29756f534d1e74a` via `git show`, asserting exact Git blob OIDs and SHA-256 digests before compiling.
2. **Handoff §6.2 Procedure Gap Resolved:** [L02B_G6_MERGE_AND_L03A_HANDOFF.md](file:///home/quan/.gemini/antigravity-cli/brain/f35167ea-a184-40ba-9ecf-5f1e926e1713/L02B_G6_MERGE_AND_L03A_HANDOFF.md) §6.2 referenced `verification/tools/verify_capture.py` and `./gradlew testDebugUnitTest --tests "com.weback.robot.protocol.local.codec.owner.*"`, neither of which exists in canonical `f36eece`. Instead, `verify_capture.py` exists outside git tracking in `docs/rapido_spec_pack/tools/verify_capture.py` (`3d824265c2a07b5eb42c8941234fedd9f3ad6f343c6d58d0d9a2e3dc7ab09e3a`). This external runner bundles an exact SHA-verified verbatim copy of `verify_capture.py` alongside [OwnerDifferentialDriver.kt](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/test_local_509_runner/OwnerDifferentialDriver.kt) and compiles the exact merged production Kotlin `HoslamStreamFramer` and `HoslamFrameDecoder` offline via pinned Kotlin `2.1.21` (`K2JVMCompiler`, `-jvm-target 17`).

### Pinned Merged Production Kotlin Sources Extracted from `f36eece`

| Source Path (`f36eece`) | Git Blob OID | Content SHA-256 |
|---|---|---|
| `app/src/main/java/com/weback/robot/domain/map/HoslamFrame.kt` | `47150d15ee96658abec155e12f5f07233673675d` | `a018d0d364dbe67a00d79e9c1fc663f0c938ac9ffa9d8059e2ce37ef4e7d536b` |
| `app/src/main/java/com/weback/robot/domain/map/HoslamFrameKind.kt` | `d061899839571df443040483a98376d2b79b0c05` | `c58f8b7c0df85f7b3e0068848104c03b999a7f7dbf06049df7d29ccbe5500a75` |
| `app/src/main/java/com/weback/robot/domain/map/LocalCodecError.kt` | `181345b6e7f05d8cefe494efba26dbe8c0399464` | `29bdf1469468d7dcf05b431d25a01aa4fd98bdf4e583446164fe96a6426538b3` |
| `app/src/main/java/com/weback/robot/domain/map/RasterSnapshot.kt` | `e7621ddcb54b9e66af1db36f5760e917e004ef77` | `fd654905f07230ba673bc1b036bd3882687bf1676c5b3b654114770105f2e0b9` |
| `app/src/main/java/com/weback/robot/domain/map/RawHoslamFrame.kt` | `d9bcac8b9378db51056fe0241e664de6f41616dd` | `ea2e98da5661f0659fc4d4db80740bc9ad6299868feb08f06d334b2bb2a0b6ac` |
| `app/src/main/java/com/weback/robot/protocol/local/codec/HoslamByteUtils.kt` | `ee0805552ede6597396d1c7d89024e8eb7ff1641` | `9700a3dd1d0dbdf30b6802f4b6c78ed32a3af6924e5f86dba6c6df24cbc27180` |
| `app/src/main/java/com/weback/robot/protocol/local/codec/HoslamDecodeResult.kt` | `08fb8abe06851d50eaae3624a8e24d7849cb8429` | `2be24aa14b22fccbd252a6ba7b3dc8fd1db44b16a13da148acfb50c8324ed2ef` |
| `app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFeedResult.kt` | `208cff73f588707ae070eb53a28e88c19288e1cb` | `20145fafc31672d78a76451c6e51682a1f3217b6c0ae895e45b4e1057b8b1037` |
| `app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFinishResult.kt` | `98c335f2aa0a27d57b538b5ed2a688737c9a3abf` | `aae01c5866a80a8827d44fc5aaa23c775bf5575045fdf34f3308d11b9dcdb21b` |
| `app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFrameDecoder.kt` | `a70e85d587bbe2e6843c441af317214fc06c872f` | `2f1734d6c1fcf49815c84ce1f975ba5574457092b212c9b6e721b0b55f2a8303` |
| `app/src/main/java/com/weback/robot/protocol/local/codec/HoslamStreamFramer.kt` | `8748fcad6a8d230d43d1477a1c2eef12c76a288c` | `9addde184ae3942b679c9ba2c4784fe24a9fe9fb1ac666e9f77c542f839405d6` |

*(Wait: note `HoslamFinishResult.kt` OID is `98c335f2aa0a27d57b538b5ed2a688737c9a3abf` — removing the note parenthetical cleanly below!)*

---

## 3. Authoritative Capture Oracle (`E-002` / `TEST-LOCAL-509`)

Cross-verified directly against `specs/changes/LOC-001/validation.md`, `specs/changes/LOC-001/requirements.md` (`AC-503.2`), `specs/changes/LOC-001/hoslam-evidence-and-unknowns.md` (`E-002`), and `docs/rapido_spec_pack/HOSLAM_PROTOCOL_SPEC.md`:

| Oracle Property | Expected Value | Spec Source |
|---|---|---|
| Capture SHA-256 (checked **before** parsing) | `f31a89d74346ec7f9d5e74970d454cd69c3a66759dff907d6150cfaeeb41358a` | `hoslam-evidence-and-unknowns.md`, `verify_capture.py` |
| Total Bytes Consumed | `4,602,152` | `validation.md`, `hoslam-evidence-and-unknowns.md` |
| Total Frames Delivered | `230` | `requirements.md` (`AC-503.2`), `hoslam-evidence-and-unknowns.md` |
| Frame Counts by Kind | `MAP: 77`, `AUX: 77`, `TRAJECTORY: 76` | `validation.md`, `hoslam-evidence-and-unknowns.md` |
| Map Dimensions & Padding | `28` x `278x213` (pad `2`, `59,256` B) and `49` x `278x214` (pad `0`, `59,532` B) | `validation.md`, `HOSLAM_PROTOCOL_SPEC.md` |
| Unique Raster SHA-256 Count | `73` | `validation.md`, `hoslam-evidence-and-unknowns.md` |
| First Map Raster SHA-256 | `68b8eded37f3c157e8741579c19e4e2fde3e7000c732a4ebcc096ae8d12e3037` | `validation.md` (`68b8ed...`), `HOSLAM_PROTOCOL_SPEC.md` |
| Final Map Raster SHA-256 | `cdd52f8227a4143cae9278ceb9dde3458b4ace979b777f9d1869c07e51148acb` | `validation.md` (`cdd52f...`), `HOSLAM_PROTOCOL_SPEC.md` |
| First / Last Frame Checksum | `9,293,083` / `9,343,415` | `hoslam-evidence-and-unknowns.md` |

---

## 4. What the Runner Verifies

1. **Canonical Identity & Source Integrity:** Verifies `origin/main == f36eece...`, tree `== 70af6aba...`, `specs/changes/LOC-001/{validation.md,traceability.json}`, pinned `verify_capture.py` SHA-256, pinned Kotlin `2.1.21` compiler JAR SHA-256s, and all 11 production Kotlin file blob OIDs + SHA-256s before compiling.
2. **Pre-Parse SHA-256 Gate:** Streams `--capture` and checks `sha256 == f31a89d74346ec7f9d5e74970d454cd69c3a66759dff907d6150cfaeeb41358a` **before** any parsing occurs.
3. **Independent Python Reference Oracle:** Executes unmodified `verify_capture.py --private-capture --json` and an independent Python frame-by-frame walk across all 230 frames.
4. **Deterministic Chunking Strategies on Production Kotlin Codec:** Feeds the stream through merged `HoslamStreamFramer` and `HoslamFrameDecoder` across 7 deterministic chunking strategies (`single_coalesced`, `fixed_1_byte` with empty slices, `fixed_7_byte`, `fixed_12_byte`, `reusable_mutated_17_byte` overwriting caller buffer to `0x5A` post-`feed()`, `seeded_prng_1337_small` with `0xEE` slice padding, and `seeded_prng_509_mixed`), reusing `framer.reset()` and verifying `HoslamFinishResult.EndOfStream` idempotency.
5. **Full Per-Frame Differential Comparison:** Compares `frame_index`, `frame_start_offset`, `kind`, `total_length`, `checksum`, `raw_frame_sha256`, `width`, `height`, `pixel_count`, `padding_bytes`, `raster_sha256`, `opaque_metadata_sha256`, `aux_opaque_payload_bytes`, `traj_opaque_slot_count`, and `traj_opaque_payload_bytes` across all 230 frames.

---

## 5. SHA-256 Inventory of Prepared Verification Scripts & Evidence

Verification manifest: [test_local_509_SHA256SUMS.txt](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/test_local_509_SHA256SUMS.txt)

| Artifact | Path | SHA-256 |
|---|---|---|
| [run_test_local_509.py](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/test_local_509_runner/run_test_local_509.py) | `.../scratch/test_local_509_runner/run_test_local_509.py` | `509ec2ab614d02f9348ae61a924352ce9473b87bff294e6ed774147b8cdb7110` |
| [OwnerDifferentialDriver.kt](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/test_local_509_runner/OwnerDifferentialDriver.kt) | `.../scratch/test_local_509_runner/OwnerDifferentialDriver.kt` | `ec5a4e706b9b04ec460323785ee262773c696cbba0f245b089f8035ac7a0f761` |
| [verify_capture.py](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/test_local_509_runner/verify_capture.py) | `.../scratch/test_local_509_runner/verify_capture.py` | `3d824265c2a07b5eb42c8941234fedd9f3ad6f343c6d58d0d9a2e3dc7ab09e3a` |
| [synthetic_validation_evidence.json](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/synthetic_validation_evidence.json) | `.../scratch/synthetic_validation_evidence.json` | `b7970a43d4985897acf2233b6e76cd584512bdf6e4c79dbaadeb1a7e39ab4c98` |

You can re-verify script integrity prior to execution via:

```bash
sha256sum -c /home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/test_local_509_SHA256SUMS.txt
```

---

## 6. Synthetic Validation Evidence (Executed Prior to Handoff)

Command executed:

```bash
python3 /home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/test_local_509_runner/run_test_local_509.py \
  --synthetic \
  --summary-out /home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/synthetic_validation_evidence.json
```

Observed results (`status = "PASS"`, `test_local_509_status = "NOT_RUN"`, exit `0`):

1. **Canonical Official `valid_mixed.bin` (`220` bytes, `6` frames: `4` MAP, `1` AUX, `1` TRAJECTORY, pads `0..3`):**
   - `verify_capture.py` PASS + independent Python walk + Kotlin differential match: `0` mismatches across all `6` frames (`manifest.json` dimensions, checksums, and raster SHA-256 digests verified).
   - All `8` chunking strategies passed (`single_coalesced`, `fixed_1_byte`, `fixed_7_byte`, `fixed_12_byte`, `reusable_mutated_17_byte`, `seeded_prng_1337_small`, `seeded_prng_509_mixed`, plus exhaustive `all_two_split_points` across all `219` byte boundaries).
2. **All `6` Negative Synthetic Fixtures (`bad_checksum.bin`, `bad_padding.bin`, `truncated.bin`, `oversized_header.bin`, `unknown_magic.bin`, `zero_width.bin`):**
   - `verify_capture.py` rejected all `6` (`exit 1`); Kotlin emitted exact expected typed `LocalCodecError` values (`InvalidChecksum`, `InvalidPadding`, `TruncatedFrame`, `FrameTooLarge`, `InvalidMagic`, `InvalidDimensions`) and offsets.
3. **Synthetic 230-Frame Full-Scale Stress Vector (`4,623,424` bytes, `77` MAP = `28` x `278x213` pad `2` + `49` x `278x214` pad `0`, `73` unique synthetic rasters, `77` AUX, `76` TRAJECTORY):**
   - `0` differential mismatches across all `230` frames.
   - All `7` chunking strategies passed cleanly (including `4,623,426` `fixed_1_byte` feed calls in `237 ms`).
4. **Gate Negative Controls:**
   - Omitted `--capture`: returned `NOT_RUN`, exit `2`.
   - Non-existent `--capture` path: returned `NOT_RUN`, exit `2`.
   - Mismatched SHA-256 (`valid_mixed.bin` passed as `--capture`): aborted **before** parsing (`capture_sha256_precheck = "FAIL"`, `python_reference_verdict = "NOT_RUN"`, `kotlin_codec_verdict = "NOT_RUN"`, `status = "FAIL"`, exit `1`).

---

## 7. Privacy & Repository Integrity Notice

- Zero private captures (`BIN`/`PCAP`) were opened, read, hashed, copied, or searched during preparation.
- Zero files were modified or created inside `/home/quan/workspace/project/weback-android`.
- No PRs were created and no `L03A` code was written.
- `TEST-LOCAL-509` remains **`NOT_RUN`** until the human owner executes the command in Section 1 locally.

# Stage L02A-G6 Controlled Merge & Task 3 (`L02B`) Handoff

- **Final Verdict:** **`L02A_MERGED_AWAITING_L02B_G3`**
- **Repository:** `QuanCters/weback-android`
- **Pull Request:** [`https://github.com/QuanCters/weback-android/pull/17`](https://github.com/QuanCters/weback-android/pull/17) (`MERGED` at `2026-11-27T12:05:28Z`)
- **Feature Branch (Preserved):** `feature/loc-001-l02a-hoslam-framer` (`da5287f334b0a72c36d6289135c552f08a393d20`)
- **Feature Worktree (Preserved):** `/home/quan/workspace/project/weback-android/.worktrees/loc-001-l02a`
- **Accepted Base SHA (Sole Parent):** `ddd4846ba99a6c7162f81c39a383098095030eea`
- **Accepted Candidate SHA:** `da5287f334b0a72c36d6289135c552f08a393d20`
- **New Canonical `origin/main` SHA:** **`563732f2b0ae4b60f304d3d275918d144e48e429`**
- **Verified Tree SHA (Candidate & Merged `main`):** `fb075ad83247c7755bbc43e591c2e0258c7aa25a`
- **Active Policy SHA-256 (`policies/checks.json`):** `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4`
- **Baseline Policy SHA-256 (`policies/checks.baseline.json`):** `e688b6fef22290281facf91d26f42ae53ff527ca7f6b599a750d24d66873985e`
- **Post-Merge `main` CI Run:** [`45995740752`](https://github.com/QuanCters/weback-android/actions/runs/45995740752) (`Verification Harness CI` / `Candidate Verification Lane`, Job `140494559060`, `COMPLETED` / `SUCCESS`)

---

## 1. Recorded Human Authorization & Independent Review Acceptance

- **Human G6 Authorization:** Provided explicitly by the authorized human Lead Maintainer, approving Gate `G6` strictly for merging `LOC-001` Task 2 / `L02A` (`PR #17`, head `da5287f334b0a72c36d6289135c552f08a393d20`, tree `fb075ad83247c7755bbc43e591c2e0258c7aa25a`, base `ddd4846ba99a6c7162f81c39a383098095030eea`).
- **Explicit Non-Authorizations:** This G6 approval does **not** authorize `L02B` implementation, `T4` policy transition, live robot interaction, or firmware changes.
- **Accepted G5 Review Verdict:** `READY_FOR_L02A_G6_MERGE_APPROVAL` from `/home/quan/.gemini/antigravity-cli/brain/d3e49bc1-bc3b-4111-a374-750eafb83977/`:
  - [L02A_G5_INDEPENDENT_CODE_REVIEW.md](file:///home/quan/.gemini/antigravity-cli/brain/d3e49bc1-bc3b-4111-a374-750eafb83977/L02A_G5_INDEPENDENT_CODE_REVIEW.md)
  - [L02A_G5_FINDINGS_REGISTER.json](file:///home/quan/.gemini/antigravity-cli/brain/d3e49bc1-bc3b-4111-a374-750eafb83977/L02A_G5_FINDINGS_REGISTER.json)
  - [L02A_G5_EXECUTABLE_CHALLENGE_EVIDENCE.md](file:///home/quan/.gemini/antigravity-cli/brain/d3e49bc1-bc3b-4111-a374-750eafb83977/L02A_G5_EXECUTABLE_CHALLENGE_EVIDENCE.md)
- **Accepted Candidate Evidence Baseline:** `0` confirmed P0–P3 defects, `14/14` independent challenge tests passed, `6/6` targeted single-fault L02A mutation probes killed, `11/11` required candidate checks passed, `195/195` harness selftests passed, `191/191` debug unit tests passed, `191/191` pilot unit tests passed, both offline and pilot APK validations passed, local (`l02a-candidate-1`) and PR CI (`45990064180` / `ci-45990064180-1`) authoritative evidence audits passed. All 3 non-blocking advisories were accepted without modifying the candidate.

---

## 2. Final Merge Preflight (`12/12` Verified) & Controlled Squash Merge

1. **Human G6 authorization:** Present and scoped strictly to `LOC-001` Task 2 / `L02A`.
2. **PR `#17` pre-merge state:** `OPEN`, `merged: false`, `isDraft: true` prior to ready transition, `mergeable: MERGEABLE`, `mergeStateStatus: CLEAN`.
3. **Remote PR head identity:** `refs/pull/17/head` and `refs/heads/feature/loc-001-l02a-hoslam-framer` == `da5287f334b0a72c36d6289135c552f08a393d20`.
4. **Canonical base identity:** `origin/main` == `ddd4846ba99a6c7162f81c39a383098095030eea` (sole parent of `da5287f334b0a72c36d6289135c552f08a393d20`).
5. **Candidate tree equality:** `da5287f334b0a72c36d6289135c552f08a393d20^{tree}` == `fb075ad83247c7755bbc43e591c2e0258c7aa25a`; worktree `.worktrees/loc-001-l02a` clean.
6. **Task 2 diff compliance:** `git diff --name-status ddd4846..da5287f` contained strictly `23` files (`7` production Kotlin files under `domain/map/` & `protocol/local/codec/`, `7` test Kotlin files under `test/.../protocol/local/codec/`, `8` synthetic fixtures under `test/resources/hoslam/`, and `1` `specs/changes/LOC-001/traceability.json`).
7. **Protected assets & normative specs:** Zero changes across `policies/`, `verification/`, `.github/`, `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `specs/constitution.md`, `specs/tech-stack.md`, `specs/roadmap.md`, `specs/changes/LOC-001/*.md`, `SecretRedactor*`, and all `157` pre-existing tests.
8. **Traceability scope:** `specs/changes/LOC-001/traceability.json` modified strictly on `AC-502.1` and `AC-502.2` (`status` -> `VERIFIED`, `evidence_ref`).
9. **Synthetic fixture SHA-256 verification (`8/8` exact matches against `manifest.json` & `docs/rapido_spec_pack/fixtures/`):**
   - `valid_mixed.bin`: `631aa7fabc331da5b9245a193a4f00c0a242096e487db96dfca2707835a46fe5`
   - `bad_checksum.bin`: `47c0c4c613ddf1ac444c8fee89234fcec7d6236efd95c64c60cd7e3a791f5c82`
   - `bad_padding.bin`: `197a8fb2ccc787dfa6ae9018cb060ab399ecab8c277c4bc507384dd8eb6d74d7`
   - `truncated.bin`: `73bfe975102a62cac5e14fb2012e0176d36de4d08560bf3923760faa8e701743`
   - `oversized_header.bin`: `9a27de4e74dca8188e505429a0abaf0e67bf8e46a5c8f91ce6de88ea3c4b9890`
   - `unknown_magic.bin`: `afa798ad53b0e767064ac78da97455039e5f98db0c2777eb518c7bb4e95e6431`
   - `zero_width.bin`: `40996e4c94c3a2d4f25cbdb24bc0f3b677b8bd5cee666329d602b5e749dc842c`
   - `manifest.json`: `a7adc22e4a639f9e6a3f5e2b0c4e97b2e39821fd47e9ae86ab7e5f73ec5bec93`
10. **Required CI currency:** Run `45990064180` (`Candidate Verification Lane`, Job `140475325145`) succeeded for `da5287f334b0a72c36d6289135c552f08a393d20` on base `ddd4846ba99a6c7162f81c39a383098095030eea`.
11. **Existing candidate evidence audit:** Local `evidence.py --require-candidate` passed on both `l02a-candidate-1/report.json` and CI artifact `ci-45990064180-1/report.json`.
12. **Branch protection & ready transition:** Marked PR `#17` ready (`gh pr ready 17` -> `isDraft: false`, `mergeStateStatus: CLEAN`, `mergeable: MERGEABLE`), reconfirmed ruleset `27999176` (`Candidate Verification Lane` required, `squash` allowed) and CI, and executed:
    ```bash
    gh pr merge 17 \
      --squash \
      --match-head-commit da5287f334b0a72c36d6289135c552f08a393d20
    ```
    without `--admin`, `--auto`, `--delete-branch`, `--rebase`, or `--merge`.

---

## 3. Post-Merge Verification & Authoritative `main` CI

### 3.1 Provenance, Tree Equality, Protected Assets & Untouched State
- **PR `#17` State:** `MERGED` (`mergedAt: 2026-11-27T12:05:28Z`, `mergeCommit.oid: 563732f2b0ae4b60f304d3d275918d144e48e429`).
- **Squash-Merge Provenance:**
  - `origin/main` SHA: `563732f2b0ae4b60f304d3d275918d144e48e429`
  - Sole Parent (`origin/main^@`): `ddd4846ba99a6c7162f81c39a383098095030eea` (exact accepted base)
  - Tree (`origin/main^{tree}`): `fb075ad83247c7755bbc43e591c2e0258c7aa25a` (`git diff origin/main da5287f334b0a72c36d6289135c552f08a393d20` empty)
  - Diff (`ddd4846..563732f`): Strictly the exact `23` accepted files.
- **Protected Asset & Policy Integrity on `origin/main` (`563732f`):**
  - Zero diff on `policies/`, `verification/`, `.github/`, `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `specs/constitution.md`, `specs/tech-stack.md`, `specs/roadmap.md`, and `specs/changes/LOC-001/*.md`.
  - `origin/main:policies/checks.json` SHA-256 = `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4` (matches GitHub `vars.APPROVED_POLICY_SHA256`).
  - `origin/main:policies/checks.baseline.json` SHA-256 = `e688b6fef22290281facf91d26f42ae53ff527ca7f6b599a750d24d66873985e`.
- **Untouched Workspaces & Branches:**
  - Root checkout (`/home/quan/workspace/project/weback-android`): untouched on `fct-004c-candidate` (`51bdd70d0314a1bdf3a13a670ec5d418fc74879b`, only untracked `docs/rapido_spec_pack/`).
  - Deferred performance branches: `perf/opt-a-ci-diagnostic-cache` (`00a258d89441fa04faca693bb4557e17597920b3`) and `perf/opt-b-gradle-harness-tests` (`c1d08046c15e8bade5e707a0980b5e000d42a799`) untouched locally and on `origin`.
  - Preserved `L02A` branch (`origin/feature/loc-001-l02a-hoslam-framer` / `.worktrees/loc-001-l02a` at `da5287f334b0a72c36d6289135c552f08a393d20`, clean) and `L01F2` worktree (`.worktrees/rapido-local-spec` at `cece1e687565f45c7343177a83b7f32c0dda6e1a`, clean).

### 3.2 Post-Merge `main` CI & Evidence Audit (`PASS`)
- **Workflow Run:** [`45995740752`](https://github.com/QuanCters/weback-android/actions/runs/45995740752) (`event: push`, `headBranch: main`, `headSha: 563732f2b0ae4b60f304d3d275918d144e48e429`, Job `140494559060`, duration `10m51s`, `conclusion: success`).
- **Evidence Report (`ci-45995740752-1/report.json`):** `verdict: PASS`, `policy_modified_from_base: false`, `11/11` required checks `PASS`:
  - `spec-hygiene`: `PASS` (`0.121s`)
  - `harness-selftests`: `PASS` (`195/195`, `0` fail/err/skip)
  - `gradle-wrapper-validation`: `PASS`
  - `android-lint`: `PASS`
  - `android-unit-tests`: `PASS` (`191/191`, `0` fail/err/skip)
  - `android-build`: `PASS`
  - `apk-validation`: `PASS`
  - `pilot-android-lint`: `PASS`
  - `pilot-android-unit-tests`: `PASS` (`191/191`, `0` fail/err/skip)
  - `pilot-android-build`: `PASS`
  - `pilot-apk-validation`: `PASS`
- **Authoritative Evidence Audit:** Passed remotely in CI (`Authoritative Evidence Audit (Approved Policy Enforcement)`) and re-verified locally via `verification/checks/evidence.py --require-candidate --event-name push --expected-sha 563732f2b0ae4b60f304d3d275918d144e48e429 --expected-base-sha ddd4846ba99a6c7162f81c39a383098095030eea --expected-tree-sha fb075ad83247c7755bbc43e591c2e0258c7aa25a --parent-shas ddd4846ba99a6c7162f81c39a383098095030eea` (`Evidence Audit PASSED`). Diagnostic report `ci-45995740752-1-diagnostic/report.json` also passed `evidence.py`.

---

## 4. Preserved Independent Evidence & Advisory Disposition

All independent G5 challenge sources, mutation probe definitions, execution logs, candidate/CI evidence artifacts, and advisory records are preserved outside the repository under:
`/home/quan/.gemini/antigravity-cli/brain/28cee236-64b5-4f9d-8e21-c3637ac7df39/preserved_evidence/` (`72` files indexed in [sha256_manifest.txt](file:///home/quan/.gemini/antigravity-cli/brain/28cee236-64b5-4f9d-8e21-c3637ac7df39/preserved_evidence/sha256_manifest.txt)):

- **Challenge Suite & Results:** [HoslamG5ChallengeTest.kt](file:///home/quan/.gemini/antigravity-cli/brain/28cee236-64b5-4f9d-8e21-c3637ac7df39/preserved_evidence/challenge_tests/HoslamG5ChallengeTest.kt) (`14/14` pass), JUnit XML, and Gradle execution log.
- **Mutation Probe Definitions & Logs:** [l02a_g5_mutation_probes.json](file:///home/quan/.gemini/antigravity-cli/brain/28cee236-64b5-4f9d-8e21-c3637ac7df39/preserved_evidence/mutation_probes/l02a_g5_mutation_probes.json), [run_l02a_mutation_probes.py](file:///home/quan/.gemini/antigravity-cli/brain/28cee236-64b5-4f9d-8e21-c3637ac7df39/preserved_evidence/mutation_probes/run_l02a_mutation_probes.py), and raw step logs (`6/6` compilable L02A single-fault probes killed).
- **Evidence Reports:** Local candidate (`l02a-candidate-1`), PR CI (`ci-45990064180-1`), post-merge `main` CI (`ci-45995740752-1`), and G5 review artifacts.
- **Recorded Non-Blocking Advisories ([L02A_ADVISORIES_REGISTER.json](file:///home/quan/.gemini/antigravity-cli/brain/28cee236-64b5-4f9d-8e21-c3637ac7df39/preserved_evidence/advisories/L02A_ADVISORIES_REGISTER.json)):**
  - `ADV-L02A-01`: Profile transient `ByteArray` allocation (`HoslamStreamFramer.kt:199` / `RawHoslamFrame.kt:36`) before optimizing internal ownership (deferred to `L04B`/`L05` profiling).
  - `ADV-L02A-02`: Require a new `HoslamStreamFramer` instance or explicit `reset()` at session boundaries (`HoslamStreamFramer.kt:102`, mandatory for `L03A` and `L04B` callers).
  - `ADV-L02A-03`: Strengthen selected test assertions (`HoslamPropertyStressTest.kt:74,200`, `RawHoslamFrameContractTest.kt:110`) when permitted in future maintenance or `L02B`.

### Explicit `NOT_RUN` Scope
- `TEST-LOCAL-509` (private capture `E-002` `hoslmap_20261127_075438.bin`): **`NOT_RUN`** (absent from repository).
- `TEST-LOCAL-511` (full 11-mutant isolated workspace contract): **`NOT_RUN`** (deferred to `L02B`; the 6 targeted L02A G5 mutation probes do **not** satisfy `TEST-LOCAL-511`).
- `TEST-LOCAL-523` (physical HIL `HIL-01`..`HIL-06`): **`NOT_RUN`** (prohibited before `L05`/`L06` + explicit human authorization).

---

## 5. Task 3 / `L02B` Execution Handoff Contract

*(Derived directly from merged `LOC-001` rev `1.2.0` at `origin/main` `563732f2b0ae4b60f304d3d275918d144e48e429`.)*

### 5.1 Canonical Anchor & G3 Authorization Prerequisites
- **Canonical `origin/main` Anchor:** `563732f2b0ae4b60f304d3d275918d144e48e429`
- **Branching Rule (When Authorized):** Do **not** create the `L02B` branch or write `L02B` production/test code yet. Once `G3` is approved, branch a fresh isolated worktree from exact `origin/main` `563732f2b0ae4b60f304d3d275918d144e48e429` (never from `51bdd70` or perf branches).
- **Mandatory G3 Prerequisites (`POL-GATE-01` §3.1, `tasks.md` Task 3):**
  1. `Task 2` (`L02A`) merged on `main` (`DONE`: `563732f2b0ae4b60f304d3d275918d144e48e429`, CI `45995740752` `PASS`).
  2. Explicit Lead Maintainer + Verification Agent `G3` authorization for `Task 3` / `L02B` (`T3`).
  3. Bounded allowed paths, `REQ-LOCAL-503`..`504` (`AC-503.1`..`504.2`), and independent test oracles (`TEST-LOCAL-506`..`511`) confirmed prior to authoring.

### 5.2 Boundary: L02A Envelope (Done) vs. L02B Layout & Decoding (Owned by L02B)

| Layer | Implemented in `L02A` (`main` `563732f2`) | Owned by `L02B` (`Task 3`) |
|---|---|---|
| **Input / Entry** | Byte chunks -> `HoslamStreamFramer.feed()`/`finish()` -> `RawHoslamFrame` | Validated `RawHoslamFrame` -> `HoslamFrameDecoder.decode(frame)` |
| **Header & Framing** | 8-byte magic (`hoslmap\0`, `hoslcac\0`, `hosltraj`), u32 LE `16L <= L <= 2_097_152L` before allocation, `<= 2 MiB` active buffer, `TruncatedFrame` / `EndOfStream`, terminal isolation, `reset()` | Does **not** re-frame streams or modify `HoslamStreamFramer` envelope semantics |
| **Integrity Check** | Trailing 4-byte u32 LE modular byte-sum checksum (`InvalidChecksum`) | Assumes envelope checksum already verified on `RawHoslamFrame` |
| **Type-Specific Layout** | **Intentionally omitted:** `bad_padding.bin`, `zero_width.bin`, `16`-B `MAP`, `24`-B `AUX`, `17`-B `TRAJ`, `2000x2000` `MAP` emit `RawHoslamFrame` | Deterministic per-kind validation (`MAP` `<40`, `W`/`H` `1..1024`, `W*H <= 1_048_576`, `L != aligned + 4`, nonzero pad `[end..aligned-1]`; `AUX` `L == 20`; `TRAJ` `L >= 16 && (L - 16) % 8 == 0`) |
| **Payload Extraction** | Raw `copyBytes()` / `copyBodyBytes()` / `frameByteAt()` / `bodyByteAt()` | Raw u8 grayscale raster at offset `36` (`ZERO ZLIB/Inflater/LZ4`), opaque `12..27` (`MAP`), opaque `12..15` (`AUX`), opaque 8-byte slot count (`TRAJ`, zero float/coordinate math) |

### 5.3 Required Domain Models & Decoder Contracts
- **`app/src/main/java/com/weback/robot/domain/map/` (Pure Kotlin; must pass `DomainPurityTest` — zero `android.`, `androidx.`, `kotlinx.`, `okhttp3.` tokens):**
  - `LocalCodecError` layout cases (carrying `frameStartOffset: Long` + scalar codes only, zero raw payload bytes):
    - `UnsupportedLayout(frameStartOffset: Long, kind: HoslamFrameKind, reasonCode: String)` — deterministic codes `"MAP_LENGTH_BELOW_40"`, `"MAP_LENGTH_LAYOUT_MISMATCH"`, `"AUX_LENGTH_NOT_20"`, `"TRAJ_LENGTH_NOT_PAIR_ALIGNED"`.
    - `InvalidDimensions(frameStartOffset: Long, width: Long, height: Long)`.
    - `InvalidPadding(frameStartOffset: Long)`.
  - `RasterSnapshot`:
    - `width: Int`, `height: Int`, defensive `private val pixels: ByteArray = pixels.copyOf()` on construction, `copyPixels(): ByteArray`, `pixelAt(x: Int, y: Int): Int` (`pixels[y * width + x].toInt() and 0xFF`, `0..255`), opaque `16`-byte metadata (`12..27`, defensively copied if exposed), `frameGeneration` / `rasterSha256` metadata per `design.md` §1.3, custom content-based `equals`/`hashCode`, and redacted `toString()` (never emitting pixel bytes).
  - `HoslamFrame` sealed model:
    - `Map` (wrapping `RasterSnapshot` + frame offset/metadata).
    - `Aux` (opaque `4`-byte payload length / count metadata only; no calibration/heading fields).
    - `Trajectory` (opaque `slotCount = (totalLength - 16) / 8` count only; zero float pairs, pose, heading, battery, or path coordinates).
- **`app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFrameDecoder.kt`:**
  - Pure JVM; reuses `HoslamByteUtils.readU32Le`; **zero** `java.util.zip.Inflater`, ZLIB, LZ4, `Float.fromBits`/IEEE-754 float parsing, coordinate transforms, sockets, deadlines, or Android/coroutine imports.
  - Exact `MAP` precedence (`design.md` §2.3): (1) `totalLength < 40` -> `UnsupportedLayout("MAP_LENGTH_BELOW_40")`; (2) `width = readU32Le(..., 28)`, `height = readU32Le(..., 32)` outside `1L..1024L` or `width * height > 1_048_576L` -> `InvalidDimensions`; (3) `end = 36L + width * height`, `aligned = (end + 3L) and 3L.inv()`, `totalLength.toLong() != aligned + 4L` -> `UnsupportedLayout("MAP_LENGTH_LAYOUT_MISMATCH")`; (4) any byte in `[end until aligned] != 0` -> `InvalidPadding`; (5) decode `raw[36 until end]` directly as row-major top-left u8 grayscale (`RGBA = (v, v, v, 255)` presentation mapping only, zero flipping/quantization).
  - Exact `AUX` rule: `totalLength != 20` -> `UnsupportedLayout("AUX_LENGTH_NOT_20")`.
  - Exact `TRAJECTORY` rule: `totalLength < 16 || (totalLength - 16) % 8 != 0` -> `UnsupportedLayout("TRAJ_LENGTH_NOT_PAIR_ALIGNED")` (`N = 0` at `16` bytes is an explicit defensive codec rule, not firmware proof; arbitrary 8-byte bit patterns incl. `0x7FC00000`/`0x7F800000` must succeed without crash).

### 5.4 Requirements, Acceptance Criteria & Required Test IDs
- **Owned Requirements & ACs:** `REQ-LOCAL-503` (`AC-503.1`, `AC-503.2`), `REQ-LOCAL-504` (`AC-504.1`, `AC-504.2`).
- **Required Tests (`app/src/test/java/com/weback/robot/protocol/local/codec/`, shared across `testDebugUnitTest` & `testPilotUnitTest`):**
  - `TEST-LOCAL-506` (`V-P05`, `AC-503.1`): `HoslamMapLayoutValidationTest` — `< 40` (`16..39`), `zero_width.bin`, `H=0`, `W=1025`, `H=1025`, `0x10000000` overflow, `totalLength != aligned + 4` (short and long with valid checksum), `bad_padding.bin` + nonzero padding at indices `1` & `2`, and valid pad lengths `0/1/2/3`.
  - `TEST-LOCAL-507` (`V-P06`, `AC-503.2`): `HoslamRawRasterDecoderTest` — asymmetric rasters (`0x00, 0x7F, 0x80, 0xFF`), `valid_mixed.bin` `4` maps (`2x2`, `3x1`, `2x1`, `1x1`) matching `manifest.json` SHA-256 digests (`89273d2f...`, `ef192b7a...`, `e65aceb8...`, `a8100ae6...`), unsigned `pixelAt in 0..255`, zero `Inflater`/ZLIB calls, opaque metadata `12..27`, `equals`/`hashCode`/redacted `toString()`, and input/output buffer mutation isolation.
  - `TEST-LOCAL-508` (`V-P07`, `AC-504.1`, `AC-504.2`): `HoslamAuxAndTrajectoryTest` — `hoslcac\0` (`== 20`, `16`/`24` -> `UnsupportedLayout`), `hosltraj` (`>= 16`, `(L-16)%8==0`, defensive `16`-B empty frame, misaligned -> `UnsupportedLayout`, arbitrary `0x7FC00000`/`0x7F800000` patterns without crash), plus source scan/unit checks verifying zero float parsing or pose/heading/battery/calibration models.
  - `TEST-LOCAL-510` (`V-P09`, `AC-503.1`): `HoslamPropertyStressTest` — seeded deterministic layout/decoder stress under bounded memory (plus optional `ADV-L02A-03` assertion hardening if authorized).
  - `TEST-LOCAL-511` (`V-P10`, `AC-503.2`): Full 11-mutant isolated temp-workspace kill proof.
  - `TEST-LOCAL-509` (`V-P08`, `AC-503.2`): Owner private capture oracle (`NOT_RUN` in CI when private BIN absent).

### 5.5 Full `TEST-LOCAL-511` 11-Mutant Contract (`validation.md` §2, `POL-INT-01` §4 Step 8)
Execute strictly inside an external temporary workspace copy (`tempfile.TemporaryDirectory`, deleted afterward; **zero** mutations in `main` or feature branch), sequentially injecting each single-fault mutant, proving the unit suite fails RED on every mutant:
1. Checksum bypass
2. Signed `Byte` checksum
3. Big-endian u32 swap
4. Signed `Int` frame length (`0x80000010`)
5. `W * H` Int32 overflow
6. Signed `Byte` pixel extension
7. Pre-allocation cap bypass (`> 2_097_152`)
8. `totalLength != aligned + 4` bypass
9. Nonzero padding bypass
10. ZLIB `Inflater` insertion
11. Partial/failed frame publish (`HoslamStreamFramer`, testable in `L02B`) or `aux`/`traj` freshness reset *(note: `LocalMapRepository` freshness tracking is introduced in `L03A`/`L04B`; test partial/failed frame publish in `L02B` and explicitly document the `LocalMapRepository` freshness portion as deferred until `L03A`/`L04B`)*.

### 5.6 Private Capture Verification Prerequisites (`TEST-LOCAL-509`)
- **Precondition:** Executed solely locally by the human owner when `hoslmap_20261127_075438.bin` (`E-002`, SHA-256 `f31a89d74346ec7f9d5e74970d454cd69c3a66759dff907d6150cfaeeb41358a`) is supplied outside Git. Never copy private BIN/PCAPs or household pixel data into Git or CI artifacts.
- **Reference Check:** `python3 docs/rapido_spec_pack/tools/verify_capture.py --private-capture <path>` and private Kotlin oracle asserting `4,602,152` bytes consumed, `230` frames (`77` map, `77` aux, `76` trajectory), `28` `278x213` + `49` `278x214` rasters, `73` unique raster SHA-256 digests (`68b8eded...` first, `cdd52f82...` last).
- **CI / Absent BIN Rule:** Must remain explicitly classified **`NOT_RUN`** whenever the private BIN is absent; never masked as `PASS`.

### 5.7 Exact Allowed and Prohibited Paths (`tasks.md` Task 3)
- **Allowed Paths (`L02B`):**
  - `app/src/main/java/com/weback/robot/domain/map/` (`HoslamFrame`, `RasterSnapshot`, layout `LocalCodecError` cases)
  - `app/src/main/java/com/weback/robot/protocol/local/codec/` (`HoslamFrameDecoder`)
  - `app/src/test/java/com/weback/robot/protocol/local/codec/`
  - `specs/changes/LOC-001/traceability.json` (status/evidence updates strictly for `AC-503.1`, `AC-503.2`, `AC-504.1`, `AC-504.2`)
- **Prohibited Paths & Actions:**
  - Zero edits to `policies/`, `verification/`, `.github/`, `app/build.gradle.kts`, `gradle/`, `app/src/main/AndroidManifest.xml`, `app/src/pilot/`, `app/src/local/`, `app/src/main/assets/`, `app/src/main/java/com/weback/robot/ui/`, `app/src/main/java/com/weback/robot/app/local/`, `app/src/main/java/com/weback/robot/protocol/local/*.kt` (replay/stream sources belong to `L03A`), `SecretRedactor.kt`/`SecretRedactorTest.kt`, normative `specs/changes/LOC-001/*.md`, or existing `157` baseline + `34` L02A tests (zero weakening).
  - Zero `Inflater`/ZLIB/LZ4, zero IEEE-754 float parsing/coordinate math, zero sockets/live hardware contact, zero private captures in Git, and zero modifications to root checkout `51bdd70`.

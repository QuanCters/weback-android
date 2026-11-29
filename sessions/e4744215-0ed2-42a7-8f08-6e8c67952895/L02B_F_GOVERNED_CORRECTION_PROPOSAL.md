# STAGE L02B-F — Governed Correction Proposal & Human Approval Packet

- **Status:** **`AWAITING_GOVERNED_CORRECTION_APPROVAL`** *(Zero repository files have been modified; all diffs remain staged strictly outside the repository until formal human governance approvals are recorded.)*
- **Repository:** `/home/quan/workspace/project/weback-android` (worktree `.worktrees/loc-001-l02b`)
- **Branch:** `feature/loc-001-l02b-hoslam-decoder`
- **Canonical Main:** `563732f2b0ae4b60f304d3d275918d144e48e429`
- **Existing Candidate:** `b9c0bed06dfbfdf04cb94d356b1fef37df82ce2d` (tree `0c2388df612ff35c79bf88c9ea218284cfffa7fe`, clean checkout)
- **Active Policy (`policies/checks.json`):** `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4` *(unchanged)*
- **Baseline Policy (`policies/checks.baseline.json`):** `e688b6fef22290281facf91d26f42ae53ff527ca7f6b599a750d24d66873985e` *(unchanged)*
- **Original Untouched File SHA-256 Digests (`b9c0bed`):**
  - [validation.md](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02b/specs/changes/LOC-001/validation.md): `ef7e039dcc402f5e7ccb5a46da6b91d5e81fb61e1554953b5831067d6795be5a` *(identical to `563732f2...`)*
  - [traceability.json](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02b/specs/changes/LOC-001/traceability.json): `2a5a624376438ca62d018103f42dafd681745bdb02978a24f875dbb0a2de481d`

> [!CAUTION]
> **Pre-Approval Fail-Closed Disposition:**
> Until the normative amendment (`01_proposed_validation_md.patch`) and the `M05` equivalence disposition are formally approved and merged/applied under `POL-INT-01` §3.2:
> 1. **`TEST-LOCAL-511` is `BLOCKED / PENDING_APPROVAL`** (it MUST NOT be marked `PASS`).
> 2. **Original `11/11` mutation claim** ([run_l02b_mutation_test.py](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/run_l02b_mutation_test.py) & [task-157.log](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/.system_generated/tasks/task-157.log)) is **`SUPERSEDED / INVALIDATED`** because it combined two faults by removing the `1..1024` upper bound.
> 3. **Candidate `b9c0bed` [traceability.json](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l02b/specs/changes/LOC-001/traceability.json#L115-L116) remains `G5-BLOCKED` (`F-L02B-01` `P1`)** because its `evidence_ref` still asserts `"killing 11/11 L02B-applicable mutants"` and `"status": "VERIFIED"`.

---

## 1. Confirmed Findings Addressed by This Proposal

| Finding / Gap | Severity | Root Cause | Governed Resolution Proposed Here |
|---|---|---|---|
| `F-L02B-01` | **`P1`** | `traceability.json:115-116` claims `11/11` kills derived from an invalid multi-fault `M05` mutation while marking `AC-503.2` `VERIFIED`. | Replace inaccurate `evidence_ref` cleanly via `02a` (`BLOCKED` interim) / `02` (`VERIFIED` strictly post-approval) with exact reconciled counts (`10` killed, `M05` `EQUIVALENT`, `M05-GUARD` `KILLED` separate, `M11b` deferred to `L03A`, `TEST-LOCAL-509` `NOT_RUN`). |
| `F-L02B-02` | **`P2`** | `validation.md:37` mandates `"proving all 11 fail RED"` for `TEST-LOCAL-511`, which is mathematically impossible for strict single-fault `M05` behind `AC-503.1`'s active `1..1024` bounds. | Preserve all 11 mutation definitions verbatim and add narrow, non-blanket §3 rules permitting `EQUIVALENT` only for guarded `M05` under 5 cumulative verification conditions + supplemental `M05-GUARD` behavioral kill (`01_proposed_validation_md.patch`). |
| Scope Boundary (`tasks.md:40-44`) | **`P1` Gate** | `validation.md` is outside `Task 3` (`L02B`) allowed paths (`domain/map/`, `protocol/local/codec/`, `test/.../codec/`, `traceability.json`). | Route `01_proposed_validation_md.patch` through a dedicated Spec-Amendment PR on `main` (recommended) before landing `02_proposed_traceability_json.patch` on the L02B candidate branch. |

---

## 2. Phase 4 Proposed Diff — `specs/changes/LOC-001/validation.md`

- **External Patch File:** [01_proposed_validation_md.patch](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/01_proposed_validation_md.patch)
- **SHA-256:** `b6c7396297fea0a167af86f7140d2086cddc45572c6133e52eb88fe0ac1091ce`
- **Design Guarantees:**
  - Preserves all 11 required mutant definitions `(1..11)` and all `AC-503.1`/`AC-503.2` production invariants intact.
  - Strictly distinguishes behavioral kills (`AssertionError` / domain guard on ZLIB payload length) and the explicitly authorized structural invariant oracle (`M10` zero-compression/`Inflater` source scan) from invalid kills (compilation errors, missing dependencies, skipped/unexecuted suites, infrastructure errors, unrelated crashes, and multi-fault mutations).
  - Scopes `EQUIVALENT` strictly to mutant `5` (`(width.toInt() * height.toInt()).toLong()` inside guarded `HoslamFrameDecoder.decodeMap`), requiring ALL 5 conditions including supplemental `M05-GUARD` behavioral kill — zero blanket waivers.
  - Explicitly defaults `TEST-LOCAL-511` to `BLOCKED / PENDING_APPROVAL` until Conditions `1`–`5` are independently verified and formally approved.

```diff
--- a/specs/changes/LOC-001/validation.md
+++ b/specs/changes/LOC-001/validation.md
@@ -34,7 +34,7 @@
 | `TEST-LOCAL-508` | `V-P07` | `AC-504.1`, `AC-504.2` | Pure JVM (`HoslamAuxAndTrajectoryTest`, `L02B` in `app/src/test/`) | Validates `hoslcac\0` (`== 20` B; `16`/`24` -> `UnsupportedLayout`) and `hosltraj` purely on opaque octet length (`>= 16`, `(L-16)%8 == 0`, including defensive empty `16`-byte frame and arbitrary 8-byte bit patterns such as `0x7FC00000`/`0x7F800000` without IEEE-754 float parsing or coordinate arithmetic; misaligned -> `UnsupportedLayout`); asserts source scan/unit checks confirm zero float decoding, pose, heading, or battery models are emitted. | `android-unit-tests` |
 | `TEST-LOCAL-509` | `V-P08` | `AC-503.2` | Owner Private Capture (`NOT_RUN` when BIN absent) | Executed locally when owner supplies `hoslmap_20261127_075438.bin` (`f31a89...`): asserts `4,602,152` bytes consumed, `77/77/76` frame counts, `28` `278x213` + `49` `278x214`, `73` unique raster SHA-256 digests (`68b8ed...` first, `cdd52f...` last) matching independent `verify_capture.py`. | `android-unit-tests` |
 | `TEST-LOCAL-510` | `V-P09` | `AC-502.2`, `AC-503.1` | Pure JVM (`HoslamPropertyStressTest`, `L02A`–`L02B` in `app/src/test/`) | Runs seeded deterministic random/mutated byte streams under bounded memory and iteration limits: asserts zero hangs, zero OOM, and deterministic error invariants. | `android-unit-tests` |
-| `TEST-LOCAL-511` | `V-P10` | `AC-503.2` | Isolated Temp-Workspace Mutation Protocol (`POL-INT-01` §4 Step 8, `L02B`) | Copies candidate into temporary workspace (`tempfile.TemporaryDirectory`), sequentially injects 11 concrete single-fault mutants into production `HoslamStreamFramer` / `HoslamFrameDecoder` / `LocalMapRepository` (1: checksum bypass; 2: signed `Byte` checksum; 3: big-endian u32 swap; 4: signed `Int` frame length `0x80000010`; 5: `W*H` Int32 overflow; 6: signed `Byte` pixel extension; 7: pre-alloc cap bypass; 8: `totalLength != aligned + 4` bypass; 9: nonzero padding bypass; 10: ZLIB `Inflater` insertion; 11: partial/failed frame publish or `aux`/`traj` freshness reset), runs unit suite proving all 11 fail RED, and deletes temp workspace (zero mutations in `main`, no tautological self-reference). | `android-unit-tests` |
+| `TEST-LOCAL-511` | `V-P10` | `AC-503.2` | Isolated Temp-Workspace Mutation Protocol (`POL-INT-01` §4 Step 8, `L02B`) | Copies candidate into temporary workspace (`tempfile.TemporaryDirectory`), sequentially evaluates 11 concrete single-fault mutant definitions in production `HoslamStreamFramer` / `HoslamFrameDecoder` / `LocalMapRepository` (1: checksum bypass; 2: signed `Byte` checksum; 3: big-endian u32 swap; 4: signed `Int` frame length `0x80000010`; 5: `W*H` Int32 overflow; 6: signed `Byte` pixel extension; 7: pre-alloc cap bypass; 8: `totalLength != aligned + 4` bypass; 9: nonzero padding bypass; 10: ZLIB `Inflater` insertion; 11: partial/failed frame publish or `aux`/`traj` freshness reset) under Section 3 rules (every non-equivalent mutant killed by an approved oracle; any `EQUIVALENT` classification strictly gated on 5-condition proof plus supplemental `M05-GUARD` kill; `M11a` evaluated in `L02B` with `M11b` freshness reset deferred to `L03A`), and deletes temp workspace (zero mutations in `main`, no tautological self-reference). | `android-unit-tests` |
 | `TEST-LOCAL-512` | `V-U01` | `AC-505.1` | Compose UI + Robolectric (`LocalReplayViewerTest`, `L03A` in `app/src/test/`) + `apk-validation` | Plays `assets/synthetic_fixtures/valid_mixed.bin`: asserts `SYNTHETIC REPLAY` badge, map count (`4`), Play/Pause/Restart replay controls, visual pan/zoom/reset, **zero-map stream fails map-view acceptance even on clean `EndOfStream`**, malformed fixture shows error without partial render, and `app-debug.apk` keeps zero `INTERNET` (`apk-validation`). | `android-unit-tests` |
@@ -47,3 +47,18 @@
 | `TEST-LOCAL-521` | `V-BASE` | `AC-509.1` | `test_transition.py` + `test_apk_validator.py` + `gradle_test_adapter.py` (`L04A`) | Verifies `TRANSITION_AUTHORIZATION` state machine, `checks.baseline.json` update to `fd870ee6...`, 3-way `apk_validator.py` negative selftests (`$Companion`, coroutine `$1` lambda, secondary `classes2.dex` forbidden class, unrelated similar-name acceptance, 3-way substitution, missing `INTERNET`/extra permissions), post-merge `vars.APPROVED_POLICY_SHA256` checklist, and JUnit XML discovered/executed test identities verifying `DashboardScreenControlTest`, `DomainPurityTest`, all `67` common offline tests, and all `L02A`–`L03A` tests ran in `testLocalUnitTest`. | `harness-selftests` |
 | `TEST-LOCAL-522` | `V-R01` | `AC-501.2`, `AC-506.2` | Migrated Simulator & Cloud Pilot Regression Suites + `gradle_test_adapter.py` JUnit Identity Audit | Executes migrated `157` `testDebugUnitTest` + `157` `testPilotUnitTest` (incl. `testCloudPilot/` relocated suites & adapted container tests), `assemblePilotAndroidTest`, and `pilot-apk-validation`, matching discovered JUnit XML test identities 1-for-1 against approved Migration Inventory (`design.md` §1.1) — not relying on raw test count alone. | `pilot-apk-validation` |
 | `TEST-LOCAL-523` | `HIL-01`..`06` | `AC-510.2`, `AC-510.3` | **Human-Operated Manual HIL Acceptance (`NOT_RUN` in CI; distinct from `android_smoke_test.py`)** | Executed only with explicit PO/Lead authorization on owned Rapido R8S & test Android >= 12 phone: `HIL-01` target/consent, `HIL-02` `<= 180s` session (`>= 1` valid map; `>= 2` distinct raster hashes for live-update claim), `HIL-03` router capture (`0` outbound app bytes), `HIL-04` stop/background/rotation/relaunch teardown, `HIL-05` second session recovery, `HIL-06` separately authorized device-only WAN isolation. | Manual HIL Gate *(schema placeholder `"android-smoke-test"` in `traceability.json` until `L04A`; NOT an active policy check)* |
+
+---
+
+## 3. Governed Mutation Evaluation & Equivalent-Mutant Rules (`TEST-LOCAL-511`)
+
+Under `POL-INT-01`, every required mutation definition (`1`..`11` above) MUST be independently evaluated via an isolated single-fault patch over the unmodified passing control, and every non-equivalent mutant MUST be killed by an approved oracle:
+
+1. **Valid vs. Invalid Kills:** Valid mutation kills require behavioral test assertion failures (or an explicitly authorized structural invariant oracle such as the zero-compression/`Inflater` source scan alongside runtime raster length checks for mutant `10`). Compilation errors, missing dependencies, unexecuted/skipped suites, infrastructure errors, and unauthorized process crashes MUST NOT be counted as valid mutation kills. Combined multi-fault mutations (such as removing upstream `1..1024` dimension guards alongside mutant `5`) are strictly prohibited and MUST NOT be counted as single-fault kills.
+2. **Scoped Equivalent-Mutant Acceptance Criteria (Mutant 5 Only — No Blanket Waiver):** An `EQUIVALENT` classification is permitted solely for specifically proven guarded constructs — here mutant `5` (`(width.toInt() * height.toInt()).toLong()` inside `HoslamFrameDecoder.decodeMap` while `1..1024` unsigned dimension bounds remain active) — and ONLY when ALL five conditions hold and are recorded:
+   1. **Exact Single-Fault Documentation:** The isolated single-fault diff is precisely documented as a unified patch without removing unrelated guards or injecting secondary faults.
+   2. **Domain & Reachable-Path Proof:** Semantic equivalence between the original implementation and the isolated mutant is proved across the relevant reachable input domain (`1 <= width <= 1024`, `1 <= height <= 1024`, `1 <= width * height <= 1_048_576 < Int.MAX_VALUE`) and for all rejected inputs returning before multiplication.
+   3. **Reproducible Executable Evidence:** Exhaustive bounded-domain execution checks plus compiled isolated unit-test runs on both the unmodified control and strict single-fault mutant establish unchanged behavior across reachable paths.
+   4. **Independent Reviewer Sign-Off:** An independent reviewer verifies the mathematical/bytecode equivalence proof and all supporting executable artifacts.
+   5. **Supplemental Guard-Bypass Probe (`M05-GUARD`):** When equivalence results from an upstream guard, a supplemental single-fault guard-bypass probe (`M05-GUARD`, bypassing `MAX_DIMENSION` upper bounds while preserving `Long` multiplication and `MAX_PIXEL_COUNT`) is executed separately and deterministically killed by behavioral test assertions, proving the protecting guard itself is enforced.
+3. **Fail-Closed Default:** Until Conditions `1`–`5` are satisfied, independently verified, and formally approved per `POL-INT-01` §3.2, `TEST-LOCAL-511` remains `BLOCKED / PENDING_APPROVAL` and MUST NOT be marked `PASS`.
```

*(Note: `specs/changes/LOC-001/tasks.md:45` still refers parenthetically to `TEST-LOCAL-511, 11 mutants, zero mutations in main`, which remains accurate since all 11 mutation definitions are evaluated under `validation.md` §3, though it may optionally be aligned alongside `validation.md` in the Spec-Amendment PR if desired.)*

---

## 3. Phase 5 Proposed Diff — `specs/changes/LOC-001/traceability.json` (`AC-503.2`)

Two distinct, sequenced diffs are staged externally to enforce `validation.md` §3.3 (*Fail-Closed Default*):

### 3.1 Option A (Recommended Post-Approval Target): `02_proposed_traceability_json.patch`

- **External Patch File:** [02_proposed_traceability_json.patch](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/02_proposed_traceability_json.patch) (`SHA-256 = fcd26c8c1ae0112fa5615d0d6d98d222e23cb8c9b7c56e8483ab984ca2802d36`)
- **Sequencing Rule:** Apply **strictly AFTER** `01_proposed_validation_md.patch` receives Product Owner, Lead Maintainer, Verification Agent, and independent review sign-off.
- **Note on `TEST-LOCAL-509`:** Missing optional private BIN (`hoslmap_20261127_075438.bin`) does **not** block `AC-503.2` post-approval `VERIFIED` status under `requirements.md:39`, `validation.md:16,35`, and `evidence_tier = AUTOMATED_IMPL_PLUS_PRIVATE_ORACLE_NOT_RUN`, provided `TEST-LOCAL-509` remains explicitly recorded as `NOT_RUN` (never represented as real-device compatibility). `TEST-LOCAL-523` (physical HIL on `AC-510.2`/`AC-510.3`) likewise remains `NOT_RUN`.

```diff
--- a/specs/changes/LOC-001/traceability.json
+++ b/specs/changes/LOC-001/traceability.json
@@ -105,14 +105,14 @@
         },
         {
           "ac_id": "AC-503.2",
-          "description": "Raster at offset 36 decodes directly as row-major u8 grayscale (v,v,v,255) with zero ZLIB Inflater, defensive RasterSnapshot buffer copy + content equals/redacted toString, synthetic + isolated temp-workspace mutation-kill proofs, and optional private capture oracle (NOT_RUN in CI).",
+          "description": "Raster at offset 36 decodes directly as row-major u8 grayscale (v,v,v,255) with zero ZLIB Inflater, defensive RasterSnapshot buffer copy + content equals/redacted toString, synthetic + governed isolated temp-workspace mutation proofs, and optional private capture oracle (NOT_RUN in CI).",
           "stage_owner": "L02B",
           "task_id": "Task 3",
           "verification_check_id": "android-unit-tests",
           "evidence_tier": "AUTOMATED_IMPL_PLUS_PRIVATE_ORACLE_NOT_RUN",
           "test_oracle": "TEST-LOCAL-507, TEST-LOCAL-509, TEST-LOCAL-511",
           "pack_test_id": "V-P06, V-P08, V-P10",
-          "evidence_ref": "app/src/test/java/com/weback/robot/protocol/local/codec/HoslamRawRasterDecoderTest.kt (PASS) + isolated tempfile.TemporaryDirectory mutation run killing 11/11 L02B-applicable mutants (LocalMapRepository freshness-reset mutant deferred to L03A); TEST-LOCAL-509 private BIN remains NOT_RUN when absent",
+          "evidence_ref": "app/src/test/java/com/weback/robot/protocol/local/codec/HoslamRawRasterDecoderTest.kt (PASS) + governed TEST-LOCAL-511 evaluation on b9c0bed across all 11 definitions: 10 non-equivalent L02B mutants KILLED (M01-M04, M06-M10, M11a; 0 survived), 1 verified EQUIVALENT (M05 W*H Int32 mul under 1..1024 dimension guards per validation.md §3 proof + independent review), supplemental M05-GUARD upper-bound bypass KILLED (4 AssertionErrors, separate from 11 definitions); M11b LocalMapRepository freshness-reset deferred to L03A; TEST-LOCAL-509 private BIN remains NOT_RUN when absent",
           "status": "VERIFIED"
         }
       ]
```

### 3.2 Option B (Fail-Closed Interim Patch Before `validation.md` Approval): `02a_interim_blocked_traceability_json.patch`

- **External Patch File:** [02a_interim_blocked_traceability_json.patch](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/02a_interim_blocked_traceability_json.patch) (`SHA-256 = 944b66adef2b193d2083f6685e60e6504f7fed16336e2386e7c14bccc1c24a11`)
- If `L02B` traceability is synchronized prior to `validation.md` PR approval, `AC-503.2` MUST record `"status": "BLOCKED"` and `"TEST-LOCAL-511 PENDING_GOVERNANCE_APPROVAL of validation.md amendment"`.

---

## 4. Dry-Run Schema & Patch Application Validation (`b9c0bed`)

Executed externally via [prepare_spec_correction_patches.py](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/prepare_spec_correction_patches.py) on temporary exports of `b9c0bed` (see [spec_validator_dry_run.log](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/spec_validator_dry_run.log), `SHA-256 = 934f8e5097f3765e0f12bffab2cdda10001e976f32c90e3b77d6a736affead7c`):

- `01_proposed_validation_md.patch` only -> `spec_validator.py --repo-root <tmp>`: **`exit=0`** (`Spec Hygiene Validation PASSED: 100% links valid, requirements traced.`)
- Combined [proposed_spec_correction.patch](file:///home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence/proposed_spec_correction.patch) (`cc744a2d...`) -> `spec_validator.py --repo-root <tmp>`: **`exit=0`**
- Interim `02a_interim_blocked_traceability_json.patch` -> `spec_validator.py --repo-root <tmp>`: **`exit=0`**
- `git apply --check` for `01`, `02a`, and `proposed_spec_correction.patch`: all **`exit=0`**.

---

## 5. Required Governance Sign-Offs & Recommended Execution Route

### 5.1 Policy & Risk Assessment
- **Risk Classification (`POL-RISK-01`):** `LOC-001` carries change-level risk ceiling `T4`; `Task 3` (`L02B`) is `T3`. Neither patch modifies `policies/`, `verification/`, `.github/`, or application runtime source code (`policies/checks.json` = `fd870ee6...`, `policies/checks.baseline.json` = `e688b6fe...` stay bit-for-bit identical -> **`is_transition = false`**, no `TRANSITION_AUTHORIZATION` or `vars.APPROVED_POLICY_SHA256` change required).
- **Mandatory Approvers (`POL-INT-01` §3.2, `POL-GATE-01` §2 & §4, `AGENTS.md` §3, `tasks.md:40-44`):**
  1. **Product Owner:** Scope/oracle change & `AC-503.2` verification boundary (`G1` / non-agent disposition authority).
  2. **Lead Maintainer:** Normative specification amendment (`POL-INT-01` §3.2), `G2`/`G3`/`G6` authority, and `validation.md` path authorization.
  3. **Verification Agent:** Re-verifies `spec-hygiene`, mutation protocol integrity, and fresh candidate run on the final commit.
  4. **Independent Reviewer:** Condition 4 verification of `M05` proof (**completed read-only by `2fa76ba3-2f4e-46cb-af88-1f07a16f37c8`**) plus final Gate `G5` sign-off on the updated commit SHA.

### 5.2 Recommended Governed Execution Sequence

1. **Step 1 — Human Decision Sign-Off:** Obtain written PO + Lead Maintainer + Verification Agent approval for:
   - Accepting strict `M05` as **`EQUIVALENT`** under Conditions `1`–`5` (`validation.md` §3) plus killed `M05-GUARD`.
   - Landing `01_proposed_validation_md.patch` (`b6c73962...`).
2. **Step 2 — Dedicated Spec-Amendment PR on `main` (Recommended Route):**
   - Apply `01_proposed_validation_md.patch` (`validation.md` only; `git diff 563732f2 b9c0bed -- specs/changes/LOC-001/validation.md` is empty, so it applies identically to `origin/main` `563732f2...`), run `verification/run.py --lane candidate` + `verification/checks/evidence.py --require-candidate`, and merge via PO + Lead Maintainer (`G1`/`G2`/`G6`).
   - *(Alternative if PO + Lead Maintainer explicitly waive the `tasks.md:40-44` path boundary in writing: apply both `01` and post-approval `02` directly on the L02B branch above `b9c0bed` in a dual-authorized corrective commit.)*
3. **Step 3 — Corrective L02B Commit Inside `Task 3` Allowed Paths:**
   - Rebase `feature/loc-001-l02b-hoslam-decoder` onto the updated `main` (preserving exact `b9c0bed` codec/domain/test blobs without modification) and apply post-approval `02_proposed_traceability_json.patch` (`fcd26c8c...`) updating `specs/changes/LOC-001/traceability.json` (`AC-503.2`).
4. **Step 4 — Fresh Verification, G5 & G6 Merge:**
   - Run `python3 verification/run.py --lane candidate` + `python3 verification/checks/evidence.py --require-candidate` on the new candidate commit SHA, obtain independent Gate `G5` `PASS` (`2fa76ba3` + post-commit check), push/open Draft PR, pass remote CI Candidate Verification Lane, and execute Gate `G6` merge.

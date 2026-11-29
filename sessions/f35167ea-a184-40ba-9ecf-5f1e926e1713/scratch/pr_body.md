## Stage L02B-S — Controlled Specification Amendment (`LOC-001` `validation.md`)

> **Governance Hard Stop (`READY_FOR_SPEC_AMENDMENT_G6_MERGE_APPROVAL` after Remote CI):** This Draft PR delivers **only** the approved normative specification amendment (`01_proposed_validation_md.patch`) to `specs/changes/LOC-001/validation.md` (`TEST-LOCAL-511` + §3). It contains **zero** L02B production code, unit tests, `traceability.json` updates, `policies/` edits, or `verification/` edits. **Do not auto-merge**; explicit Lead Maintainer / Product Owner Gate G6 merge authorization is required after remote `Candidate Verification Lane` passes.

---

### 1. Findings Addressed (`F-L02B-01`, `F-L02B-02`) & Delivery Sequencing
- **`F-L02B-02` (`P2`):** `specs/changes/LOC-001/validation.md:37` (`TEST-LOCAL-511`) previously required all 11 single-fault mutants—including Mutant `5` (`W*H` Int32 overflow)—to fail RED, which is mathematically impossible for strict single-fault `M05` behind `AC-503.1`'s active `1L..1024L` dimension bounds in `HoslamFrameDecoder.decodeMap` (`1024 * 1024 = 1_048_576 < Int.MAX_VALUE`).
- **`F-L02B-01` (`P1` on preserved L02B candidate `b9c0bed`):** Candidate `b9c0bed06dfbfdf04cb94d356b1fef37df82ce2d` (`feature/loc-001-l02b-hoslam-decoder`, unpushed and preserved untouched) committed `traceability.json` (`AC-503.2`) claiming `"killing 11/11"` based on a historical combined-fault mutation script (`run_l02b_mutation_test.py`) that deleted the `1..1024` upper bound guard. That combined-fault kill is **INVALID / SUPERSEDED**.
- **Controlled Two-PR Delivery Route (`tasks.md:40-44`, `POL-INT-01` §3.2):** Because `validation.md` is outside `Task 3` (`L02B`) allowed paths, this dedicated Specification-Only PR lands `01_proposed_validation_md.patch` on `main` first. `02_proposed_traceability_json.patch` (`fcd26c8c1ae0112fa5615d0d6d98d222e23cb8c9b7c56e8483ab984ca2802d36`) is **NOT** applied here and will be applied only on a fresh post-amendment L02B integration branch after this PR is merged.

---

### 2. Amendment Identity, Provenance & Changed Files
| Property | Verified Full Value / Digest |
|---|---|
| **Base (`origin/main`)** | `563732f2b0ae4b60f304d3d275918d144e48e429` (`tree`: `fb075ad83247c7755bbc43e591c2e0258c7aa25a`) |
| **Amendment Branch / Candidate** | `spec/loc-001-m05-equivalence-amendment` / `c852f65970ab2a2d348f8b26b1137f703f2f50df` |
| **Candidate Tree SHA** | `29981ecc264a9abc5fe264010ed433336fe6fbda` |
| **Parent SHA** | `563732f2b0ae4b60f304d3d275918d144e48e429` |
| **Sole Modified File** | `specs/changes/LOC-001/validation.md` (`+16 / -1`) |
| **Approved Patch (`01_proposed_validation_md.patch`) SHA-256** | `b6c7396297fea0a167af86f7140d2086cddc45572c6133e52eb88fe0ac1091ce` (`difflib.unified_diff` byte-for-byte identical) |
| **`validation.md` Pre-Amendment SHA-256 (`563732f2`)** | `ef7e039dcc402f5e7ccb5a46da6b91d5e81fb61e1554953b5831067d6795be5a` |
| **`validation.md` Post-Amendment SHA-256 (`c852f659`)** | `bb6367939dddb7ee478293b9bec242a28bc44a6cf6d07306e060a0683056f8dc` |
| **Prior `LOC-001` Rev `1.2.0` Provenance** | Preserved intact in git history (`ddd4846` / PR #16) and external manifest `38ee6b92acd9e92168d7b02ec0b94d7fb1c0bf4724ba87a8318aa16f846f651e` (historical manifest NOT overwritten; amended `validation.md` no longer matches frozen `1.2.0` manifest) |
| **Active Policy (`policies/checks.json`) SHA-256** | `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4` (`policy_modified_from_base: false`) |
| **Baseline Policy (`policies/checks.baseline.json`) SHA-256** | `e688b6fef22290281facf91d26f42ae53ff527ca7f6b599a750d24d66873985e` (unchanged) |
| **Preserved L02B Candidate (`b9c0bed`)** | `b9c0bed06dfbfdf04cb94d356b1fef37df82ce2d` (`tree`: `0c2388df612ff35c79bf88c9ea218284cfffa7fe`, untouched on `.worktrees/loc-001-l02b`) |

**Normative Guarantees Added in `validation.md` §3:**
1. Preserves all 11 mutation definitions (`1..11`) and fail-closed defaults (`BLOCKED / PENDING_APPROVAL` until Conditions 1–5 are verified & formally approved).
2. Requires every non-equivalent mutant to be killed by an approved oracle, distinguishing behavioral assertion failures (and the explicitly authorized `M10` ZLIB/`Inflater` structural source-scan oracle + runtime length check) from invalid kills (compilation errors, missing dependencies, skipped/unexecuted suites, infrastructure errors, unauthorized crashes, and combined multi-fault mutations).
3. Permits `EQUIVALENT` classification **only** for mutant `5` (`(width.toInt() * height.toInt()).toLong()` inside `HoslamFrameDecoder.decodeMap` while `1..1024` unsigned bounds remain active and rejected inputs return before multiplication — no blanket waiver), strictly requiring all 5 proof, executable, independent review, and supplemental `M05-GUARD` conditions.
4. Preserves `M11b` (`LocalMapRepository` freshness reset) deferral to `L03A`, `TEST-LOCAL-509` private capture `NOT_RUN`, and `TEST-LOCAL-523` physical HIL `NOT_RUN`.

---

### 3. Strict `M05` Equivalence Proof, Supplemental `M05-GUARD` Probe & Mutation Classifications (on Preserved `b9c0bed`)
- **Strict `M05` (`M05_strict.patch`, SHA-256 `662d4903f627646a0b69336e8e7a849964c956e320554861dee633c41025d13e`):** **`EQUIVALENT`**
  - `HoslamFrameDecoder.kt:74-82` rejects `width !in 1L..1024L || height !in 1L..1024L` before line `84` (`val pixelCount = width * height`).
  - Compiled `javap` bytecode (`decodeMap_javap.diff`, SHA-256 `31759dba9acc2b9b16b9c1863c6fb23bdd0990d1073433173a379abdbafcab89`) is 100% identical across `PC 0..190`, changing only `lmul` to `l2i; l2i; imul; i2l` at `PC 191`.
  - Exhaustive Python and HotSpot JVM checks across all `1,048,576` `(W, H) in [1..1024]^2` pairs yield `0` mismatches (`1 <= W*H <= 1_048_576 < Int.MAX_VALUE`); all `140` out-of-domain boundary pairs short-circuit before line `84`; isolated unit run `M05_strict_execution.log` passes `217/217`.
- **Supplemental Guard-Bypass Probe (`M05-GUARD`, `M05-GUARD_dimension_upper_bound_bypass.patch`, SHA-256 `bab3f8ee27f30ef1febb153c77271f221994b589332edcbecb1f0b40ad7de214`):** **`KILLED`** *(separate from the 11 definitions)*
  - Removes only the `..MAX_DIMENSION` upper bound (`width < 1L || height < 1L`) while keeping `lmul` and `MAX_PIXEL_COUNT`; fails `4/217` tests with pure behavioral `AssertionError`s (`HoslamMapLayoutValidationTest.kt:92,121,301`, `HoslamPropertyStressTest.kt:383`), also proving `0xFFFFFFFFL * 0xFFFFFFFFL` wraps signed 64-bit `Long` to `-8,589,934,591L <= MAX_PIXEL_COUNT` without the `1..1024` upper guard.
- **Complete Accepted Mutation Disposition (`TEST-LOCAL-511` on `b9c0bed`):**
  - **10 Non-Equivalent L02B Mutants (`M01`–`M04`, `M06`–`M10`, `M11a`):** **`KILLED`** (`0` survived; `M10` dual behavioral + authorized structural kill)
  - **Strict `M05` (`W*H` Int32 overflow):** **`EQUIVALENT`** (subject to formal approval)
  - **Supplemental `M05-GUARD`:** **`KILLED`** (separate behavioral probe)
  - **Historical Combined-Fault `M05` (`run_l02b_mutation_test.py` / `task-157.log`):** **`INVALID / SUPERSEDED`**
  - **`M11b` (`LocalMapRepository` freshness reset):** **`DEFERRED_TO_L03A`**
  - **`TEST-LOCAL-509` (Owner Private Capture BIN):** **`NOT_RUN`**
  - **`TEST-LOCAL-523` (Physical HIL `HIL-01`..`06`):** **`NOT_RUN`**

---

### 4. Governance & Independent Verification Records
- **Product Owner & Lead Maintainer (`QuanCters`):** Explicitly approved strict `M05` equivalent-mutant disposition, supplemental `M05-GUARD` probe, and separate Specification Amendment PR (`01_proposed_validation_md.patch`, SHA-256 `b6c7396297fea0a167af86f7140d2086cddc45572c6133e52eb88fe0ac1091ce`); Gate G6 merge remains held for human authorization.
- **Independent Verification Agent (`130d7fc3-e38c-42b6-9d95-00092f499892`):** **`ACCEPTED`** (verified all repository/evidence/patch digests, single-fault mutation integrity, `M05`/`M05-GUARD` proofs, `spec_validator.py`, and `POL-INT-01` / `POL-GATE-01` / `POL-RISK-01` / `C-001`..`C-014` compliance).
- **Independent M05 & Governance Auditor (`2fa76ba3-2f4e-46cb-af88-1f07a16f37c8`):** **`ENDORSED / CONCUR`** (`L02B-F` Condition 4 verification of `M05` equivalence proof, `M05-GUARD` probe, and `01_proposed_validation_md.patch`).
- **Independent Specification Amendment Reviewer (`afb7d43f-48b2-4ad4-816f-27ddfb7739ed`):** **`ENDORSED`** (verified exact patch match `b6c73962...`, preserved `1.2.0` manifest without overwrite, unchanged remaining `LOC-001` requirements/invariants, zero verification weakening beyond approved disposition, and zero production implementation).

---

### 5. Fresh Local Candidate Verification (`run_id = l02b-s-candidate-2`)
Executed unmodified `python3 verification/run.py --lane candidate --base-ref origin/main --run-id l02b-s-candidate-2` and `python3 verification/checks/evidence.py --require-candidate` on commit `c852f65970ab2a2d348f8b26b1137f703f2f50df` (`Python 3.12.3`, clean tree, `policy_sha256 = fd870ee6...`, `policy_modified_from_base = false`):
- **`11/11` required checks `PASS`** (`Verdict: PASS`, `Evidence Audit PASSED`)
- **`spec-hygiene`:** `PASS` (`84` markdown files, 100% links & traceability valid)
- **`harness-selftests`:** `PASS` (`195/195` passed, `0` failed, `0` errors, `0` skipped)
- **`gradle-wrapper-validation`:** `PASS`
- **`android-lint` / `pilot-android-lint`:** `PASS`
- **`android-unit-tests` (`testDebugUnitTest`):** `PASS` (`191/191` passed, `0` failed/errors/skipped)
- **`pilot-android-unit-tests` (`testPilotUnitTest`):** `PASS` (`191/191` passed, `0` failed/errors/skipped)
- **`android-build` / `pilot-android-build`:** `PASS`
- **`apk-validation`:** `PASS` (`com.weback.robot`, `25,399,405` B, SHA-256 `6046dc1b31482428f6c7883b2131bedefbace5e8479d131050c0dc428ccf7583`)
- **`pilot-apk-validation`:** `PASS` (`com.weback.robot.pilot`, `25,399,457` B, SHA-256 `2e091303cd93bbe76ed858657cd9e4bbc134de70f7692eb0a6a4acde9f9f0d20`)

*(Explicit Scope Note: This specification-only amendment PR executes the `191` existing baseline tests on `main`; it does **not** execute `L02B` decoder tests, does **not** satisfy `TEST-LOCAL-511` against `L02B` code on `main`, and does **not** mark `AC-503.1`..`AC-504.2` implemented or verified on `main`.)*

# Stage L03A Gate G3 Preflight & Baseline Verification Evidence

- **Change ID:** `LOC-001` (`Revision 1.2.0` + PR #18 amendment)
- **Stage / Task:** `L03A` / `Task 4` (`Risk Tier T2`)
- **Worktree:** `/home/quan/workspace/project/weback-android/.worktrees/loc-001-l03a`
- **Branch:** `feature/loc-001-l03a-map-viewer`
- **Anchored Canonical Commit (`HEAD` & `base_sha`):** `f36eece7a19a4d3d1017fd88c29756f534d1e74a`
- **Anchored Canonical Tree (`HEAD^{tree}`):** `70af6aba3fb34a9b24626b7b1a91acab05976f2c`
- **Active Policy (`policies/checks.json`) SHA-256:** `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4`

---

## 1. Human Authorization & External `TEST-LOCAL-509` Acceptance Record

- **Gate G3 Authorization:** Issued explicitly by the Product Owner and Lead Maintainer for `LOC-001` Task 4 / `L03A`, conditioned on independent Verification Agent preflight acceptance and exact canonical baseline verification.
- **Authorized Sanitized Evidence File:** `/home/quan/playground/temp/rapido-research/private/test_local_509_v2_sanitized_summary.json`
  - **File SHA-256:** `a38619dd6234a9b2457d9ee2879ee3e077146e19efd33e310e25d82fb223966d`
- **Recorded Owner-Executed `TEST-LOCAL-509` Result (External Stage Evidence Only — Task 3 fields in `specs/changes/LOC-001/traceability.json` unmodified):**
  - `test_id`: `TEST-LOCAL-509`
  - `runner_version`: `2.0.0` (original `v1` runner and `FAIL` preserved)
  - `mode`: `private_capture`
  - `status`: **`PASS`**
  - `canonical_repo_commit`: `f36eece7a19a4d3d1017fd88c29756f534d1e74a`
  - `canonical_tree`: `70af6aba3fb34a9b24626b7b1a91acab05976f2c`
  - `production_kotlin_sources_verified`: `true`
  - `capture_sha256_precheck`: `PASS` (`capture_sha256 = f31a89d74346ec7f9d5e74970d454cd69c3a66759dff907d6150cfaeeb41358a`)
  - `python_reference_verdict`: `PASS`
  - `kotlin_codec_verdict`: `PASS`
  - `all_frame_checksums_valid`: `true`
  - `differential_match_all_frames`: `true` (`differential_frames_compared = 230`, `differential_per_frame_mismatches = 0`)
  - `bytes_consumed`: `4,602,152`
  - `total_frames`: `230` (`MAP = 77`, `AUX = 77`, `TRAJECTORY = 76`)
  - `map_dimensions`: `278x213` (`28`, pad `2`), `278x214` (`49`, pad `0`)
  - `unique_raster_sha256_count`: `73` (`first_raster_sha256_verified = true`, `final_raster_sha256_verified = true`)
  - `first_map_checksum_verified`: `true`, `last_map_checksum_verified`: `true`
  - `chunking_strategies_verified`: all `7` strategies `passed = true` (`single_coalesced`, `fixed_1_byte`, `fixed_7_byte`, `fixed_12_byte`, `reusable_mutated_17_byte`, `seeded_prng_1337_small`, `seeded_prng_509_mixed`)
  - `failure_reason`: `null`

*(Privacy note: Automated CI continues to treat `TEST-LOCAL-509` as `NOT_RUN` whenever private BIN media is absent; no private capture files were accessed, hashed, parsed, or copied into the repository.)*

---

## 2. Clean Canonical Baseline Candidate Verification (`l03a-g3-baseline-v2`)

Executed cleanly in `.worktrees/loc-001-l03a` on unmodified `f36eece7a19a4d3d1017fd88c29756f534d1e74a` using `/usr/bin/python3` (`Python 3.12.3` with `pyyaml 6.0.3`):

```bash
python3 verification/run.py \
  --lane candidate \
  --event-name pull_request \
  --config policies/checks.json \
  --base-ref f36eece7a19a4d3d1017fd88c29756f534d1e74a \
  --run-id l03a-g3-baseline-v2
```

- **Overall Verdict:** `PASS` (`11/11` required checks `PASS`, `policy_modified_from_base = false`)
- **Snapshot Report Copy:** [l03a_g3_baseline_report.json](file:///home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec/scratch/l03a_g3_baseline_report.json) (SHA-256 `aa886b7746097af78de55f3b816499d6c986e3993d31e9257323d8622b503fed`)

| Check ID | Status | Duration (s) | Summary / Metrics |
|---|---:|---:|---|
| `spec-hygiene` | `PASS` | `0.21` | Zero trace/link/defect errors |
| `harness-selftests` | `PASS` | `18.08` | `195/195` passed (`0` failed, `0` errors, `0` skipped) |
| `gradle-wrapper-validation` | `PASS` | `0.06` | Wrapper verified |
| `android-lint` | `PASS` | `17.92` | Clean `debug` lint |
| `android-unit-tests` | `PASS` | `112.19` | `217/217` passed (`0` failed, `0` errors, `0` skipped) |
| `android-build` | `PASS` | `19.09` | `app-debug.apk` built |
| `apk-validation` | `PASS` | `5.30` | `com.weback.robot`, `INTERNET`-free |
| `pilot-android-lint` | `PASS` | `16.81` | Clean `pilot` lint |
| `pilot-android-unit-tests` | `PASS` | `119.94` | `217/217` passed (`0` failed, `0` errors, `0` skipped) |
| `pilot-android-build` | `PASS` | `18.59` | `app-pilot.apk` built |
| `pilot-apk-validation` | `PASS` | `5.85` | `com.weback.robot.pilot`, `INTERNET`-only |

- **Candidate Evidence Audit (`verification/checks/evidence.py --require-candidate`):** **`Evidence Audit PASSED`** bound to:
  - `--expected-run-id l03a-g3-baseline-v2`
  - `--expected-sha f36eece7a19a4d3d1017fd88c29756f534d1e74a`
  - `--expected-base-sha f36eece7a19a4d3d1017fd88c29756f534d1e74a`
  - `--expected-tree-sha 70af6aba3fb34a9b24626b7b1a91acab05976f2c`
  - `--expected-policy-sha256 fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4`

*(Note: Initial run `l03a-g3-baseline` hit `harness-selftests` `ModuleNotFoundError: No module named 'yaml'` strictly because default `PATH` selected an external `uv` virtualenv `python3` without `pyyaml`; excluding that virtualenv from `PATH` uses `/usr/bin/python3` cleanly with zero repository changes.)*

---

## 3. Scope, Allowed Paths & Invariant Guardrails

Stage L03A implementation will remain strictly constrained to the 11 authorized paths in `specs/changes/LOC-001/tasks.md` §Task 4 and `L02B_G6_MERGE_AND_L03A_HANDOFF.md` §7.2, with:
- Zero T4 edits (`policies/`, `verification/`, `.github/`, `app/build.gradle.kts`, `local` buildType, `src/cloudPilot/` split)
- Zero edits to L02A/L02B `domain/map/*` or `protocol/local/codec/*`
- Zero edits to `SecretRedactor.kt` or `SecretRedactorTest.kt`
- Zero edits to Task 3 (`L02B`) traceability entries in `specs/changes/LOC-001/traceability.json`
- Isolated temp-workspace Mutant `M11b` verification (`LocalMapRepository` freshness/stale reset decoupling) without mutating repository commits

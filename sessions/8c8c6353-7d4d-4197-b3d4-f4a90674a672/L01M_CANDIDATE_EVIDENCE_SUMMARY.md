# Stage L01M Candidate Verification Evidence Summary (`LOC-001` rev `1.2.0`)

- **Candidate Commit SHA:** `cece1e687565f45c7343177a83b7f32c0dda6e1a` (`spec/rapido-local-first`)
- **Candidate Tree SHA:** `a89b52b029289f1ccd07adbd3d3c8e0c1c0ef4d1`
- **Base Commit (`origin/main`):** `184175a14e5eb6659396c95624e2d3b08d1078a1`
- **Active Policy (`policies/checks.json`):** `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4` (`policy_modified_from_base: false`)
- **Local Candidate Run ID:** `l01m-candidate-1` (fresh post-commit run; `l01-baseline` on `184175a` was NOT reused)
- **Remote CI Run:** [`45981403806`](https://github.com/QuanCters/weback-android/actions/runs/45981403806) (`Verification Harness CI` / `Candidate Verification Lane`, job `140445932870`) — **`SUCCESS`**

---

## 1. Context Resolution & Policy Check Count Reconciliation

- `verification/checks/transition.py resolve-context` (`--event-name pull_request`, `--pr-head cece1e687565f45c7343177a83b7f32c0dda6e1a`, `--pr-base 184175a14e5eb6659396c95624e2d3b08d1078a1`, `--pr-base-ref main`, `APPROVED_POLICY_SHA256=fd870ee6...`, `TRANSITION_AUTHORIZATION` unset):
  - `is_transition`: `False`
  - `policy_file`: `policies/checks.json`
  - `expected_policy_sha256`: `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4`
  - `expected_required_checks`: `11` checks
- **Check Count Reconciliation:**
  - `policies/checks.json` defines **`11`** checks, all `11` with `"required": true`.
  - `verification/run.py --lane candidate` executed **`11`** checks and recorded **`11`** entries in `artifacts/verification/l01m-candidate-1/report.json`.
  - Set difference between policy-required checks and runner-generated checks: **empty** (`11/11` exact match; `0` missing, `0` skipped, `0` extra).
  - The `4` future `local-*` checks described in `specs/changes/LOC-001/t4-transition-proposal.md` are **proposed only for `L04A`** and are not active in `policies/checks.json`.

---

## 2. Fresh Local Candidate Run Results (`l01m-candidate-1`)

- **Command:** `verification/run.py --lane candidate --event-name pull_request --config policies/checks.json --base-ref 184175a14e5eb6659396c95624e2d3b08d1078a1 --run-id l01m-candidate-1`
- **Window (UTC):** `2026-11-27T10:14:59.588424+00:00` -> `2026-11-27T10:20:19.020843+00:00`
- **Environment:** Python `3.12.3`, Linux `x86_64`
- **Pre/Post Working Tree Cleanliness:** `CLEAN` (`git status --porcelain --untracked-files=all` empty)
- **Overall Verdict:** **`PASS`**

| # | Check ID | Status | Exit | Duration (s) | Log SHA-256 | Observed Output / Metrics |
|---:|---|---|---:|---:|---|---|
| 1 | `spec-hygiene` | `PASS` | `0` | `0.1846` | `3cd463d6c99ff18821159bce8f6b378793c98463fad6479937dc96969fa9ec8a` | `84` markdown files audited, `100%` links valid, all requirements traced |
| 2 | `harness-selftests` | `PASS` | `0` | `17.3289` | `7070e5d665e290525a081e00f4466f4a48cb8d18576ba16fdcfb51c9c67bba0d` | `195/195` passed (`0` failures, `0` errors, `0` skipped) |
| 3 | `gradle-wrapper-validation` | `PASS` | `0` | `0.0620` | `df2153fd9f69ee2b7c30f218251ca8b588fcf52067419d645ddd81cffddd6b08` | Gradle `8.10.2` wrapper JAR & properties verified |
| 4 | `android-lint` | `PASS` | `0` | `20.3364` | `6aef09d683d8bf504ffdefd374aeb6fd6cc9c65bad15e0d9d7a14bbcea9931bf` | `lintDebug` exit `0` |
| 5 | `android-unit-tests` | `PASS` | `0` | `110.1535` | `a085190ecd067b491fd2be94f430219cfc1e55b4462103ce7bf82b7ab7a3c375` | `testDebugUnitTest`: `157/157` passed (`0` failures, `0` errors, `0` skipped) |
| 6 | `android-build` | `PASS` | `0` | `19.1822` | `61d7fd7ae4e3f6a0dd8ded75f3f909f631162ae0f549fdad83e0f20a05b19110` | `assembleDebug` exit `0` |
| 7 | `apk-validation` | `PASS` | `0` | `7.4622` | `c91d16fad911f928df6af9fba8587827f4d8df578fa508e99aa7d8d7fb6e5427` | `app-debug.apk` (`25,366,637` B, `com.weback.robot`, `offline`, SHA-256 `af34eeb2b8fabadc97dc23d5284f806ab59fac7e98ccc4e56b07e0b1bfeeff8f`) |
| 8 | `pilot-android-lint` | `PASS` | `0` | `18.3921` | `764a6e4d1f7e570cf64a6722112c4dec936405d37fd49b0df81b6d4bb0e06af5` | `lintPilot` exit `0` |
| 9 | `pilot-android-unit-tests` | `PASS` | `0` | `115.1050` | `e217d2aa67ef49dfdd003f555045122a79ac928115ae80c2c3d5728ae6d3f9c3` | `testPilotUnitTest`: `157/157` passed (`0` failures, `0` errors, `0` skipped) |
| 10 | `pilot-android-build` | `PASS` | `0` | `19.1559` | `09cf82eb7e3b43109b9686b6f7710822b6b5ad596640e6f46816703ff6176262` | `assemblePilot` exit `0` |
| 11 | `pilot-apk-validation` | `PASS` | `0` | `6.0598` | `6b1b3496312267c51cdcda683e075ec2218c9ca94f4f9b60a426a9843b0bf96f` | `app-pilot.apk` (`25,366,689` B, `com.weback.robot.pilot`, `pilot`, SHA-256 `ccf6ea4071bb6eb7ac5c8347354a6edf67eeedce28f2e7d5fc4414170ecd31d2`) |

---

## 3. Authoritative `evidence.py --require-candidate` Audit

Executed against `artifacts/verification/l01m-candidate-1/report.json` with explicit `--require-candidate`, `--expected-run-id l01m-candidate-1`, `--expected-sha cece1e687565f45c7343177a83b7f32c0dda6e1a`, `--expected-base-sha 184175a14e5eb6659396c95624e2d3b08d1078a1`, `--expected-policy-sha256 fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4`, all `11` `--expected-required-checks`, `--policy policies/checks.json`, `--event-name pull_request`, `--expected-tree-sha a89b52b029289f1ccd07adbd3d3c8e0c1c0ef4d1`, and `--parent-shas 184175a14e5eb6659396c95624e2d3b08d1078a1`:

- **Result:** `Evidence Audit PASSED for artifacts/verification/l01m-candidate-1/report.json` (exit `0`).

---

## 4. Remote GitHub Actions Required Status Check & Supplemental Checks

- **Workflow:** `Verification Harness CI` (`pull_request` on PR #16, `head_sha = cece1e687565f45c7343177a83b7f32c0dda6e1a`)
- **Required Check Name:** `Candidate Verification Lane` (rulesets context match)
- **Run / Job:** `https://github.com/QuanCters/weback-android/actions/runs/45981403806` / job `140445932870`
- **Started -> Completed (UTC):** `2026-11-27T10:21:29Z` -> `2026-11-27T10:33:59Z` (`12m30s`)
- **Status / Conclusion:** `COMPLETED` / **`SUCCESS`** (including `Compute CI Verification Context`, `Run Candidate Verification Lane`, `Run Diagnostic Proposed Checks`, `Authoritative Evidence Audit (Approved Policy Enforcement)`, `Audit Diagnostic Android Evidence Report`, and `Upload Verification Evidence Artifacts`)
- **PR Mergeability (`gh pr view 16`):** `state: OPEN`, `mergeStateStatus: CLEAN` (held unmerged at Phase 6 hard stop)
- **Supplemental Synthetic Fixture Check (`docs/rapido_spec_pack/tools/verify_capture.py`):** `7/7` synthetic vectors matched `manifest.json` (`valid_mixed.bin` exit `0`; `6` negative vectors exit `1`).

---

## 5. Explicit `NOT_RUN` & Non-Claim Disclosures

- **Private Capture (`TEST-LOCAL-509`, `E-002` `hoslmap_20261127_075438.bin`):** **`NOT_RUN`** (private file not in workspace or repository; zero private captures committed).
- **Physical HIL Acceptance (`TEST-LOCAL-523`, `HIL-01`..`06`):** **`NOT_RUN`** (prohibited prior to `L04B` and explicit PO/Lead authorization).
- **Future `LOC-001` Implementation & `T4` Checks (`L02A`–`L06`):** Not implemented or executed; `157/157` `debug` and `pilot` tests cover only the canonical `184175a` baseline codebase.

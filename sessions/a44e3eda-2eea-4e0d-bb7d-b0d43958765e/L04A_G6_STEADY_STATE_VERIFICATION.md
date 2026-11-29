# Stage L04A-G6 Phase E — Post-Synchronization Steady-State Verification

- **Stage / Phase:** `L04A-G6` / `Phase E (Steady-State Acceptance)`
- **Execution Owner Session:** `a44e3eda-2eea-4e0d-bb7d-b0d43958765e`
- **Repository:** `QuanCters/weback-android`
- **Landed `origin/main` Commit:** `d52d685de768cf187d7156a925e825f17ea91111` (unchanged)
- **Sole Parent Commit:** `6f67aff9e04faa88a01f83eaf5d960802e14665a`
- **Landed Tree SHA:** `7f31920ee61f43219b85da753febbe5b6ad2d8b1`
- **Repository Variable State Consumed:**
  - `APPROVED_POLICY_SHA256 = 84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24`
  - `TRANSITION_AUTHORIZATION = <unset>`

---

## 1. Authoritative Steady-State Run (`ci-46149476856-2`)

- **Workflow Run:** `Verification Harness CI` — Run `46149476856`, Attempt `2` (rerun of successful `main` push run on unchanged `d52d685de768cf187d7156a925e825f17ea91111`; Attempt `1` transition evidence preserved separately)
- **Job ID:** `140995636982` (`Candidate Verification Lane`, `conclusion: success`, duration `18m13s`)
- **URL:** `https://github.com/QuanCters/weback-android/actions/runs/46149476856`

### Resolved Context Verified from CI Log (`job_140995636982.log:389-399`)
- `TRANSITION_AUTHORIZATION`: empty (retired grant deleted; zero dependency)
- `APPROVED_POLICY_SHA256`: `84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24`
- `event_name`: `push`
- `run_id`: `ci-46149476856-2`
- `candidate_sha`: `d52d685de768cf187d7156a925e825f17ea91111`
- `base_sha`: `6f67aff9e04faa88a01f83eaf5d960802e14665a`
- `policy_file`: `policies/checks.json` *(Zero fallback to `policies/checks.baseline.json`)*
- `expected_policy_sha256`: `84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24`
- `is_transition`: `False`
- `expected_required_checks`: `15` unique checks (`spec-hygiene`, `harness-selftests`, `gradle-wrapper-validation`, `android-lint`, `android-unit-tests`, `android-build`, `apk-validation`, `pilot-android-lint`, `pilot-android-unit-tests`, `pilot-android-build`, `pilot-apk-validation`, `local-android-lint`, `local-android-unit-tests`, `local-android-build`, `local-apk-validation`)

---

## 2. Authoritative 15-Check Steady-State Results (`ci-46149476856-2/report.json`)

- **Downloaded Candidate Report:** `/home/quan/.gemini/antigravity-cli/brain/a44e3eda-2eea-4e0d-bb7d-b0d43958765e/scratch/steady-state-46149476856-attempt2/evidence/ci-46149476856-2/report.json`
- **Report SHA-256:** `b52160c271cb9bb39b0235db25fc33039c0662c7df0265bfe2505abb417513f5`
- **Lane / Verdict:** `lane = candidate`, `verdict = PASS`, `15/15 PASS`
- **CI `Authoritative Evidence Audit`:** `Evidence Audit PASSED for artifacts/verification/ci-46149476856-2/report.json`
- **Local Independent Re-Audit (`env -u TRANSITION_AUTHORIZATION` + `evidence.py --require-candidate`):** `Evidence Audit PASSED`

| # | Check ID | Status | Duration (s) | Structured Metrics |
|---:| :--- | :---: | ---: | :--- |
| 1 | `spec-hygiene` | `PASS` | 0.1815 | — |
| 2 | `harness-selftests` | `PASS` | 15.8375 | `total=203, passed=203, failures=0, errors=0, skipped=0` |
| 3 | `gradle-wrapper-validation` | `PASS` | 0.0409 | — |
| 4 | `android-lint` | `PASS` | 69.8078 | — |
| 5 | `android-unit-tests` | `PASS` | 92.9071 | `total=243, passed=243, failures=0, errors=0, skipped=0` |
| 6 | `android-build` | `PASS` | 26.7818 | — |
| 7 | `apk-validation` | `PASS` | 6.4014 | `offline` policy (`com.weback.robot`) |
| 8 | `pilot-android-lint` | `PASS` | 106.0347 | — |
| 9 | `pilot-android-unit-tests` | `PASS` | 99.5034 | `total=243, passed=243, failures=0, errors=0, skipped=0` |
| 10 | `pilot-android-build` | `PASS` | 25.6322 | — |
| 11 | `pilot-apk-validation` | `PASS` | 5.2392 | `pilot` policy (`com.weback.robot.pilot`) |
| 12 | `local-android-lint` | `PASS` | 71.8612 | — |
| 13 | `local-android-unit-tests` | `PASS` | 55.3731 | `total=156, passed=156, failures=0, errors=0, skipped=0` |
| 14 | `local-android-build` | `PASS` | 23.2465 | — |
| 15 | `local-apk-validation` | `PASS` | 5.5373 | `local` policy (`com.weback.robot.local`) |

### Non-Authoritative Diagnostic Lane Note
- Because `is_transition = false`, workflow steps `Run Diagnostic Proposed Checks` (`--lane fast --config policies/checks.json`, `ci-46149476856-2-diagnostic/report.json`, `sha256: d4d872d2a9b48750140597e0be2221fda5e0e70ddcce89fa9201efa91aaafe6b`, `Verdict: PASS`) and `Audit Diagnostic Android Evidence Report` (`Evidence Audit PASSED`) executed as designed. These diagnostic steps are strictly supplemental and do not replace the authoritative `candidate`-lane `15/15` report above.

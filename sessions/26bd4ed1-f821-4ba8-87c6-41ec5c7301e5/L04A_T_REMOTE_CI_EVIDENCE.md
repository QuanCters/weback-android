# Stage L04A-T Authoritative Remote Transition CI Evidence

- **Pull Request:** `#22` (`https://github.com/QuanCters/weback-android/pull/22`, `isDraft: true`, `state: OPEN`)
- **PR Head / Base:** `0a732564935a7828712ce91db5c1f2315c090107` (tree `7f31920ee61f43219b85da753febbe5b6ad2d8b1`) -> `main` (`6f67aff9e04faa88a01f83eaf5d960802e14665a`)
- **Workflow Run:** `Verification Harness CI` — Run `46146340518` (`https://github.com/QuanCters/weback-android/actions/runs/46146340518`)

## 1. Attempt History (Preserved)

1. **Attempt `1` (`failure`, preserved in `scratch/remote-ci-46146340518/run_meta_attempt1.json` & `run_full_attempt1.log`):**
   - Failed in `Pre-warm Gradle Dependencies` after 1m 13s due to external transient network `IOException` during Robolectric JAR download (`java.lang.AssertionError at MavenArtifactFetcher.java:129` -> `AbstractFuture.java:596` -> `HttpURLConnection.java:2034`).
   - Re-ran failed job cleanly without modifying the frozen candidate commit (`gh run rerun 46146340518 --failed`).

2. **Attempt `2` (`success`, `run_id: ci-46146340518-2`, `job: 140983857339`):**
   - `Compute CI Verification Context` (`transition.py resolve-context`):
     - `run_id`: `ci-46146340518-2`
     - `is_transition`: `True`
     - `policy_file`: `policies/checks.json`
     - `expected_policy_sha256`: `84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24`
     - `candidate_sha`: `0a732564935a7828712ce91db5c1f2315c090107`
     - `base_sha`: `6f67aff9e04faa88a01f83eaf5d960802e14665a`
     - `expected_required_checks`: all 15 unique checks from `policies/checks.json`
   - `Run Candidate Verification Lane`: **PASS** (`15/15`, `lane: candidate`, `Verdict: PASS`, 9m 49s)
   - `Run Diagnostic Proposed Checks` & `Audit Diagnostic Android Evidence Report`: **`skipped` as designed** (`if: steps.context.outputs.is_transition == 'false'`) — zero required-check skips.
   - `Authoritative Evidence Audit (Approved Policy Enforcement)`: **`Evidence Audit PASSED for artifacts/verification/ci-46146340518-2/report.json`**

## 2. Downloaded Remote Report Audit (`ci-46146340518-2/report.json`)

- **Downloaded Path:** `/home/quan/.gemini/antigravity-cli/brain/26bd4ed1-f821-4ba8-87c6-41ec5c7301e5/scratch/remote-ci-46146340518/evidence_attempt2/ci-46146340518-2/report.json`
- **Raw SHA-256:** `00496bcc13f7d2639f6c926489b42c71922fe23fa72c2bde7a2aed6e2cadb7c6`
- **Local Re-Audit via Unchanged `evidence.py --require-candidate`:** **`Evidence Audit PASSED`**
- **Environment:** Python `3.12.16`, `Linux-7.0.0-1020-azure-x86_64-with-glibc2.43`

| # | Check ID | Status | Duration (s) | Structured Metrics |
|---:| :--- | :---: | ---: | :--- |
| 1 | `spec-hygiene` | `PASS` | 0.18 | — |
| 2 | `harness-selftests` | `PASS` | 15.53 | `total=203, passed=203, failures=0, errors=0, skipped=0` |
| 3 | `gradle-wrapper-validation` | `PASS` | 0.04 | — |
| 4 | `android-lint` | `PASS` | 68.16 | — |
| 5 | `android-unit-tests` | `PASS` | 88.34 | `total=243, passed=243, failures=0, errors=0, skipped=0` |
| 6 | `android-build` | `PASS` | 26.46 | — |
| 7 | `apk-validation` | `PASS` | 6.47 | `offline` policy |
| 8 | `pilot-android-lint` | `PASS` | 102.96 | — |
| 9 | `pilot-android-unit-tests` | `PASS` | 97.15 | `total=243, passed=243, failures=0, errors=0, skipped=0` |
| 10 | `pilot-android-build` | `PASS` | 25.09 | — |
| 11 | `pilot-apk-validation` | `PASS` | 5.31 | `pilot` policy |
| 12 | `local-android-lint` | `PASS` | 70.08 | — |
| 13 | `local-android-unit-tests` | `PASS` | 55.10 | `total=156, passed=156, failures=0, errors=0, skipped=0` |
| 14 | `local-android-build` | `PASS` | 22.60 | — |
| 15 | `local-apk-validation` | `PASS` | 5.25 | `local` policy |

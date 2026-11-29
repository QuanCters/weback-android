# Stage L04A-T Authoritative Local 15-Check Transition Verification

- **Run ID:** `l04a-t-local-transition-15`
- **Lane:** `candidate` (`--event-name pull_request`, `--config policies/checks.json`)
- **Transition Context (`transition.py resolve-context`):**
  - `is_transition`: `True`
  - `policy_file`: `policies/checks.json`
  - `expected_policy_sha256`: `84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24`
  - `candidate_sha`: `0a732564935a7828712ce91db5c1f2315c090107`
  - `candidate_tree_sha`: `7f31920ee61f43219b85da753febbe5b6ad2d8b1`
  - `base_sha`: `6f67aff9e04faa88a01f83eaf5d960802e14665a`
  - `APPROVED_POLICY_SHA256`: `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4`
  - `TRANSITION_AUTHORIZATION`: V2 proposal (`sha256: d57d1335a35a1a9bd07ac93264ac8939a68e49f7888e272e2d4b226a76594963`)
- **Report Path:** `/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04a/artifacts/verification/l04a-t-local-transition-15/report.json`
- **Report Raw SHA-256:** `d2d8d8baf242cbdd4d8356fae8b2107820847ea62eb0a66cea24d892c9903340`
- **Verdict:** **`PASS` (`15/15`)**
- **Authoritative `evidence.py --require-candidate` Result:** **`Evidence Audit PASSED`**

## Check Breakdown (`15/15 PASS`)

| # | Check ID | Status | Duration (s) | Structured Metrics |
|---:| :--- | :---: | ---: | :--- |
| 1 | `spec-hygiene` | `PASS` | 0.21 | — |
| 2 | `harness-selftests` | `PASS` | 17.73 | `total=203, passed=203, failures=0, errors=0, skipped=0` |
| 3 | `gradle-wrapper-validation` | `PASS` | 0.06 | — |
| 4 | `android-lint` | `PASS` | 17.96 | — |
| 5 | `android-unit-tests` | `PASS` | 121.38 | `total=243, passed=243, failures=0, errors=0, skipped=0` |
| 6 | `android-build` | `PASS` | 20.13 | — |
| 7 | `apk-validation` | `PASS` | 6.45 | `offline` policy (`app-debug.apk`) |
| 8 | `pilot-android-lint` | `PASS` | 19.90 | — |
| 9 | `pilot-android-unit-tests` | `PASS` | 144.04 | `total=243, passed=243, failures=0, errors=0, skipped=0` |
| 10 | `pilot-android-build` | `PASS` | 24.61 | — |
| 11 | `pilot-apk-validation` | `PASS` | 7.06 | `pilot` policy (`app-pilot.apk`) |
| 12 | `local-android-lint` | `PASS` | 22.85 | — |
| 13 | `local-android-unit-tests` | `PASS` | 95.40 | `total=156, passed=156, failures=0, errors=0, skipped=0` |
| 14 | `local-android-build` | `PASS` | 21.99 | — |
| 15 | `local-apk-validation` | `PASS` | 6.70 | `local` policy (`app-local.apk`) |

## Fresh Post-Run JUnit Identity Verification

- `testDebugUnitTest`: `243/243` (`0` missing of `241` baseline identities, `0` failures/errors/skipped)
- `testPilotUnitTest`: `243/243` (`0` missing of `241` baseline identities, `0` failures/errors/skipped)
- `testLocalUnitTest`: `156/156` (`0` missing of `148` eligible baseline identities, `0` excluded cloud leaks, `0` failures/errors/skipped)

# Stage L04A Policy Transition Diff & Verification Lane Audit

- **Canonical Base (`origin/main`):** `6f67aff9e04faa88a01f83eaf5d960802e14665a` (tree `28a074248ac52487a51647f81ad2dfa103f12120`)
- **Final Candidate HEAD:** `0a732564935a7828712ce91db5c1f2315c090107` (tree `7f31920ee61f43219b85da753febbe5b6ad2d8b1`)

## 1. Policy SHA-256 Digest Transition

| File | Role | Check Count | SHA-256 |
| :--- | :--- | :---: | :--- |
| `policies/checks.baseline.json` | Retiring baseline policy (`--lane candidate` pre-activation) | 11 | `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4` |
| `policies/checks.json` | Proposed expanded T4 canonical policy | 15 | `84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24` |

## 2. Exact Structural Policy Diff (`6f67aff9..0a732564`)

1. **`policies/checks.baseline.json` (7 -> 11 checks):**
   - Retains the `7` original baseline checks, binds `apk-validation` explicitly to `["python3", "verification/checks/apk_validator.py", "--connectivity-policy", "offline"]`, updates offline descriptions cleanly, and preserves the `4` pilot checks (`pilot-android-lint`, `pilot-android-unit-tests`, `pilot-android-build`, `pilot-apk-validation`) added on `origin/main` in `policies/checks.json` (`22436b1` was the older 7-check baseline; updating `checks.baseline.json` to `fd870ee6...` aligns baseline validation with `origin/main`'s 11-check `checks.json`).
2. **`policies/checks.json` (11 -> 15 checks):**
   - Retains all `11` baseline checks identically (`checks[0..10]` match `checks.baseline.json` `fd870ee6...` byte-for-byte in structure and commands).
   - Appends exactly `4` required `local-*` checks:
     1. `local-android-lint` (`./gradlew lintLocal --no-daemon`, timeout 300s)
     2. `local-android-unit-tests` (`python3 -m verification.checks.gradle_test_adapter --task testLocalUnitTest --results-dir app/build/test-results/testLocalUnitTest`, timeout 180s)
     3. `local-android-build` (`./gradlew assembleLocal --no-daemon`, timeout 300s)
     4. `local-apk-validation` (`python3 verification/checks/apk_validator.py --connectivity-policy local`, timeout 60s)
3. **Transition State Machine Protection:** `.github/workflows/ci.yml`, `verification/run.py`, `verification/checks/transition.py`, `verification/checks/evidence.py`, and `verification/schemas/checks.schema.json` have **0 lines modified**.

## 3. Three-Way Distinction of Verification Executions on `0a732564`

1. **Authoritative Baseline 11-Check Verification (`l04a-final-baseline-11`):**
   - Command: `APPROVED_POLICY_SHA256=fd870ee6... python3 verification/run.py --lane candidate --base-ref origin/main --run-id l04a-final-baseline-11`
   - Outcome: **PASS** (`11/11` checks, `policy_sha256=fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4`); independent `evidence.py --require-candidate` audit **PASSED** (`report.json` SHA-256 `3c42b141cd8a044b858718644146e81f734233c923bd1d51d5037538d9ebd299`).
2. **Proposed 15-Check Technical Diagnostic Verification (`l04a-final-proposed-15-diag`):**
   - Command: `python3 verification/run.py --lane fast --config policies/checks.json --base-ref origin/main --run-id l04a-final-proposed-15-diag`
   - Outcome: **PASS** (`15/15` checks, `policy_sha256=84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24`, `report.json` SHA-256 `b049015d8952060bc3e7a8bd20832a81cb9674db51c420b951abc4d28ff33fdd`).
   - Classification: **Technical diagnostic only — NOT formal G4 transition acceptance** (executed in `--lane fast` without `TRANSITION_AUTHORIZATION`).
3. **Future Authorized 15-Check Transition Verification (Pending Human Activation):**
   - Executes on protected CI (`pull_request` + post-squash `push`) strictly after dual PO/Lead approval and setting GitHub repository variable `vars.TRANSITION_AUTHORIZATION` to the candidate-bound JSON in `L04A_TRANSITION_AUTHORIZATION_PROPOSAL.json`.

# Stage L04A Human Activation Guide (G4 Transition Authorization)

> [!CAUTION]
> Do NOT modify candidate code after setting `TRANSITION_AUTHORIZATION` or before merge: any commit change alters `candidate_sha` and `candidate_tree_sha`, causing `verification/checks/transition.py` to fail closed.

## 1. Bound Coordinates

- **PR Branch:** `feature/loc-001-l04a-t4-variant-separation`
- **Target Base Branch:** `main` (`6f67aff9e04faa88a01f83eaf5d960802e14665a`)
- **Final Candidate Commit (`candidate_sha`):** `0a732564935a7828712ce91db5c1f2315c090107`
- **Final Candidate Tree (`candidate_tree_sha`):** `7f31920ee61f43219b85da753febbe5b6ad2d8b1`
- **Retiring Baseline Policy (`policies/checks.baseline.json`):** `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4`
- **Canonical Proposed Policy (`policies/checks.json`):** `84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24`

## 2. Pre-Merge Human Approval & CI Activation Steps

1. Confirm dual Product Owner + Lead Maintainer approval of:
   - Candidate PR diff `6f67aff9e04faa88a01f83eaf5d960802e14665a..0a732564935a7828712ce91db5c1f2315c090107`
   - Independent review report (`L04A_INDEPENDENT_PRE_AUTHORIZATION_REVIEW.md`)
   - Policy diff (`L04A_POLICY_TRANSITION_DIFF_AUDIT.md`) & DEX reconciliation (`L04A_APK_DEX_ISOLATION_REPORT.md`, including `Lcom/weback/robot/core/PilotUiWorkflow`)
2. Push branch `feature/loc-001-l04a-t4-variant-separation` at `0a732564935a7828712ce91db5c1f2315c090107` and open/update PR against `main`.
3. Set GitHub Actions repository variable `TRANSITION_AUTHORIZATION` to the exact contents of `L04A_TRANSITION_AUTHORIZATION_PROPOSAL.json`:
   ```json
   {
     "candidate_sha": "0a732564935a7828712ce91db5c1f2315c090107",
     "target_base_sha": "6f67aff9e04faa88a01f83eaf5d960802e14665a",
     "candidate_tree_sha": "7f31920ee61f43219b85da753febbe5b6ad2d8b1",
     "canonical_policy_sha256": "84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24",
     "required_checks": [
       "spec-hygiene",
       "harness-selftests",
       "gradle-wrapper-validation",
       "android-lint",
       "android-unit-tests",
       "android-build",
       "apk-validation",
       "pilot-android-lint",
       "pilot-android-unit-tests",
       "pilot-android-build",
       "pilot-apk-validation",
       "local-android-lint",
       "local-android-unit-tests",
       "local-android-build",
       "local-apk-validation"
     ]
   }
   ```
   *(Keep `vars.APPROVED_POLICY_SHA256` at `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4` until post-merge CI completes.)*
4. Trigger / observe the authorized PR workflow run (`15/15` checks + strict `evidence.py --require-candidate`).

## 3. Merge & Mandatory Post-Merge Variable Synchronization (`G6` -> before `L04B`)

1. Squash-merge PR into `main` (resulting `main` tree SHA MUST equal `7f31920ee61f43219b85da753febbe5b6ad2d8b1` for `test_08` post-squash transition verification to pass on `push`).
2. Confirm post-merge `main` push CI passes all `15/15` checks.
3. Update GitHub repository variables strictly AFTER post-merge `main` CI passes:
   - Set `vars.APPROVED_POLICY_SHA256` = `84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24`
   - Clear / delete `vars.TRANSITION_AUTHORIZATION`
4. Record G4/G6 completion and mark `AC-509.1` `VERIFIED` prior to unlocking Stage `L04B` (`Task 6`).

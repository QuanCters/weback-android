# Formal G5 Independent Review — `LOC-001` Stage `L04A` (`L04A-T`)

- **Reviewer Session:** `84980f0b-77bf-4be7-9ac6-eb6ceb3a2f82` (Read-Only `research` subagent)
- **Prior Pre-Authorization Review Session:** `3ea170ec-07b8-4439-9cb7-4eae3944e2a6` (`APPROVED_FOR_TRANSITION_PROPOSAL` — distinct pre-auth gate)
- **Verdict:** **`G5_ENDORSED_READY_FOR_G6_MERGE_APPROVAL`**

---

## 1. Bound Candidate & Transition Provenance

| Parameter | Verified Value |
|---|---|
| Worktree | `/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04a` (clean `git status --porcelain=v1`; root checkout untouched at `51bdd70d0314a1bdf3a13a670ec5d418fc74879b`) |
| Branch | `feature/loc-001-l04a-t4-variant-separation` |
| `candidate_sha` | `0a732564935a7828712ce91db5c1f2315c090107` |
| `candidate_tree_sha` | `7f31920ee61f43219b85da753febbe5b6ad2d8b1` |
| `parent_sha` | `e591f466f9efe3f81452348ce945d565c3410e76` |
| `target_base` (`origin/main`) | `6f67aff9e04faa88a01f83eaf5d960802e14665a` (tree `28a074248ac52487a51647f81ad2dfa103f12120`) |
| `canonical_policy_sha256` (`policies/checks.json`, 15 checks) | `84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24` |
| Baseline / Retiring Policy (`policies/checks.baseline.json`, 11 checks) | `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4` |
| Draft PR | `#22` (`https://github.com/QuanCters/weback-android/pull/22`), `state=OPEN`, `isDraft=true`, `mergeable=MERGEABLE`, `mergeStateStatus=CLEAN`, `headRefOid=0a732564935a7828712ce91db5c1f2315c090107`, `baseRefName=main` |
| Remote CI Run ID & Attempt | Run `46146340518`, Attempt `2` (`run_id=ci-46146340518-2`, job `140983857339`, `conclusion=success`) |
| Authoritative Local Report SHA-256 | `d2d8d8baf242cbdd4d8356fae8b2107820847ea62eb0a66cea24d892c9903340` (`/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04a/artifacts/verification/l04a-t-local-transition-15/report.json`) |
| Authoritative Remote CI Report SHA-256 | `00496bcc13f7d2639f6c926489b42c71922fe23fa72c2bde7a2aed6e2cadb7c6` (`/home/quan/.gemini/antigravity-cli/brain/26bd4ed1-f821-4ba8-87c6-41ec5c7301e5/scratch/remote-ci-46146340518/evidence_attempt2/ci-46146340518-2/report.json`) |

---

## 2. Direct Verification Findings by G5 Criterion

### 2.1 Protected-File & Policy Transition Correctness (`6f67aff9..0a732564`)
- `git diff --name-only 6f67aff9..0a732564 -- .github verification docs specs AGENTS.md gradle policies` returns strictly the 5 approved Task 5 paths (`specs/changes/LOC-001/tasks.md:66-78`):
  1. `policies/checks.baseline.json`
  2. `policies/checks.json`
  3. `specs/changes/LOC-001/traceability.json`
  4. `verification/checks/apk_validator.py`
  5. `verification/selftests/test_apk_validator.py`
- Zero changes to `.github/workflows/ci.yml`, `verification/run.py`, `verification/checks/{transition,evidence,spec_validator,gradle_test_adapter,test_adapter}.py`, `docs/`, `specs/constitution.md`, `specs/tech-stack.md`, `specs/changes/LOC-001/*.md`, `AGENTS.md`, or `gradle/`.
- `policies/checks.baseline.json` (`fd870ee6...`, 11 checks) is byte-for-byte identical to `6f67aff9:policies/checks.json`, retiring `6f67aff9:policies/checks.baseline.json` (`e688b6fef22290281facf91d26f42ae53ff527ca7f6b599a750d24d66873985e`).
- `policies/checks.json` (`84b500ca...`, 15 checks) preserves `checks[0:11]` identically to `policies/checks.baseline.json` and appends strictly `local-android-lint`, `local-android-unit-tests`, `local-android-build`, and `local-apk-validation`.

### 2.2 External V2 Authorization Binding & Variable Discipline
- Rejected V1 proposal (`L04A_TRANSITION_AUTHORIZATION_PROPOSAL.json`, `sha256: e06e279df88ec07b9ebacb3e123476ddf71669c681fbdfe92627e3fc2712ee52`, 5 keys lacking `policy_file` and `retired_policies`) and its `BLOCKED` record (`L04A_T_HUMAN_AUTHORIZATION_RECORD.md`) are preserved untouched.
- Approved V2 proposal (`L04A_TRANSITION_AUTHORIZATION_PROPOSAL_V2.json`, `sha256: d57d1335a35a1a9bd07ac93264ac8939a68e49f7888e272e2d4b226a76594963`) includes all 7 required fields: `candidate_sha`, `target_base_sha`, `candidate_tree_sha`, `canonical_policy_sha256`, `policy_file="policies/checks.json"`, 15 unique `required_checks`, and `retired_policies=["e688b6fef22290281facf91d26f42ae53ff527ca7f6b599a750d24d66873985e", "fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4"]`.
- `L04A_T_HUMAN_AUTHORIZATION_RECORD_V2.md` and `L04A_T_ACTIVATION_EVIDENCE.json` match live GitHub repository variables (`gh -R QuanCters/weback-android variable list`):
  - `APPROVED_POLICY_SHA256` remains untouched at `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4`.
  - `TRANSITION_AUTHORIZATION` raw SHA-256 = `cfa5fe41e9db9b0487974dd03fc2881e90dffe0beea8dbd1b4200e1e35f88dd4` and is semantically equal to V2 JSON (`== V2` True).
- `transition.validate_transition_authorization` passes (`True, []`) for both `pull_request` and simulated single-parent squash `push` (`parent_shas=[6f67aff9...]`, `tree_sha=7f31920e...`).

### 2.3 Authoritative Local & Remote 15-Check Reports
- **Local (`l04a-t-local-transition-15`):** `lane=candidate`, `verdict=PASS`, `15/15 PASS`, `harness-selftests=203/203`, `android-unit-tests=243/243`, `pilot-android-unit-tests=243/243`, `local-android-unit-tests=156/156`, 0 failures/errors/skipped; all 15 `log_sha256` hashes match disk logs.
- **Remote CI (`ci-46146340518-2`, Run `46146340518` Attempt `2`):**
  - Attempt `1` preserved in `run_meta_attempt1.json` & `run_full_attempt1.log` (failed in `Pre-warm Gradle Dependencies` on external transient Robolectric `MavenArtifactFetcher.java:129` -> `HttpURLConnection.java:2034` `IOException`; rerun with zero code edits).
  - Attempt `2` `run_full_attempt2.log`: `transition.py resolve-context` resolved `is_transition=True`, `policy_file=policies/checks.json`, `expected_policy_sha256=84b500ca...`, `Run Candidate Verification Lane` executed `15/15 PASS` cleanly (`local-android-lint`, `local-android-unit-tests`, `local-android-build` freshly executed on runner), diagnostic-only steps skipped as designed (`is_transition == 'false'`), and `Authoritative Evidence Audit` logged `Evidence Audit PASSED for artifacts/verification/ci-46146340518-2/report.json`.
  - Downloaded `ci-46146340518-2/report.json` (`sha256: 00496bcc...`): `lane=candidate`, `verdict=PASS`, `15/15 PASS`, `203`, `243`, `243`, `156`, all 15 `log_sha256` verified against downloaded logs.
- **Independent Read-Only Audit:** Running `evidence.verify_evidence_report(..., require_candidate=True, transition_auth=live_ta, ...)` inside `.worktrees/loc-001-l04a` returned `ok=True, errs=[]` for **both** local and remote reports.

### 2.4 Source-Set, Multi-DEX, JUnit Identity, Non-Fallback & Negative Oracle Evidence
- **Composition Root & Variant Isolation:** Verified directly in `WeBackApplication.kt`, `MainActivity.kt`, `AppContainer.kt`, `OfflineAppContainer.kt`, `PilotCapabilityBridge.kt`, `VariantAppContainerFactory.kt` (`debug`/`pilot` -> `DefaultPilotContainer`; `local`/`release` -> `OfflineAppContainer` with `pilotCapabilityBridge = null`), `app/build.gradle.kts`, `app/src/local/AndroidManifest.xml` (`INTERNET` only), `app/src/local/res/values/strings.xml`, and `PilotDeviceAcceptanceInstrumentationTest.kt` (container reference updates only; assertions intact).
- **Direct Built-APK Multi-DEX Verification (`apk_validator.py` on `0a732564` APKs):**
  - `offline` (`app-debug.apk`): 12 DEX, 13,786 unique classes, 826 `Lcom/weback/robot/`, 427 cloud hits, 0 `LOCAL_LIVE_DEX_RULES`, 0 `PROHIBITED_DEX_PACKAGES` (`validate_apk` PASS).
  - `pilot` (`app-pilot.apk`): 12 DEX, 13,786 unique classes, 826 `Lcom/weback/robot/`, 427 cloud hits, 0 `LOCAL_LIVE_DEX_RULES`, 0 `PROHIBITED_DEX_PACKAGES` (`validate_apk` PASS).
  - `local` (`app-local.apk`): 10 DEX, 13,359 unique classes, 399 `Lcom/weback/robot/`, 0 cloud hits, 0 `LOCAL_LIVE_DEX_RULES`, 0 `PROHIBITED_DEX_PACKAGES` (`validate_apk` PASS).
  - `release` (`app-release-unsigned.apk`): 2 DEX, 13,358 unique classes, 399 `Lcom/weback/robot/`, 0 cloud hits, 0 `LOCAL_LIVE_DEX_RULES`, 0 `PROHIBITED_DEX_PACKAGES`.
  - `pilot \ local` = `427` descriptors (`0` uncovered by `CLOUD_PILOT_DEX_RULES`), `debug \ local == pilot \ local`, `local \ pilot = []`, `local \ release = []`, `release \ local = []`.
  - `Lcom/weback/robot/core/PilotUiWorkflow` rule reconciled and enforced alongside preserved `Lcom/weback/robot/PilotUiWorkflow` per `design.md:37,44` and `L04A_S_SOURCE_OWNERSHIP_INVENTORY.json:49,62-63`.
- **Direct JUnit XML Identity Verification (`app/build/test-results/` vs `L04A_S_JUNIT_IDENTITY_MAPPING.json`):**
  - `testDebugUnitTest`: `243/243` (`0/241` missing, `+2` `OfflineLocalMapActivityNavigationTest`).
  - `testPilotUnitTest`: `243/243` (`0/241` missing, `+2` `OfflineLocalMapActivityNavigationTest`).
  - `testLocalUnitTest`: `156/156` (`0/148` eligible missing, `0/93` excluded cloud identities leaked, `+2` `OfflineLocalMapActivityNavigationTest`, `+6` `testLocal/` in `LocalAppContainerTest`, `LocalBuildSeparationTest`, `LocalSourceSecurityScanTest`).
- **Local Behavioral Non-Fallback & Validator Oracles:**
  - `OfflineLocalMapActivityNavigationTest.kt` + `LocalAppContainerTest.kt` + `LocalBuildSeparationTest.kt` + `LocalSourceSecurityScanTest.kt` directly verify `OfflineAppContainer` lazy R1 provider seams, `Activity.recreate()`, zero-map EOF, error before/after MAP, and classpath/source isolation without weakening relocated `src/testCloudPilot/` suites.
  - Read-only `python3 -B -m unittest discover -s verification/selftests`: `203/203 OK` (`39/39` `test_apk_validator.py` incl. `3x3` standalone filename matrix); `python3 -B verification/checks/spec_validator.py`: `PASSED` across `86` markdown specs.
  - `L04A_VALIDATOR_NEGATIVE_ORACLE_EVIDENCE.json`: `9/9` single-fault mutants killed (`M1..M7`, incl. `M3`, `M3B`, `M3C`).

### 2.5 Traceability & Minor Findings Dispositions
- `specs/changes/LOC-001/traceability.json`: `AC-506.1` mapped to `local-apk-validation` (`VERIFIED`), `AC-506.2..AC-508.2` (`L04B`) mapped to `local-android-unit-tests` (`PLANNED`), `AC-509.1` (`PLANNED`), `AC-510.2..AC-510.3` / `TEST-LOCAL-523` (`NOT_RUN`); zero L04B production code anywhere in source or APK DEX.
- All three non-blocking Minor findings in `L04A_T_MINOR_FINDINGS_DISPOSITION.json` remain cleanly bounded:
  - **P0 (Critical):** None.
  - **P1 (Important):** None.
  - **Minor (3 non-blocking, accepted/tracked):**
    1. `MIN-L04A-01` (`specs/changes/LOC-001/traceability.json:9,203-204`): `status` header and `AC-506.1` `evidence_ref` retain frozen pre-authorization wording (`[local candidate verified; CI G4 TRANSITION_AUTHORIZATION pending]`), now superseded operationally by remote CI Run `46146340518` Attempt `2` `PASS`; keep `0a732564` untouched through G6 merge and close text alongside `AC-509.1` reconciliation before `L04B`.
    2. `MIN-L04A-02` (`app/build.gradle.kts:116`): shared `implementation(libs.okhttp)` remains per `t4-transition-proposal.md` §2.2 with 0 project callers or `CLOUD_PILOT_DEX_RULES` hits in `local`/`release`.
    3. `MIN-L04A-03` (`specs/changes/LOC-001/t4-transition-proposal.md:94`): frozen planning snapshot omits `core/PilotUiWorkflow`, closed via built-APK second DEX reconciliation and `apk_validator.py:75-76`.

---

## 3. G6 & Post-Merge Required Sequence (Outside Review Scope)

1. **G6 Merge:** Dual PO + Lead Maintainer approval followed by a **clean single-parent squash merge** of `0a732564935a7828712ce91db5c1f2315c090107` onto exact `main` `6f67aff9e04faa88a01f83eaf5d960802e14665a` (with zero intervening commits on `main`) so the resulting `main` commit has `parent == 6f67aff9...` and `tree == 7f31920ee61f43219b85da753febbe5b6ad2d8b1`.
2. **Post-Merge Sync (before `L04B`):** Confirm post-merge `main` `push` CI passes `15/15`, then update `vars.APPROVED_POLICY_SHA256` from `fd870ee6...` to `84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24` and clear `vars.TRANSITION_AUTHORIZATION`.

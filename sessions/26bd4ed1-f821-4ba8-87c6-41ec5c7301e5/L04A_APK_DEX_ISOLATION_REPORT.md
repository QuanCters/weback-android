# Stage L04A APK Multi-DEX & Variant Isolation Report

- **Evaluated Candidate Commit:** `0a732564935a7828712ce91db5c1f2315c090107` (tree `7f31920ee61f43219b85da753febbe5b6ad2d8b1`)
- **Audit Tool:** Multi-DEX parser (`parse_dex_classes`) & `$`-aware rule matcher (`matches_forbidden_dex_descriptor`) from `verification/checks/apk_validator.py` plus live `apk_validator.py` CLI invocations against built APKs (`scratch/final_l04a_audit.json`).

## 1. Built Artifact Inventory on `0a732564935a7828712ce91db5c1f2315c090107`

| Variant | Path | Size (bytes) | SHA-256 | DEX Files | Unique DEX Classes | `Lcom/weback/robot/` Classes | Cloud Rule Matches | `LOCAL_LIVE_DEX_RULES` Matches | `PROHIBITED_DEX_PACKAGES` Matches |
| :--- | :--- | ---: | :--- | :---: | ---: | ---: | ---: | :---: | :---: |
| `debug` (`offline`) | `app/build/outputs/apk/debug/app-debug.apk` | 25,707,431 | `c60f8a408f3f1883b018baabc2ae6e9d1f14f2791b5922abcf7435467376d9f4` | `classes.dex`..`classes12.dex` (12) | 13,786 | 826 | 427 | 0 | 0 |
| `pilot` (`pilot`) | `app/build/outputs/apk/pilot/app-pilot.apk` | 25,707,491 | `ceb2944e263fb56e5250ffbcb059e4712d88c728ecfd9ef006948d84567a789b` | `classes.dex`..`classes12.dex` (12) | 13,786 | 826 | 427 | 0 | 0 |
| `local` (`local`) | `app/build/outputs/apk/local/app-local.apk` | 24,788,275 | `b83787fdb6d968bfd3c2543d4cc707e63a9f7f66521e898c8c0044bcc5457b09` | `classes.dex`..`classes10.dex` (10) | 13,359 | 399 | 0 | 0 | 0 |
| `release` (offline-equivalent) | `app/build/outputs/apk/release/app-release-unsigned.apk` | 19,995,830 | `05e1a60e086b62d0f4211a0f23acf3f5a9c26f7a2af3633987b723c854015e95` | `classes.dex`..`classes2.dex` (2) | 13,358 | 399 | 0 | 0 | 0 |
| `pilot` `androidTest` | `app/build/outputs/apk/androidTest/pilot/app-pilot-androidTest.apk` | compiled (`assemblePilotAndroidTest`) | `0f2b6e40ddc4e8eb5a7144bd49f4f991ffdee1b8bed433e972c2ba0dd337928b` | — | — | — | — | — | — |

## 2. Second DEX Reconciliation & Set-Difference Equivalence

- `debug \ local` = `427` descriptors (`uncovered_debug_only = []` -> **427/427 covered**, 100.0%)
- `pilot \ local` = `427` descriptors (`uncovered_pilot_only = []` -> **427/427 covered**, 100.0%)
- `local \ pilot` = `0` (`extra_in_local_vs_pilot = []`)
- `local \ release` = `0` (`local_minus_release = []`) and `release \ local` = `0` (`release_minus_local = []`): `local` and `release` compile the exact same `399` `Lcom/weback/robot/...` descriptors.
- `debug \ pilot` = `0` and `pilot \ debug` = `0`: `debug` and `pilot` compile the exact same `826` `Lcom/weback/robot/...` descriptors (`399` shared + `427` cloud-only).
- **Zero False Positives:** `CLOUD_PILOT_DEX_RULES` produces `0` matches across all `399` shared project descriptors in `app-local.apk` and `app-release-unsigned.apk`.
- **`PilotUiWorkflow` Rule Audit:**
  - `Lcom/weback/robot/PilotUiWorkflow`: preserved original root rule (`pilot_hits=0, local_hits=0, release_hits=0`).
  - `Lcom/weback/robot/core/PilotUiWorkflow`: active core stem rule (`pilot_hits=1, local_hits=0, release_hits=0`), matching `Lcom/weback/robot/core/PilotUiWorkflow;` in `debug`/`pilot` and `0` in `local`/`release`.
- **Other Preserved Zero-Hit Historical / File-Facade Rules (Retained Defense-in-Depth per `t4-transition-proposal.md:94-96`):**
  `Lcom/weback/robot/core/DefaultAppContainer`, `Lcom/weback/robot/core/PilotCapabilityBridgeImplKt`, `Lcom/weback/robot/security/AuthorizedPilotEndpointTrustPolicyKt`, `Lcom/weback/robot/security/ExternalPilotAuthorizationKt` (`0` false positives in `local`/`release`).

## 3. Positive & Cross-Variant Substitution CLI Verification (`apk_validator.py`)

| Check | `--connectivity-policy` | `--apk` | Exit Code | Outcome Summary |
| :--- | :--- | :--- | :---: | :--- |
| Positive `offline` | `offline` | `app/build/outputs/apk/debug/app-debug.apk` | `0` | PASS (`com.weback.robot`, minSdk 31, targetSdk 35) |
| Positive `pilot` | `pilot` | `app/build/outputs/apk/pilot/app-pilot.apk` | `0` | PASS (`com.weback.robot.pilot`, minSdk 31, targetSdk 35) |
| Positive `local` | `local` | `app/build/outputs/apk/local/app-local.apk` | `0` | PASS (`com.weback.robot.local`, minSdk 31, targetSdk 35) |
| Sub `offline <- pilot` | `offline` | `app/build/outputs/apk/pilot/app-pilot.apk` | `1` | Rejected: `Artifact substitution rejected` |
| Sub `offline <- local` | `offline` | `app/build/outputs/apk/local/app-local.apk` | `1` | Rejected: `Artifact substitution rejected` |
| Sub `pilot <- debug` | `pilot` | `app/build/outputs/apk/debug/app-debug.apk` | `1` | Rejected: `Artifact substitution rejected` |
| Sub `pilot <- local` | `pilot` | `app/build/outputs/apk/local/app-local.apk` | `1` | Rejected: `Artifact substitution rejected` |
| Sub `local <- debug` | `local` | `app/build/outputs/apk/debug/app-debug.apk` | `1` | Rejected: `Artifact substitution rejected` |
| Sub `local <- pilot` | `local` | `app/build/outputs/apk/pilot/app-pilot.apk` | `1` | Rejected: `Artifact substitution rejected` |

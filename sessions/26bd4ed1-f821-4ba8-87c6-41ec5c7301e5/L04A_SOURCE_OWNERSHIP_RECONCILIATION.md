# Stage L04A Source Ownership & Governance Reconciliation

- **Worktree:** `/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04a`
- **Branch:** `feature/loc-001-l04a-t4-variant-separation`
- **Canonical Base (`origin/main`):** `6f67aff9e04faa88a01f83eaf5d960802e14665a` (`LOC-001` rev `1.3.0` / `L04A-S`)
- **Final Candidate HEAD:** `0a732564935a7828712ce91db5c1f2315c090107` (tree `7f31920ee61f43219b85da753febbe5b6ad2d8b1`)

## 1. Variant Composition & Source-Set Partition Summary

Per merged `LOC-001` `design.md` and `docs/engineering/L04A_S_SOURCE_OWNERSHIP_INVENTORY.json`:

1. **Shared `app/src/main/java/com/weback/robot/`:**
   - `MainActivity.kt` & `WeBackApplication.kt`: decoupled from `DefaultAppContainer`, `pilotSessionController`, `pilotAuthorizationGate`, and `offlineMockPilotController`; optional Pilot UI/resume lifecycle delegates solely through `app.container.pilotCapabilityBridge` (`PilotCapabilityBridge?`, null in `local` and `release`).
   - `core/AppContainer.kt`: slimmed to shared interfaces (`AppContainer`, `AppContainerDependency`, simulator/map/UI dependencies) with zero cloud, OkHttp, WebSocket, Keystore, or `TokenStore` imports.
   - `core/OfflineAppContainer.kt`: offline/local `AppContainer` exposing `robotTransportProvider`, `localStreamSourceProvider`, `dependencyResolutionObserver`, and `pilotCapabilityBridge = null`.
   - `core/PilotCapabilityBridge.kt`: shared interface (`null` in `local`/`release`).
   - `ui/navigation/`, `ui/dashboard/`, `ui/map/`, `ui/theme/`, `domain/`, `data/`, `simulator/`, `protocol/local/LocalTelemetryStreamSource.kt`, `security/DiagnosticLogger.kt`, `security/SecretRedactor.kt`: retained shared across all variants.

2. **Cloud-Pilot Source Set `app/src/cloudPilot/java/com/weback/robot/` (wired solely to `debug` and `pilot` in `app/build.gradle.kts`):**
   - Contains relocated `app/pilot/PilotSessionController.kt`, `app/session/{DeviceInventoryRepository,SessionCoordinator}.kt`, `protocol/auth/*`, `protocol/inventory/*`, `protocol/pilot/*`, `protocol/ws/*`, `security/{AuthorizedPilotEndpointTrustPolicy,EndpointTrustPolicy,ExternalPilotAuthorization,KeystoreAeadTokenStore,PasswordDigestStrategy,PilotSanitizedExporter,TokenStore,UriValidator}.kt`, `ui/pilot/PilotReadinessSheet.kt`, plus `core/PilotAppContainer.kt` (`PilotAppContainer`, `DefaultPilotContainer`, `PilotContainerTestHooks`, `InMemoryMockTokenStore`, `NonPersistentSessionStore`, `PilotCapabilityBridgeImpl`, and relocated `PilotUiWorkflow`).

3. **Variant Container Factories & Local Variant Packaging:**
   - `app/src/debug/java/com/weback/robot/core/VariantAppContainerFactory.kt` -> `DefaultPilotContainer` (`buildType = "debug"`, `isPilotBuild = false`)
   - `app/src/pilot/java/com/weback/robot/core/VariantAppContainerFactory.kt` -> `DefaultPilotContainer` (`buildType = "pilot"`, `isPilotBuild = true`)
   - `app/src/local/java/com/weback/robot/core/VariantAppContainerFactory.kt` -> `OfflineAppContainer` (`pilotCapabilityBridge = null`)
   - `app/src/release/java/com/weback/robot/core/VariantAppContainerFactory.kt` -> `OfflineAppContainer` (`pilotCapabilityBridge = null`)
   - `app/src/local/AndroidManifest.xml` declares `android.permission.INTERNET` strictly for `com.weback.robot.local`; `app/src/local/res/values/strings.xml` sets variant label; `app/build.gradle.kts` adds `local` `buildType`, `localImplementation` Compose BOM/`ui-test-manifest` dependencies, and preserves `testBuildType = "pilot"`.

4. **Strict Stage Boundary Verification (`L04B` Not Started):**
   - `ReceiveOnlyTcpSource`, `LocalLanTrustPolicy`, and `LocalDiagnosticSanitizer` remain completely absent from `src/main/`, `src/local/`, `src/debug/`, `src/pilot/`, `src/release/`, and all compiled APK DEX inventories (`0` matches in built `debug`, `pilot`, `local`, `release` APKs).

## 2. `PilotUiWorkflow` Inventory Delta Governance Reconciliation

During mandatory second DEX reconciliation against compiled `debug` and `pilot` APKs, `PilotUiWorkflow` appeared under package `com.weback.robot.core`:
- Observed DEX descriptor in `debug`/`pilot`: `Lcom/weback/robot/core/PilotUiWorkflow;`
- Observed DEX matches in `local`/`release`: `0`

**Governance Ruling Against Merged `LOC-001` rev `1.3.0` (`6f67aff9`):**
- **Permitted Without Separate Normative Spec Amendment:**
  1. `specs/changes/LOC-001/design.md:37,44` (merged in `6f67aff9`) explicitly relocated `PilotUiWorkflow` out of `MainActivity.kt` into `core/PilotAppContainer.kt` (`PilotCapabilityBridgeImpl owning PilotUiWorkflow`).
  2. `docs/engineering/L04A_S_SOURCE_OWNERSHIP_INVENTORY.json:49,62-63` (merged in `6f67aff9`) explicitly specified destination `app/src/cloudPilot/java/com/weback/robot/core/PilotAppContainer.kt (inside PilotCapabilityBridgeImpl)` and recorded `"matching_rule_or_prefix": "Lcom/weback/robot/PilotUiWorkflow (plus target cloudPilot prefix/stem)"`.
  3. `specs/changes/LOC-001/requirements.md:86` (`AC-509.1`) and `specs/changes/LOC-001/t4-transition-proposal.md:117` mandate this exact second DEX reconciliation against built `L04A` APKs prior to G5/G6, and `specs/changes/LOC-001/tasks.md:76` authorizes updating `verification/checks/apk_validator.py`.
- Both rules are active in `verification/checks/apk_validator.py:75-76`, `verification/selftests/test_apk_validator.py:791-792`, `LocalBuildSeparationTest.kt`, and `LocalSourceSecurityScanTest.kt`:
  - Preserved original root rule: `Lcom/weback/robot/PilotUiWorkflow`
  - Added relocated core stem: `Lcom/weback/robot/core/PilotUiWorkflow`
- Result: `427/427` cloud-only descriptors matched (`0` uncovered), `0` false positives across `399` shared descriptors in `local` and `release`.

## 3. Protected Boundary Compliance

`git diff --name-only 6f67aff9e04faa88a01f83eaf5d960802e14665a..0a732564935a7828712ce91db5c1f2315c090107` shows **zero modifications** to `.github/`, `verification/run.py`, `verification/checks/{transition,evidence,spec_validator,gradle_test_adapter,test_adapter}.py`, `docs/`, `specs/constitution.md`, `specs/tech-stack.md`, `AGENTS.md`, `gradle/`, or any normative markdown files in `specs/changes/LOC-001/`. Only `specs/changes/LOC-001/traceability.json` was updated as authorized by `L04A`.

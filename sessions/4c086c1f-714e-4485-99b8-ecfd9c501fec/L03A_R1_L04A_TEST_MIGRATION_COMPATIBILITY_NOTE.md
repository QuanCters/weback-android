# Stage L03A-R1 — Read-Only `L04A` Test Migration Compatibility Note (`LocalMapActivityNavigationTest`)

- **Scope & Constraint:** Read-only planning compatibility note for future Stage `L04A` (`Task 5`). Zero test files were moved to `src/testCloudPilot/` or `src/testLocal/` and the frozen `45`-file `L04A` migration inventory in `specs/changes/LOC-001/design.md` §1.1 was **not** expanded or modified during `L03A-R1`.
- **Target Subject:** `app/src/test/java/com/weback/robot/ui/map/LocalMapActivityNavigationTest.kt` (added in Stage `L03A` on `54df3dd685a0913f3343bf37ea60285449486cee` and enhanced in `L03A-R1` after the `L01F2` frozen `45`-file inventory table was finalized).

---

## 1. Dependencies Introduced / Preserved by `L03A` & `L03A-R1`

`LocalMapActivityNavigationTest.kt` currently resides in common `app/src/test/java/` and references:

| Dependency / Type | Current Package (`src/main`) | `L04A` Destination Source-Set (`design.md` §1.1) | Impact on Future `testLocalUnitTest` Compilation |
|---|---|---|---|
| `DefaultAppContainer`, `AppContainerDependency` | `com.weback.robot.core` (`AppContainer.kt`) | `DefaultPilotContainer` / `PilotAppContainer` move to `src/cloudPilot/`; `AppContainer` + `OfflineAppContainer` + `AppContainerDependency` stay in `src/main/` | **Incompatible in `testLocal` if test directly constructs `DefaultAppContainer` / `DefaultPilotContainer`** |
| `AuthGateway`, `AuthCredentials`, `AuthResult` | `com.weback.robot.protocol.auth.*` (`AuthGateway`), `domain.model.*` | `protocol.auth.*` moves to `src/cloudPilot/`; `domain.model.*` stays in `src/main/` | **`AuthGateway` missing from `testLocal` classpath** |
| `DeviceInventoryGateway`, `InventoryFetchResult` | `com.weback.robot.protocol.inventory.*` | Moves to `src/cloudPilot/` | **`DeviceInventoryGateway` / `InventoryFetchResult` missing from `testLocal` classpath** |
| `RealtimeSessionTransport` | `com.weback.robot.protocol.ws.*` | Moves to `src/cloudPilot/` | **`RealtimeSessionTransport` missing from `testLocal` classpath** |
| `PilotModeState` | `com.weback.robot.domain.pilot.*` | `domain/pilot/*` remains in `src/main/` (`DomainPurityTest`), while `container.pilotSessionController` moves to `PilotAppContainer` / `PilotCapabilityBridge` | **`container.pilotAuthorizationGate`, `pilotSessionController`, `offlineMockPilotController` move behind `PilotAppContainer` in `src/cloudPilot/` (`OfflineAppContainer.pilotCapabilityBridge == null`)** |
| `RobotTransport`, `RobotCommand`, `RobotState`, `CommandResult`, `LocalTelemetryStreamSource`, `SyntheticReplayTelemetrySource`, `HoslamTestFixtures` | `com.weback.robot.*` | Stay in `src/main/` and common `src/test/` | **Compatible across `debug`, `pilot`, AND `local`!** |

Note also that **`AppContainerTest.kt`** (`3` baseline tests + `ac501_3_defaultAppContainerExposesProviderFactoryAndResolutionOracleSeams`) IS already in the frozen `45`-file `design.md` §1.1 inventory (`src/testCloudPilot/`, plus paired `LocalAppContainerTest` in `src/testLocal/`). **Wait for explicit PO/Lead T4 approval in future `L04A` to keep `ac501_3` provider & `AppContainerDependency` coverage in BOTH `DefaultPilotContainer` (`testCloudPilot`) AND `OfflineAppContainer` (`LocalAppContainerTest` in `src/testLocal`)!**

---

## 2. How `local` Variant Preserves the Non-Fallback Oracle Without Losing Coverage in `L04A`

In `L04A`, concrete cloud gateways (`AuthGateway`, `DeviceInventoryGateway`, `RealtimeSessionTransport`, `DefaultPilotContainer`) are deliberately removed from `local` (`app/src/local/` + `src/main/`) DEX/classpath (`AC-506.1`). The future `L04A` PR **must NOT simply move all of `LocalMapActivityNavigationTest` into `src/testCloudPilot/` and leave `local` without behavioral `AC-501.3` Activity non-fallback verification**, nor weaken assertions.

Instead, seek **explicit PO/Lead approval during the future `L04A` PR** (G2/T4 transition review — NOT executed here) for the following clean test partition / explicit JUnit XML mapping:

1. **Common Shared Behavioral Non-Fallback & Replay Navigation Suite (Remains in `app/src/test/java/com/weback/robot/ui/map/`, runs in ALL 3 variants: `testDebugUnitTest`, `testPilotUnitTest`, `testLocalUnitTest`):**
   - Uses `OfflineAppContainer` or `VariantAppContainerFactory` test hooks accepting `robotTransportProvider`, `localStreamSourceProvider`, and `dependencyResolutionObserver` (`AppContainerDependency`), verifying across valid replay (`recreate()`), zero-map clean EOF, codec error before MAP, codec error after valid MAP, and explicit `btn_back_to_simulator` / `onBackPressed`:
     - `delta(robotTransportProvider) == 0`
     - `delta(ROBOT_TRANSPORT resolved) == 0` (except `+1` legitimate `onCreate` `viewModel` factory lookup during `recreate()`)
     - `SpyRobotTransport.sendCommandCount == 0` until explicit user simulator click after back navigation
     - `app.container.pilotCapabilityBridge == null` when running under `local`/`release` offline container, or inactive/unauthorized when running under `debug`/`pilot`.
2. **Relocated Cloud-Spy Behavioral Oracle (`app/src/testCloudPilot/java/com/weback/robot/ui/map/`, explicit addendum to frozen 45-file `L04A` inventory requiring PO/Lead sign-off, runs in `testDebugUnitTest` & `testPilotUnitTest`):**
   - Keeps exact `AuthGateway` / `DeviceInventoryGateway` / `RealtimeSessionTransport` / `DefaultPilotContainer` provider, cached-resolution (`AUTH_GATEWAY`, `INVENTORY_GATEWAY`, `REALTIME_TRANSPORT`, `SESSION_COORDINATOR`, `INVENTORY_REPOSITORY`), operation-call, and `PilotModeState.OfflineDefault` assertions across all 4 Activity scenarios cleanly mapped in `gradle_test_adapter.py`.
3. **Structural Cloud Absence Verification in `local` (`app/src/testLocal/java/`, `LocalAppContainerTest`, `LocalBuildSeparationTest`, `apk-validation` `$`-aware DEX scan):**
   - Proves `com.weback.robot.local` has zero cloud gateways compiled or instantiated at runtime (`pilotCapabilityBridge == null`), alongside `ReceiveOnlyTcpBoundaryTest` (`TEST-LOCAL-516`, verifying `0` simulator/outbound writes during live TCP error/EOF/connect)!

---

## 3. Verification Preservation Invariant for `L04A`

- All `L03A-R1` JUnit test method IDs added to `AppContainerTest.kt`, `LocalMapRepositoryTest.kt`, and `LocalMapActivityNavigationTest.kt` MUST be accounted for 1-for-1 in `L04A` `gradle_test_adapter.py` XML identity verification (either identical ID in `testDebugUnitTest`/`testPilotUnitTest`/`testLocalUnitTest` or explicitly approved `1->N` mapping in the future `L04A` PR review).

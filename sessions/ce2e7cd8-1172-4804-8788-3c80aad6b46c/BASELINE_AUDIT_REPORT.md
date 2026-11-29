# Stage 0 — Baseline Audit Report (`weback-android`)

**Audit Date:** 2026-11-27  
**Repository:** `/home/quan/workspace/project/weback-android`  
**Audit Posture:** Strictly read-only inspection (no production files, tests, build scripts, policies, harness scripts, firmware, or device states modified).  
**Target Future Direction:** Local-first Rapido R8S (`rapido-r8s-`) robot vacuum Android application informed by WeBack 6.1.7 reverse engineering and local LAN TCP telemetry acquisition.

> [!IMPORTANT]
> **Epistemic Tagging Used Throughout This Report**
> - **[OBSERVED-HEAD]**: Directly observed on checked-out workspace `HEAD` (`51bdd70`, branch `fct-004c-candidate`).
> - **[OBSERVED-MAIN]**: Directly observed on remote canonical `origin/main` (`184175a` / `56ab8c8` at `.worktrees/fct-004c-impl`).
> - **[SUPPLIED-RESEARCH]**: Provided in the Stage 0 research brief; **NOT independently reproduced or hardware-verified** in this audit.
> - **[INFERRED]**: Architectural deduction derived from observed constraints and supplied research.
> - **[UNKNOWN]**: Unverified protocol, firmware, governance, or product detail requiring further research or PO/Lead decision.

---

## 1. Executive Summary

The `weback-android` repository is a disciplined, cleanly layered single-module Kotlin/Jetpack Compose Android project implementing Verification-First Spec-Driven Development (SDD 2.0). At present, its **offline default path** (`com.weback.robot`, 0 OS permissions) is a **pure offline robot simulator**, while its **cloud path** (`com.weback.robot.pilot`, `INTERNET` permission only) stops at **read-only cloud WebSocket telemetry** behind a dual-human external authorization gate (`PilotAuthorizationGate`) anchored to AWS Cognito/WeBack HTTP + WSS endpoints (`https` / `wss` on port `443`).

For the proposed **local-first Rapido R8S** direction, this baseline presents three decisive findings:

1. **Git Workspace Divergence (Critical Prerequisite):** The root workspace is checked out on an **unmerged, formally rejected FCT-004C swarm candidate** (`51bdd70`, `fct-004c-candidate`), while local `main` (`bc7f6d6`) is stale behind `origin/main` (`184175a`). Canonical production code on `origin/main` includes `ExternalPilotAuthorization.kt`, single-shot durable consumption (`PilotDeviceAcceptanceInstrumentationTest`), and lifecycle/teardown fixes that are **absent** from the root checkout (`30 files changed, 5405 insertions(+), 3194 deletions(-)` between `51bdd70` and `origin/main`).
2. **Zero Local-LAN or Map/SLAM Implementation Exists Today:** Despite `DeviceCapabilityClassifier` recognizing `"rapido-r8s-"` as `LASER_SLAM` (`ControlCompatibility.MvpSupportedShadowWs`) **[OBSERVED-HEAD]**, there is **zero** raw TCP socket client (`java.net.Socket` / Okio raw TCP), **zero** binary HOSLAM (`hoslmap` / `hoslcac` / `hosltraj`) framing or checksum code, **zero** ZLIB `Inflater` map decoding, **zero** map domain model, and **zero** Compose `Canvas` map renderer anywhere in the codebase.
3. **Hard Policy & Security Conflict with RFC 1918 Cleartext TCP (`192.168.1.252:9999`):** The current offline APK prohibits `INTERNET` (`apk_validator.py`), while the current `pilot` security policies (`AuthorizedPilotEndpointTrustPolicy` + `IpAddressPolicy`) **explicitly block RFC 1918 `192.168.0.0/16` addresses** and restrict pilot endpoints to TLS `https`/`wss` on port `443`. Supporting local TCP telemetry on `192.168.1.252:9999` **[SUPPLIED-RESEARCH]** requires deliberate architectural isolation and protected `T4` verification-policy governance before implementation.

**Live Session Verification Snapshot (`HEAD` `51bdd70`):**
- Android SDK preflight (`./scripts/setup_android_sdk.sh --check`): **PASS**
- Spec integrity (`spec_validator.py`): **PASS** (`65` markdown files checked)
- Gradle wrapper integrity (`gradle_wrapper_check.py`): **PASS** (`8.10.2` JAR & distro SHA-256 verified)
- Verification harness self-tests (`test_adapter.py`): **PASS** (`195 / 195` tests passed)
- Offline & Pilot pre-built APK validation (`apk_validator.py`): **PASS** (`app-debug.apk` offline, `app-pilot.apk` pilot)
- Android JVM Unit Tests (`testDebugUnitTest`): **PASS** (`153 / 153` tests passed in `2m 3s`)
- Physical robot hardware / Rapido R8S LAN telemetry: **NOT TESTED** in repository or in this audit.

---

## 2. Current Git Baseline

All repository refs, worktrees, and working-tree statuses were inspected read-only **[OBSERVED-HEAD]** **[OBSERVED-MAIN]**:

| Property | Value | Notes |
| :--- | :--- | :--- |
| **Root Working Copy Path** | `/home/quan/workspace/project/weback-android` | Audited read-only |
| **Checked-out Branch** | `fct-004c-candidate` | Out-of-date rejected candidate |
| **Checked-out `HEAD` SHA** | `51bdd70d0314a1bdf3a13a670ec5d418fc74879b` | `merge(fct-004c): land ui-pilot (Task 7)` (tree `14e88b1066deaf433ec8b3817ce6a1341bece479`) |
| **Working Tree Status** | Clean (`nothing to commit, working tree clean`) | Zero modified, staged, or untracked files via `git status -uall` (`*.log` under `.kotlin/errors/` ignored via `.gitignore:28`, though `.kotlin/` itself is not ignored) |
| **Local `main` SHA** | `bc7f6d6589b4962c092574d998f6dfce532b17c7` | Stale (`[behind 1]` PR #12 spec-only FCT-004C merge) |
| **Remote `origin/main` SHA** | `184175a14e5eb6659396c95624e2d3b08d1078a1` | Canonical merged baseline (PR #13 squash merge, tree `4a460199553cb237114895d105f4e20971f409d6`) |
| **Canonical Feature Branch** | `feature/fct-004c-controlled-authentication` (`56ab8c81a8b61edb04fc4f738a787cbfb056ac2e`) | Bit-for-bit identical tree (`4a46019...`) to `origin/main`; checked out at `.worktrees/fct-004c-impl` |
| **Reconciliation Verdict** | `51bdd70` rejected; `56ab8c8` accepted | Recorded in [fct004c_candidate_reconciliation_and_device_acceptance_report.md](file:///home/quan/workspace/project/weback-android/artifacts/verification/fct004c_closeout/fct004c_candidate_reconciliation_and_device_acceptance_report.md#L25-L86) |
| **Unmerged Perf Branches** | `perf/opt-a-ci-diagnostic-cache` (`00a258d`), `perf/opt-b-gradle-harness-tests` (`c1d0804`) | CI cache + harness optimization PR candidates (`11 files changed` on `perf/opt-b`) |
| **Active Git Worktrees** | `17` total worktree entries | Root + `12` under `.worktrees/*` + `4` stale `swarm-*` under `.gemini/antigravity-cli/worktrees/...` |

**Impact of `HEAD` (`51bdd70`) vs `origin/main` (`184175a`):**  
The canonical `origin/main` tree (`56ab8c8` / `184175a`) adds [ExternalPilotAuthorization.kt](file:///home/quan/workspace/project/weback-android/.worktrees/fct-004c-impl/app/src/main/java/com/weback/robot/security/ExternalPilotAuthorization.kt#L371) (`887` lines) and [PilotDeviceAcceptanceInstrumentationTest.kt](file:///home/quan/workspace/project/weback-android/.worktrees/fct-004c-impl/app/src/androidTest/java/com/weback/robot/pilot/PilotDeviceAcceptanceInstrumentationTest.kt) (`2` device tests), hardens placeholder-token checks and UI/lifecycle `BackHandler` cleanup across `MainActivity.kt` (`+100` lines), `WeBackApplication.kt` (`replaceContainerForTesting`), `AppContainer.kt` (`+159` lines), and `DashboardScreen.kt` (`unresolvedCleanupNotice`), and shifts production code from `55` files (`11,045` LOC) to `56` files (`12,382` LOC). Note that because `.kotlin/` itself is not listed in `.gitignore`, transient non-`.log` Kotlin daemon session files created while Gradle runs can briefly flag `.kotlin/` until Gradle exits cleanly.

---

## 3. Complete Module Inventory

### 3.1 Gradle & Build Configuration (`:app` Single-Module Android Project)

- **Gradle Project Structure:** Single Gradle subproject (`include(":app")`) defined in [settings.gradle.kts](file:///home/quan/workspace/project/weback-android/settings.gradle.kts#L22-L23) and [build.gradle.kts](file:///home/quan/workspace/project/weback-android/build.gradle.kts).
- **Gradle Wrapper & Build Properties:** Gradle `8.10.2` in [gradle-wrapper.properties](file:///home/quan/workspace/project/weback-android/gradle/wrapper/gradle-wrapper.properties); `-Xmx2048m`, `org.gradle.workers.max=2`, `org.gradle.parallel=false` in [gradle.properties](file:///home/quan/workspace/project/weback-android/gradle.properties#L1-L4).
- **Toolchain & SDK Versions (`[OBSERVED-HEAD]`):**
  - `compileSdk = 35`, `minSdk = 31`, `targetSdk = 35`, `versionCode = 1`, `versionName = "0.1.0-alpha"` ([app/build.gradle.kts](file:///home/quan/workspace/project/weback-android/app/build.gradle.kts#L9-L17)).
  - **Build Types:** `debug` (`com.weback.robot`, `PILOT_INTERNET_CAPABLE = false`, `APP_CONNECTIVITY_MODE = "OFFLINE"`), `release` (`minifyEnabled = false`), and `pilot` (`initWith(debug)`, `applicationIdSuffix = ".pilot"` -> `com.weback.robot.pilot`, `PILOT_INTERNET_CAPABLE = true`, `APP_CONNECTIVITY_MODE = "PILOT"`). `testBuildType = "pilot"` ([app/build.gradle.kts](file:///home/quan/workspace/project/weback-android/app/build.gradle.kts#L23-L48)).
- **Pinned Version Catalog ([gradle/libs.versions.toml](file:///home/quan/workspace/project/weback-android/gradle/libs.versions.toml#L1-L46)):**
  - Build/Kotlin: AGP `8.7.2`, Kotlin `2.1.21` (with `kotlin-serialization` + `kotlin-compose`), Java `17` target compatibility.
  - AndroidX/Compose: `core-ktx` `1.15.0`, `lifecycle-runtime-ktx` `2.8.7`, `activity-compose` `1.9.3`, `compose-bom` `2024.10.01`, `material3` `1.3.1`, `kotlinx-coroutines-android` `1.9.0`.
  - Network/Serialization: `okhttp` `4.12.0` (`okhttp` + `mockwebserver` in test), `kotlinx-serialization-json` `1.7.3`.
  - Testing: `junit` `4.13.2`, `robolectric` `4.14.1`, `androidx.test.ext:junit` `1.2.1`, `androidx.test:runner` `1.6.2`, `kotlinx-coroutines-test` `1.9.0`.
- **No Native/NDK/JNI Libraries:** Zero `.so`, `.jniLibs`, C/C++, or ThroughTek binaries exist in `:app`.

### 3.2 Android Source Package Inventory

Counts below reflect `55` Kotlin files (`11,045` LOC) on `HEAD` `51bdd70` and `56` Kotlin files (`12,382` LOC) on `origin/main` `184175a`:

| Package (`com.weback.robot.*`) | Files (`HEAD` / `origin/main`) | Responsibility & Key Components |
| :--- | :---: | :--- |
| `(root)` | `2 / 2` | [MainActivity.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/MainActivity.kt) (`250` LOC `HEAD` / `350` LOC `origin/main`), [WeBackApplication.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/WeBackApplication.kt) (`22` / `29` LOC). Launches Compose dashboard + Pilot readiness flow. |
| `core` | `4 / 4` | Manual DI [AppContainer.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/core/AppContainer.kt) (`482` / `641` LOC), [BootSessionTimeProvider.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/core/BootSessionTimeProvider.kt), [DispatcherProvider.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/core/DispatcherProvider.kt), [MonotonicClock.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/core/MonotonicClock.kt). |
| `domain.model` | `9 / 9` | Pure Kotlin domain models: `RobotState`, `RobotMode`, `RobotCommand`, `ControlAvailability`, `CommandResult`, `CommandExecutionState`, `SimulatorErrorCodes`, `AuthModels`, `ConnectivityModels`. **Zero map/pose/SLAM models.** |
| `domain.control` | `1 / 1` | [RobotStateMachine.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/domain/control/RobotStateMachine.kt) (`77` LOC): pure command gating & state transition engine. |
| `domain.device` | `1 / 1` | [DeviceCapabilityClassifier.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/domain/device/DeviceCapabilityClassifier.kt) (`148` LOC): classifies `64` Laser SLAM (`"rapido-r8s-"` on L38), `11` Visual Gyro (`"rapido-r6s-"`), and legacy 3-byte telemetry prefixes. |
| `domain.auth` | `2 / 2` | `SessionStateMachine` (`35` LOC) and `TokenExpiryPolicy` (`155` LOC) for AWS/WeBack session lifecycle. |
| `domain.pilot` | `3 / 3` | [PilotAuthorizationGate.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/domain/pilot/PilotAuthorizationGate.kt) (`881` / `878` LOC), [PilotModels.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/domain/pilot/PilotModels.kt) (`283` / `290` LOC), [ReadOnlyPilotGuard.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/domain/pilot/ReadOnlyPilotGuard.kt) (`24` LOC). |
| `app.session` | `2 / 2` | [SessionCoordinator.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/app/session/SessionCoordinator.kt) (`735` LOC) and [DeviceInventoryRepository.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/app/session/DeviceInventoryRepository.kt) (`114` LOC). |
| `app.pilot` | `1 / 1` | [PilotSessionController.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/app/pilot/PilotSessionController.kt) (`1092` / `1102` LOC): enforces quarantine/budgets/read-only lifecycle across auth, inventory, and observation. |
| `protocol` | `3 / 3` | [RobotTransport.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/protocol/RobotTransport.kt) (`14` LOC), `SimulatorConfig` (`33` LOC), [SimulatorRobotTransport.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/protocol/SimulatorRobotTransport.kt) (`293` LOC). |
| `protocol.auth` | `4 / 4` | `AuthGateway`, `OfflineFixtureAuthGateway`, `OkHttpAuthGateway` (`252` LOC), `RegionEndpointRouter` (`60` LOC). |
| `protocol.inventory` | `3 / 3` | `DeviceInventoryGateway`, `OfflineFixtureInventoryGateway`, `OkHttpDeviceInventoryGateway` (`230` LOC). |
| `protocol.ws` | `4 / 4` | `RealtimeSessionTransport`, `ConnectionConfig`, `OfflineFixtureRealtimeTransport`, `OkHttpWebSocketTransport` (`624` LOC). JSON `thing_status_update` only. |
| `protocol.pilot` | `1 / 1` | [PilotReadOnlyTransportBoundary.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/protocol/pilot/PilotReadOnlyTransportBoundary.kt) (`956` / `908` LOC): wraps Auth/Inventory/WS, blocks all WS `sendOutbound` & `sendBinaryOutbound`. |
| `security` | `9 / 10` | `KeystoreAeadTokenStore` (`494` LOC), `EndpointTrustPolicy` (`141` LOC), `AuthorizedPilotEndpointTrustPolicy` (`678` LOC), `UriValidator`, `SecretRedactor`, `DiagnosticLogger`, `PasswordDigestStrategy`, `TokenStore`, `PilotSanitizedExporter`, plus `ExternalPilotAuthorization` (`887` LOC on `origin/main` only). |
| `ui` / `ui.*` | `6 / 6` | [DashboardViewModel.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/ui/DashboardViewModel.kt) (`410` LOC), [DashboardScreen.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/ui/screens/DashboardScreen.kt) (`470` / `490` LOC), [PilotReadinessSheet.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/ui/pilot/PilotReadinessSheet.kt) (`691` / `901` LOC), Material3 theme (`Color`, `Theme`, `Type`). **Zero map canvas composable.** |

### 3.3 Non-App Repository Modules

- **`verification/` (`4,008` LOC checks + `4,573` LOC selftests):** Policy-locked runner ([run.py](file:///home/quan/workspace/project/weback-android/verification/run.py)), spec/traceability validator ([spec_validator.py](file:///home/quan/workspace/project/weback-android/verification/checks/spec_validator.py)), APK security/permission validator ([apk_validator.py](file:///home/quan/workspace/project/weback-android/verification/checks/apk_validator.py)), JUnit XML freshness adapter ([gradle_test_adapter.py](file:///home/quan/workspace/project/weback-android/verification/checks/gradle_test_adapter.py)), SHA-pinned policy transition checker ([transition.py](file:///home/quan/workspace/project/weback-android/verification/checks/transition.py)), evidence packager ([evidence.py](file:///home/quan/workspace/project/weback-android/verification/checks/evidence.py)), git clean-tree auditor ([git_auditor.py](file:///home/quan/workspace/project/weback-android/verification/checks/git_auditor.py)), Gradle wrapper verifier ([gradle_wrapper_check.py](file:///home/quan/workspace/project/weback-android/verification/checks/gradle_wrapper_check.py)), defect registry (`verification/defects.jsonl`), anti-pattern registry (`verification/antipatterns.json`), and `14` Python unittest modules.
- **`policies/`:** `checks.json` (`147` lines, active FCT-004B/C policy), `checks.baseline.json` (`92` lines), `bootstrap_proposal.json`, `fct001_checks_proposal.json`, `quality-gates.md`, `risk-tiers.md`, `verification-integrity.md`.
- **`specs/`:** Core laws ([constitution.md](file:///home/quan/workspace/project/weback-android/specs/constitution.md), [mission.md](file:///home/quan/workspace/project/weback-android/specs/mission.md), [roadmap.md](file:///home/quan/workspace/project/weback-android/specs/roadmap.md), [tech-stack.md](file:///home/quan/workspace/project/weback-android/specs/tech-stack.md), [deployment.md](file:///home/quan/workspace/project/weback-android/specs/deployment.md)) and `7` change specs (`FCT-000`, `FCT-001`, `FCT-002`, `FCT-003`, `FCT-004`, `FCT-004B`, `FCT-004C`), `65` markdown files total.
- **`docs/` & `scripts/`:** `docs/reference/RE_BASELINE.md` (`123` lines), `docs/engineering/*`, `docs/toolchain/ANDROID_SDK_SETUP.md`, `scripts/setup_android_sdk.sh` (`132` lines).
- **`.github/workflows/ci.yml`:** GitHub Actions pipeline resolving transition context (`transition.py resolve-context`), running `verification/run.py --lane candidate`, conditional diagnostic `fast` lane, and enforcing `evidence.py --require-candidate`.

---

## 4. Current Architecture Diagram

The diagram below depicts the runtime and build-variant architecture observed in `origin/main` (`184175a`) and `HEAD` (`51bdd70`), highlighting where **Offline Simulator**, **Cloud Pilot**, and **Proposed Local-First Rapido R8S** diverge **[OBSERVED-HEAD]** **[OBSERVED-MAIN]** **[INFERRED]**:

```mermaid
flowchart TD
    subgraph UI["UI Layer (Jetpack Compose / Material3)"]
        MA["MainActivity"]
        DB["DashboardScreen + DashboardViewModel"]
        PRS["PilotReadinessSheet (Gated Drawer)"]
    end

    subgraph DI["Core Composition (Manual DI)"]
        APP["WeBackApplication"]
        AC["DefaultAppContainer"]
    end

    subgraph DOM["Pure Kotlin Domain Layer (DomainPurityTest Enforced)"]
        RSM["RobotStateMachine + RobotState"]
        DCC["DeviceCapabilityClassifier (rapido-r8s- -> LASER_SLAM)"]
        SSM["SessionStateMachine + TokenExpiryPolicy"]
        PAG["PilotAuthorizationGate (Dual-Approval + Zero-WS/Scope Budgets)"]
        RPG["ReadOnlyPilotGuard"]
    end

    subgraph SESS["Application Orchestration Layer"]
        SC["SessionCoordinator"]
        DIR["DeviceInventoryRepository"]
        PSC["PilotSessionController (Offline Mock OR Pilot Build)"]
    end

    subgraph PROTO["Protocol & Transport Layer"]
        SIM["SimulatorRobotTransport (Offline Default)"]
        OFA["OfflineFixture Gateways/Transport"]
        OKA["OkHttpAuthGateway + OkHttpDeviceInventoryGateway"]
        OKW["OkHttpWebSocketTransport (JSON thing_status_update)"]
        PRB["PilotReadOnlyTransportBoundary (Blocks sendOutbound/sendBinaryOutbound)"]
        GAP["[MISSING] HoslamTcpClient + HOSLAM Decoder + MapCanvas"]
    end

    subgraph SEC["Security & Policy Boundaries"]
        KTS["KeystoreAeadTokenStore (AES-256-GCM)"]
        ETP["ProductionEndpointTrustPolicy (Offline Blocks All)"]
        APT["AuthorizedPilotEndpointTrustPolicy (Blocks 192.168.0.0/16 & Port!=443)"]
        EPA["ExternalPilotAuthorizationLoader (origin/main Only)"]
    end

    subgraph EXT["External Targets"]
        CLOUD["AWS Cognito / WeBack Cloud (HTTPS/WSS :443)"]
        R8S["Rapido R8S Local TCP (192.168.1.252:9999) [NOT CONNECTED]"]
    end

    MA --> DB
    MA --> PRS
    APP --> AC
    DB --> AC
    PRS --> PSC

    AC --> SIM
    AC --> SC
    AC --> DIR
    AC --> PSC

    SIM --> RSM
    DB --> RSM

    PSC --> PAG
    PSC --> SC
    PSC --> DIR
    PSC --> PRB
    PSC -. "origin/main live auth" .-> EPA

    SC --> SSM
    SC --> KTS
    SC --> OKA
    SC --> OFA
    SC --> OKW
    DIR --> OKA
    DIR --> DCC

    PRB --> RPG
    PRB --> OKA
    PRB --> OKW

    OKA --> APT
    OKW --> APT
    SC --> ETP
    APT -->|"Https/Wss 443 Only"| CLOUD

    GAP -. "Future Local-First Path (Blocked by Offline Manifest & APT)" .-x R8S
```

---

## 5. Feature Implementation Matrix

| Feature Area | WeBack 6.1.7 RE Reference (`RE_BASELINE.md`) | `HEAD` (`51bdd70`) Status | `origin/main` (`184175a`) Status | Gap for Local-First Rapido R8S |
| :--- | :--- | :--- | :--- | :--- |
| **Offline Simulator Robot Control** | N/A (MVP baseline) | **Implemented & Tested** (`SimulatorRobotTransport`, `RobotStateMachine`, `DashboardScreen`) | **Implemented & Tested** (same) | `DashboardViewModel` hardcodes `isSimulator = true` & offline summary strings; `RobotState` lacks pose/map/fan/water fields. |
| **Cloud Login (`User/Login`)** | `AWS_Cognito_Login` SHA-256/MD5/legacy + Grit `App-Id`/`Sign` | **Implemented (Gated in `pilot` build)** (`OkHttpAuthGateway`, `RegionEndpointRouter`) | **Implemented + External Auth Lock** (`ExternalPilotAuthorizationLoader`) | Local-first Rapido R8S telemetry on `192.168.1.252:9999` needs **no cloud login** (`hosl*` TCP stream received without JWT **[SUPPLIED-RESEARCH]**). |
| **Device Inventory & Laser SLAM Classification** | `User/ThingList/Get`, `P0` prefix list (`utils/c.java`) | **Implemented** (`OkHttpDeviceInventoryGateway`, `DeviceCapabilityClassifier` lists `"rapido-r8s-"` as `LASER_SLAM`) | **Implemented + Target Lock** (`AuthenticatedInventoryReady` -> `InventoryVerified` single-device scope) | Needs local discovery / manual `host:port` target model without requiring cloud `ThingInfo` list. |
| **Encrypted Token Storage** | Unknown/legacy prefs | **Implemented** (`KeystoreAeadTokenStore`, AES-256-GCM, Keystore hardware check) | **Implemented** (same) | Reusable if local device secrets/profiles are ever persisted; unneeded for ephemeral unauthenticated stream. |
| **Cloud WebSocket Telemetry (`thing_status_update`)** | `wss://.../websocket` JSON push | **Implemented (Read-only in `pilot`)** (`OkHttpWebSocketTransport`, blocked outbound) | **Implemented** (`Zero-WS` policy enforced during FCT-004C auth-only runs) | Incompatible with raw TCP binary stream (`hoslmap` / `hoslcac` / `hosltraj`); relies on JWT & JSON frames. |
| **Cloud Robot Control (`CLEAN`/`PAUSE`/`RESUME`/`DOCK`)** | `thing_status_update` publish | **Simulated Only** (`SimulatorRobotTransport`); **blocked on real hardware** (`ReadOnlyPilotGuard`) | **Simulated Only**; hardware control strictly blocked | Local command/control protocol on Rapido R8S is **[UNKNOWN]** (**do not guess**). |
| **Local TCP Acquisition (`192.168.1.252:9999`)** | Unknown (`OOS-03` SoftAP, undocumented local LAN) | **NOT IMPLEMENTED** (`0` files; blocked by `IpAddressPolicy` & offline manifest) | **NOT IMPLEMENTED** | Requires dedicated local TCP socket transport, framing, timeout/reconnect, and RFC 1918 trust policy. |
| **Binary HOSLAM Protocol (`hoslmap`/`hoslcac`/`hosltraj`) & Checksum** | Mentioned in `RE_BASELINE` (`C-008` Laser ZLIB SLAM, `hoslam` / `hoslmap` in roadmap) | **NOT IMPLEMENTED** (`0` parsers; `sendBinaryOutbound` rejects) | **NOT IMPLEMENTED** | Requires pure Kotlin frame extractor, additive checksum verifier **[SUPPLIED-RESEARCH]**, and structured telemetry models. |
| **SLAM Raster Map ZLIB Decoding & `MapCanvas`** | `ZlibMapDecoder` & Compose `Canvas` planned (`FCT-005`) | **NOT IMPLEMENTED** (`0` `Inflater` calls, `0` `Canvas` composables) | **NOT IMPLEMENTED** | Requires `java.util.zip.Inflater` decompression, raster decoding (`77` `hoslmap` oracle **[SUPPLIED-RESEARCH]**), and `MapCanvas` UI. |
| **Trajectory Overlay & Aux Frames (`hosltraj` / `hoslcac`)** | Planned (`FCT-005`) | **NOT IMPLEMENTED** | **NOT IMPLEMENTED** | Coordinate transform & `hoslcac` / aux-frame semantics remain **[UNKNOWN]**. |
| **Device Provisioning (BLE / SoftAP)** | Planned (`FCT-008`) | **NOT IMPLEMENTED** (`apk_validator` bans BLE/WiFi/Location perms) | **NOT IMPLEMENTED** | Out of scope for receive-only LAN Stage 0/MVP unless explicitly requested later. |

---

## 6. Existing Test Inventory

### 6.1 Summary Counts (Observed Across Checks & Source)

| Suite / Layer | Location | `HEAD` (`51bdd70`) Count | `origin/main` (`184175a`) Count | Live Audit Run Status (This Session) |
| :--- | :--- | :---: | :---: | :--- |
| **Python Verification Harness Selftests** | `verification/selftests/` (`14` test modules, `4,573` LOC) | `195` tests | Same baseline harness | **PASS (`195 / 195`)** live via `test_adapter.py` |
| **Android JVM Unit Tests (`app/src/test`)** | `51` test files (`HEAD`), `55` files (`origin/main`) | `153` `@Test` (`testDebugUnitTest`) | `157` `@Test` | **PASS (`153 / 153`)** live on `HEAD` (`testDebugUnitTest`, `2m 3s`). `testPilotUnitTest` & `origin/main` not re-run live. |
| **Android Instrumentation Tests (`app/src/androidTest`)** | `KeystoreHardwareSecurityLevelTest` (`HEAD` + `origin/main`) + `PilotDeviceAcceptanceInstrumentationTest` (`origin/main` only) | `1` `@Test` | `3` `@Test` (`1` + `2`) | **NOT RUN LIVE** in this audit. Closeout artifact records `TEST-PILOT-469` PASS on physical phone (`SM-S911B`, Android 14). |
| **Physical Robot Integration / Live Hardware** | N/A | `0` | `0` (`TEST-PILOT-414` cloud live = `NOT_RUN`) | **NONE** (`0` tests against Rapido R8S or WeBack live cloud). |

### 6.2 Test Categories & Technologies Observed in `app/src/test/`

- **Pure Domain & Invariant Tests (`domain/*`):** JUnit4 tests verifying `RobotStateMachine`, `DeviceCapabilityClassifier` (`rapido-r8s-` tested), `TokenExpiryPolicy`, `SessionStateMachine`, `PilotAuthorizationGate`, `ReadOnlyPilotGuard`, and `DomainPurityTest` (`40`/`38` `@Test` across `domain/`).
- **Static Architecture & Hygiene Tests:**
  - [DomainPurityTest.kt](file:///home/quan/workspace/project/weback-android/app/src/test/java/com/weback/robot/domain/DomainPurityTest.kt#L21-L39): scans all `.kt` files under `domain/` and fails if `"android."`, `"androidx."`, `"kotlinx."`, or `"okhttp3."` appears.
  - [EndpointTrustAndRedirectTest.kt](file:///home/quan/workspace/project/weback-android/app/src/test/java/com/weback/robot/security/EndpointTrustAndRedirectTest.kt#L98-L119): scans `app/src/main/java/**/*.kt` and fails on non-comment occurrences of `"setDefaultSSLSocketFactory"`, `"SSLContext.setDefault"`, `"EncryptedSharedPreferences"`, `"MasterKey"`, `"FirebaseAnalytics"`, `"com.yugong"`, `"X509TrustManager"`, `"HostnameVerifier"`, `"SecretKeySpec"`, `"getSharedPreferences"`.
  - [PilotBuildSeparationTest.kt](file:///home/quan/workspace/project/weback-android/app/src/test/java/com/weback/robot/core/PilotBuildSeparationTest.kt): verifies `debug` vs `pilot` manifest/build-flag separation.
- **Security & Crypto Tests (`security/*`):** Robolectric + MockWebServer + Keystore AEAD tamper detection (`KeystoreAeadTokenStoreTest`, `KeystoreAeadTokenStoreTamperTest`, `PilotIpAddressIsolationTest`, `PilotTlsHygieneTest`, `AuthorizedPilotEndpointTrustPolicyTest`, `SecretRedactorTest`, `DiagnosticLoggerTest`, `PilotSanitizedExporterTest`).
- **Protocol & Session Tests (`protocol/*`, `app/session/*`, `app/pilot/*`):** `MockWebServer` tests for HTTP auth/inventory/WSS (`OkHttpAuthGatewayTest`, `OkHttpDeviceInventoryGatewayTest`, `OkHttpWebSocketTransportTest`), generation-epoch fence (`WebSocketGenerationIsolationTest`), simulator determinism (`SimulatorRobotTransportTest` = `17` tests), quarantine/expiry/budget/structural boundary tests (`PilotStructuralBoundaryTest`, `Fct004C*`). Notice `origin/main` replaces/upgrades several candidate tests with `Fct004CApprovedOperationScopeTest`, `Fct004CDurableConsumptionFaultTest`, `Fct004CExternalApprovalTrustBoundaryTest`.
- **UI & Robolectric Compose Tests (`ui/*`, `ui/pilot/*`, `ui/screens/*`):** `createComposeRule()` & `createAndroidComposeRule<MainActivity>()` tests covering `DashboardViewModel` (`15` tests), `DashboardScreenControlTest` (`4` tests), `MainActivityMockPilotFlowTest`, `PilotSignInSheetTest`, `Fct004CLiveLifecycleRegressionTest` (`origin/main`).
- **Archived Verification Artifacts (`artifacts/verification/`):** Latest `HEAD` run (`fct004c-51bdd70/report.json`) archived `12` required candidate checks (`153/153` debug + `153/153` pilot tests); canonical `origin/main` run (`fct004c-impl-cand-5/report.json` in `.worktrees/fct-004c-impl`) archived `157/157` debug + `157/157` pilot tests.

---

## 7. Existing Security and Verification Policies

The project enforces **constitutionally governed verification gates** ([specs/constitution.md](file:///home/quan/workspace/project/weback-android/specs/constitution.md#L1-L84), [policies/verification-integrity.md](file:///home/quan/workspace/project/weback-android/policies/verification-integrity.md#L1-L99), [policies/quality-gates.md](file:///home/quan/workspace/project/weback-android/policies/quality-gates.md#L1-L64)):

1. **14 Constitutional Invariants (`C-001`–`C-014`):** Include Verification-First (`C-001`), Fail-Closed Verification (`C-002` — `SKIP`/`ERROR`/`NOT_RUN` = fail), No Test Weakening (`C-003`), No Oracle Mocking (`C-004`), Clean-Room Cleanliness (`C-005` — zero ThroughTek/Tuya/proprietary binaries), Mandatory Security Guardrails (`C-006` — Keystore AES-256-GCM only, no `EncryptedSharedPreferences`, no MD5/SHA-1 outside documented legacy auth, no global cleartext HTTP, redaction), Architecture Boundaries (`C-007`), Dual Human Authority (`C-009` — PO owns G0/G1; Lead owns Constitution/G2/G6), Protected Policy/Harness Assets (`C-010` — `POL-INT-01`), Strict Git Cleanliness (`C-012`), and Spec-First Traceability (`C-013`).
2. **Risk Tiers (`T0`–`T4` in [policies/risk-tiers.md](file:///home/quan/workspace/project/weback-android/policies/risk-tiers.md)):**
   - **Any change to `policies/checks.json`, `verification/`, `security/` policies, or network/protocol boundaries** triggers **`T3` or `T4`** (Protected Asset Modification requires dedicated PR + dual human approval + `TRANSITION_AUTHORIZATION` env binding).
3. **SHA-Pinned Active Policy Manifest ([policies/checks.json](file:///home/quan/workspace/project/weback-android/policies/checks.json#L1-L147)):**
   - Current SHA-256: `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4` (baseline `policies/checks.baseline.json` SHA-256: `e688b6fef22290281facf91d26f42ae53ff527ca7f6b599a750d24d66873985e`).
   - Enforces **11 policy checks** (plus the runner's `git-cleanliness` check = `12` total reported checks in `report.json`) across **both** `debug` (offline) and `pilot` variants: `spec-hygiene`, `harness-selftests`, `gradle-wrapper-validation`, `android-lint`, `android-unit-tests`, `android-build`, `apk-validation` (`--connectivity-policy offline`), `pilot-android-lint`, `pilot-android-unit-tests`, `pilot-android-build`, `pilot-apk-validation` (`--connectivity-policy pilot`).
4. **APK Validation Hard Rules ([verification/checks/apk_validator.py](file:///home/quan/workspace/project/weback-android/verification/checks/apk_validator.py#L25-L70,L236-L356)):**
   - Hardcodes ONLY `"offline"` (`com.weback.robot`, **0 external permissions**, `INTERNET` prohibited) and `"pilot"` (`com.weback.robot.pilot`, **exclusively `android.permission.INTERNET`**, all other external permissions prohibited).
   - `PROHIBITED_PERMISSIONS` explicitly bans `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`, `BLUETOOTH*`, `CHANGE_WIFI_STATE`, `ACCESS_WIFI_STATE`, `CHANGE_NETWORK_STATE` (and `INTERNET` in `offline`).
   - Demands `android:usesCleartextTraffic == "false"`, `android:allowBackup == "false"`, and non-empty `@xml/network_security_config` (`cleartextTrafficPermitted="false"` in [network_security_config.xml](file:///home/quan/workspace/project/weback-android/app/src/main/res/xml/network_security_config.xml#L2-L4)).
   - Scans DEX/manifest/resources/native libs for `com.throughtek`, `tutk`, `IOTC_`, `tuya`, `libIOTCAPIs`, etc.
5. **Automated Anti-Patterns ([verification/antipatterns.json](file:///home/quan/workspace/project/weback-android/verification/antipatterns.json#L5-L88)):** Blocks `cleartextTrafficPermitted="true"` (`ANTI-001`), `EncryptedSharedPreferences` (`ANTI-002`), `EventBus` (`ANTI-003`), runner `PASS` on non-zero exit (`ANTI-004`), absolute local `file:///(home|Users)/` links in repo markdown (`ANTI-005`), `continue-on-error: true` in CI (`ANTI-006`), and `"0"*40` commit SHAs (`ANTI-007`).
6. **Network & IP Isolation Policies:**
   - `ProductionEndpointTrustPolicy` (`EndpointTrustPolicy.kt:33` in `origin/main`): rejects all hosts in offline/default mode.
   - `AuthorizedPilotEndpointTrustPolicy` + `IpAddressPolicy` ([AuthorizedPilotEndpointTrustPolicy.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/security/AuthorizedPilotEndpointTrustPolicy.kt#L29-L65,L336-L368)): blocks RFC 1918 (`10/8`, `172.16/12`, `192.168.0.0/16` at line 57), loopback, link-local, multicast, non-`https`/`wss` schemes, and non-`443` ports.

---

## 8. Reusable Components

Despite the cloud-centric pilot plumbing, substantial clean infrastructure is directly reusable for a local-first Rapido R8S client:

1. **Transport & Core Abstractions (`HEAD` & `origin/main`):**
   - [RobotTransport.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/protocol/RobotTransport.kt#L11-L14) (`StateFlow<RobotState>` + `suspend fun sendCommand`) defines a clean transport interface decoupled from UI, ready to be mirrored or complemented by a read-only local stream source.
   - [DispatcherProvider.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/core/DispatcherProvider.kt) & [MonotonicClock.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/core/MonotonicClock.kt): enable deterministic coroutine & timing unit tests without `Thread.sleep`.
   - [DefaultAppContainer](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/core/AppContainer.kt): clean manual DI container without Dagger/Hilt overhead (aligned with `tech-stack.md`).
2. **Domain State & Device Classification:**
   - [RobotStateMachine.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/domain/control/RobotStateMachine.kt), [ControlAvailability.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/domain/model/ControlAvailability.kt), [RobotMode.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/domain/model/RobotMode.kt): battle-tested MVI/state gating (`lowBattery <= 15%`, fault interlocks).
   - [DeviceCapabilityClassifier.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/domain/device/DeviceCapabilityClassifier.kt#L36-L48,L122-L127): **already explicitly includes `"rapido-r8s-"`** (line 38) as `DeviceCapabilityCategory.LASER_SLAM` and lists related Rapido SKUs (`rapido-r7s-`, `rapido-rr8-`, `rapido-r6s-`).
3. **UI MVI Plumbing:**
   - [DashboardViewModel.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/ui/DashboardViewModel.kt) (`Mutex`-serialized command execution + `stateVersion` monotonic updates) and [DashboardScreen.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/ui/screens/DashboardScreen.kt) Material3 components.
4. **Security & Diagnostics Foundation:**
   - [SecretRedactor.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/security/SecretRedactor.kt) & [DiagnosticLogger.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/security/DiagnosticLogger.kt): redaction patterns & bounded ring buffer for safe TCP diagnostic logging (extending redaction to LAN IPs/SSIDs if configured).
   - [KeystoreAeadTokenStore.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/security/KeystoreAeadTokenStore.kt): audited Keystore AES-256-GCM store reusable if local robot pairing keys/configs ever require persistence.
5. **Platform & Verification Harness:**
   - `java.util.zip.Inflater` (JDK built-in, pre-approved in [tech-stack.md](file:///home/quan/workspace/project/weback-android/specs/tech-stack.md#L89), zero third-party native deps) is immediately usable on minSdk 31 for ZLIB `hoslmap` decompression.
   - `verification/` Python harness (`run.py`, `spec_validator.py`, `gradle_test_adapter.py`, `apk_validator.py`) provides deterministic regression & policy enforcement once transitioned under SDD rules.

---

## 9. Technical Debt

1. **Rejected Candidate Checked Out & Stale Local Branches (`[OBSERVED-HEAD]`):** Root workspace is on rejected `fct-004c-candidate` (`51bdd70`), local `main` lags `origin/main` (`bc7f6d6` vs `184175a`), and `16` worktrees and multiple `swarm-*` branches remain unpruned (`17` total worktree entries).
2. **Stale Documentation & Hardcoded UI Metadata:**
   - [README.md](file:///home/quan/workspace/project/weback-android/README.md#L24-L26) still reports `"Milestone: INIT-001 (Discovery & Calibration) ... Pre-implementation (No production Kotlin or Gradle modules created)"` despite `12K+` LOC shipped across FCT-001–FCT-004C.
   - [strings.xml](file:///home/quan/workspace/project/weback-android/app/src/main/res/values/strings.xml#L4) (`app_version`) and [DashboardViewModel.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/ui/DashboardViewModel.kt#L376,L389) hardcode `"v0.1.0-alpha (FCT-002 Simulated Robot Control)"` and `isSimulator = true`.
3. **Cross-Layer Utility Coupling (`protocol.ws` -> `protocol.inventory`):** [OkHttpWebSocketTransport.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/protocol/ws/OkHttpWebSocketTransport.kt#L479) and [DeviceInventoryRepository.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/app/session/DeviceInventoryRepository.kt#L29) both depend on `OkHttpDeviceInventoryGateway.mapWorkingStatus` (`internal fun`), binding telemetry status parsing to an HTTP gateway class.
4. **Monolithic Pilot God-Classes:** `PilotSessionController.kt` (`1,102` LOC on `origin/main`), `PilotReadOnlyTransportBoundary.kt` (`908`–`956` LOC), `PilotAuthorizationGate.kt` (`878`–`881` LOC), `PilotReadinessSheet.kt` (`691`–`901` LOC), and `SessionCoordinator.kt` (`735` LOC) concentrate complex state machines, retries, quarantine timers, and UI dialogs in large files.
5. **Global Companion Test Hooks (`HEAD`) vs App Hook (`origin/main`):** `HEAD` exposes `@Volatile var testContainerOverride` & `testLiveAuthorizationContext` directly on `MainActivity` companion (`origin/main` improved this to `WeBackApplication.replaceContainerForTesting` + `PilotContainerTestHooks`, which is still absent from `HEAD`).
6. **Test & Verification Debt:**
   - Every unit test executes twice in CI (`testDebugUnitTest` and `testPilotUnitTest` run identical JVM suites per `checks.json`), unless unmerged `perf/opt-a`/`perf/opt-b` optimizations are evaluated and landed.
   - `verification/defects.jsonl` contains `40` entries (`DEF-2026-001`–`DEF-2026-040`), with legacy `DEF-2026-001`–`DEF-2026-024` still marked `review_status: "PROPOSED"` in the registry.
   - `apk_validator.py` hardcodes only two variants (`offline`, `pilot`) instead of a policy-driven manifest/variant table.

---

## 10. Architecture Risks

| ID | Risk | Severity | Evidence & Root Cause |
| :---: | :--- | :---: | :--- |
| **R1** | **Forking Work from Rejected `51bdd70` / Stale `main`** | **Critical** | `HEAD` (`51bdd70`) lacks `ExternalPilotAuthorizationLoader`, `30 files` of canonical FCT-004C hardening, and matches neither `origin/main` nor PR #13. Branching here causes merge conflicts and regresses security controls. |
| **R2** | **Offline APK Permission Gate Blocks TCP Networking** | **High** | `app/src/main/AndroidManifest.xml` has zero permissions; `apk_validator.py` & `policies/checks.json` fail any offline build with `INTERNET` and reject any third variant (`local`) not whitelisted via `T4` policy transition. |
| **R3** | **IP / Port / Cleartext Policies Block `192.168.1.252:9999`** | **High** | `IpAddressPolicy.isGloballyRoutableIpv4` explicitly returns `false` for `192.168.0.0/16` (`AuthorizedPilotEndpointTrustPolicy.kt:57`), `validatePilotUri` rejects non-`443` ports and non-`https`/`wss` schemes (`:350-368`), and `ProductionEndpointTrustPolicy` blocks all hosts. Naively loosening these risks regressing cloud TLS/SSRF defenses. |
| **R4** | **Cloud / Pilot Coupling Contagion** | **High** | `SessionCoordinator`, `OkHttpWebSocketTransport`, and `PilotSessionController` assume `SessionCredentials` (JWT, region, API/WSS URLs) and JSON `thing_status_update` frames. Coupling raw local TCP telemetry into these classes creates brittle fake-auth/fake-epoch hacks. |
| **R5** | **UI & Domain Model Mismatch (`RobotState` & `DashboardViewModel`)** | **Medium** | `RobotState` lacks binary stream health, packet counters, map rasters, pose/trajectory, suction/water modes; `DashboardViewModel` hardcodes `isSimulator = true`. |
| **R6** | **Static Source Scanner Collisions** | **Medium** | `DomainPurityTest` blocks `kotlinx.*` / `android.*` / `okhttp3.*` inside `domain/` (forcing careful separation of binary HOSLAM parsers vs coroutine sockets). `EndpointTrustAndRedirectTest` scans `src/main/java` for forbidden tokens (`SecretKeySpec`, `getSharedPreferences`, etc.). |
| **R7** | **Unverified Protocol & Zigma Free Semantics** | **High** | **[SUPPLIED-RESEARCH]** verifies additive checksums & `77` map rasters on captured `hoslmap` frames, but `hosltraj` coordinate transform, `hoslcac` / aux-frame semantics, local command/control protocol, and Zigma Free compatibility remain **[UNKNOWN]**. Implementing control or trajectory transforms prematurely violates `C-001` / SDD 2.0. |

---

## 11. Proposed Local Protocol Integration Points

All proposed integration points below respect existing `DomainPurityTest`, `EndpointTrustAndRedirectTest`, and clean-room boundaries **[INFERRED]**:

```mermaid
flowchart LR
    subgraph REPLAY["Offline Deterministic Oracle (Zero Permissions)"]
        FIX["Captured Stream / Synthetic Fixtures (hoslmap, hoslcac, hosltraj)"]
    end

    subgraph LOCAL_PROTO["com.weback.robot.protocol.local (New Boundary)"]
        TCP["LocalTcpTelemetryClient (java.net.Socket / Okio, Receive-Only MVP)"]
        FRAMER["HoslamFrameExtractor + AdditiveChecksum"]
        DECODER["HoslmapZlibDecoder (java.util.zip.Inflater)"]
        POLICY["LocalLanTrustPolicy (Explicit RFC 1918 + Configured Endpoint Only)"]
    end

    subgraph DOMAIN_MAP["Pure Kotlin Domain Extensions (domain/map & domain/local)"]
        MODELS["HoslamFrame, DecodedMapRaster, LocalLinkStatus"]
        COORDS["[Stage 2 Gated] TrajectoryTransform & AuxFrameInterpreter"]
    end

    subgraph APP_UI["App & UI Integration"]
        AC["AppContainer Source Selector (Offline Simulator / Local TCP / Pilot Cloud)"]
        VM["DashboardViewModel (Decoupled Source Metadata + MapStateFlow)"]
        CANVAS["MapCanvas Composable (Compose Canvas, Pinch/Pan)"]
    end

    FIX --> FRAMER
    TCP --> POLICY
    TCP --> FRAMER
    FRAMER --> DECODER
    DECODER --> MODELS
    FRAMER --> COORDS
    MODELS --> AC
    COORDS -. "Only After Semantics Verified" .-> AC
    AC --> VM
    VM --> CANVAS
```

1. **Decoupled Transport Abstraction (Do Not Overload `OkHttpWebSocketTransport` or `SessionCoordinator`):**
   - Keep `RobotTransport` for command-capable transports (`SimulatorRobotTransport`), and introduce a **read-only local telemetry stream interface** (e.g., `LocalTelemetryStreamSource`) emitting a typed connection/frame state (`Flow`/`StateFlow<LocalTelemetrySnapshot>`) alongside `DecodedMapRaster` updates.
   - Only merge common robot telemetry (`RobotMode`, battery, error codes — *once local field semantics are verified*) into a unified UI state at the repository or ViewModel presentation boundary, rather than forging cloud `SessionCredentials` or JSON `WsTelemetryFrame` strings.
2. **Clean Package Separation Respecting `DomainPurityTest`:**
   - **`domain/local/` or `domain/map/` (Pure Kotlin + Standard JVM):** Keep data models (`HoslamFrameHeader`, `DecodedMapRaster`, `MapCell`, `LocalLinkState`), frame boundary validation, and additive checksum verification in pure Kotlin + standard `java.*` packages (`DomainPurityTest` strictly prohibits `"android."`, `"androidx."`, `"kotlinx."`, and `"okhttp3."` tokens in `domain/`). Keep coroutine `Dispatchers.IO` socket loops, `Flow` emitters, and `java.net.Socket` I/O strictly inside `protocol/local/`. Place `java.util.zip.Inflater` decompression either in `protocol/local/` or behind a tiny pure-JVM decompression helper without Android/coroutine imports.
3. **Separate Trust Policy for Local RFC 1918 TCP vs. Cloud HTTPS/WSS:**
   - **Never weaken** `ProductionEndpointTrustPolicy`, `AuthorizedPilotEndpointTrustPolicy`, `IpAddressPolicy`, or `@xml/network_security_config` (`cleartextTrafficPermitted="false"`). HTTP/WebSocket traffic MUST remain strict HTTPS/WSS on port `443` with global non-RFC-1918 enforcement (`ANTI-001`, `C-006`).
   - Instead, model a **distinct, opt-in `LocalLanEndpointTrustPolicy`** constrained strictly to: (a) local/pilot-enabled build variant with `INTERNET`, (b) user-configured / explicit target `IPv4:port` inside private RFC 1918 bounds (e.g., `192.168.0.0/16`, rejecting wildcard internet egress or arbitrary redirects), and (c) **raw TCP receive-only** socket framing (not OkHttp HTTP/cleartext URL requests).
4. **`AppContainer` & `DashboardViewModel` Clean Integration:**
   - Replace hardcoded `isSimulator = true` and `"Simulator Active (Offline)"` inside `DashboardViewModel.kt:365-376` with an injected `TransportDescriptor` (`sourceLabel`, `isSimulator`, `isReadOnly`, `linkState`), allowing `DashboardScreen` to render Simulator, Local LAN Receive-Only, or Pilot Cloud status badges cleanly.
   - Add `MapCanvas` (Jetpack Compose `Canvas`) fed by immutable `Bitmap` / raster buffer snapshots outside the `RobotStateMachine` command mutex so streaming map frames never block button responsiveness.
5. **APK / Variant Strategy (`offline` vs `local` / `pilot`):**
   - Preserve the zero-permission `offline` build (`com.weback.robot`) as an offline simulator + deterministic captured-stream replay target (exercisable with zero network permissions).
   - Isolate live LAN `Socket` acquisition to either a dedicated `local` build variant (e.g., `com.weback.robot.local`) or an explicit build-time/runtime capability alongside `pilot` — requiring an approved `T4` policy update to `policies/checks.json` and `verification/checks/apk_validator.py`.

---

## 12. Recommended Implementation Sequencing

Every phase below assumes strict **SDD 2.0 gating (`G0 -> G3 -> G4 -> G6`)** under human PO/Lead approval:

1. **Phase 0 — Git & Governance Reconciliation (Prerequisite Before Master Spec Implementation):**
   - Align local workspace and `main` branch cleanly onto canonical `origin/main` (`184175a`), evaluate/merge or close `perf/opt-a`/`perf/opt-b`, prune obsolete `.worktrees/*` and `swarm-*` branches, and refresh stale `README.md` / version strings.
2. **Phase 1 — Master Specification, Threat Model & `T4` Policy Governance (`G0`–`G3`):**
   - Author the Local-First Rapido R8S Master Specification, explicit Threat Model / ADR resolving: (a) clean-room provenance of `hosl*` frame specs, (b) RFC 1918 raw TCP trust policy vs cloud HTTPS/WSS invariants (`C-006`), and (c) whether live LAN acquisition lives in a dedicated `local` variant or gated `pilot` extension, plus the `T4` update to `policies/checks.json` and `apk_validator.py`.
3. **Phase 2 — Offline HOSLAM Codec & Capture Replay Oracle (No Network Permissions Required):**
   - Define byte-level wire contracts and build pure-Kotlin `HoslamFrameExtractor`, additive checksum verifier, and `java.util.zip.Inflater`-backed `HoslmapZlibDecoder` verified in `testDebugUnitTest` (offline build!) against sanitized golden test slices derived from the `4,602,152`-byte capture (`77` `hoslmap`, `77` `hoslcac`, `76` `hosltraj`, `230` checksum-valid frames) **[SUPPLIED-RESEARCH]** plus fuzz/corrupt-frame negative tests.
4. **Phase 3 — Offline `MapCanvas` Rendering & UI Decoupling:**
   - Decouple `DashboardViewModel` from hardcoded simulator labels; implement `SlamMapState` + Compose `MapCanvas` + offline file/fixture stream player so map rendering (`77` decoded `hoslmap` frames) works end-to-end with zero permissions and zero physical device access.
5. **Phase 4 — Receive-Only Local TCP Client (Mock Server First, Physical LAN Device Second):**
   - Implement `LocalTcpTelemetryClient` + `LocalLanEndpointTrustPolicy` (`192.168.1.252:9999` configurable target), validate timeout/backoff/buffer limits against a synthetic `ServerSocket` test harness on localhost/test dispatcher first, and only then execute a scoped receive-only device acceptance run against the physical Rapido R8S LAN endpoint under operator oversight.
6. **Phase 5 — Protocol Research Closure (Gated Future Milestones):**
   - Separately spec and verify `hosltraj` coordinate transforms, `hoslcac` / auxiliary frame semantics, local command/control protocol (if discovered safely), and Zigma Free compatibility **before** adding trajectory overlays or write/control capabilities.

---

## 13. Evidence References

*(All line ranges verified directly in the working tree or `.worktrees/fct-004c-impl` during this audit.)*

- **Governance & Specs:**
  - [constitution.md](file:///home/quan/workspace/project/weback-android/specs/constitution.md#L1-L84) (`C-001`–`C-014`, governance authority matrix)
  - [tech-stack.md](file:///home/quan/workspace/project/weback-android/specs/tech-stack.md#L1-L116) (L89 approves `java.util.zip.Inflater`; prohibited libs & architecture rules)
  - [roadmap.md](file:///home/quan/workspace/project/weback-android/specs/roadmap.md#L1-L195) (`INIT-001` through `FCT-009`, including `FCT-005` SLAM Map Canvas)
  - [RE_BASELINE.md](file:///home/quan/workspace/project/weback-android/docs/reference/RE_BASELINE.md#L1-L123) (WeBack 6.1.7 baseline, `REG-01`–`05`, `UNK-01`–`04`, `OOS-01`–`04`)
- **Build, Manifests & Network Config:**
  - [app/build.gradle.kts](file:///home/quan/workspace/project/weback-android/app/build.gradle.kts#L9-L48) (`com.weback.robot`, `.pilot`, `minSdk 31`, `targetSdk 35`, `testBuildType = "pilot"`)
  - [gradle/libs.versions.toml](file:///home/quan/workspace/project/weback-android/gradle/libs.versions.toml#L1-L46) (AGP `8.7.2`, Kotlin `2.1.21`, OkHttp `4.12.0`, Compose BOM `2024.10.01`, Robolectric `4.14.1`)
  - [AndroidManifest.xml (main)](file:///home/quan/workspace/project/weback-android/app/src/main/AndroidManifest.xml#L4-L14) & [AndroidManifest.xml (pilot)](file:///home/quan/workspace/project/weback-android/app/src/pilot/AndroidManifest.xml#L5) & [network_security_config.xml](file:///home/quan/workspace/project/weback-android/app/src/main/res/xml/network_security_config.xml#L2-L4)
  - [strings.xml](file:///home/quan/workspace/project/weback-android/app/src/main/res/values/strings.xml#L4) & [README.md](file:///home/quan/workspace/project/weback-android/README.md#L24-L26) (stale version/milestone metadata)
- **Domain, Protocol & Security Code:**
  - [DeviceCapabilityClassifier.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/domain/device/DeviceCapabilityClassifier.kt#L36-L56) (`"rapido-r8s-"` on L38 inside `laserSlamPrefixes`)
  - [RobotTransport.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/protocol/RobotTransport.kt#L11-L14), [RobotState.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/domain/model/RobotState.kt#L6-L24), [RobotCommand.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/domain/model/RobotCommand.kt#L6-L11), [RobotMode.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/domain/model/RobotMode.kt#L6-L15)
  - [DashboardViewModel.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/ui/DashboardViewModel.kt#L43-L69,L365-L397) (`RobotUiState`, hardcoded `isSimulator = true` on L376, `DEFAULT_APP_VERSION` on L389)
  - [AuthorizedPilotEndpointTrustPolicy.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/security/AuthorizedPilotEndpointTrustPolicy.kt#L29-L65,L336-L368) (`IpAddressPolicy` blocking `192.168.0.0/16` at L57; `validateSocketDestination` at L336; `validatePilotUri` at L350)
  - [OkHttpWebSocketTransport.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/protocol/ws/OkHttpWebSocketTransport.kt#L94-L100,L458-L479) (`WsTelemetryFrame` JSON-only & `mapWorkingStatus` coupling)
  - [OkHttpDeviceInventoryGateway.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/protocol/inventory/OkHttpDeviceInventoryGateway.kt#L196,L219) (`mapWorkingStatus` location)
  - [PilotReadOnlyTransportBoundary.kt](file:///home/quan/workspace/project/weback-android/app/src/main/java/com/weback/robot/protocol/pilot/PilotReadOnlyTransportBoundary.kt#L902-L950) (`sendBinaryOutbound` abort enforcement)
  - [ExternalPilotAuthorization.kt (`origin/main`)](file:///home/quan/workspace/project/weback-android/.worktrees/fct-004c-impl/app/src/main/java/com/weback/robot/security/ExternalPilotAuthorization.kt#L371-L395) & [AppContainer.kt (`origin/main`)](file:///home/quan/workspace/project/weback-android/.worktrees/fct-004c-impl/app/src/main/java/com/weback/robot/core/AppContainer.kt#L71-L125)
- **Verification, Tests & Reconciliation Evidence:**
  - [DomainPurityTest.kt](file:///home/quan/workspace/project/weback-android/app/src/test/java/com/weback/robot/domain/DomainPurityTest.kt#L21-L39) (`android.`, `androidx.`, `kotlinx.`, `okhttp3.` ban in `domain/`)
  - [EndpointTrustAndRedirectTest.kt](file:///home/quan/workspace/project/weback-android/app/src/test/java/com/weback/robot/security/EndpointTrustAndRedirectTest.kt#L98-L119) (static source ban list)
  - [checks.json](file:///home/quan/workspace/project/weback-android/policies/checks.json#L1-L147) & [antipatterns.json](file:///home/quan/workspace/project/weback-android/verification/antipatterns.json#L5-L88) & [apk_validator.py](file:///home/quan/workspace/project/weback-android/verification/checks/apk_validator.py#L25-L70,L236-L356)
  - [fct004c_candidate_reconciliation_and_device_acceptance_report.md](file:///home/quan/workspace/project/weback-android/artifacts/verification/fct004c_closeout/fct004c_candidate_reconciliation_and_device_acceptance_report.md#L25-L86) (rejection of `51bdd70` / canonicalization of `56ab8c8` = `origin/main` `184175a`)

---

## 14. Unresolved Questions Requiring Research

1. **Git Baseline Normalization Target:** Should Master Specification authoring begin strictly after fast-forwarding/checking out `origin/main` (`184175a`), and which parts of `perf/opt-a-ci-diagnostic-cache` / `perf/opt-b-gradle-harness-tests` should be landed beforehand? **[UNKNOWN]**
2. **Product Coexistence Scope (Pure Local-First vs. Hybrid Cloud+Local):** Should local-first Rapido R8S replace the WeBack cloud `pilot` workflow (FCT-003/004C) or coexist alongside offline simulator + cloud pilot? **[UNKNOWN]**
3. **Build Variant & Policy Governance Path (`POL-INT-01` / `T4`):** Will live LAN TCP access live in a new `local` build variant (e.g., `com.weback.robot.local`) or inside a dual-purpose `pilot` build, and how will `apk_validator.py` & `checks.json` validate RFC 1918 socket permissions without relaxing `offline` (`0` perms) or cloud TLS/SSRF bans? **[UNKNOWN]**
4. **`hoslmap` Wire Header & Raster Metadata Schema:** What exact byte offsets, width/height/origin/resolution fields, occupancy cell encoding (free/wall/unknown), and ZLIB payload boundaries produced the `77` decoded `hoslmap` rasters in the `4,602,152`-byte Windows capture **[SUPPLIED-RESEARCH]** (needed before writing deterministic golden test oracles)? **[UNKNOWN]**
5. **`hosltraj` Coordinate Transform & `hoslcac` / Auxiliary Frame Semantics:** How do `76` `hosltraj` path points scale/translate onto the `hoslmap` grid, and what data (calibration, areas, room segments, status, keep-out zones?) do `77` `hoslcac` frames carry? **[UNKNOWN]**
6. **TCP Framing, Handshake & Local Command/Control Protocol:** Does `192.168.1.252:9999` require any keepalive/subscription packet or push autonomously; does it support local control commands (`Clean`/`Pause`/`Dock`), or is control strictly cloud/unavailable on stock Rapido R8S firmware? **[UNKNOWN]**
7. **Zigma Free Firmware Compatibility:** Does Zigma Free expose the same TCP `9999` `hosl*` stream, add authentication/TLS, or use a distinct local protocol? **[UNKNOWN]**

---

## 15. Readiness Assessment for Master Specification Authoring

**Verdict: READY WITH PREREQUISITES (`CONDITIONAL GO`)**

| Assessment Dimension | Verdict | Rationale |
| :--- | :---: | :--- |
| **Engineering Foundation & Verification Harness** | **READY** | Gradle `8.10.2`, AGP `8.7.2`, SDK 35, Compose Material3, Keystore AES-256-GCM, pure `domain/` layer, and SDD 2.0 harness (`195/195` harness selftests, `153/153` debug unit tests passing live) provide an exceptionally solid engineering base. |
| **Codebase Git Anchor (`HEAD` `51bdd70`)** | **NOT READY (Blocker Until Re-Anchored)** | Do **not** fork local-first implementation or baseline traceability off root `HEAD` (`51bdd70`) or stale local `main` (`bc7f6d6`). Re-anchor first to canonical `origin/main` (`184175a`). |
| **Wire Specification & Golden Capture Oracle** | **PARTIALLY READY (Sufficient for Receive-Only `hoslmap` MVP)** | **[SUPPLIED-RESEARCH]** establishes reproducible `192.168.1.252:9999` capture (`230/230` frames checksum-passed, `77` `hoslmap` rasters decoded), which is sufficient to author a scoped **Receive-Only Local LAN `hoslmap` Ingestion & `MapCanvas` Specification** once exact `hoslmap` header/cell layout evidence and sanitized golden test fixtures are documented from the Windows capture — while explicitly deferring `hosltraj` transforms, `hoslcac`, local commands, and Zigma Free as `G0`-isolated unknowns. |
| **Policy & Security Governance Framing** | **PREREQUISITE DECISION REQUIRED (`G0`–`G2`)** | PO & Lead Maintainer must decide before `G2`/`G3` how `apk_validator.py`, `policies/checks.json` (`T4`), `EndpointTrustPolicy` (`192.168.0.0/16` RFC 1918 carveout for raw TCP only), and variant topology permit `192.168.1.252:9999` while keeping HTTP/WSS cleartext disabled and the `offline` APK permission-free. |

**Bottom Line:** You are **ready to start authoring the Master Specification cleanly** on top of **canonical `origin/main` (`184175a`)** scoped initially to **deterministic HOSLAM capture replay + receive-only `hoslmap` LAN TCP viewing**, provided Git re-anchoring and the PO/Lead RFC 1918 / `local` variant governance questions (Section 14, Q1–Q4) are resolved in Gate G0–G2 before writing any production Kotlin or policy edits.

---
*End of Stage 0 Baseline Audit Report. Hard stop as instructed — no specifications authored, no files in repository modified.*

# FCT-002 — G3 Specification Review Readiness Report

**Date:** 2026-11-25T04:31Z  
**PR:** [QuanCters/weback-android#5](https://github.com/QuanCters/weback-android/pull/5)  
**Branch:** `spec/fct-002-simulated-robot-control`  
**Status:** Specification published — awaiting independent G3 review

---

## 1. Immutable Candidate Identity

| Property | Verified Value |
| :--- | :--- |
| **Candidate SHA** | `68d3180a943cea479830527e9e75eb2a870221ca` |
| **Tree SHA** | `bb98250147a75eda633d13be9ee7b5e69fa8f5eb` |
| **Base main SHA** | `e7d518137fdca573b7ae799ea0705165c541c1a4` |
| **Policy `checks.json` SHA-256** | `e688b6fef22290281facf91d26f42ae53ff527ca7f6b599a750d24d66873985e` |
| **Working tree** | Clean (`nothing to commit, working tree clean`) |
| **Merge base** | `e7d518137fdca573b7ae799ea0705165c541c1a4` (identical to main HEAD) |

---

## 2. Diff Scope Verification

All changes are strictly within `specs/changes/FCT-002/` — **766 insertions, 0 deletions across 7 new files**:

| File | Lines | Purpose |
| :--- | :--- | :--- |
| [proposal.md](https://github.com/QuanCters/weback-android/blob/68d3180/specs/changes/FCT-002/proposal.md) | 56 | Problem statement, objectives, scope boundaries, RE vs. simulator provenance |
| [requirements.md](https://github.com/QuanCters/weback-android/blob/68d3180/specs/changes/FCT-002/requirements.md) | 111 | 8 requirements (`REQ-CTRL-201`..`208`), 24 acceptance criteria |
| [design.md](https://github.com/QuanCters/weback-android/blob/68d3180/specs/changes/FCT-002/design.md) | 148 | Architecture, state diagram, command lifecycle, concurrency, virtual-time |
| [validation.md](https://github.com/QuanCters/weback-android/blob/68d3180/specs/changes/FCT-002/validation.md) | 48 | 16 independent test oracles with expected assertions |
| [tasks.md](https://github.com/QuanCters/weback-android/blob/68d3180/specs/changes/FCT-002/tasks.md) | 99 | 5 TDD implementation tasks (blocked until G3 approval) |
| [traceability.json](https://github.com/QuanCters/weback-android/blob/68d3180/specs/changes/FCT-002/traceability.json) | 271 | 100% AC→oracle→check mapping (all `PLANNED`, 0% executed) |
| [risk-assessment.md](https://github.com/QuanCters/weback-android/blob/68d3180/specs/changes/FCT-002/risk-assessment.md) | 33 | 6 risks identified, T2 classification rationale |

**Zero modifications to:** `policies/`, `verification/`, `app/`, `gradle/`, `build.gradle.kts`, `settings.gradle.kts`, or any production/infrastructure files.

---

## 3. CI Verification Evidence

```
========================================
  VERIFICATION SUMMARY: fct002-spec-verify
  Total checks: 7 | Passed: 7 | Failed: 0 | Skipped: 0
  RESULT: ALL PASSED
========================================
```

**Evidence artifact:** [`report.json`](file:///home/quan/workspace/project/weback-android/.worktrees/fct-002-spec/artifacts/verification/fct002-spec-verify/report.json)

| Check ID | Result | Duration | Notes |
| :--- | :--- | :--- | :--- |
| `spec-hygiene` | ✅ PASS | 0.12s | Cross-spec ID uniqueness, traceability coverage, path validity |
| `harness-selftests` | ✅ PASS | 17.95s | Python harness selftests (FCT-000 regression) |
| `gradle-wrapper-validation` | ✅ PASS | 0.06s | Wrapper integrity |
| `android-lint` | ✅ PASS | 22.95s | Zero lint errors/warnings (FCT-001 production code unchanged) |
| `android-unit-tests` | ✅ PASS | 36.57s | All existing FCT-001 tests green (FCT-002 tests are `PLANNED` only) |
| `android-build` | ✅ PASS | 18.10s | `assembleDebug` clean (no production source changes) |
| `apk-validation` | ✅ PASS | 6.27s | APK structural/security compliance |

> [!IMPORTANT]
> **FCT-001 vs. FCT-002 Test Distinction:** The `android-unit-tests` check executes existing FCT-001 regression tests only (`RobotStateTest`, `AppContainerTest`, `DashboardViewModelTest`). FCT-002 acceptance tests (`TEST-CTRL-201`..`216`) are `PLANNED` specifications — none are implemented or verified. This is by design for a specification-only PR.

---

## 4. Ten Review Areas — Section Index

The following table maps each review area to the exact specification sections for independent review:

| # | Review Area | Primary Document | Sections / Elements |
| :--- | :--- | :--- | :--- |
| **1** | RobotMode and RobotCommand taxonomy | [requirements.md](https://github.com/QuanCters/weback-android/blob/68d3180/specs/changes/FCT-002/requirements.md) `REQ-CTRL-201`, [design.md](https://github.com/QuanCters/weback-android/blob/68d3180/specs/changes/FCT-002/design.md) §1–§2 | `AC-201.1`: `RobotCommand` enum (`CLEAN`, `PAUSE`, `RESUME`, `DOCK`) with `wireStatus` mapping. `AC-201.2`: `RobotMode` 8-entry enum. `AC-201.3`: Domain purity constraint. Design §2 wire token mapping table. |
| **2** | Command transition matrix & low-battery/fault guards | [requirements.md](https://github.com/QuanCters/weback-android/blob/68d3180/specs/changes/FCT-002/requirements.md) `REQ-CTRL-202`, [design.md](https://github.com/QuanCters/weback-android/blob/68d3180/specs/changes/FCT-002/design.md) §2 | `AC-202.1`: Valid transition pairs. `AC-202.2`: Rejected transitions with `INVALID_TRANSITION`/`FAULT_ACTIVE`. `AC-202.3`: `batteryPercentage < 15` → `LOW_BATTERY`. Design §2 `stateDiagram-v2`. |
| **3** | Command identity, acknowledgement & rejection semantics | [requirements.md](https://github.com/QuanCters/weback-android/blob/68d3180/specs/changes/FCT-002/requirements.md) `REQ-CTRL-203`, [design.md](https://github.com/QuanCters/weback-android/blob/68d3180/specs/changes/FCT-002/design.md) §3 | `AC-203.1`: `CommandExecutionState` sealed hierarchy with `commandId`. `AC-203.2`: `Pending` → `Acknowledged` lifecycle. `AC-203.3`: `Pending` → `Rejected` on transport failure. |
| **4** | Duplicate & conflicting command concurrency | [requirements.md](https://github.com/QuanCters/weback-android/blob/68d3180/specs/changes/FCT-002/requirements.md) `REQ-CTRL-204`, [design.md](https://github.com/QuanCters/weback-android/blob/68d3180/specs/changes/FCT-002/design.md) §3 | `AC-204.1`: Duplicate suppression (same command while `Pending`). `AC-204.2`: Conflicting command blocking + `COMMAND_IN_FLIGHT`. `AC-204.3`: Post-settlement clean acceptance. Design §3 single-writer gate + `Mutex`. |
| **5** | Cancellation & Pending-state cleanup | [requirements.md](https://github.com/QuanCters/weback-android/blob/68d3180/specs/changes/FCT-002/requirements.md) `REQ-CTRL-207` (`AC-207.3`), [design.md](https://github.com/QuanCters/weback-android/blob/68d3180/specs/changes/FCT-002/design.md) §3, §5 | `DismissCommandFeedback` intent clears transient `Acknowledged`/`Rejected` banners to `Idle` without altering `RobotState` or cancelling simulation. **Note:** Explicit in-flight command _cancellation_ (aborting a `Pending` command before transport response) is **not specified** in FCT-002 — this is an identified explicit scope boundary, not a silent omission. |
| **6** | Simulator virtual-time scheduling & lifecycle ownership | [requirements.md](https://github.com/QuanCters/weback-android/blob/68d3180/specs/changes/FCT-002/requirements.md) `REQ-CTRL-205`, [design.md](https://github.com/QuanCters/weback-android/blob/68d3180/specs/changes/FCT-002/design.md) §4 | `AC-205.2`: `DispatcherProvider` injection, zero `Thread.sleep`/wall clocks. Design §4: `cleanBatteryDrainIntervalMs`, `returnToDockDurationMs`, `chargeIntervalMs` progression rules. `close()` lifecycle cleanup. |
| **7** | Battery & docking invariants | [requirements.md](https://github.com/QuanCters/weback-android/blob/68d3180/specs/changes/FCT-002/requirements.md) `REQ-CTRL-206`, [design.md](https://github.com/QuanCters/weback-android/blob/68d3180/specs/changes/FCT-002/design.md) §4 | `AC-206.1`: `0..100` bounds, monotonic drain/charge, auto-`RETURNING_DOCK` below 15%. `AC-206.2`: `isDocked ↔ (DOCK ∣ CHARGING)`. `AC-206.3`: Identity/metadata preservation, `errorCode` consistency. |
| **8** | Compose UI control-availability semantics | [requirements.md](https://github.com/QuanCters/weback-android/blob/68d3180/specs/changes/FCT-002/requirements.md) `REQ-CTRL-207`, `REQ-CTRL-208`, [design.md](https://github.com/QuanCters/weback-android/blob/68d3180/specs/changes/FCT-002/design.md) §5 | `AC-207.1`: `ControlAvailability.from()` delegates to `RobotStateMachine` (single truth source). `AC-208.1`: `testTag`s `btn_clean`, `btn_pause`, `btn_resume`, `btn_dock`, `command_status_banner`. |
| **9** | Robolectric compatibility & test execution strategy | [validation.md](https://github.com/QuanCters/weback-android/blob/68d3180/specs/changes/FCT-002/validation.md), [tasks.md](https://github.com/QuanCters/weback-android/blob/68d3180/specs/changes/FCT-002/tasks.md) Task 4, [design.md](https://github.com/QuanCters/weback-android/blob/68d3180/specs/changes/FCT-002/design.md) §6 | `TEST-CTRL-215`: Robolectric + `createComposeRule()` inside `testDebugUnitTest` (JVM, no emulator). Design §6: Robolectric + Compose UI Test JUnit4 + `isIncludeAndroidResources = true`. All Compose UI tests run within existing `android-unit-tests` check. |
| **10** | RE-observed vs. designed simulator behavior | [proposal.md](https://github.com/QuanCters/weback-android/blob/68d3180/specs/changes/FCT-002/proposal.md) §4, [requirements.md](https://github.com/QuanCters/weback-android/blob/68d3180/specs/changes/FCT-002/requirements.md) §1 Provenance Legend | Every requirement tagged `[RE-OBSERVED]` or `[SIMULATOR-DESIGN]`. RE facts: wire tokens (`"Clean"`, `"Pause"`, `"GoHome"`), `RESUME` sends `"Clean"`. Simulator designs: `CommandExecutionState`, `< 15%` guard, deterministic step timings, `ControlAvailability` — explicitly labeled as client engineering, not hardware claims. |

---

## 5. Explicitly Unspecified Contracts

> [!NOTE]
> The following items are **intentionally out of scope** for FCT-002, not silent omissions:

1. **In-flight command cancellation:** No mechanism to abort a `Pending` command before transport responds. `DismissCommandFeedback` only clears settled banners.
2. **Command timeout:** No explicit timeout duration is defined for `Pending` → `Rejected(TIMEOUT)`. The `SimulatorConfig` supports failure injection but no auto-timeout clock.
3. **FAULT → recovery transition:** No explicit command clears `FAULT` mode. Recovery path is unspecified (deferred to hardware-informed milestones).
4. **Multi-robot support:** Single robot model only. No robot selection or identity switching.
5. **Persistent command history:** No command audit log beyond transient `CommandExecutionState`.

---

## 6. G3 Readiness Recommendation

| Gate | Assessment |
| :--- | :--- |
| **G1 (Proposal)** | ✅ Ready — Problem statement, objectives, scope, non-goals, and RE provenance separation are complete. |
| **G2 (Specification & Architecture)** | ✅ Ready — 8 requirements, 24 acceptance criteria, state transition diagram, concurrency model, and package architecture are fully specified. |
| **G3 (Implementation Readiness)** | ✅ Ready — 5 TDD tasks with file manifests, 16 independent test oracles, 100% traceability, risk register, and 7/7 CI checks passing. |

> [!IMPORTANT]
> **Recommendation:** The FCT-002 specification baseline is **G3-ready for independent review**. All seven specification documents are published, CI verification passes 7/7 with the unchanged permanent policy, and all acceptance criteria are `PLANNED` with zero premature verification claims. The specification PR is open and awaiting Product Owner and Lead Maintainer review before implementation authorization.

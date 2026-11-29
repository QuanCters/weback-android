# Stage L01R2 Gate Readiness Report (`LOC-001` rev `1.1.0`)

- **Verdict:** **`CHANGES_REQUIRED`**
- **Base Anchor:** `184175a14e5eb6659396c95624e2d3b08d1078a1` (`tree` `4a460199553cb237114895d105f4e20971f409d6`)
- **Reviewed Manifest Digest:** `016f04018555cd549ae347b02ad14a5e5663379a13a7deb31d87ca60d09074e8`

---

## 1. Gate-by-Gate Readiness Summary

| Gate / Transition | Authority | Current Status | Blocking Findings & Exact Conditions |
|---|---|---|---|
| **G0 (Scope Ready)** | Product Owner | **BLOCKED (Pending L01F2 & Human Sign-Off)** | Problem scope, `T4` risk tier, simulator/pilot preservation, and unsupported feature boundaries are sound; await PO signature after `L01F2` clears `FIND-L01R2-01`..`06`. |
| **G1 (Spec Approved)** | Product Owner | **BLOCKED (`CHANGES_REQUIRED`)** | Blocked by **`FIND-L01R2-05`** (`AC-508.2` mandates unnecessary global `SecretRedactor.kt` regex change) and **`FIND-L01R2-06`** (`AC-504.1` & `hoslam-evidence-and-unknowns.md` §2 mix observed capture vs defensive `N=0`/`NaN`/`Infinity` constraints vs `U04`). |
| **G2 (Design Ready)** | Lead Maintainer | **BLOCKED (`CHANGES_REQUIRED`)** | Blocked by **`FIND-L01R2-01`** (`AppContainer` vs `src/test/` compile incompatibility), **`FIND-L01R2-02`** (`testLocal.setSrcDirs` drops `L02A`–`L03A`, `DomainPurityTest`, & `DashboardScreenControlTest`), **`FIND-L01R2-03`** (`apk_validator.py` `;`-terminated DEX descriptors miss `$` inner/lambda classes & omit `PilotCapabilityBridgeImpl`), and **`FIND-L01R2-04`** (`design.md` §3 Mermaid diagram contradicts §3.2 Retention Table on `Background`/`Rotation`). |
| **G3 (`Task 2` / `L02A`)** | Lead Maintainer & Verification Agent | **BLOCKED BY POL-GATE-01 §3.1** | `L02A` framer contract (`FIND-L01R-01`, `02` `CLOSED`) is technically sound, **but** per `POL-GATE-01` §3.1, `L02A` cannot begin until `LOC-001` closes `FIND-L01R2-01`..`06`, receives `G0`–`G2` & `G3(L02A)` human approvals, and lands on `main` (resolving whether `L02A` tests reside in `src/testLocalShared/` per `FIND-L01R2-02`). |
| **Future `L04A` T4 Transition** | PO + Lead Maintainer + `TRANSITION_AUTHORIZATION` | **NOT AUTHORIZED (Proposal Only)** | Requires `Task 4` (`L03A`) merged, resolution of `FIND-L01R2-01`, `02`, `03`, `07`, external `TRANSITION_AUTHORIZATION` JSON (`canonical_policy_sha256` computed in `L04A` PR), atomic `checks.baseline.json` -> `fd870ee6...`, `traceability.json` check promotion, and post-merge `vars.APPROVED_POLICY_SHA256` update. |
| **Future `E-002` / `HIL-01`..`06`** | Owner / PO + Lead Maintainer | **`NOT_RUN`** | Explicitly unexecuted (`hoslmap_20261127_075438.bin` absent in CI; physical robot HIL forbidden before `L04B` + explicit human HIL authorization). |

---

## 2. Minimal Required `L01F2` Spec-Only Punchlist (Before `G0`–`G2` Approval)

1. **`FIND-L01R2-01` (`P1`):** Reconcile `design.md` §1.1, `tasks.md` `Task 5`, and `t4-transition-proposal.md` §2.2 so `AppContainer` (`src/main/`) decoupling cleanly accounts for existing `DefaultAppContainer` / `app.container.*` callers across the 12 `src/test/` files + `PilotDeviceAcceptanceInstrumentationTest.kt` (`src/androidTest/`), authorizing targeted container-accessor migration / `src/testCloudPilot/` split while preserving all 157 test assertions intact — and list exact `src/main/` vs `src/cloudPilot/` class ownership (`OfflineFixture*`, `SessionCoordinator`, `DeviceInventoryRepository`, `PilotReadOnlyTransportBoundary`, etc.).
2. **`FIND-L01R2-02` (`P1`):** Align `tasks.md` (`Tasks 2–5`), `design.md` §1.1, and `t4-transition-proposal.md` §2.2 so `DashboardScreenControlTest`, `DomainPurityTest`, `TestDispatcherProvider`, and all `L02A`/`L02B`/`L03A` tests + `hoslam/` resources actually compile and execute under `testLocalUnitTest` (e.g., author LOC-001 shared tests in `src/testLocalShared/` or relocate only cloud-pilot tests into `src/testCloudPilot/`).
3. **`FIND-L01R2-03` (`P1`):** Replace `;`-terminated exact DEX class descriptors in `t4-transition-proposal.md` §3 item 2 with `$`-aware stem/package prefix matching (`cls == f"{stem};" or cls.startswith(f"{stem}$")`) covering `DefaultPilotContainer`/`PilotCapabilityBridgeImpl`, `PilotCapabilityRestrictedInventoryGateway`, `PilotReadOnlyWebSocketTransport`, `AndroidKeystoreAeadCipherProvider`, and `PilotReadinessSheet`, with `$Companion`/`$lambda` selftests in `TEST-LOCAL-521`.
4. **`FIND-L01R2-04` (`P1`):** Fix `design.md` §3 Mermaid diagram (`lines 123, 128, 133, 138`) so `Background` and `Rotation` transition to `Disconnected` (matching §3.2 `lines 167–168`), leaving `Idle` for `Stop`/`Exit`/`TargetChange`, and document `Disconnected`/`Error` behavior on `Rotation` and `UserStart`.
5. **`FIND-L01R2-05` (`P2`):** Drop shared `SecretRedactor.kt` / `SecretRedactorTest.kt` modifications from `AC-508.2`, `design.md` `line 191`, `tasks.md` `Task 6`, and `validation.md` `TEST-LOCAL-517`; keep shared `SecretRedactor.kt` untouched and confine any local IPv4/exception sanitizer strictly to `src/local/` alongside construction-time IP-free `LocalDiagnosticEvent`.
6. **`FIND-L01R2-06` (`P2`):** Clearly separate in `hoslam-evidence-and-unknowns.md` §2 and `AC-504.1`: (a) `E-002` observed `1..144` 8-byte slots + `(L-16)%8 == 0`, (b) defensive pure-octet length validation (`N >= 0` at `L >= 16` without IEEE-754 float parsing or coordinate arithmetic), and (c) unknown `U04` semantics (`float32` vs fixed-point, whether `N=0` / non-finite occurs on firmware, coordinate transforms).
7. **`FIND-L01R2-07` (`P3`, recommended in same `L01F2` pass):** Add mandatory post-`L04A`-merge step in `t4-transition-proposal.md` §4.3 to update `vars.APPROVED_POLICY_SHA256` to the landed 15-check `canonical_policy_sha256` before starting `L04B`.

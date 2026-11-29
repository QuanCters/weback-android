# Stage L01R — `L02A` Readiness Assessment (`LOC-001 Task 2`)

- **Target Task:** `Task 2` (`L02A` — Pure HOSLAM Envelope Framer, Modular Checksum & Typed Errors) in `specs/changes/LOC-001/tasks.md` (lines 17-22)
- **Risk Tier:** `T3` (under `LOC-001` `T4` ceiling)
- **Readiness Verdict:** **`BLOCKED`** (by `FIND-L01R-01`, `FIND-L01R-02`, pending `G0`–`G3` human approval, and pending `LOC-001` spec commit per `POL-GATE-01` §3.1)

---

## 1. Can `L02A` Proceed Completely Offline Without Protected or Platform Changes?

**Architecturally YES — zero edits required to:**
- `policies/` (protected verification policy stays at `fd870ee6...`)
- `verification/` (existing `spec_validator.py`, `gradle_test_adapter.py`, `apk_validator.py`, `run.py` require zero changes)
- `app/build.gradle.kts`, `gradle/libs.versions.toml`, `gradle/` (all Kotlin/JUnit dependencies already pinned)
- `app/src/main/AndroidManifest.xml`, `app/src/pilot/AndroidManifest.xml`, `network_security_config.xml`
- Cloud endpoint policies (`AuthorizedPilotEndpointTrustPolicy`) and `PilotAuthorizationGate`
- Robot firmware or live LAN/cloud hardware

`L02A` executes 100% inside pure JVM (`testDebugUnitTest` + `testPilotUnitTest` + `DomainPurityTest`) with zero sockets, zero `Inflater`, and zero Android permissions.

---

## 2. Audit of Proposed `L02A` Task Contract (`tasks.md` lines 17-22)

| Contract Dimension | Proposed `L02A` Definition | Audit Findings & Required Revisions |
|---|---|---|
| **Dependencies & Prerequisites** | *"PO & Lead Maintainer G0/G1/G2/G3 approval on LOC-001 (L01)"* | **GAP (`FIND-L01R-01`):** Missing `POL-GATE-01` §3.1 requirement that the approved `LOC-001` specification PR be committed/landed on `main` (clean checkout) before `L02A` executes `--lane candidate`. Also `G0`–`G2` is blocked by `FIND-L01R-01`..`06`. |
| **Allowed Paths** | `app/src/main/java/com/weback/robot/domain/map/`, `app/src/main/java/com/weback/robot/protocol/local/codec/`, `app/src/test/java/com/weback/robot/protocol/local/codec/`, `specs/changes/LOC-001/traceability.json` (status updates only) | **BLOCKER (`FIND-L01R-01`):** `TEST-LOCAL-503`, `TEST-LOCAL-504`, and `TEST-LOCAL-505` (mapped to `L02A`) require `valid_mixed.bin`, `truncated.bin`, `unknown_magic.bin`, `bad_checksum.bin`, and `oversized_header.bin`, which do not exist in `.worktrees/rapido-local-spec/` and cannot be added under `app/src/test/resources/` without violating `Task 2` `Allowed Paths`. |
| **Prohibited Paths** | All other production/UI/DI/pilot paths (`MainActivity.kt`, `AppContainer.kt`, `pilot/`, `local/`), `policies/`, `verification/`, `app/build.gradle.kts`, manifests, `.github/` | **GOOD**, provided `app/src/test/resources/` (synthetic authored vectors only) is handled explicitly as above. |
| **Acceptance Criteria** | `REQ-LOCAL-502` (`AC-502.1`, `AC-502.2`) | **BLOCKER (`FIND-L01R-01`, `FIND-L01R-02`):** `AC-502.2` bundles `L02B` (`InvalidDimensions`, `InvalidPadding`, `UnsupportedLayout`), `L03A` (replay EOF, 0-map map-view gate), and `L04B` (`ReadDeadline`, `Cancelled`) exclusively into `L02A`, and leaves `EndOfStream` vs `Disconnected`, `0x80000010` error (`FrameTooLarge` vs `InvalidLength`), byte-shift `Long` casting, error offset semantics, and framer output type ambiguous. |
| **Test Oracles** | `TEST-LOCAL-502`..`505`, `TEST-LOCAL-510` | **BLOCKER (`FIND-L01R-02`):** `TEST-LOCAL-505` accepts `(FrameTooLarge / InvalidLength)` for `0x80000010` and `0xFFFFFFFF`, failing to catch signed-`Int` length bugs. |
| **Hard-Stop Conditions** | Zero `Inflater`/ZLIB, zero sockets, zero policy/Gradle/manifest edits, stop after `L02A` PR verification (`11/11` candidate lane) | **VERIFIED** (preserve strict vertical-slice boundary; do not proceed into `L02B` or `L03A` without `L02A` merge). |

---

## 3. Exact Unblock Checklist Before Authorizing `L02A`

1. Resolve `FIND-L01R-01` through `FIND-L01R-06` (and address `FIND-L01R-07`..`10`) in `specs/changes/LOC-001/`.
2. Re-run `spec_validator.py` and confirm zero traceability/schema/link errors.
3. Obtain formal human approvals: `G0` (PO), `G1` (PO), `G2` (Lead Maintainer), and `G3` for `Task 2` (`L02A`) (Lead Maintainer + Verification Agent).
4. Commit and land the approved `LOC-001` spec-only PR cleanly (`--lane candidate` PASS on clean tree) before opening the `L02A` implementation branch.

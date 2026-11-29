# Stage L01R — Independent Specification Review (`LOC-001`)

- **Review Role:** Independent Principal Software Architect, Protocol Engineer, Security Reviewer, and Verification Engineer
- **Target Initiative:** `LOC-001` — Rapido R8S Local-First HOSLAM Read-Only Map Capability (Stage `L01` handoff)
- **Canonical Baseline Expected & Verified:** `184175a14e5eb6659396c95624e2d3b08d1078a1` (`origin/main`, tree `4a460199553cb237114895d105f4e20971f409d6`)
- **Worktree / Branch Reviewed:** `/home/quan/workspace/project/weback-android/.worktrees/rapido-local-spec` (`spec/rapido-local-first`)
- **Active Policy SHA-256 (`policies/checks.json`):** `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4`
- **Review Date:** `2026-11-27`
- **Final Readiness Verdict:** **`CHANGES_REQUIRED`**

---

## 1. Executive Summary

This read-only adversarial review audited the original research pack (`docs/rapido_spec_pack/`), all nine `LOC-001` specification artifacts (`specs/changes/LOC-001/`), both Stage L01 handoff reports (`docs/engineering/L01_BASELINE_RECONCILIATION_REPORT.md` and `L01_SPEC_REVIEW_PACKET.md`), the active repository governance policies (`specs/constitution.md`, `specs/tech-stack.md`, `specs/mission.md`, `specs/roadmap.md`, `specs/deployment.md`, `docs/reference/RE_BASELINE.md`, `policies/*`), the verification harness (`verification/*`), and the existing Android application and test suite on `184175a`.

### What Is Strong and Verified
1. **Baseline & Governance Integrity (Workstream A):** `.worktrees/rapido-local-spec` (`spec/rapido-local-first`) is cleanly branched from exact `origin/main` (`184175a14e5eb6659396c95624e2d3b08d1078a1`, tree `4a460199553cb237114895d105f4e20971f409d6`) with zero modifications to tracked files, `policies/`, `verification/`, `app/`, `gradle/`, `.github/`, `AGENTS.md`, `FCT-*`, rejected candidate `fct-004c-candidate` (`51bdd70`), or deferred branches `perf/opt-a-ci-diagnostic-cache` (`00a258d`) and `perf/opt-b-gradle-harness-tests` (`c1d0804`). Independent re-audit of `artifacts/verification/l01-baseline/report.json` passed `evidence.py --require-candidate` (`11/11` required checks, `195/195` harness selftests, `157/157` `debug` unit tests, `157/157` `pilot` unit tests).
2. **Stage 0 ZLIB Erratum & Epistemic Discipline (Workstream B):** `LOC-001` correctly removes `Inflater`/ZLIB from the HOSLAM TCP 9999 path while keeping cloud `REG-04` untouched, accurately preserves unknown metadata (`12..27`), `hoslcac\0`, and `hosltraj` without inventing pose/telemetry semantics, and keeps private capture `E-002` and physical `HIL-01`..`06` strictly classified as `NOT_RUN`.
3. **Synthetic Oracle Integrity (Workstream E):** Independent byte-by-byte parsing of all seven binary vectors in `docs/rapido_spec_pack/fixtures/` confirmed exact SHA-256 digests, lengths, padding (`0..3`), pixel arrays, and checksums in `manifest.json`; read-only re-execution of `verify_capture.py` passed `valid_mixed.bin` and rejected all six negative vectors as expected.

### Why Approval & `L02A` Are Blocked (`CHANGES_REQUIRED`)
Our cross-document and code-level inspection surfaced **6 `P1` defects** (2 of which directly block `L02A` execution), **3 `P2` defects**, and **1 `P3` defect**. Per review policy, any unresolved `P0`/`P1` defect blocks human spec approval.

| Finding ID | Severity | Area | Summary | Blocks `L02A`? |
|---|---|---|---|---|
| `FIND-L01R-01` | `P1` | Sequencing / Traceability | `L02A` `Allowed Paths` omits `app/src/test/resources/` needed by `TEST-LOCAL-503`..`505`, while `AC-502.2` bundles `L02B`/`L03A`/`L04B` items solely into `Task 2` (`L02A`) | **Yes** |
| `FIND-L01R-02` | `P1` | Protocol Contract / Oracle | Undefined `EndOfStream` vs `Disconnected`; `TEST-LOCAL-505` allows `InvalidLength` for `0x80000010`/`0xFFFFFFFF` (hides signed `Int` bug); Kotlin shift bug in `design.md`; missing error codes for `hoslmap\0` `< 40` / alignment mismatch; undefined error offset & `L02A` framer output type | **Yes** |
| `FIND-L01R-03` | `P1` | Security / Variant Isolation | `AC-506.2` & `t4-transition-proposal.md` claim `local` excludes/cannot instantiate cloud pilot factories/token store, which contradicts `MainActivity.kt` & `DefaultAppContainer.kt` in `src/main/` | No |
| `FIND-L01R-04` | `P1` | T4 Gradle / Validator | `t4-transition-proposal.md` omits `localImplementation` `ui-test-manifest` (breaks Compose UI tests in `testLocalUnitTest`), omits `offline`/`pilot` cross-variant substitution updates in `apk_validator.py`, and leaves `testBuildType` & `checks.baseline.json` update tentative | No |
| `FIND-L01R-05` | `P1` | FSM / Lifecycle / Trust | `Stale` FSM state has no `-> Error` edge on `15s` `frameRead` / codec fail / `180s` cap; missing background vs screen-rotation distinction (`ON_STOP` vs `isChangingConfigurations`); unresolved `.0`/`.255` `?` in `LocalLanTrustPolicy`; missing `Socket(Proxy.NO_PROXY)` | No |
| `FIND-L01R-06` | `P1` | Traceability / Privacy | `traceability.json` binds `AC-506.1`..`508.2` to `apk-validation`/`android-unit-tests` (unenforced `target_t4_check_id`), maps `AC-510.1` & `AC-509.2` only to `spec-hygiene`, and relies on `SecretRedactor` (which lacks IPv4 redaction and is outside `Task 6` `Allowed Paths`) | No |
| `FIND-L01R-07` | `P2` | Oracle / Mutation Tests | `TEST-LOCAL-511` (`HoslamCodecMutationProofTest`) JUnit mutation injection mechanism undefined and misses key mutations (signed length, `W*H` overflow, signed pixel byte, alignment bypass, aux freshness); `TEST-LOCAL-506`/`508` miss `H=0`, `< 40`, inner pad bytes, `N=0` traj | No |
| `FIND-L01R-08` | `P2` | Sequencing (`L03A`) | `Task 4` (`L03A`) `Allowed Paths` omits synthetic fixture asset path if `SyntheticReplayTelemetrySource` reads packaged assets | No |
| `FIND-L01R-09` | `P2` | Requirements / Oracles | `AC-501.2` non-fallback across local/simulator/cloud maps lacks a `local`-aware oracle in `TEST-LOCAL-522` | No |
| `FIND-L01R-10` | `P3` | Docs / Data Model | `TEST-LOCAL-523` cites `android-smoke-test` (which hardcodes `com.weback.robot`); `RasterSnapshot` `data class` holding `ByteArray` needs custom `equals`/`hashCode`/`toString` + defensive copy | No |

---

## 2. Workstream-by-Workstream Verification Summary

### A. Governance and Baseline
- **Git & Worktrees Verified:**
  - `git rev-parse HEAD` in `.worktrees/rapido-local-spec` = `184175a14e5eb6659396c95624e2d3b08d1078a1`; `HEAD^{tree}` = `4a460199553cb237114895d105f4e20971f409d6`; `git diff --stat HEAD` = empty. Only untracked files exist: `docs/engineering/L01_BASELINE_RECONCILIATION_REPORT.md`, `docs/engineering/L01_SPEC_REVIEW_PACKET.md`, and `specs/changes/LOC-001/*`.
  - Root checkout (`fct-004c-candidate`) remains at `51bdd70d0314a1bdf3a13a670ec5d418fc74879b` with only untracked `docs/rapido_spec_pack/`. `git diff --stat 184175a..51bdd70` confirmed 30 divergent files (`3,194+`, `5,405-`).
  - `perf/opt-a-ci-diagnostic-cache` (`.worktrees/perf-001-pr-a`, `00a258d`) and `perf/opt-b-gradle-harness-tests` (`.worktrees/perf-001-pr-b`, `c1d0804`) remain clean and untouched. Local `main` (`bc7f6d6`) remains untouched.
- **Protected Assets Verified Untouched:** `sha256sum` matched `L01_BASELINE_RECONCILIATION_REPORT.md` §2.1 identically across all files in `policies/` (including `checks.json` = `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4`) and `verification/`.
- **Evidence Freshness & Lane Distinction:**
  - Re-running `evidence.py --require-candidate` on `artifacts/verification/l01-baseline/report.json` returned **`Evidence Audit PASSED`** (`11/11` checks, `195` selftests, `157` debug unit tests, `157` pilot unit tests).
  - Re-running `evidence.py` without `--require-candidate` on `artifacts/verification/l01-spec-proposal/report.json` passed as diagnostic fast lane (`75` markdown files audited at `07:37:14Z–07:42:42Z`, after `LOC-001` files were written at `07:35:43Z–07:36:46Z`). Re-running `evidence.py --require-candidate` on `l01-spec-proposal/report.json` rightly **FAILED** (`Fast lane report cannot be used for candidate gate evaluation (found lane: 'fast')`).
  - Direct execution of `python3 verification/checks/spec_validator.py --repo-root .worktrees/rapido-local-spec` passed (`75` markdown files audited, schemas valid).
- **Gate & T4 Authorities:** Properly preserved (`G0`/`G1` = PO; `G2` = Lead Maintainer; `G3` = Lead Maintainer + Verification Agent; `L04A` T4 transition = dual PO + Lead Maintainer + `TRANSITION_AUTHORIZATION` + post-merge `push` tree/parent check). No human approvals were fabricated.

### B. Protocol Correctness
See full audit in [L01R_PROTOCOL_CONTRACT_REVIEW.md](L01R_PROTOCOL_CONTRACT_REVIEW.md). Core binary offsets (`hoslmap\0`, `hoslcac\0`, `hosltraj`), u32 LE length, raw u8 raster at offset 36 (no ZLIB), alignment/zero-pad formula, and modular unsigned byte-sum checksum match `E-002` evidence and `verify_capture.py`. However, **`FIND-L01R-02` (`P1`)** and **`FIND-L01R-07` (`P2`)** expose blocking gaps in `LocalCodecError` semantics, unsigned Kotlin shifting, high-bit u32 test assertions, and negative/mutation coverage.

### C. Security and Trust Boundaries
See full audit in [L01R_SECURITY_AND_T4_REVIEW.md](L01R_SECURITY_AND_T4_REVIEW.md). Offline (`com.weback.robot`) and cloud pilot (`com.weback.robot.pilot`) architectures are preserved in intent, and receive-only boundary + unauthenticated LAN disclosures are strong, but **`FIND-L01R-03` (`P1`)**, **`FIND-L01R-04` (`P1`)**, **`FIND-L01R-05` (`P1`)**, and **`FIND-L01R-06` (`P1`)** show concrete isolation, Gradle/validator, socket proxy/FSM, and IPv4 log-redaction defects against the actual `184175a` codebase.

### D. Requirements and Traceability
See full 10-requirement / 20-AC / 23-oracle matrix in [L01R_REQUIREMENT_COVERAGE_REPORT.md](L01R_REQUIREMENT_COVERAGE_REPORT.md).

### E. Verification Oracle Integrity
- Independently verified all 7 binary files in `docs/rapido_spec_pack/fixtures/` against `manifest.json` (`valid_mixed.bin` 220 B, `4` maps / `1` aux / `1` trajectory, pads `0..3`, checksums `1424`, `943`, `1342`, `1297`, `1168`, `1167`; all 6 negative vectors confirmed).
- Private capture `E-002` (`hoslmap_20261127_075438.bin`, SHA-256 `f31a89d7...`) is **NOT** in the repository or pack and remains strictly **`NOT_RUN`**.
- Physical hardware tests `HIL-01`..`06` remain **`NOT_RUN`** and strictly separated from simulated/loopback passes.

### F. Implementation Sequencing (`L02A`)
See full assessment in [L02A_READINESS_ASSESSMENT.md](L02A_READINESS_ASSESSMENT.md). Technically, `L02A` is 100% pure JVM and offline without touching `policies/`, `verification/`, Gradle, manifests, cloud policies, pilot auth, or firmware; contractually, **`L02A` is BLOCKED** by **`FIND-L01R-01`** and **`FIND-L01R-02`** plus pending `G0`–`G3` approvals and committing the approved `LOC-001` spec baseline (`POL-GATE-01` §3.1).

---

## 3. Complete Findings Summary (Detailed JSON in `L01R_FINDINGS_REGISTER.json`)

All 10 findings with full 9-field evidence records are stored in [L01R_FINDINGS_REGISTER.json](L01R_FINDINGS_REGISTER.json):
- **P0:** `0`
- **P1:** `6` (`FIND-L01R-01`, `FIND-L01R-02`, `FIND-L01R-03`, `FIND-L01R-04`, `FIND-L01R-05`, `FIND-L01R-06`)
- **P2:** `3` (`FIND-L01R-07`, `FIND-L01R-08`, `FIND-L01R-09`)
- **P3:** `1` (`FIND-L01R-10`)

---

## 4. Final Readiness Verdict

**`CHANGES_REQUIRED`**

Approval of `LOC-001` (`G0`/`G1`/`G2`) and authorization of `L02A` (`G3`) must wait until all `P1` findings (`FIND-L01R-01` through `FIND-L01R-06`) are resolved in `specs/changes/LOC-001/`, the updated specification is re-verified, committed cleanly on the spec branch, and explicitly signed off by the Product Owner and Lead Maintainer.

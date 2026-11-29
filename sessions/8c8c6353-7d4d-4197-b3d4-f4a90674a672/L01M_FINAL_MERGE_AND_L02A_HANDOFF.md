# Stage L01M-FINAL — Controlled Specification Merge & `L02A` Handoff Report

- **Final Verdict:** **`SPEC_MERGED_AWAITING_L02A_G3`**
- **Change ID & Revision:** `LOC-001` revision `1.2.0` (`Stage L01F2` frozen)
- **Date (UTC):** `2026-11-27`
- **Pull Request:** [`https://github.com/QuanCters/weback-android/pull/16`](https://github.com/QuanCters/weback-android/pull/16) (**`MERGED`**)

---

## 1. Recorded Human Approvals & Constitutional Governance Basis

| Gate / Authority | Governance Role & Basis | Approver Identity | Status & Scope |
|---|---|---|---|
| **`G0` (Scope Ready)** | **Product Owner** ([POL-GATE-01](file:///home/quan/workspace/project/weback-android/.worktrees/rapido-local-spec/policies/quality-gates.md), [AGENTS.md](file:///home/quan/workspace/project/weback-android/.worktrees/rapido-local-spec/AGENTS.md)) | `QuanCters` (Repo Owner / Sole Human Principal) | **APPROVED (`2026-11-27`)** — `LOC-001` rev `1.2.0` scope, non-goals, and `T4` risk ceiling (`cece1e687565f45c7343177a83b7f32c0dda6e1a`). |
| **`G1` (Spec Approved)** | **Product Owner** (`POL-GATE-01`, `AGENTS.md`) | `QuanCters` | **APPROVED (`2026-11-27`)** — `REQ-LOCAL-501`..`510` and `AC-501.1`..`AC-510.3`. |
| **`G2` (Design Ready)** | **Lead Maintainer** (`POL-GATE-01`, `AGENTS.md`) | `QuanCters` | **APPROVED (`2026-11-27`)** — `ADR-L001`..`L010`, framer/FSM contracts, variant isolation design, and Threat Model (`THREAT-501`..`508`). |
| **`G4` (Candidate Verification)** | Automated Verification Harness (`run.py`, `evidence.py`, GitHub Actions) | Local (`l01m-candidate-1`) + CI (`45981403806`) | **PASS** — `11/11` required checks + `Evidence Audit PASSED` + `Candidate Verification Lane` `SUCCESS`. |
| **`G5` (Independent Spec Review)** | Independent Reviewer (`L01R3`) | Separate Read-Only Review Agent | **`READY_FOR_HUMAN_SPEC_APPROVAL`** — `17/17` findings closed; `0` unresolved `P0`–`P3`. |
| **`G6` (Controlled Merge)** | **Lead Maintainer** (`POL-GATE-01`, `AGENTS.md`, `C-013`) | `QuanCters` | **APPROVED & EXECUTED (`2026-11-27T10:38:36Z`)** — Squash-merged PR #16 to `main`. |
| **Future `L04A` Protected Policy Transition** | Dual PO + Lead + external `TRANSITION_AUTHORIZATION` | — | **NOT AUTHORIZED** — Approval of the `T4`-horizon architecture does **not** authorize executing `L04A`. |
| **Future `G3` (`L02A` Implementation Ready)** | Lead Maintainer & Verification Agent (+ PO per `tasks.md`) | — | **`NOT_AUTHORIZED` (Pending)** — Separate explicit `G3` authorization required before branching/coding `L02A`. |

### Constitutional & Governance Arrangement Verification
- GitHub identity and repository metadata confirm `QuanCters` (`id: 158025826`, `role_name: admin`, `permissions.admin: true`) is the **sole** repository owner and **sole** human collaborator on `QuanCters/weback-android`, and `mergedBy` for all prior PRs (`#1`–`#13`, including `FCT-000` `#1`/`#2`, `FCT-004B` `T4` policy transition `#11`, and `FCT-004C` `#12`/`#13`).
- [specs/constitution.md](file:///home/quan/workspace/project/weback-android/.worktrees/rapido-local-spec/specs/constitution.md) (`C-007`, `C-013`, §2) enforces separation between **AI agents/automation** (executors barred from self-approving specs, waiving policies, or merging) and **human governance owners** (`Product Owner` and `Lead Maintainer`), alongside independent read-only review (`G5`, satisfied separately by `L01R3`). It contains **zero** prohibition against the sole human repository owner concurrently holding both Product Owner and Lead Maintainer roles.

---

## 2. Controlled Merge & Post-Merge Provenance Verification

- **PR #16 Status:** **`MERGED`** at `2026-11-27T10:38:36Z` by `QuanCters` via `gh pr merge 16 --squash --match-head-commit cece1e687565f45c7343177a83b7f32c0dda6e1a` (no `--admin`, `--auto`, `--delete-branch`, `--rebase`, or `--merge`).
- **Base SHA (Pre-Merge `origin/main`):** `184175a14e5eb6659396c95624e2d3b08d1078a1`
- **Accepted Candidate SHA (`spec/rapido-local-first`):** `cece1e687565f45c7343177a83b7f32c0dda6e1a`
- **New Canonical `main` SHA (`origin/main`):** `ddd4846ba99a6c7162f81c39a383098095030eea`
- **Sole Parent of Merged Commit:** `184175a14e5eb6659396c95624e2d3b08d1078a1` (exact single-parent squash-merge provenance)
- **Merged Tree SHA (`origin/main^{tree}`):** `a89b52b029289f1ccd07adbd3d3c8e0c1c0ef4d1` (identical to accepted candidate tree `a89b52b029289f1ccd07adbd3d3c8e0c1c0ef4d1`)
- **Spec Branch & Worktree Preserved:** `origin/spec/rapido-local-first` remains at `cece1e687565f45c7343177a83b7f32c0dda6e1a`; `.worktrees/rapido-local-spec` remains clean (`0` dirty entries).

### Post-Merge Verification Checks (All Passed)
| Check | Observed Result |
|---|---|
| Merged Diff (`184175a1...ddd4846b`) | Strictly `20` added files (`specs/changes/LOC-001/*` [9], `docs/engineering/L01*` [11]) |
| Frozen Manifest Verification (`origin/main` blobs) | `20/20` blobs match `L01F2_SPEC_CONTENT_MANIFEST.json` and reproduce `38ee6b92acd9e92168d7b02ec0b94d7fb1c0bf4724ba87a8318aa16f846f651e` |
| Protected Assets (`23/23` `L01F2` scope) | `23/23` blobs on `origin/main` identical to `184175a1...` (`policies/*`, `verification/run.py`, `verification/checks/*.py`, `.github/workflows/ci.yml`, `AGENTS.md`, `app/build.gradle.kts`) |
| Verification Suite Files (`41/41` under `verification/`) | `41/41` blobs on `origin/main` identical to `184175a1...` |
| Active & Baseline Policy Digests | `policies/checks.json` = `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4`; `policies/checks.baseline.json` = `e688b6fef22290281facf91d26f42ae53ff527ca7f6b599a750d24d66873985e` |
| Untouched Root & Deferred Branches | Root `51bdd70d0314a1bdf3a13a670ec5d418fc74879b` (`clean=yes`); `perf/opt-a-ci-diagnostic-cache` (`00a258d8...`, `0` dirty); `perf/opt-b-gradle-harness-tests` (`c1d08046...`, `0` dirty) |
| Post-Merge `main` CI (`Verification Harness CI`) | Run [`45983829564`](https://github.com/QuanCters/weback-android/actions/runs/45983829564) / Job `140454222395` (`event: push`, `head_sha: ddd4846ba99a6c7162f81c39a383098095030eea`) — **`completed` / `success`** (`12m47s`, including `Candidate Verification Lane`, `Authoritative Evidence Audit`, and `Upload Verification Evidence Artifacts`) |

---

## 3. `L02A` (`Task 2`) Execution Contract Handoff (`NOT_STARTED`)

> **Hard Boundary:** Do **not** create the `L02A` branch or author production/test code until explicit Gate `G3` authorization is granted.

- **Target Anchor (`origin/main`):** `ddd4846ba99a6c7162f81c39a383098095030eea`
- **Risk Tier:** `T3` (High Risk — Binary Envelope Framing & Fail-Closed Parsing per [tasks.md](file:///home/quan/workspace/project/weback-android/.worktrees/rapido-local-spec/specs/changes/LOC-001/tasks.md))
- **Authoritative Spec References:** [requirements.md](file:///home/quan/workspace/project/weback-android/.worktrees/rapido-local-spec/specs/changes/LOC-001/requirements.md), [design.md](file:///home/quan/workspace/project/weback-android/.worktrees/rapido-local-spec/specs/changes/LOC-001/design.md) §1.2–§2.3, [validation.md](file:///home/quan/workspace/project/weback-android/.worktrees/rapido-local-spec/specs/changes/LOC-001/validation.md), [tasks.md](file:///home/quan/workspace/project/weback-android/.worktrees/rapido-local-spec/specs/changes/LOC-001/tasks.md) Task 2, [traceability.json](file:///home/quan/workspace/project/weback-android/.worktrees/rapido-local-spec/specs/changes/LOC-001/traceability.json).

### 3.1 Exact Implementation Scope (`L02A`)
1. **Domain Envelope Types (`domain/map/`):** `HoslamFrameKind` (`MAP`, `AUX`, `TRAJECTORY`), `RawHoslamFrame` (defensive `rawFrameBytes.copyOf()` on construction, `copyBytes()`, `bodyByteAt(offset)`, content `equals`/`hashCode`, redacted `toString()` never emitting raw bytes), and `LocalCodecError` envelope cases (`InvalidMagic`, `InvalidLength`, `FrameTooLarge`, `TruncatedFrame`, `InvalidChecksum`). Must satisfy [DomainPurityTest.kt](file:///home/quan/workspace/project/weback-android/.worktrees/rapido-local-spec/app/src/test/java/com/weback/robot/domain/DomainPurityTest.kt) (zero `android.`, `androidx.`, `kotlinx.`, or `okhttp3.` tokens outside comments).
2. **Pure-JVM Framer (`protocol/local/codec/`):**
   - `HoslamByteUtils` (`readU32Le` converting every byte via `(bytes[offset + i].toLong() and 0xFFL)` before shifting).
   - `HoslamStreamFramer`, `HoslamFeedResult` (`Frames`, `Failed(validFramesBeforeFailure, error)`), `HoslamFinishResult` (`EndOfStream(framesDelivered, bytesConsumed)` on clean frame boundary including 0-byte streams; `Failed(error)` on `1..11` header bytes or partial body bytes).
   - **Pre-Allocation Length Gate:** Validate `16L <= declaredLength <= 2_097_152L` strictly on `Long` before `.toInt()` or allocation (`< 16L` -> `InvalidLength`; `> 2_097_152L` including `0x80000010L` & `0xFFFFFFFFL` -> `FrameTooLarge`).
   - **Checksum:** Trailing u32 LE at `declaredLength - 4` must equal `sum(frame[0 .. declaredLength - 5].toLong() and 0xFFL) and 0xFFFF_FFFFL`, else `InvalidChecksum`.
   - **Precedence, Offsets & State:** Deterministic 5-step envelope precedence (`12`-byte header -> magic -> length -> body collection -> checksum); 0-based session-relative `frameStartOffset: Long`; chunk ownership (defensive synchronous copy, never retains caller array); at most `1` `12`-byte header buffer + `1` active `<= 2 MiB` frame buffer between `feed()` calls; terminal error isolation (subsequent `feed()`/`finish()` emit zero frames + `terminalError` until `reset()`).
   - **Out of Scope for `L02A`:** Zero `Inflater`/ZLIB/LZ4, zero map layout/raster decoding (`L02B`), zero sockets, zero socket deadlines, zero lifecycle/UI code.

### 3.2 Requirements, Acceptance Criteria & Independent Test Oracles
- **Requirements:** `REQ-LOCAL-502` (`AC-502.1`, `AC-502.2`).
- **Required Unit Oracles (shared `app/src/test/java/`):**
  - `TEST-LOCAL-502` (`HoslamFramerMagicChecksumTest` -> `AC-502.1`): all 3 magic headers, high-bit bytes (`>= 0x80`), `readU32Le` `0xFFL` masking, `mod 2^32` checksum, offsets.
  - `TEST-LOCAL-503` (`HoslamFramerChunkingTest` -> `AC-502.1`): `valid_mixed.bin` + literal frames across every split `1..len-1`, `1`-B, `7`-B, `12`-B, seeded PRNG chunks, coalesced multi-frame buffers, post-`feed()` caller array mutation isolation.
  - `TEST-LOCAL-504` (`HoslamFramerEofTest` -> `AC-502.2`): boundary `finish()` -> `EndOfStream` (incl. 0-byte stream), `truncated.bin` -> `TruncatedFrame(0L, 43)`, truncation at `1..len-1`, trailing incomplete frame after valid frame in coalesced chunk, terminal isolation, `reset()`.
  - `TEST-LOCAL-505` (`HoslamFramerNegativeTest` -> `AC-502.2`): `unknown_magic.bin` -> `InvalidMagic(0L)`, `bad_checksum.bin` -> `InvalidChecksum(0L)`, lengths `0`/`12`/`15` -> `InvalidLength`, `oversized_header.bin` (`2_097_153L`) -> `FrameTooLarge(0L, 2_097_153L)`, `0x80000010L` -> strictly `FrameTooLarge(0L, 2_147_483_664L)`, `0xFFFFFFFFL` -> strictly `FrameTooLarge(0L, 4_294_967_295L)`, multi-fault precedence (`bad magic + bad len`, `bad len + bad checksum`).
  - `TEST-LOCAL-510` (framing stress portion -> `AC-502.2`): deterministic seeded mutated byte streams under bounded memory.
  - Existing regression invariant: `DomainPurityTest` (`domain/map/` purity) + all `157` baseline unit tests continue passing (`testDebugUnitTest` and `testPilotUnitTest`).

### 3.3 Allowed & Prohibited Paths (`L02A`)
- **Allowed Paths ONLY:**
  - `app/src/main/java/com/weback/robot/domain/map/`
  - `app/src/main/java/com/weback/robot/protocol/local/codec/`
  - `app/src/test/java/com/weback/robot/protocol/local/codec/` *(and/or `domain/map/` pure JVM tests if needed; verify path alignment with `tasks.md`)*
  - `app/src/test/resources/hoslam/` *(strictly the 8 synthetic files below)*
  - `specs/changes/LOC-001/traceability.json` *(status/evidence updates for `AC-502.1`, `AC-502.2` only)*
- **Prohibited Paths:** `policies/`, `verification/`, `.github/`, `app/build.gradle.kts`, `gradle/`, `AndroidManifest.xml`, `SecretRedactor.kt`, `src/local/`, `src/cloudPilot/`, private captures (`hoslmap_20261127_075438.bin`, `robot_2.pcap`), and rejected `51bdd70`.

### 3.4 Synthetic Fixture Import & SHA-256 Procedure (`docs/rapido_spec_pack/fixtures/` -> `app/src/test/resources/hoslam/`)
Copy **strictly** these 8 authored files and verify SHA-256 + `python3 docs/rapido_spec_pack/tools/verify_capture.py`:
| File | Bytes | Expected SHA-256 | `verify_capture.py` Expected |
|---|---:|---|---|
| `manifest.json` | — | Per source pack | Metadata reference |
| `valid_mixed.bin` | `220` | `631aa7fabc331da5b9245a193a4f00c0a242096e487db96dfca2707835a46fe5` | Exit `0` (`4` maps, `1` aux, `1` traj) |
| `bad_checksum.bin` | `44` | `47c0c4c613ddf1ac444c8fee89234fcec7d6236efd95c64c60cd7e3a791f5c82` | Exit `1` |
| `bad_padding.bin` | `44` | `197a8fb2ccc787dfa6ae9018cb060ab399ecab8c277c4bc507384dd8eb6d74d7` | Exit `1` |
| `truncated.bin` | `43` | `73bfe975102a62cac5e14fb2012e0176d36de4d08560bf3923760faa8e701743` | Exit `1` |
| `oversized_header.bin` | `12` | `9a27de4e74dca8188e505429a0abaf0e67bf8e46a5c8f91ce6de88ea3c4b9890` | Exit `1` |
| `unknown_magic.bin` | `16` | `afa798ad53b0e767064ac78da97455039e5f98db0c2777eb518c7bb4e95e6431` | Exit `1` |
| `zero_width.bin` | `40` | `40996e4c94c3a2d4f25cbdb24bc0f3b677b8bd5cee666329d602b5e749dc842c` | Exit `1` |

### 3.5 `RED-GREEN-REFACTOR`, Independent Review & `G3` Prerequisites
1. **Execution Sequence (`C-003`, `C-004`, `POL-INT-01`):**
   - **RED:** Import synthetic fixtures + write failing unit oracles (`TEST-LOCAL-502`..`505`, `510`) asserting independent literal/manifest expectations; confirm deterministic compile/RED test failure before implementation.
   - **GREEN:** Implement minimal `domain/map/` and `protocol/local/codec/` types/framer (`readU32Le`, length bounds, checksum, chunk copy, precedence, terminal isolation, `reset()`); verify all new + `157` baseline tests pass.
   - **REFACTOR & Gate `G4`:** Refactor without changing public contracts or weakening tests; commit cleanly on a fresh branch off `ddd4846ba99a6c7162f81c39a383098095030eea`; run `verification/run.py --lane candidate` + `evidence.py --require-candidate` (`11/11` PASS, policy `fd870ee6...`).
2. **Independent Review (`G5`) & Merge (`G6`):** Submit PR targeting `main`, pass remote `Candidate Verification Lane`, complete independent read-only review (correctness, unsigned math/overflow bounds, memory limits, `DomainPurityTest`), and await Lead Maintainer `G6` merge approval.
3. **Remaining `G3` Prerequisites Before Starting `L02A`:**
   - Explicit human Gate `G3` authorization from Lead Maintainer & Product Owner for `Task 2` (`L02A`) branch creation from `ddd4846ba99a6c7162f81c39a383098095030eea`.
   - Zero implementation work until `G3` authorization is explicitly issued.

## Specification-Only Delivery Summary (`LOC-001` Revision `1.2.0`)

> **Governance Hard Stop (`AWAITING_HUMAN_APPROVAL`):** This PR delivers the frozen, independently reviewed **specification-only** package for `LOC-001` rev `1.2.0`. Independent review (`L01R3`: `READY_FOR_HUMAN_SPEC_APPROVAL`) is **not** human Product Owner or Lead Maintainer approval. **Do not merge** and **do not begin `L02A`** until explicit human approvals (`G0`, `G1`, `G2`, and `G6` merge authorization; plus `G3` before `L02A`) are granted.

### 1. Frozen Identity & Provenance
| Artifact / Anchor | Verified Value |
|---|---|
| **Change ID & Revision** | `LOC-001` revision `1.2.0` (`Stage L01F2` frozen) |
| **Canonical Baseline (`origin/main`)** | `184175a14e5eb6659396c95624e2d3b08d1078a1` (tree `4a460199553cb237114895d105f4e20971f409d6`) |
| **Candidate Commit (`spec/rapido-local-first`)** | `cece1e687565f45c7343177a83b7f32c0dda6e1a` (tree `a89b52b029289f1ccd07adbd3d3c8e0c1c0ef4d1`) |
| **Frozen Content Manifest SHA-256** | `38ee6b92acd9e92168d7b02ec0b94d7fb1c0bf4724ba87a8318aa16f846f651e` (`20/20` committed blobs verified) |
| **Active Policy (`policies/checks.json`)** | `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4` (unmodified) |
| **Baseline Policy (`policies/checks.baseline.json`)** | `e688b6fef22290281facf91d26f42ae53ff527ca7f6b599a750d24d66873985e` (unmodified) |
| **Independent Review Verdict (`L01R3`)** | `READY_FOR_HUMAN_SPEC_APPROVAL` (`17/17` findings closed; `0` unresolved `P0`/`P1`/`P2`/`P3`) |

---

### 2. Product Scope (`LF-001` .. `LF-015` -> `REQ-LOCAL-501` .. `REQ-LOCAL-510`)
- Delivers the specification for a read-only local LAN HOSLAM map viewer (`hoslmap\0`, `hoslcac\0`, `hosltraj`) for owner-operated Rapido R8S diagnostics (`22` single-stage ACs across `10` requirements, mapped 1-for-1 to `23` independent test oracles `TEST-LOCAL-501`..`523`).
- Preserves existing offline simulator (`com.weback.robot`) and frozen cloud pilot (`com.weback.robot.pilot`) with zero automatic cross-mode fallback (`AC-501.2`, `AC-501.3`).
- Corrects the Stage 0 ZLIB assumption: `hoslmap\0` carries uncompressed raw unsigned 8-bit grayscale raster data at offset `36` (`0` `Inflater`/ZLIB/LZ4 calls on HOSLAM TCP; cloud `REG-04` ZLIB remains isolated).
- Explicitly keeps unverified capabilities (`Clean`/`Pause`/`Resume`/`Dock`, battery/suction/water/fault telemetry, pose/heading/trajectory path overlays, room/zone/schedule settings, Zigma Free/firmware changes, and unverified WAN independence) disabled and visibly labeled `UNSUPPORTED` (`AC-510.1`..`AC-510.3`).
- Delivery scope of **this PR**: strictly `20` files (`9` files in `specs/changes/LOC-001/`, `2` `docs/engineering/L01_*`, `6` `docs/engineering/L01F_*`, `3` `docs/engineering/L01F2_*`). Zero production source, test source, Gradle, manifest, policy, harness, CI workflow, or `AGENTS.md` changes.

---

### 3. Architecture Decisions (`ADR-L001` .. `ADR-L010`)
- **`ADR-L001`**: Isolated worktree/branch anchored strictly to canonical `origin/main` (`184175a`), leaving rejected `51bdd70` and deferred `perf/opt-a-*` / `perf/opt-b-*` untouched.
- **`ADR-L002` / `ADR-L009`**: Preserve single `:app` module, manual `AppContainer` DI, `DomainPurityTest`, common `app/src/test/{java,resources}` across `testDebug`/`testLocal`/`testPilot` (zero `setSrcDirs` exclusions), and untouched shared `SecretRedactor.kt`; isolate future `com.weback.robot.local` (`L04A`) from `src/cloudPilot/` via `VariantAppContainerFactory` + `PilotCapabilityBridge?` and additive `app/src/testCloudPilot/` under a per-file `45`-file migration inventory.
- **`ADR-L003`**: Preserve simulator and cloud pilot unchanged with zero auto-fallback.
- **`ADR-L004`**: Raw u8 grayscale raster at offset `36` (`L02B`); opaque `hosltraj` byte-length framing (`>= 16 && (L-16)%8 == 0`) with zero IEEE-754 float parsing (`U04` unresolved).
- **`ADR-L005`**: Structurally receive-only `LocalTelemetryStreamSource` / `ReceiveOnlyTcpSource` (`0` `sendCommand` / `OutputStream` writes), strict canonical RFC1918 IPv4 `.1..254` on port `9999` via `Socket(Proxy.NO_PROXY)`, zero DNS, and construction-time privacy-safe `LocalDiagnosticEvent` + `LocalDiagnosticSanitizer`.
- **`ADR-L006`**: Keep stock robot firmware untouched; zero Zigma Free install/flash.
- **`ADR-L007`**: Governed `L04A` T4 transition extending `policies/checks.json` (`11 -> 15`), `policies/checks.baseline.json`, and `$`-aware multi-DEX 3-way `apk_validator.py`.
- **`ADR-L008` / `ADR-L010`**: Defer unrelated perf branches; deliver in small vertical staged PRs (`1` AC -> `1` owning stage).

---

### 4. Independent Review & All 17 Finding Closures (`L01R3`)
Independent `L01R3` review verdict: **`READY_FOR_HUMAN_SPEC_APPROVAL`** (`17/17` closed: `6` `PRESERVED_CLOSED`, `11` `CLOSED`, `0` unresolved `P0`/`P1`/`P2`/`P3`, `0` new defects):
- **Preserved Closed (`6`):** `FIND-L01R-01` (single-stage 22 ACs & `Task 2` synthetic fixture import), `FIND-L01R-02` (`HoslamStreamFramer` `0xFFL` `Long` math, `0x80000010`/`0xFFFFFFFF` -> `FrameTooLarge`, boundary `EndOfStream` vs `TruncatedFrame`, `0`-based `frameStartOffset`), `FIND-L01R-07` (`11` isolated temp-workspace mutants + edge layout vectors), `FIND-L01R-08` (`Task 4` `assets/synthetic_fixtures/`), `FIND-L01R-09` (`AC-501.3` spy non-fallback oracles), `FIND-L01R-10` (defensive `RawHoslamFrame`/`RasterSnapshot` `copyOf()`/redacted `toString()` & manual `TEST-LOCAL-523` HIL separation).
- **Closed by `L01F2` (`11`):** `FIND-L01R2-01` & `FIND-L01R-03` (`FIX-01`: 45-file test/instrumentation Migration Inventory + `gradle_test_adapter.py` JUnit XML identity gate), `FIND-L01R2-02` & `FIND-L01R-04` (`FIX-02`: removed `setSrcDirs` override, additive `srcDir()` only), `FIND-L01R2-03` & `FIND-L01R-03`/`04` (`FIX-03`: `$`-aware multi-DEX `matches_forbidden_dex_descriptor()` + full `CLOUD_PILOT_DEX_RULES` / `LOCAL_LIVE_DEX_RULES`), `FIND-L01R2-04` & `FIND-L01R-05` (`FIX-04`: authoritative 36-row Normative State Transition Table + synchronized Mermaid diagram), `FIND-L01R2-05` & `FIND-L01R-06` (`FIX-05`: `SecretRedactor.kt` & `SecretRedactorTest.kt` untouched; local-only `LocalDiagnosticSanitizer`), `FIND-L01R2-06` (`FIX-06`: strict 3-category `hosltraj` epistemic separation), `FIND-L01R2-07` & `FIND-L01R-04` (`FIX-07`: 9-part policy activation & mandatory post-merge `vars.APPROVED_POLICY_SHA256` sync + `secondary_verification_checks` disclosure).

---

### 5. Fresh Candidate Verification (`run_id = l01m-candidate-1`) & Protected Asset Integrity
Executed fresh unmodified `verification/run.py --lane candidate` and `evidence.py --require-candidate` on committed candidate `cece1e687565f45c7343177a83b7f32c0dda6e1a` against base `184175a14e5eb6659396c95624e2d3b08d1078a1` under active policy `fd870ee6...` (`11/11` checks PASS, `Evidence Audit PASSED`, clean working tree):
- `spec-hygiene`: **PASS** (`84` markdown files, 100% links & traceability valid)
- `harness-selftests`: **PASS** (`195/195` passed, `0` failed, `0` errors, `0` skipped)
- `gradle-wrapper-validation`: **PASS**
- `android-lint` / `pilot-android-lint`: **PASS** (`0` errors)
- `android-unit-tests` (`testDebugUnitTest`): **PASS** (`157/157` passed)
- `pilot-android-unit-tests` (`testPilotUnitTest`): **PASS** (`157/157` passed)
- `android-build` / `pilot-android-build`: **PASS**
- `apk-validation`: **PASS** (`app-debug.apk`, `25,366,637` B, `com.weback.robot`, SHA-256 `af34eeb2b8fabadc97dc23d5284f806ab59fac7e98ccc4e56b07e0b1bfeeff8f`)
- `pilot-apk-validation`: **PASS** (`app-pilot.apk`, `25,366,689` B, `com.weback.robot.pilot`, SHA-256 `ccf6ea4071bb6eb7ac5c8347354a6edf67eeedce28f2e7d5fc4414170ecd31d2`)
- **Protected Asset Integrity:** All `23` L01F2 protected/immutable assets (`policies/*`, `verification/run.py`, `verification/checks/*.py`, `.github/workflows/ci.yml`, `AGENTS.md`, `app/build.gradle.kts`) and all `13` manifest `protected_assets_verified_sha256` entries match canonical `184175a` verbatim.

---

### 6. Explicit Non-Claims, Future `L02A` Scope & Future `T4` Prerequisites
- **Explicit Implementation & Hardware Non-Claims:** Zero `LOC-001` Kotlin production/test code, Gradle variant DSL, manifest edits, or policy/harness edits exist in this PR. Private capture `TEST-LOCAL-509` (`E-002`) and physical HIL `TEST-LOCAL-523` (`HIL-01`..`06`) remain **`NOT_RUN`** and are not represented as implementation or hardware evidence. Research unknowns `U01`..`U12` remain open.
- **Future `L02A` Scope (`Task 2`, blocked until `G0`–`G2` merge + `G3`):** Pure-JVM `HoslamStreamFramer`, `readU32Le` (`0xFFL` `Long`), `<= 2 MiB` pre-allocation check, modular checksum, and SHA-verified synthetic fixture import into `app/src/test/resources/hoslam/` (zero sockets, zero `Inflater`, zero policy edits).
- **Future `T4` Prerequisites (`L04A` / `Task 5`):** Approved `45`-file Migration Inventory + JUnit XML identity checks across `debug`/`pilot`/`local`/`androidTest`, re-verified compiled DEX class-family inventory, `$`-aware multi-DEX 3-way `apk_validator.py`, `11 -> 15` policy update + `checks.baseline.json` update under dual PO/Lead sign-off + external `TRANSITION_AUTHORIZATION`, and mandatory post-merge `vars.APPROVED_POLICY_SHA256` sync before `L04B`.

---

### 7. Required Human Approvals (`AWAITING_HUMAN_APPROVAL`)
- [ ] **Gate `G0` (Product Owner):** Scope, non-goals, and `T4` risk ceiling approval for `LOC-001` rev `1.2.0` (`cece1e687565f45c7343177a83b7f32c0dda6e1a`).
- [ ] **Gate `G1` (Product Owner):** Requirements (`REQ-LOCAL-501`..`510`) and acceptance criteria (`AC-501.1`..`AC-510.3`) approval.
- [ ] **Gate `G2` (Lead Maintainer):** Architecture (`ADR-L001`..`L010`), clean-room framer/FSM contracts, variant isolation design, and Threat Model (`THREAT-501`..`508`) approval.
- [ ] **Gate `G6` (Lead Maintainer + PO for `T4`-horizon spec merge):** Explicit merge authorization bound to candidate `cece1e687565f45c7343177a83b7f32c0dda6e1a` after remote `Candidate Verification Lane` passes.
- [ ] **Gate `G3` (`L02A` / `Task 2`, separate after merge):** Explicit authorization to open `L02A` implementation branch.

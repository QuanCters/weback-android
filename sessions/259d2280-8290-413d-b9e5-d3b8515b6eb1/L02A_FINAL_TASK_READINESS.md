# Task 2 (`L02A`) Final Task Readiness Assessment (`LOC-001` rev `1.1.0`)

- **Task Target:** `Task 2` (`L02A` — Pure HOSLAM Envelope Framer, Modular Checksum & Typed Errors, `T3`)
- **Spec Technical Contract Readiness:** **READY (Original Blockers `FIND-L01R-01` and `FIND-L01R-02` `CLOSED`)**
- **Execution Gate Verdict:** **`BLOCKED_PENDING_L01F2_AND_SPEC_MERGE`** *(Cannot begin coding until `L01F2` resolves `FIND-L01R2-01`..`06`, PO + Lead Maintainer approve `G0`–`G2` + `G3 (L02A)`, and the approved `LOC-001` spec lands cleanly on `main` per `POL-GATE-01` §3.1)*

---

## 1. Technical Protocol Contract Assessment (`L02A`)

Every prior `L02A` technical blocker is verified resolved in rev `1.1.0`:
1. **Single-Stage Ownership (`FIND-L01R-01` `CLOSED`):** `AC-502.1` and `AC-502.2` belong solely to `Task 2` (`L02A`), covering envelope framing only (`InvalidMagic`, `InvalidLength`, `FrameTooLarge`, `TruncatedFrame`, `InvalidChecksum`, clean boundary `HoslamFinishResult.EndOfStream`, `reset()`, and chunk buffer isolation). Layout/padding (`L02B`), replay acceptance (`L03A`), and socket deadlines (`L04B`) are cleanly separated.
2. **Exact Framer & Arithmetic Contract (`FIND-L01R-02` `CLOSED`):**
   - Supported magics strictly: `hoslmap\0`, `hoslcac\0`, `hosltraj`.
   - Unsigned `readU32Le` masks every byte via `(bytes[offset + i].toLong() and 0xFFL)` before shifting; checks `16L <= declaredLength <= 2_097_152L` before `.toInt()` or allocating `ByteArray(declaredLength.toInt())`.
   - `0x80000010` (`2_147_483_664L`) and `0xFFFFFFFF` (`4_294_967_295L`) produce **strictly `FrameTooLarge`** (explicitly banning `InvalidLength` in `TEST-LOCAL-505`).
   - Clean frame-boundary `finish()` returns non-error `HoslamFinishResult.EndOfStream`; `1..11` header bytes or incomplete body emits terminal `TruncatedFrame`.
   - All `LocalCodecError`s carry 0-based `frameStartOffset: Long`, deterministic multi-fault precedence, sticky terminal error state (zero partial/trailing frame emission, zero magic resync), and `reset()`.
   - Zero `java.util.zip.Inflater` / ZLIB / LZ4 anywhere in `protocol/local/codec/`.
3. **Allowed Paths & Reproducible Fixtures (`Task 2`):**
   - Production: `app/src/main/java/com/weback/robot/domain/map/`, `app/src/main/java/com/weback/robot/protocol/local/codec/`.
   - Tests & Resources *(note `FIND-L01R2-02`)*: `Task 2` currently puts unit tests under `app/src/test/java/com/weback/robot/protocol/local/codec/` and synthetic vectors (`valid_mixed.bin`, `bad_checksum.bin`, `bad_padding.bin`, `truncated.bin`, `oversized_header.bin`, `unknown_magic.bin`, `zero_width.bin`, `manifest.json`) under `app/src/test/resources/hoslam/` verified by SHA-256 + `verify_capture.py`. **Before `L01F2` merges `LOC-001`, resolve `FIND-L01R2-02` (`src/test/` vs `src/testLocalShared/`) so `L02A` places these pure-JVM tests and fixtures once without moving them in `L04A`!**
4. **Prohibited Paths in `L02A`:** Zero edits to `policies/`, `verification/`, `app/build.gradle.kts`, `AndroidManifest.xml`, existing cloud pilot gateways/trust policies, `MainActivity.kt`, sockets (`ReceiveOnlyTcpSource`), deadlines, or firmware; zero copying of `hoslmap_20261127_075438.bin` or `robot_2.pcap` into the repo.

---

## 2. Offline Verification Prerequisites Before Coding `L02A`

`L02A` executes completely offline on canonical CI (`android-unit-tests`, `spec-hygiene`, `DomainPurityTest`) without modifying `policies/`, `verification/`, Gradle build types, manifests, cloud policies, or firmware, **once the following mandatory gate conditions hold**:
1. `L01F2` closes `FIND-L01R2-01`..`06` (`P1`/`P2`, plus recommended `P3` `FIND-L01R2-07`), and independent re-check passes.
2. Product Owner + Lead Maintainer sign off `G0`, `G1`, `G2`, and `G3 (L02A)`.
3. The approved `LOC-001` specification PR is cleanly committed and landed on `main` (`verification/run.py --lane candidate` PASS on clean checkout), anchoring `L02A` to that merged spec commit.

# OBS-001 — Validation & Independent Test Oracles

The [batch approval register](../../product/approval-register.md) proposes the reviewed §3.2 fallback. On acceptance, apply the 12-field scope, enum-only labels and clipboard delivery. The 14-field table and EOF oracle below describe the conditional T4 alternative.

- **Document ID:** `SPEC-VAL-OBS001`
- **Risk Tier:** `Proposed T3 (High)`
- **Authority:** [Constitution C-003](../../constitution.md) (verification design precedes implementation),
  [C-004](../../constitution.md) (independent oracles), [C-012](../../constitution.md) (fail-closed).
- **Status:** `SPECIFIED` — every oracle below is designed, none is implemented.

---

## 1. Oracle Independence Doctrine

Per `C-004`, an oracle must **not** re-invoke the implementation to derive its expectation. Applied to
OBS-001, this yields three concrete rules:

1. **Literal bounds, not constants.** Where a bound exists as a companion constant
   (`LocalDiagnosticLogger.MAX_ENTRIES`), the oracle asserts the **literal** `200`, so raising the
   constant cannot raise the assertion.
2. **Independent expectation tables.** For the `14`-way `LocalMapTerminalReason` and `9`-way
   `LocalCodecErrorCode` coverage, the expected values are written as a hand-authored table in the test
   source, never derived by iterating production enums and asserting `!= NONE`. Deriving from the enum
   would make a newly added enum member silently pass.
3. **Structural assertions over behavioural ones where possible.** Privacy is asserted by reflection over
   declared field types and by token scans over source text — not by "try it and look for a leak", which
   can only prove the absence of a leak for the inputs tried.

**Forbidden oracle patterns** (would be a `C-004` violation and a review blocker):

- `assertEquals(expected, DiagnosticSummary.from(state).terminalReason.name)` where `expected` came from
  `state.terminalReason.name`.
- Enumerating `LocalMapTerminalReason.values()` and asserting the Inspector "supports" each, without a
  hand-written expectation for each.
- Asserting an export is "safe" because no probe string appears, using a probe list generated from the same
  source file being scanned.

---

## 2. Test Oracle Catalog

All oracles are **JVM unit tests** or **static source scans**. Zero device, zero APK, zero ADB, zero robot.

| Oracle ID | Covers | Type | Location | What makes it independent |
| :--- | :--- | :--- | :--- | :--- |
| `TEST-OBS-601` | `AC-601.1` | Reflection | `app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticSummaryContractTest.kt` | Asserts the **exact** `14`-name field set as a hand-written literal set; a 15th field fails, a removed field fails |
| `TEST-OBS-602` | `AC-601.2` | Token scan | `.../diagnostics/DiagnosticInspectorReadOnlyScanTest.kt` | Scans source text for `10` hand-listed mutator tokens; does not import the production classes |
| `TEST-OBS-603` | `AC-601.3` | Property | `DiagnosticSummaryContractTest.kt` | Calls `from` `1_000` times, asserts all results `equals` and input `hashCode` unchanged |
| `TEST-OBS-604` | `AC-602.1` | Token scan | `DiagnosticInspectorNoInventedMetricsTest.kt` | Hand-listed `5` forbidden live-byte tokens + asserts no summary field name contains `bytes` except `terminalBytesConsumed` |
| `TEST-OBS-605` | `AC-602.2` | Table | `DiagnosticSummaryTerminalCoverageTest.kt` | Hand-authored `14`-row table of `(reason, expectedBytesNull, expectedFramesNull)` |
| `TEST-OBS-606` | `AC-602.3` | Token scan | `DiagnosticInspectorNoInventedMetricsTest.kt` | Hand-listed `8` wall-clock tokens |
| `TEST-OBS-607` | `AC-603.1` | Reflection | `DiagnosticSummaryPrivacyReflectionTest.kt` | Hand-listed `10` forbidden type predicates; asserts each declared field type matches none |
| `TEST-OBS-608` | `AC-603.2` | Behavioural negative | `DiagnosticInspectorSensitiveDataExclusionTest.kt` | `6` hand-listed probe literals (RFC1918, `ip:port`, MAC, SSID, JWT, password) injected into session inputs; asserts zero occurrences in rendered text and export |
| `TEST-OBS-609` | `AC-603.3` | Token scan | `DiagnosticInspectorNoRasterAccessTest.kt` | Hand-listed `7` raster/bitmap tokens |
| `TEST-OBS-610` | `AC-603.4` | Token scan | `DiagnosticInspectorNoIdentifiersTest.kt` | Hand-listed `10` identifier tokens |
| `TEST-OBS-611` | `AC-603.5` | Run + hash | `OBS001BaselineImmutabilityTest.kt` + unmodified `LocalPrivacyRedactionTest`/`LocalDiagnosticLoggerTest` | Asserts the **four** files' SHA-256 equal the recorded baseline: the two privacy tests **and** `SecretRedactor.kt` + `SecretRedactorTest.kt` (`AC-508.2` FIX-05), proving assertion bodies and the shared redactor are unmodified |
| `TEST-OBS-612` | `AC-604.1` | Hash | `OBS001BaselineImmutabilityTest.kt` | `3` hand-recorded SHA-256 values for the `src/local` trio |
| `TEST-OBS-613` | `AC-604.2` | Hash | `OBS001BaselineImmutabilityTest.kt` | `4` hand-recorded SHA-256 values for the codec/replay quartet |
| `TEST-OBS-614` | `AC-604.3` | Suite | Existing `testLocalUnitTest` + `test*UnitTest` suites | Unmodified execution; asserts `0` failures/`0` skipped from JUnit XML |
| `TEST-OBS-615` | `AC-605.1` | Behavioural | `DiagnosticGenerationIsolationTest.kt` | Constructs two states differing only in `sessionGeneration`; asserts field-for-field provenance |
| `TEST-OBS-616` | `AC-605.2` | Behavioural | `DiagnosticGenerationIsolationTest.kt` | Snapshot at `N`, advance to `N+1`, request export, assert `STALE_GENERATION` rejection |
| `TEST-OBS-617` | `AC-605.3` | Behavioural | `DiagnosticGenerationIsolationTest.kt` | Scripted `start → error(gen 1) → start → streaming(gen 2)`; asserts exactly `1` terminal field with `NONE` and gen-1 reason only in `gen=1`-tagged history |
| `TEST-OBS-618` | `AC-606.1` | Bound | `DiagnosticMemoryBoundsTest.kt` | Literal `200`/`512`; also asserts export truncation honours the same literals |
| `TEST-OBS-619` | `AC-606.2` | Reflection + count | `DiagnosticMemoryBoundsTest.kt` | Asserts `0` mutable-collection fields and `0` collection-typed `var`; `500` refreshes produce no retained growth |
| `TEST-OBS-620` | `AC-606.3` | Token scan | `DiagnosticNoPersistenceScanTest.kt` | Hand-listed `17` persistence/scheduling/egress tokens + `android.util.Log` |
| `TEST-OBS-621` | `AC-607.1` | Reflection | `DiagnosticExportContractTest.kt` | Asserts formatter declared parameter types contain no `Context`/`Activity`/`ContentResolver`/`File` |
| `TEST-OBS-622` | `AC-607.2` | Token scan | `DiagnosticExportContractTest.kt` | Asserts `0` auto-trigger tokens and that the export entry point has no default-argument reachability from composition |
| `TEST-OBS-623` | `AC-607.3` | Token scan | `DiagnosticNoNetworkInitiationTest.kt` | Hand-listed `11` network tokens |
| `TEST-OBS-624` | `AC-607.4` | Token scan | `DiagnosticNoNetworkInitiationTest.kt` | Hand-listed `8` telemetry tokens |
| `TEST-OBS-625` | `AC-608.1` | Hash + count | `OBS001BaselineImmutabilityTest.kt` | `5` hand-recorded manifest/xml SHA-256 values + literal `1` `uses-permission` count |
| `TEST-OBS-626` | `AC-608.2` | Path audit | `OBS001AllowedPathsAuditTest.kt` | Compares changed-file list against `OBS001_ALLOWED_PATHS.json`; asserts `0` outside allowed, `0` in forbidden |
| `TEST-OBS-627` | `AC-608.3` | Suite | Existing `LocalBuildSeparationTest`, `LocalSourceSecurityScanTest` | Unmodified execution |
| `TEST-OBS-628` | `AC-609.1` | Format | `DiagnosticExportFormatTest.kt` | Asserts header literal `OBS001-EXPORT-V1` and the line regex against a **hand-written** expected export for a hand-built state |
| `TEST-OBS-629` | `AC-609.2` | Bound | `DiagnosticExportFormatTest.kt` | Literal `131_072` / `200` / `512`; overflow path asserts `truncated=true` and no exception |
| `TEST-OBS-630` | `AC-609.3` | Determinism | `DiagnosticExportFormatTest.kt` | `100` invocations byte-identical; `10` identifier tokens absent |
| `TEST-OBS-631` | `AC-609.4` | Adversarial input | `DiagnosticExportFormatTest.kt` | `4` hostile labels (`<script>`, embedded `\n`, IP literal, 200 chars) asserted normalised/rejected with no line-structure break |
| `TEST-OBS-632` | `AC-610.1` | Compose + string | `DiagnosticInspectorScreenTest.kt` | Asserts all `5` disclosure clauses present as substrings of the rendered semantics tree |
| `TEST-OBS-633` | `AC-610.2` | Compose | `DiagnosticInspectorScreenTest.kt` | For each terminal state asserts `btn_diagnostic_export_details` exists and its ancestor chain contains no scrollable node |
| `TEST-OBS-634` | `AC-610.3` | Compose + string | `DiagnosticInspectorScreenTest.kt` | Asserts `opaque counts only` and `session-scoped` appear; asserts no `pose`/`heading`/`freshness` claims |
| `TEST-OBS-635` | `AC-603.6` | Reflection + hash | `DiagnosticInspectorNoRasterAccessTest.kt` + `OBS001BaselineImmutabilityTest.kt` | Asserts the summary model declares zero raster/bitmap-typed fields **and** that `app/src/main/java/com/weback/robot/domain/map/` plus the codec package are hash-unchanged, proving `AC-508.2`'s `1` raster / `1` in-progress frame / `1` `ImageBitmap` caps were neither raised nor duplicated |

**Count:** `35` oracles, `35` acceptance criteria, `1:1` mapping, `0` unoracled criteria.

---

## 3. Baseline Hashes (Immutable Reference)

These SHA-256 values were computed on `.worktrees/obs-001-spec` at
`68d2aea811b554a3a9dff4f9b02fe88394fd4c80` and are the reference for `TEST-OBS-611`..`613`, `625`.
Any implementation that changes one of these files fails the corresponding oracle.

| Path | SHA-256 |
| :--- | :--- |
| `app/src/local/java/com/weback/robot/protocol/local/ReceiveOnlyTcpSource.kt` | `9c49f2c7f9b94e25557fdc7c26c6b23d01e28cab404e722dc491e4ca430a2fba` |
| `app/src/local/java/com/weback/robot/security/LocalDiagnosticSanitizer.kt` | `2abf598ccaae6963333198487ee40c1782fe9195aacc6e2ce02c1b71e1f53a30` |
| `app/src/local/java/com/weback/robot/security/LocalLanTrustPolicy.kt` | `354ddea7202a5ebea3c41171d5ac7c20c36d3e63828aeaa86ea7fa9714e04a3f` |
| `app/src/main/java/com/weback/robot/protocol/local/codec/HoslamStreamFramer.kt` | `9addde184ae3942b679c9ba2c4784fe24a9fe9fb1ac666e9f77c542f839405d6` |
| `app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFrameDecoder.kt` | `2f1734d6c1fcf49815c84ce1f975ba5574457092b212c9b6e721b0b55f2a8303` |
| `app/src/main/java/com/weback/robot/domain/map/LocalCodecError.kt` | `29bdf1469468d7dcf05b431d25a01aa4fd98bdf4e583446164fe96a6426538b3` |
| `app/src/main/java/com/weback/robot/protocol/local/SyntheticReplayTelemetrySource.kt` | `bfbeccccb6baae6359cd2c8d6520676d5336339738ec247c11aab77ef8875559` |
| `app/src/main/AndroidManifest.xml` | `300535795bb52a5b61c68042a1ae10ce518908c1eaffedcfde55a4d6056c6113` |
| `app/src/local/AndroidManifest.xml` | `a07410ae4ebcd49c0ffb77277d6ffcbff0c4182f7b2d7a25d72330a49d972e97` |
| `app/src/main/res/xml/network_security_config.xml` | `dea35ebed76536c24c13f74036f02dc874f944147cb3a49c2ad0550f71e3e0c7` |
| `app/src/testLocal/java/com/weback/robot/security/LocalPrivacyRedactionTest.kt` | `6207e01904b285fbbb9d8388fccba7002aaada3a3ac51b3a1d5e552d3fe53bd8` |
| `app/src/test/java/com/weback/robot/app/local/LocalDiagnosticLoggerTest.kt` | `8a287c2cfe05240db61b60c9e81a988840272872d967d266864b93735efe1cb3` |
| `app/src/main/java/com/weback/robot/security/SecretRedactor.kt` | `5958edb48b911bc738b916d8e1f466fc85779e0f53b513cc2ac059493ac35fb3` |
| `app/src/test/java/com/weback/robot/security/SecretRedactorTest.kt` | `c1d8adb2ca073117a603e97a1d8175fc7b85b15148d62d9061abf13407b3c113` |
| `app/src/test/java/com/weback/robot/app/local/LocalMapRepositoryTest.kt` | `9b95aa01cc316037ddced9b4133758cb5a217444079308cf88ebca639066c568` |
| `app/src/testLocal/java/com/weback/robot/app/local/LocalTimeoutAndEofTest.kt` | `b279d0207fcf010c8c3af72c5ba844aaa2691808ca26128a48189d5ec6ba236b` |
| `app/src/testLocal/java/com/weback/robot/app/local/LocalLifecycleTeardownTest.kt` | `b449a08981a3365b6fbe1b0c9fda91086870cd3dae6ecbf8f7d79c9df3a09770` |
| `app/src/testLocal/java/com/weback/robot/app/local/LocalBackpressureBoundsTest.kt` | `7f12521fc3a9c074cea3cf23bf5f501ee418dbdfdb8cfb9442ad9f6d52e5d8a7` |
| `app/src/testLocal/java/com/weback/robot/protocol/local/ReceiveOnlyTcpBoundaryTest.kt` | `34ec4a7ac96b2ca9044f7fb3512eb790d32345f10cc2d271e156afc9e8d43e7e` |
| `app/src/testLocal/java/com/weback/robot/security/LocalLanTrustPolicyTest.kt` | `db1022d986b7bf708265c9dcd0ecbadf7d50eb5f682e12dad6d68dc8ee3da45d` |
| `app/src/testLocal/java/com/weback/robot/security/LocalSourceSecurityScanTest.kt` | `10c33beaee6ef40035f877db4a15c3d15ef8efcb1a5a25a691f595bdb4913633` |
| `app/src/testLocal/java/com/weback/robot/core/LocalBuildSeparationTest.kt` | `1d11962be2d620306f99c877585d73bed19747180df957514f073f9445d707a2` |
| `app/src/main/java/com/weback/robot/protocol/local/LocalTelemetryStreamSource.kt` | `50178556bf846f8c0428b786f0dda7b651490cb92ec030b786ac8c39328eb48f` |
| `app/src/pilot/AndroidManifest.xml` | `b7d9c6945b3a0eb539157ad0a601fbe2b4e309665b77ed34c0c7e16dc9d2439f` |
| `app/src/main/res/xml/data_extraction_rules.xml` | `9ccf53e8c648736adbf95a27d70ace297c7e3b56d6e48e878194f98c51b36b21` |
| `app/src/main/java/com/weback/robot/domain/map/RasterSnapshot.kt` | `fd654905f07230ba673bc1b036bd3882687bf1676c5b3b654114770105f2e0b9` |
| `app/src/main/java/com/weback/robot/domain/map/RawHoslamFrame.kt` | `ea2e98da5661f0659fc4d4db80740bc9ad6299868feb08f06d334b2bb2a0b6ac` |
| `app/src/main/java/com/weback/robot/domain/map/HoslamFrame.kt` | `a018d0d364dbe67a00d79e9c1fc663f0c938ac9ffa9d8059e2ce37ef4e7d536b` |
| `app/src/main/java/com/weback/robot/domain/map/HoslamFrameKind.kt` | `c58f8b7c0df85f7b3e0068848104c03b999a7f7dbf06049df7d29ccbe5500a75` |
| `app/src/main/java/com/weback/robot/ui/map/MapCanvas.kt` | `0f6e7f4f819935260d9266735c2e4e83362402ceadbfddae51a2cd8c9893ee63` |
| `app/src/main/java/com/weback/robot/protocol/local/codec/HoslamByteUtils.kt` | `9700a3dd1d0dbdf30b6802f4b6c78ed32a3af6924e5f86dba6c6df24cbc27180` |
| `app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFeedResult.kt` | `20145fafc31672d78a76451c6e51682a1f3217b6c0ae895e45b4e1057b8b1037` |
| `app/src/main/java/com/weback/robot/protocol/local/codec/HoslamDecodeResult.kt` | `2be24aa14b22fccbd252a6ba7b3dc8fd1db44b16a13da148acfb50c8324ed2ef` |
| `app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFinishResult.kt` | `aae01c5866a80a8827d44fc5aaa23c775bf5575045fdf34f3308d11b9dcdb21b` |

**Total pinned: `34` immutable files, plus base hashes for the `4` diff-audited files = `38` hash rows.**

**Note on `LocalMapModels.kt` and `LocalMapRepository.kt`:** these two files are *intentionally excluded*
from the immutable list, because `design.md` §3.2 (if approved, see below) adds two nullable fields to
`LocalMapRepositoryState` and one assignment in the clean-EOF branch. Their **base** hashes are recorded
here so the additive-edit audit is possible:

| File | Base SHA-256 | Audit rule |
| :--- | :--- | :--- |
| `app/src/main/java/com/weback/robot/app/local/LocalMapModels.kt` | `b6d805e7c8dfb6ffef4cb5f25ac942865aac15bef25159c1ef69c9b0417d5494` | Added lines must match the two approved field declarations exactly; zero other hunks |
| `app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt` | `70de59080d4420e963511ea5bf36c0ee4c4f7bcd4dd3d0aee970687cd3996c98` | Added lines confined to the `HoslamFinishResult.EndOfStream` branch; zero other hunks |
| `app/src/main/java/com/weback/robot/ui/map/MapScreen.kt` | `d486a46e48c1478d4ab0a681331c34ccd03b8e819b6e1f1cf97f0ef1e5df2ae9` | One action + one parameter only |
| `app/src/main/java/com/weback/robot/MainActivity.kt` | `192d1af2a082a5b151280e0616c71b7e2e9eb52636a6d42ea99d849519bdda96` | One `rememberSaveable` + one branch only |

These four are audited by **diff inspection at `G5`**, not by hash equality. `TEST-OBS-605` does **not**
prove behaviour-neutrality — it proves the null/value table only; behaviour-neutrality is established by
the unmodified `LocalMapRepositoryTest`/`LocalTimeoutAndEofTest` suites passing (`TEST-OBS-614`).

**§3.2 is an `LOC-001` amendment, not an `OBS-001` clarification.** See `design.md` §3.2 and
`OBS001_ALLOWED_PATHS.json` `escalation_rules`. If unapproved, the two fields are dropped and this note
with them.

---

## 4. Oracle Coverage Against the Required Verification Areas

The OBS-001 brief mandates independent oracles for `11` areas. Traceability:

| Required area | Oracle(s) | Independence mechanism |
| :--- | :--- | :--- |
| Diagnostic enum coverage | `TEST-OBS-601`, `TEST-OBS-605` | Exact field-set literal + hand-authored `14`-row table |
| Terminal reason correctness | `TEST-OBS-605`, `TEST-OBS-617` | Hand-authored expectation per reason; scripted generation sequence |
| Counter correctness | `TEST-OBS-605`, `TEST-OBS-618` | Literal counter expectations from a scripted fixture stream, not from production counters |
| Bounded memory | `TEST-OBS-618`, `TEST-OBS-619`, `TEST-OBS-620` | Literal `200`/`512`; reflection on mutable collections; persistence token scan |
| Generation isolation | `TEST-OBS-615`, `TEST-OBS-617` | Pairs of states differing only in generation |
| Stale-generation event rejection | `TEST-OBS-616` | Snapshot-then-advance protocol asserting `STALE_GENERATION` |
| Sensitive data exclusion | `TEST-OBS-607`, `TEST-OBS-608`, `TEST-OBS-609`, `TEST-OBS-610`, `TEST-OBS-611`, `TEST-OBS-635` | Reflection predicates + `6` injected probe literals + `3` token scans + baseline hash of the pre-existing privacy test |
| Explicit user-controlled export | `TEST-OBS-621`, `TEST-OBS-622` | Parameter-type reflection + auto-trigger token scan |
| No network initiation | `TEST-OBS-623`, `TEST-OBS-612` | `11` network token scan + `ReceiveOnlyTcpSource` hash identity |
| No changes to existing live TCP behaviour | `TEST-OBS-612`, `TEST-OBS-614` | Hash identity of the `src/local` trio + unmodified suite execution |
| No changes to synthetic replay semantics | `TEST-OBS-613`, `TEST-OBS-614` | Hash identity of `SyntheticReplayTelemetrySource` + unmodified suite execution |

**Zero required areas unoracled.**

---

## 5. Verification Harness Integration

### 5.1 Checks that will run OBS-001 oracles

OBS-001 adds **no** new policy check. Its oracles run inside existing checks, which is deliberate: adding
a check requires a `T4` protected-policy transition
([policies/verification-integrity.md](../../../policies/verification-integrity.md)).

| Existing check id | Runs OBS-001 oracles? | Notes |
| :--- | :---: | :--- |
| `android-unit-tests` | Yes | New tests live in `app/src/test/java/.../diagnostics/` — the common source set, which runs in all three unit-test tasks |
| `local-android-unit-tests` | Yes | Same common source set is included in `testLocalUnitTest` |
| `pilot-android-unit-tests` | Yes | Same common source set |
| `spec-hygiene` | Yes | Validates this document's links and `traceability.json` |
| `android-lint` / `local-android-lint` / `pilot-android-lint` | Indirect | Catches unused-symbol and API-level violations in new code |
| `apk-validation` / `local-apk-validation` / `pilot-apk-validation` | Indirect | Proves no DEX-rule regression from new classes |

**If the Lead Maintainer decides OBS-001 warrants a dedicated check** (e.g.
`obs-diagnostic-privacy-scan`), that is a **`T4` policy transition** requiring dual approval and a
`policies/obs001_checks_proposal.json` — explicitly **not** part of this specification's authorization
(see `OBS001_ALLOWED_PATHS.json` `escalation_rules`).

### 5.2 Command sequence for the implementation stage (not executed here)

```text
python3 verification/checks/spec_validator.py --repo-root .
./gradlew testDebugUnitTest --no-daemon
./gradlew testLocalUnitTest --no-daemon
./gradlew testPilotUnitTest --no-daemon
python3 verification/run.py --lane candidate
```

These are recorded as the intended verification path. **None is run in the specification stage**
(hard stop §6 of `proposal.md`).

---

## 6. Fail-Closed Rules Specific to OBS-001

| Situation | Classification | Rationale |
| :--- | :--- | :--- |
| An OBS-001 oracle is `@Ignore`d or removed | **`FAIL`** | `C-008` anti-weakening |
| An existing privacy/lifecycle test file's hash differs from §3 | **`FAIL`** | Proves assertion-body modification |
| An existing test's assertion body changed "to accommodate" the Inspector | **`FAIL`** | `C-008` |
| New production file outside `allowed_write_paths` | **`FAIL`** | `AC-608.2` |
| Any `forbidden_paths` entry touched | **`FAIL`** | Spec violation, not a judgement call |
| `LocalMapRepositoryState` gains any field other than the two nullable ones | **`FAIL`** | `TEST-OBS-601` field-set equality |
| Persistence token appears in Inspector/export sources | **`FAIL`** | Threat model AC-3; `REQ-OBS-606` |
| Network token appears in Inspector/export sources | **`FAIL`** | `REQ-OBS-607` |
| A test passes only because a probe list was shortened | **`FAIL`** | `C-004`; probe lists are part of this spec (§2 counts) |
| Build/lint/test `SKIP`, `ERROR`, `NOT_RUN`, `TIMEOUT`, or dirty tree | **`FAIL`** | `C-012` |

---

## 7. Honest Limitations of This Validation Design

1. **Token scans prove absence of *known* tokens, not absence of capability.** A determined or obfuscated
   egress path (`Class.forName("java.net.Socket")`) would evade a token scan. Mitigation: the Inspector is
   a test-covered, human-reviewed, small code surface, and `LocalSourceSecurityScanTest` already applies
   this same technique to the whole local path — OBS-001 is not weaker than the existing baseline, but it
   is not stronger either. This is recorded as a known limit, not claimed away.
2. **Reflection oracles prove the *declared* shape.** A field could be typed as an interface that is
   later implemented by a `String`-bearing class. Mitigation: `AC-603.1` restricts field types to closed
   enums, `Int`, and `Long` — none of which is a project-defined interface.
3. **Compose `assertExists` proves node presence, not visual reachability.** `TEST-OBS-633` strengthens
   this by asserting the ancestor chain contains no scrollable node, but it cannot prove the node is not
   covered by an overlay. Accepted residual; the screen has no overlays.
4. **Broad claims are narrowed to the specific rule churn only.** `rename_private_fields` / `LocalMapModels.kt` are not carved out of `TEST-OBS-601` by any `forbidden_paths` entry: the `authorized_exception` for Task OBS001-T2 in `OBS001_ALLOWED_PATHS.json` is scoped to the two named additive fields and requires an oracle, so `TEST-OBS-601` remains the arbiter. Two adjacent broad claims are downgraded to avoid a false guarantee: (a) the read-only token scan (`TEST-OBS-602`) cannot prove absence of reflection-based mutator access, so the *behavioural* proof is `TEST-OBS-603` plus the repository's own generation fencing, and the token scan is described as a **tripwire**, not a proof; (b) `0` edits to `LocalMapRepository` transition methods cannot be proven by a token scan, so it is demonstrated by the baseline hash of `LocalMapRepositoryTest`/`LocalTimeoutAndEofTest` remaining unmodified plus the new-field nullability table (`TEST-OBS-605`) — i.e. behaviour-neutrality, not textual identity, is what is actually established (and `LocalMapRepository.kt` is therefore also listed in §3 as intentionally *not* hash-pinned).
5. **The `L05-D2` motivating scenario cannot be re-run here.** No oracle in this document proves the
   Inspector would have saved the `12:43:55..12:44:27 UTC` sessions. It proves the information is
   *available and exportable at the terminal moment*. The gap between "available" and "actually captured
   by a human who was present" is `R-01` and is not closable by test.

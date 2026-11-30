# WB-004 diagnostic inspector implementation

Application revision `0fdd2ce5453d340dfc4aeba88d12f313cb5d6356` derives from the OBS feature start `8cbb918fb574cdd4d776bacde550892a97abb4c0`. The signed scope provides twelve session fields and clipboard delivery on an explicit gesture. TEST-OBS-605 remains conditional on separate approval for the two EOF totals.

## Verification

The registered candidate harness passed all 15 checks. The evidence auditor verified the report against the pinned policy, candidate and feature start. The run is archived under `sessions/01a22abb-3560-7e62-8681-b56df366be64/obs-candidate-runs/obs-0fdd2ce` in the evidence checkout.

| Variant | Unit tests | Failures | Errors | Skips |
|---|---:|---:|---:|---:|
| Debug | 446 | 0 | 0 | 0 |
| Local | 328 | 0 | 0 | 0 |
| Pilot | 427 | 0 | 0 | 0 |

The traceability register maps each selected oracle to its executed JUnit identities. The local path-audit test supplies the file evidence for TEST-OBS-626 alongside the structural spec-hygiene check. Full XML is archived beside the candidate report under the session's per-variant directories.

## Review corrections

At 22257c8, a synchronous copy claiming generation 1 wrote during generation 2. In a separate test, Connect Live remained enabled after backgrounding from the mounted inspector. Both failed assertions are preserved in the session's obs-review-races-red-xml directory. The initial test that backgrounded before confirming the inspector had mounted is preserved separately.

The repository serializes the prepared clipboard write with generation transitions. Formatting occurs before entering the synchronized callback. Activity stop clears target confirmation from either map route. The regression suite checks the production screen's exact clipboard writes, navigation during an active observation and the 200 retained history rows after an obsolete callback.

## Supplemental verification

Independent review of `0fdd2ce` cleared the six original findings and identified missing privacy coverage. The six local tests at `59a6488` include IPv6, Unicode and exception-text probes, sandbox file and content comparisons after both clipboard gestures, both opaque counter labels, and negative text and accessibility assertions for pose, heading and freshness. The approved scalar-line oracle checks twelve ordered fields and the separate export envelope. These edits touch three existing candidate tests. The application bytes match `0fdd2ce`.

| Signed oracle | Additional local JUnit identity |
|---|---|
| TEST-OBS-608 | `com.weback.robot.app.local.diagnostics.DiagnosticInspectorSensitiveDataExclusionTest.everyStateAndTerminalRejectsSessionInputProbesInUiAndExport` |
| TEST-OBS-628 | `com.weback.robot.app.local.diagnostics.DiagnosticExportFormatTest.scalarFieldsAndHistoryEnvelopeFollowTheirRespectiveGrammars` |
| TEST-OBS-634 | `com.weback.robot.ui.map.DiagnosticInspectorScreenTest.pinnedActionsAndDisclosuresStayReachableInBothTerminalStates` |

The traceability register gives the full JUnit identities for each oracle. The final clean candidate report is keyed by its Git revision under the session’s `obs-candidate-runs` directory. The four-variant integration evidence belongs to the integration revision.

The full 28-path documentation candidate `6b5ee6c` passed all 15 checks, including the local path audit. Fresh JUnit XML recorded 447 debug, 329 local and 428 pilot passes with zero skips. Independent review cleared the privacy and export corrections and identified a missing persistence token in TEST-OBS-620.

At `2fd7c57`, `DiagnosticNoPersistenceScanTest.inspectorCannotPersistOrScheduleWork` passed on the complete inspector source. With an additional synthetic source passing `Json.encodeToString(summary)` into a store, the compiled JUnit test at `6b5ee6c` returned success and the strengthened test returned the expected assertion failure naming the token. Both logs and the clean Debug XML are retained in the evidence session.

## Shared files

| File | Feature change |
|---|---|
| MainActivity.kt | Routes between the map and its inspector and clears confirmation on activity stop. |
| MapScreen.kt | Forwards the Diagnostics action and removes its former stop callback. |
| LocalMapModels.kt | Adds two computed nullable dimension getters. |
| LocalMapRepository.kt | Adds a single generation-checked synchronous callback under the existing state lock. |
| strings.xml | Adds inspector disclosures and notices. |

## Pinned inputs

All 38 original hashes matched the canonical Git objects at `68d2aea811b554a3a9dff4f9b02fe88394fd4c80`. The table records the five differences already present at the feature start.

| File | SHA-256 at feature start | Predecessor commits |
|---|---|---|
| `LocalBuildSeparationTest.kt` | `216d353a02ef6e7754146c8079c46ee6dc5a4aa15922822735979c44760065c6` | `590dd84e94b3` |
| `LocalMapModels.kt` | `a601692a409a228207bf25d0b761d3dc7b914d0155eddf3a2bf419f95bb8fad2` | `e5329b7e1e2d` |
| `LocalMapRepository.kt` | `078c7ae5fd2b6e7a227ec638921916cdc43d89c2f95424480adf37d4cc60e318` | `253de73559b9`, `e5329b7e1e2d` |
| `MapScreen.kt` | `8d344fa4ab9ea434039ef22738df1d8a6de6a95f48af76ce23d5e3929f44e3f8` | `63dffd0e20b3`, `d6ed72f305a6` |
| `MainActivity.kt` | `9be2770a350978f94650c38d05d112b29b7cc06804b5bead3ef3e8274f4e69ca` | `8f5a344c070e`, `879320a0827c`, `ccfe46771c12` |

## Changed paths

The table identifies the 26 application and test files at `2fd7c57`. The two documentation paths below it complete the approved 28-file scope.

| Path | SHA-256 at tested revision |
|---|---|
| `app/src/main/java/com/weback/robot/MainActivity.kt` | `2c292979eb2a930332fa858d771277b8923a4f2abd7d5c78dbdab30d71e68bff` |
| `app/src/main/java/com/weback/robot/app/local/LocalMapModels.kt` | `3c6ef5c4530e613c279be8afe7153855f0e6659a5bb095baedcfa2321503d822` |
| `app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt` | `bbafb89149d7b4020e357b3b19a40f2c6a220642ea1c66a487cbc65be717d201` |
| `app/src/main/java/com/weback/robot/app/local/diagnostics/DiagnosticSummary.kt` | `3775a892ff615f1d8e80b58a9a6f9f187062a3a912702d62334baee33e74ee80` |
| `app/src/main/java/com/weback/robot/app/local/diagnostics/DiagnosticSummaryFormatter.kt` | `d994c94f547f216df62b8e56d81400276a6815e2133c8c1f0089852881d0fbdd` |
| `app/src/main/java/com/weback/robot/ui/map/DiagnosticInspectorScreen.kt` | `c51f8a3bc9b0cff37a88a6bf4ece45437aa55609e08736dd83747015888af9ad` |
| `app/src/main/java/com/weback/robot/ui/map/DiagnosticInspectorViewModel.kt` | `c440f07139e45ff1af29cad349b075daee793315eefdef9d76105c0f001db6cc` |
| `app/src/main/java/com/weback/robot/ui/map/MapScreen.kt` | `9ae99c0b7ec96474a4bdecfa11fbb15c501ab626fb1b8546cf471fe88d9f1cd2` |
| `app/src/main/res/values/strings.xml` | `b3f56614b4341e4c319c3eef8054e2d8ac19346478dd91d1942ed8ab111e4b46` |
| `app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticExportContractTest.kt` | `7846899b7db0c22632d81c6916b4e62cd523c7c97b458057be3a4b7eeec1a451` |
| `app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticExportFormatTest.kt` | `26d5c52095de3f1b0c576f4331ed364b0aac745792d720741bc68c76feadaac3` |
| `app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticInspectorNoIdentifiersTest.kt` | `5e724c6b77e32bb42f5cc5bf0749e3874af4168f3677c794c4961d0cc733758b` |
| `app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticInspectorNoInventedMetricsTest.kt` | `a6dd05153c5ac843d612fb16ebac454988477d245427bdfe20f292fe49b7214a` |
| `app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticInspectorNoRasterAccessTest.kt` | `59642afdf598845486391ea4adc0804c703177de3ebe72e839d9ad6fd9ad32a6` |
| `app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticInspectorReadOnlyScanTest.kt` | `313837459778fdf9c22baefd59fb85898b32ffcf5e5763fa79aca63da9e023bd` |
| `app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticInspectorSensitiveDataExclusionTest.kt` | `3fceb6741873ef29dbaf6a501d25755e034f46b78b84c8383a659e8233def29e` |
| `app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticMemoryBoundsTest.kt` | `cc6cceb698641882f62cf30b0c340bcc34e6e6e39f29cc2ec25e02c69934ea47` |
| `app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticNoNetworkInitiationTest.kt` | `053945ec689684e975c70ebc9f920b74c7d45bc46675d14f22d9fd8539be80f0` |
| `app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticNoPersistenceScanTest.kt` | `fffd54a698304f7cac0d0b27c7c5ffd30ef66cfe706837cad645899d7ac1c282` |
| `app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticSummaryContractTest.kt` | `098448ff8b00b6ff99c99804c8de222e166490dc12df4ed8c7f15b2167c4598d` |
| `app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticSummaryPrivacyReflectionTest.kt` | `d7135fb4d4c6fda088730b00b0dca5cab43b6d09cf9d5c6584e4261437135b2c` |
| `app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticSummaryTerminalCoverageTest.kt` | `9cf773b665d9904ae42c70ad0fd91930f821e93076479eba593b9a4da7d7394b` |
| `app/src/test/java/com/weback/robot/security/OBS001BaselineImmutabilityTest.kt` | `ba1de49a35c7ece8df584a7529a0dec4adabe9751e22e4399763ab6707894611` |
| `app/src/test/java/com/weback/robot/ui/map/DiagnosticGenerationIsolationTest.kt` | `4a910c2de6986eb847120f6140a0190fd4b5541371026915dafcf8fc9f993ec6` |
| `app/src/test/java/com/weback/robot/ui/map/DiagnosticInspectorScreenTest.kt` | `d23c69170060d47892725d5c16f4dbbaa1dca6e4eae46c0e75fcc05885881727` |
| `app/src/testLocal/java/com/weback/robot/security/OBS001AllowedPathsAuditTest.kt` | `e07a7577f2d930741233f2b509a002547412dbc1134ae397d007a1cc52d73aeb` |

- `specs/changes/OBS-001/traceability.json`
- `specs/changes/OBS-001/OBS001_IMPLEMENTATION_REPORT.md`

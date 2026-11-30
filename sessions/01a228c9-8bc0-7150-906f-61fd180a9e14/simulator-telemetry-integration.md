# Offline integration verification

The local integration candidate `dd6188b5533d31b0698716659894c721e8454fa4` built the debug, local and pilot APKs. The corresponding unit suites passed 283, 201 and 283 tests. Each had zero failures, errors and skips. The product tracker records the APK hashes at `462f9448c49d85fee59cfcf160417982e332e743`.

| Scope | Verified result |
|---|---|
| WB-008–010 | Duplicate target rejection, bounded strict status decoding, inventory receipt ownership, cleanup and invalid-battery handling are integrated. Missing and out-of-range battery readings stay unavailable. A genuine zero is displayed. |
| WB-011 | The simulator and inventory screens disclose unavailable cleaning metrics. The integrated exact-text regression includes both historical inventory provenance and unavailable read age. |
| WB-012 | The simulator shares command ownership and correlation IDs across dashboards. The earlier integration attempt at `5294fba` failed the domain dependency regression. Moving the transport session beside its callers restored domain purity. The unchanged regression and its 47 targeted neighbors passed. Independent review cleared the relocation and the WB-011 assertion correction. |
| WB-034 | Documentary compatibility research is integrated. The target board, firmware, ABI and replacement-agent compatibility remain unknown. |

WB-013/014 and WB-022 have separate branch test results and outstanding review work. WB-020/021 remains in progress. The signed replay fixture discrepancy awaits owner disposition. Extended assurance, physical acceptance, later protected merges and release retain their separate gates. Formal L05 remains INCONCLUSIVE.

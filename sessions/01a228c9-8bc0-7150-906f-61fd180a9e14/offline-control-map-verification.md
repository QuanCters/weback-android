# Offline control, authentication and map verification

The unchanged 15-check candidate harness passed on `dd6188b5533d31b0698716659894c721e8454fa4` against main `5d7800a9`. The required local Android test check finished in 66.46 seconds.

Integration `af08b4a9952ec6da4b461bbc20bc1122124ed8cc` passed 289 debug, 203 local and 289 pilot unit tests with zero failures, errors or skips. All three APKs assembled. The variant hashes and exact commands are in the local product tracker at `152489f`. This newer revision has ordinary integrated build evidence. Its results are distinct from the candidate harness on the earlier revision.

- **WB-007.** Three permanent regressions cover a whole-call timeout, an explicit empty port and swapped endpoint roles. A two-listener loopback test witnessed one synthetic request at the intended origin and zero at the redirect target. The reviewed branch passed 33 tests in each of debug and pilot.
- **WB-020/021.** The old oracle passed when a delayed callback was deliberately assigned the new generation. The corrected oracle failed on that mutant. The observed map/AUX/trajectory counts changed from the expected 1/1/0 to 2/1/1. The native rendering test checked actual grayscale cell centers after replacement, resize and an opaque burst. Physical trajectory and pose remain unresolved.
- **WB-022.** Offline fixture preview `1b383cb` passed 22 debug and 22 pilot tests, including a normal Activity journey and all eight asymmetric raster samples. Invalid epochs and non-ASCII JSON escapes have behavioral RED/GREEN regressions. The preview has an independent delta review. Live map authority and physical orientation remain unverified.
- **Other open work.** WB-013/014 has an independently reproduced close-during-handoff race following the earlier four repairs. WB-027 requires schedule lifetime and DST corrections. A timing-sensitive replay UI failure remains open after the later passing integrated run.

Formal L05 assurance remains INCONCLUSIVE. No hardware, live account, WAN isolation, firmware, protected-main merge or release actions were performed in these runs.

# Offline simulator control and cloud-map preview

Local product integration at `6979d3bac3d994002f6040169c37480493548469` combines simulator command admission through close with the selected synthetic cloud-map preview. The close-handoff regression on the previous simulator revision recorded one submission after close had won. The fixed implementation recorded zero and preserved the robot state. The cloud-map tests exercise disconnect, stale epochs, malformed input, fixture selection and asymmetric pixel order. Independent reviewers cleared both scoped changes.

| Variant | JUnit tests passed | Failures / errors / skips | Assembled APK SHA-256 |
|---|---:|---|---|
| Debug | 320 | 0 / 0 / 0 | `accfe118b0a5c17a6ab44393c1b4cd35ee18dce9f08c51ee87c7d27d7ef6ef77` |
| Local | 220 | 0 / 0 / 0 | `32423347107e7fbf2b52a2cf626a8e36829f2ca0b73f1afb43d5d2d99433b0f1` |
| Pilot | 320 | 0 / 0 / 0 | `3cb5a6df2e258c921f90292ffd14ad32774b55666cd09f4e8ccdf7909ef6c891` |

The serialized offline Gradle run executed `:app:testDebugUnitTest :app:testLocalUnitTest :app:testPilotUnitTest :app:assembleDebug :app:assembleLocal :app:assemblePilot`. The integration tracker records the results at `e3292eaf5ed200751bec6fbe565df8bf3965b596`. The earlier focused run at `a3900ad` passed 21 tests in each of debug and pilot.

QuanCters approved the TEST-REP-011 fixture correction as PO and Lead. Commit `4c4b1e0994b924a1e8b7b72b38c30436af9edcff` records the first partial byte at playback 0 ms and pause at 14,999 ms. WB-003 implementation and validation remain open.

These results cover offline software. Real command activation, physical map geometry, and release approval remain outstanding. Formal L05 assurance remains INCONCLUSIVE.

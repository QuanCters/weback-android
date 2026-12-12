# WeBack Android offline verification map

This map covers existing documented dashboard, simulator settings, and sample-history journeys. The driver is the repository's Debug Compose/Robolectric tests. A suite mounts a production composable or Activity and supplies a synthetic transport or sample data at the external boundary.

## Baseline preconditions

- Use a clean checkout at the Git identity recorded by `scripts/doctor.py`.
- JDK 21, SDK 35, Gradle 8.10.2, dependencies, and Robolectric runtime artifacts must be cached.
- Use the shared build slot and the network-isolated launcher in `../SKILL.md`.
- Every suite starts with its own fixture state. Do not drive a human's app or another run's instance.
- Debug is required for simulator settings. A Pilot or Local result cannot establish these Debug controls.

## Proof and reporting

Keep the action, resulting semantics/assertions, exact test identities, native exit, JUnit XML/HTML, and cleanup receipt. Record unexecuted map entries as NOT_RUN. The initial migration dashboard canary did not verify the entire map. The later full candidate lane `pstack-g4-002` on `c1872cabe9ab373f41dfa2edb48150ff12c528dc` includes all 13 exact mapped Debug test identities: dashboard 5, settings 6 and history 2, with terminal PASS and cleanup verified. These journeys provide simulated UI proof, with no device, ADB, live robot, cloud, APK rendering, or full G4/G5 claim.

## Features

| Feature ID | Recipe | Primary suite |
| --- | --- | --- |
| WB-VERIFY-DASHBOARD | [Dashboard command outcomes](dashboard-commands.md) | `DashboardCommandOutcomeScreenTest` — 5 tests |
| WB-VERIFY-SETTINGS | [Simulator settings](simulator-settings.md) | `SimulatorSettingsPanelTest` — 6 tests |
| WB-VERIFY-HISTORY | [Sample history](sample-history.md) | `CleaningHistoryPanelTest` — 2 tests |

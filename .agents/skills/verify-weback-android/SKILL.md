---
name: verify-weback-android
description: Verify documented WeBack Android dashboard, simulator settings, and sample history behavior with the existing offline Debug Compose/Robolectric suites and retained execution evidence.
---

# Verify WeBack Android offline behavior

Use the existing Compose tests to drive production composables through clicks and assert observable feedback with synthetic transports. This proves the mapped behavior under Robolectric. Device rendering, physical robot behavior, cloud connectivity, G4, G5, merge, and release remain separate claims.

Validation state: the full candidate lane `pstack-g4-002` passed on clean commit `c1872cabe9ab373f41dfa2edb48150ff12c528dc`, tree `3dfc1b102ba024766777fecc01972fefa2e4bf42`. Fresh Debug XML contains all mapped identities: dashboard 5/5, simulator settings 6/6, and sample history 2/2, with native exit 0 and verified process/slot cleanup. See `docs/engineering/pstack-offline-candidate.json` for report and artifact hashes. Historical failed canary and G4-001 attempts remain FAIL. The map describes scoped Compose/Robolectric proof; the broader lane's G4 and independent G5 are recorded separately.

Read [the feature index](features/README.md), then the file for the requested behavior. Keep the work within the reverse-engineered and documented product scope. Use the existing test assertions unchanged.

## Launch

There is no long-running app server in this verification mode. The launcher compiles the Debug unit-test target, starts the existing Compose/Robolectric test host in an isolated network namespace, and lets each test create and dispose its own screen and fixture state. SDK 35, JDK 21, the pinned Gradle distribution, dependencies, and Robolectric Android artifacts must already be cached. Do not pre-warm or download to repair a failed offline run.

From the checkout being verified, set the run paths and select the dashboard canary:

```bash
VERIFY_REPO=$(git rev-parse --show-toplevel)
VERIFY_CLASS=com.weback.robot.ui.screens.DashboardCommandOutcomeScreenTest
VERIFY_EVIDENCE="$VERIFY_REPO/sessions/${CODEX_THREAD_ID:?}/pstack-verification/$(date -u +%Y%m%dT%H%M%SZ)"
VERIFY_SLOT="$(git rev-parse --path-format=absolute --git-common-dir)/../.gradle-slot"
python3 -B .agents/skills/verify-weback-android/scripts/doctor.py --repo "$VERIFY_REPO" --class "$VERIFY_CLASS"
python3 -B .agents/skills/verify-weback-android/scripts/run_offline.py \
  --repo "$VERIFY_REPO" --class "$VERIFY_CLASS" \
  --evidence "$VERIFY_EVIDENCE" --timeout-seconds 900 --slot "$VERIFY_SLOT"
```

Proceed to the launcher only when doctor exits 0 and the checkout is clean. For another mapped feature, replace `VERIFY_CLASS` with that feature's exact class. Run one suite at a time because all variants share `app/build/` and the host build slot. Readiness of a Compose screen is established by its tests finding the documented semantics nodes; a successful compilation alone does not establish readiness.

Migration validation first exposed a read-only Java-home lock failure before UI setup. Preserve that FAIL. A second bounded run validates the concrete task-local Java-home repair; both runs have a 900-second cap. Later continuous offline work was authorized by the user and exercised all three mapped suites within the full candidate lane. This does not reset the original failed run or its budget.

## Doctor

`scripts/doctor.py` is read-only and prints JSON to stdout. It records HEAD, tree, branch, dirty paths, SHA-256 of the wrapper, policy, adapter, skill and chosen test source, required check IDs, Java version, SDK 35, cached Gradle distribution, dependency-cache presence, cached Robolectric Android jars, and `bwrap` availability. It never starts Gradle, opens the app, contacts a service, repairs files, acquires the build slot, or writes a report.

`READY_FOR_OFFLINE_CANARY` means these prerequisites were found. The runtime jar prerequisite uses `~/.m2/repository/org/robolectric/android-all-instrumented`, the same location the launcher supports. Jars present only in Gradle's dependency cache do not satisfy that prerequisite. Cache presence cannot prove complete dependency resolution. `PREREQUISITE_MISSING` and a nonzero exit identify the unmet prerequisite; retain that output and report the failed precondition. Capture doctor output with the execution evidence when running a suite.

## Drive

The launcher delegates execution and fresh XML parsing to the existing `verification.checks.gradle_test_adapter` using a custom Gradle argv:

```text
./gradlew :app:testDebugUnitTest --tests FQCN --offline --no-daemon --max-workers=2 --rerun-tasks
```

`FQCN` is selected from the feature map and supplied through `--class`; do not run this illustrative argv directly outside the launcher. The adapter removes old `TEST-*.xml` before the invocation and preserves the actual Gradle exit status. The launcher supplies isolation, timeout, slot and retained evidence. Java user.home is a writable run-local directory, with a read-only cached Maven repository; the existing Gradle cache remains writable for build metadata. The shell HOME is unchanged.

| Feature | Exact suite | Expected tests |
| --- | --- | ---: |
| [Dashboard command outcomes](features/dashboard-commands.md) | `com.weback.robot.ui.screens.DashboardCommandOutcomeScreenTest` | 5 |
| [Simulator settings](features/simulator-settings.md) | `com.weback.robot.ui.screens.SimulatorSettingsPanelTest` | 6 |
| [Sample history](features/sample-history.md) | `com.weback.robot.ui.history.CleaningHistoryPanelTest` | 2 |

A history panel test does not prove Activity recreation, relaunch, or complete navigation.

Require native exit 0, fresh XML containing the selected class and all its test identities, the expected count, and zero failures, errors, or skips. Retain actual FAIL, ERROR, TIMEOUT, NOT_RUN, or cleanup uncertainty as recorded. Do not substitute an older report or label another feature's passing test as coverage.

## Evidence

`completion.json` is the authoritative terminal receipt written after native evidence and manifest sealing. Require terminal PASS, native exit 0, exact fresh XML identities/counts and successful cleanup in `result.json`. An earlier result.json PASS never overrides a terminal TIMEOUT or ERROR. The manifest hashes native artifacts and result.json; completion.json remains outside it to avoid a self-referential digest.

Preserve `command.json`, `console.log`, `result.json`, `manifest.json`, `completion.json`, copied JUnit XML, and HTML reports under the chosen evidence directory. Pair them with doctor output and the selected feature ID. Read the completion receipt rather than assuming that a helper exit means all proof was sealed.

Record the exact checkout HEAD/tree and dirty status, argv, UTC and monotonic start/end, native exit, timeout, observed test identities/counts, isolation, and cleanup outcome. Check XML against the source identities at this revision. Assertions must show both an action and its result: dashboard command submission plus displayed feedback; a settings draft and confirmed readback; or history removal plus the remaining list.

These suites use real production composables with a synthetic transport or in-memory fixture at the external boundary. They do not launch a packaged APK, capture screenshots, exercise Android Keystore on hardware, or validate a remote protocol. Report those limits with each proof. A targeted run does not replace the 15 checks in `policies/checks.json` or independent whole-candidate review. Preserve the historical R8S-030 and R8S-031 classifications.

## Cleanup

The launcher owns only the process group and network namespace it creates. On exit or timeout it stops that scope, checks its recorded cleanup result, and releases the shared build slot. Never kill by process name or touch another run's processes, locks, or artifacts. Each mapped test closes its synthetic transport or Activity and cancels its own coroutine scope.

Confirm `completion.json` records terminal PASS after sealing, `result.json` proves cleanup, and the evidence directory, console log, and copied XML/HTML survive teardown. Missing or inconclusive cleanup is an unsuccessful run even when XML tests passed. Preserve evidence from failed attempts. Do not clear caches, remove worktrees, reset Git, or delete historical session records as cleanup.

## Helpers

- `python3 -B .agents/skills/verify-weback-android/scripts/doctor.py --repo "$VERIFY_REPO" --class "$VERIFY_CLASS"` inspects prerequisites without executing tests.
- `python3 -B .agents/skills/verify-weback-android/scripts/run_offline.py --repo "$VERIFY_REPO" --class "$VERIFY_CLASS" --evidence "$VERIFY_EVIDENCE" --timeout-seconds 900 --slot "$VERIFY_SLOT"` executes one selected suite and retains proof.

Update this feature map with `maintain-verification-skill` when documented behavior or test entry points change. Keep the runtime command and proof limits synchronized with the helper.

Run the helper's cache-boundary regression without Gradle:

```bash
python3 -B .agents/skills/verify-weback-android/scripts/test_doctor.py \
  --artifacts "$VERIFY_REPO/sessions/${CODEX_THREAD_ID:?}/doctor-regression"
```

The three cases reject a Gradle-only runtime cache and accept the launcher's Maven runtime location. They use presence fixtures and do not execute jar contents.

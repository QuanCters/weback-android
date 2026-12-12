# Sample history

WB-VERIFY-HISTORY verifies viewing existing in-memory sample runs, paging, truthful unknown values, confirmation before removal, and invalidation when the selected device changes. Sample removal affects a disposable fixture rather than a real robot's history.

## Sub-features

- H1: Open sample history, load an older run, and inspect details without invented duration, area, or outcome.
- H2: Cancel removal preserves the run; confirmed removal removes only that sample row.
- H3: Changing the selected device invalidates an outstanding removal confirmation.

## How to get to it (user POV)

Open the offline Debug dashboard and scroll to cleaning history. With no selected device the Activity shows `Select a device to view its history.`. `View sample history` explicitly opens the fixture workspace. Choose a run, inspect details, or use `Load more runs`; removal requires a separate confirmation.

## Driving it with Compose/Robolectric

Preconditions: the Launch recipe uses `VERIFY_CLASS=com.weback.robot.ui.history.CleaningHistoryPanelTest` with 2 expected tests. This mounts the production history panel in a Robolectric Activity. Reaching history through the full dashboard, Activity recreation, and relaunch remain unverified by this recipe.

- **H1/H2 — Sample details and removal:** `sampleDetailsPagingAndConfirmedRemoval` starts from `Cleaning history is not available for this device.`, clicks `View sample history`, asserts `Source: in-memory fixture · Sample robot`, then clicks `Load more runs` and `Run B · 2025-12-31T11:00:00Z`. It requires the correct UTC start plus unavailable end, duration, and area with unknown outcome. It clicks `Remove sample run` then `Cancel` and checks the run remains; confirming `Remove` on the second attempt removes Run B while `Run A · 2026-01-01T10:00:00Z` remains.
- **H3 — Change device while confirming:** `changingDeviceInvalidatesPendingConfirmation` opens Run A and its removal dialog, changes the fixture's selected device, then requires the `Remove` button to disappear and the unavailable-history label to return.

## Gotchas

- The panel's 2 tests do not establish Activity navigation, recreation, or relaunch. Existing `MainActivityHistoryTest` and `HistoryActivityRelaunchTest` cover those separate entry paths; the current launcher does not execute them. Record them as NOT_RUN for this proof.
- Selection changes in H3 are supplied by the fixture; this proves confirmation invalidation, not the complete device-picker flow.
- Sample rows and timestamps are deterministic fixtures. Their unknown values must remain truthful.
- A fresh launch restoring Run A is expected in-memory behavior, not persistent deletion coverage. No remote history request or device mutation occurs.

# Dashboard command outcomes

WB-VERIFY-DASHBOARD verifies command buttons, the difference between transport acceptance and robot confirmation, unavailable telemetry, and visible unsupported controls in the existing offline dashboard.

## Sub-features

- D1: Clean, Pause, and Resume send one correlated command per tap and update displayed mode only after confirmation.
- D2: Clean shows pending acceptance, disables repeat submission, and displays uncertainty at the deadline.
- D3: Unavailable telemetry does not invent a battery reading or current fault.
- D4: Stop cleaning is visibly unsupported and disabled.
- D5: Dock distinguishes acceptance, returning, charging, and docked states.

## How to get to it (user POV)

Open the offline Debug dashboard. Scroll to the cleaning controls, command feedback, telemetry, and docking status. This suite mounts the same production dashboard components directly; it does not verify the Activity launch path.

## Driving it with Compose/Robolectric

Preconditions: use the Launch recipe with `VERIFY_CLASS=com.weback.robot.ui.screens.DashboardCommandOutcomeScreenTest`. Expected count is 5. The suite uses a fresh synthetic `AcceptanceFixture` and virtual coroutine time.

- **D1 — Clean → Pause → Resume:** `cleaningControlsSendOneCorrelatedCommandPerTapThroughResume` clicks `btn_clean`, `btn_pause`, then `btn_resume` with `performScrollTo().performClick()`. It asserts the exact submitted command sequence, pending `command_status_banner`, and confirmed `robot_mode_text` after each fixture reply.
- **D2 — Wait for Clean confirmation:** `cleanClickShowsAcceptanceThenUncertaintyAtDeadline` clicks `btn_clean`, asserts `Transport accepted CLEAN (#1). Awaiting confirmation.`, checks the button is disabled, advances virtual time 100 ms, then asserts `Outcome unknown for CLEAN (#1). Confirmation unavailable.`
- **D3 — Read unavailable telemetry:** `unavailableReportDoesNotDisplayDefaultBatteryDustbinOrCurrentFault` requires four `Current status unavailable` labels, no `100%`, and no `robot_error_text` node.
- **D4 — Inspect Stop:** `stopCleaningIsVisiblyUnsupportedDuringCleaning` finds disabled `btn_stop_cleaning` with `Stop cleaning (unsupported)` and fails if it dispatches an intent.
- **D5 — Return to dock:** `dockClickSeparatesAcceptanceReturningChargingAndDocked` clicks `btn_dock`, reads `command_status_banner`, and asserts `robot_dock_status_text` progresses through `Undocked`, `Returning to dock`, `Docked and charging`, and `Docked` as the synthetic reports arrive.

## Gotchas

- The fixture supplies confirmations. Passing tests establish UI/command correlation under that boundary, not real robot motion or cloud delivery.
- The 100 ms deadline is virtual test time; it is not a measured hardware timeout.
- The Activity, packaged APK, screenshots, accessibility on a physical display, and real network are unverified by this class.
- Keep all five identities in fresh XML. A single convenient method cannot substitute for the class recipe.

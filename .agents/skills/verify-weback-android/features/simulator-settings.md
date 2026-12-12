# Simulator settings

WB-VERIFY-SETTINGS verifies existing Debug simulator controls: selecting a draft, explicitly applying it, receiving correlated setting feedback, and refusing stale or unavailable actions. Fixture choices do not define settings for physical robots.

## Sub-features

- S1: A suction draft remains unconfirmed and disappears when its source closes.
- S2: Water choices require both a supported capability and a known present tank.
- S3: Selecting a cleaning mode does not start motion.
- S4: A disposed settings source cannot apply an old selection.
- S5: Apply remains pending until the correlated value is reported; conflicting feedback remains uncertain.
- S6: A pending dashboard command disables settings on that same simulator.

## How to get to it (user POV)

Open the offline Debug dashboard and scroll to the simulator settings below command feedback. `MainActivity` includes this panel only for Debug with a simulator source. This suite mounts that production panel directly and therefore proves panel behavior, not Activity navigation.

## Driving it with Compose/Robolectric

Preconditions: use the Launch recipe with `VERIFY_CLASS=com.weback.robot.ui.screens.SimulatorSettingsPanelTest`. Expected count is 6. Use Debug; the test's other-variant branches merely assert absence and cannot prove settings interactions.

- **S1 — Draft suction:** `suctionDraftIsUnconfirmedAndCloseDisablesControl` clicks `settings_SUCTION_19`, asserts `Selected: Strong` with `Suction power reported: Unknown`, closes the fixture, then requires the draft to disappear and the control to disable.
- **S2 — Water preconditions:** `onlyKnownTankWithCapabilityOffersFixtureLevels` covers tank `false`, `true`, and unknown combined with support on/off. It requires synthetic keys 7/23 only in the supported, present case. This is a capability-boundary assertion rather than a UI tap journey.
- **S3 — Draft mode:** `selectingModeLeavesSimulatorDockedAndSessionIdle` clicks `settings_MODE_31`, asserts `Selected: Spot` and unknown reported mode, and checks the simulator remains docked with an idle command session.
- **S4 — Replace source:** `disposedSourceCannotApplyPreviouslySelectedValue` selects suction, replaces the fixture, and invokes the retained old click. `settings_SUCTION_apply` must be disabled and neither source may acquire a request.
- **S5 — Apply mode:** `explicitApplyWaitsForCorrelatedReportAndNeverStartsMotion` clicks `settings_MODE_31` then `settings_MODE_apply`, asserts `Cleaning mode: Pending`, and checks `settings_WATER_23` is disabled. Mismatched report 11 yields `Cleaning mode: Uncertain`; the matching synthetic report 31 yields `Cleaning mode reported: Spot`. The robot stays docked.
- **S6 — Pending motion:** `pendingDashboardMotionDisablesSettingsOnSameSimulator` selects `settings_SUCTION_4`, submits a synthetic dashboard Clean intent, and requires settings disabled with the draft removed. The simulator remains docked.

## Gotchas

- Numeric choice keys and labels are synthetic fixtures. Do not send them to a device or promote them to reverse-engineered wire constants.
- The suite mixes Compose journeys with capability/stale-callback boundary assertions. Describe this coverage accurately.
- Debug-only visibility is part of the product boundary. Do not change variant checks to make another variant appear covered.
- No persistent settings, hardware capability detection, or external network effects are established by this suite.

# WB-038 — Cleaning area display units

**Unapproved scope delta.** Excluded from the 35-feature signed batch and scheduler until PO scope and Lead design/oracle approval.

Classification: LOCAL_APP_ONLY. Proposed risk: T1.

AreaUnitActivity offers square metres and square feet. WB-011 requires validated units but does not specify an operator-selectable display unit.

### WB-038-REQ-01 — Render known area in the selected unit

Changing unit updates the label and formatted value without changing telemetry, session identity or robot configuration.

### WB-038-REQ-02 — Unknown metrics stay unknown

Missing, untrusted, negative and non-finite source metrics stay unavailable in both units. No area is inferred from map size.

Completion requires both criteria, passing independent oracles on the candidate and separate evidence for any real-device claim.

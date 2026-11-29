# WB-037 proposed design and plan

**Unapproved scope delta.** Excluded from the 35-feature signed batch and scheduler until PO scope and Lead design/oracle approval.

Prerequisites: WB-019, WB-023, WB-024, WB-012.

Begin with immutable local draft geometry and a separately versioned room graph. Keep preview state outside the device map. Any device edit needs identity, capability, valid transform, revision checks, explicit confirmation, verified response and independent readback. No mutation through HOSLAM.

After approval, assign one feature worktree, target the narrow domain/presentation and test paths for this feature, capture behavioral RED, implement the smallest offline slice and verify both oracles. Shared dispatch, map or UI files require the integrator’s path assignment. Physical activation, new transport, storage, permission and protected-policy changes need their separate authorities.

# WB-036 — Manual directional control

**Unapproved scope delta.** Excluded from the 35-feature signed batch and scheduler until PO scope and Lead design/oracle approval.

Classification: UNKNOWN. Proposed risk: T4.

Legacy ManualDirectionActivity and DirectionCtrlActivity expose a motion control distinct from a cleaning mode. R8S physical support, authenticated command path, device deadman and stop semantics are unresolved.

### WB-036-REQ-01 — Physical admission defaults closed

With missing model, firmware, capability, trusted selected device, fresh state or explicit consent, the control is unavailable. Releasing a control, leaving the screen or changing selection revokes local intent.

### WB-036-REQ-02 — Loss of confirmation is visible

An absent device-enforced deadman, lost acknowledgement or transport loss never indicates that physical motion stopped. Reconnection cannot replay a prior intent.

Completion requires both criteria, passing independent oracles on the candidate and separate evidence for any real-device claim.

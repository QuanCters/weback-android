# WB-037 — Room partition editing

**Unapproved scope delta.** Excluded from the 35-feature signed batch and scheduler until PO scope and Lead design/oracle approval.

Classification: UNKNOWN. Proposed risk: T4.

The legacy laser viewer links to BvPartEditActivity, which exposes merge, split and rename. WB-024 covers selecting existing rooms. A supported R8S map revision, region schema, mutation and readback contract are unknown.

### WB-037-REQ-01 — Preview is isolated from robot state

Split, merge, rename and cancel affect only a local draft. Reject empty names, duplicate IDs, invalid geometry and cross-map selections.

### WB-037-REQ-02 — Conflicting or unconfirmed edits cannot replace the active map

Reject stale revisions; publish a persisted edit only on readback of the selected device and revision. Preserve the previous map during error or unknown outcome.

Completion requires both criteria, passing independent oracles on the candidate and separate evidence for any real-device claim.

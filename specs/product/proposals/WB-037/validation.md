# WB-037 validation

**Unapproved scope delta.** Excluded from the 35-feature signed batch and scheduler until PO scope and Lead design/oracle approval.

### WB-037-VAL-01

WB-037-REQ-01. With a two-room synthetic map, preview then cancel. Compare every original ID, polygon and version to literal expected fixtures and assert zero adapter calls.

### WB-037-VAL-02

WB-037-REQ-02. Change revision between preview and confirmation. A fake records zero writes. For a matching revision, transport success followed by mismatched readback leaves the original active map intact.

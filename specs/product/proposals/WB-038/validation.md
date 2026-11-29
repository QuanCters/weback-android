# WB-038 validation

**Unapproved scope delta.** Excluded from the 35-feature signed batch and scheduler until PO scope and Lead design/oracle approval.

### WB-038-VAL-01

WB-038-REQ-01. A fixture of 0.09290304 square metres renders as 1.00 square foot under an English locale. Toggling back renders 0.09 square metres. Verify the underlying input is still 0.09290304 and the transport saw zero calls.

### WB-038-VAL-02

WB-038-REQ-02. Use absent and invalid quantities plus a valid synthetic raster. Both unit selections show unavailable. A known zero separately renders as zero.

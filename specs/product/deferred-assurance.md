# Deferred assurance register

Status at authoring: proposed deferral, not verified/closed. Adoption required; preserve existing formal traceability. All entries remain open until their actual closure evidence exists.

| ID | Obligation | Status / compensating evidence | Closure trigger and owner | Restriction |
|---|---|---|---|---|
| DA-01 | AC-510.2 full bidirectional Android wire, zero outbound bytes and no unexpected destinations | INCONCLUSIVE; code/unit receive-only + R2 functional; conntrack incomplete | Suitable authorized full capture or formally approved equivalent methodology; WB-035/Lead | No formal L05 PASS or full-wire claim |
| DA-02 | Two distinct valid Android raster SHA-256 values for live-update claim | INCONCLUSIVE; UI frame/dimension changes only | Full valid captured or approved independently attributed raster evidence; WB-035 | No formal live-update hash claim |
| DA-03 | AC-508.1 hardware close observation | INCONCLUSIVE hardware timing; existing TEST-LOCAL-519 automated socket-close oracle | Risk-based final physical timing if required, distinguish FIN/RST vs app close | No wire timing as app-close proof |
| DA-04 | R1 and intermittent 3–5s owner disconnect cause | UNRESOLVED; D2 not reproduced, 64 cycles successful | Preserve terminal state on recurrence; WB-002/004 | No reliability SLA or fixed claim |
| DA-05 | U10 / HIL-06 WAN independence | NOT_RUN | Separate reversible device-scoped authorization preserving LAN; WB-032 | No fully offline robot claim |
| DA-06 | R3 replay clock | Verified for synthetic replay. The WB-003 RED suite recorded 20 failures. The corrected implementation passed the clock matrix and all 18 mutation controls. Local integration `defdb66` retained the repair, with regression cases verified again at `bde1fbf`. [Defect record and evidence](progress.json) | WB-003 RED/GREEN and scoped approval | No claim fixed until tested |
| DA-07 | U01..U11 remaining feature protocol/identity semantics | OPEN as applicable | Each feature protocol evidence/approval before real activation | No guessed commands or semantics |
| DA-08 | Comprehensive mutation, adversarial review, benchmark and broad HIL | DEFERRED proposed; existing gates stay intact | WB-035 final assurance and release risk review | No production release on basic tests alone |
| DA-09 | Candidate identity and full integration regression | PENDING for future APK | Run existing required checks on actual integration commit/APK | Old APK evidence cannot be inherited automatically |
| DA-10 | Repo evidence publishing and privacy exposure | OPEN; user prioritizes development | Limit new publication to sanitized artifacts; owner/Lead audit and remediate separately | No new raw captures, secrets or household maps in Git |

No obligation is automatically waived because a feature is implemented. Existing protected gates apply until formally amended. Full release requires applicable assurance completion and human approval.

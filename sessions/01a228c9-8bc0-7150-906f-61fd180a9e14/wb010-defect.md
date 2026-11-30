# WB-010-DEF-01 — strict inventory battery and partial status

Fix `11fd7143271e70c69250576960e58889c040c5af` is available in [PR #28](https://github.com/QuanCters/weback-android/pull/28), stacked on WB-001. The fix uses validated observations from the authorized inventory row. Each absent or invalid field displays **Unavailable**. A genuine zero displays **0%**. Historical gateway clamping remains covered by its existing tests.

| Validation on the candidate | Passed | Failed / skipped |
|---|---:|---:|
| Full debug JVM suite | 253 | 0 / 0 |
| Full local JVM suite | 185 | 0 / 0 |
| Targeted pilot JVM suite | 6 | 0 / 0 |

The permanent controller and Compose regressions both failed behaviorally when applied without the repair to `4a756bffc605c85946918b8b3aa8fd772e79e029`. The baseline reported 0 for −1 and omitted the partial snapshot. Fixtures include absent and null readings, −37, −1, 0, 1, 99, 100, 101 and 240. They also distinguish absent, zero and nonzero target fault codes from another row.

Independent review identified a missing reported-fault assertion. The corrected candidate passed focused review. Further WB-010 work covers freshness and partial updates. Protected integration, physical compatibility and final assurance remain open.

[WB-001 candidate verification](https://github.com/QuanCters/weback-android/actions/runs/46306297112) passed at `4a756bff`. WB-002 has independent review and 186 local tests on `0bb8d444`; its protected integration is pending. WB-003 retains 19 behavioral RED rows and the pending TEST-REP-011 oracle decision. Formal L05 remains INCONCLUSIVE.

# OBS-001 — Publication Manifest

- **Change ID:** `OBS-001`
- **Session:** `60486363-3948-490c-9552-a72102f4530e`
- **Publish target:** branch `fct-004c-candidate`, path `sessions/60486363-3948-490c-9552-a72102f4530e/OBS-001/`
- **Source of truth:** worktree `.worktrees/obs-001-spec`, branch `spec/OBS-001-local-diagnostics`,
  commit `d60afe8` on base `68d2aea811b554a3a9dff4f9b02fe88394fd4c80`
- **Published at:** 2026-11-29
- **Force-push used:** **NO**
- **Merge performed:** **NO**

---

## 1. Final Verdict

**`OBS001_SPEC_READY_FOR_APPROVAL`**

Read `OBS001_INDEPENDENT_SPEC_REVIEW.md` §5 and `OBS001_CHECKPOINT.md` §5 for the exact scope of this
verdict and, importantly, what it does **not** mean.

---

## 2. Published Artifacts (14)

All `10` brief deliverables are present under the exact requested filenames, plus `4` supporting artifacts
that the project's own spec validator requires in the specification tree.

| File | Brief deliverable | What it is |
| :--- | :---: | :--- |
| `OBS001_CURRENT_OBSERVABILITY_AUDIT.md` | yes | Evidence-grounded audit: what is observable today vs. what needs future instrumentation, with `path:line` citations |
| `OBS001_THREAT_MODEL.md` | yes | T3 threat model: assets, STRIDE, LINDDUN, 6 abuse cases, 7 residual risks |
| `OBS001_REQUIREMENTS.md` | yes | `REQ-OBS-601..610`, `AC-601.1..AC-610.3` (35 acceptance criteria) |
| `OBS001_DESIGN.md` | yes | Interfaces, closed data model, projection rules, export contract, persistence decision `OBS001-D01` |
| `OBS001_UI_PROPOSAL.md` | yes | Screen anatomy, normative copy deck, accessibility, `L05-D2` scroll-away mitigation, 17 test tags |
| `OBS001_VALIDATION.md` | yes | Verification strategy, evidence tiers, fail-closed rules, declared limits |
| `OBS001_TASKS.md` | yes | Vertical slices `OBS001-T1..T7`, aggregate scope guard, explicit non-tasks |
| `OBS001_ALLOWED_PATHS.json` | yes | Machine-readable write allowlist, 28 forbidden paths, 10 escalation rules, 8 token groups |
| `OBS001_INDEPENDENT_SPEC_REVIEW.md` | yes | Independent review record: 8 P1 + 14 P2/P3 findings, all fixed and re-verified |
| `OBS001_CHECKPOINT.md` | yes | Anchors, deliverable hashes, hard-stop attestation, open decisions, next-stage entry conditions |
| `proposal.md` | support | Problem, goal, non-goals, `LOC-001` relationship, risk tier, deliverable index, hard stop |
| `risk-assessment.md` | support | Tier determination record, 22-row risk register, accepted risks, coverage check |
| `validation.md` | support | 35 independent test oracles + 38 baseline SHA-256 values |
| `traceability.json` | support | Machine-checkable `AC -> task / check / oracle` map, 35 entries, 1:1 |

**Why the four supporting artifacts exist.** `verification/checks/spec_validator.py` hard-requires
`requirements.md`, `design.md`, `tasks.md`, `validation.md`, and `traceability.json` inside
`specs/changes/<CHANGE_ID>/`. Rather than duplicate content under two names, the canonical specification
tree uses the required filenames and this publication uses the brief's requested filenames for the three
that differ (`OBS001_REQUIREMENTS.md`, `OBS001_DESIGN.md`, `OBS001_TASKS.md` are byte-identical copies of
`requirements.md`, `design.md`, `tasks.md` — verified with `cmp`). The `validation.md` /
`OBS001_VALIDATION.md` pair is *not* a rename: they are two different documents (oracle catalog vs.
verification strategy), which is why both are published.

---

## 3. Sanitization Attestation

Scanned all published artifacts for prohibited literals before publication.

| Check | Method | Result |
| :--- | :--- | :--- |
| IPv4 literals | regex over all `14` files | **0 matches** (positive control on an existing approved test file returned 4 matches, proving the scanner works) |
| MAC-48 literals | regex | **0 matches** |
| JWT-shaped tokens | regex | **0 matches** |
| SSID-shaped tokens | regex | **0 matches** |
| Capture / raster / image filenames | regex | **0 matches** |
| Device / router host identifiers | literal search | **0 matches** |
| Binary artifacts | file listing | **none published** — text and JSON only |

Sanitized placeholder forms are used throughout instead of real values (`<PHONE_LAN_IP>`,
`<OWNER_CONFIRMED_ROBOT_IP>`, `<ROUTER_GATEWAY_IP>`, `<EXTERNAL_CLOUD_IP>`). Characteristics reported from
evidence are described qualitatively (e.g. "RFC1918 address", "an address literal at the cited test
line") rather than reproduced.

---

## 4. Hard-Stop Attestation

| Prohibition | Honoured |
| :--- | :---: |
| No production implementation | **YES** |
| No APK rebuild | **YES** |
| No ADB | **YES** |
| No hardware connections | **YES** |
| No raw evidence publication | **YES** |
| No new permissions | **YES** |
| No merge | **YES** |
| No `L05-R4` interference | **YES** |
| No force-push | **YES** |
| No silent disk persistence introduced | **YES** (deferred behind explicit approval) |

---

## 5. What an Approver Must Decide

See `OBS001_CHECKPOINT.md` §6. In short:

1. **`D-01`** Confirm risk tier `T3` (`G0`).
2. **`D-02`** Approve or reject the `LOC-001` amendment for the two terminal byte/frame fields
   (`T4` dual approval). Default if undecided: drop them and implement a `12`-field summary.
3. **`D-03`** Approve or reject the shared label-table extraction. Default: enum-only rendering.
4. **`D-04`** Export channel: clipboard (default) vs share sheet.
5. **`D-05`** Whether to open a `T4` protected-policy transition for a dedicated check. Default: no.
6. **`D-06`** Whether cross-process persistence should ever be a separate `T4` change. Default: defer.

---

## 6. The Honest Limitation

OBS-001 makes the terminal diagnostic **available and exportable at the moment it happens**. It does not
make it **durable**. If the Android process is killed before a human exports, the evidence is still lost —
exactly as it was lost for the `12:43:55..12:44:27 UTC` sessions in `L05-D2`.

That limitation is `R-01` in the threat model and `RR-13` in the risk register. It cannot be closed without
disk persistence, and disk persistence is a `T4` privacy decision this specification deliberately refuses
to make silently. Any approval of OBS-001 should be given with that boundary explicit.

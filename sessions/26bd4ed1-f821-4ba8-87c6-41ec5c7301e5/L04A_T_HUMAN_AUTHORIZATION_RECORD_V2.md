# Stage L04A-T Human Authorization Record (V2 Reauthorization)

- **Execution Owner Session:** `26bd4ed1-f821-4ba8-87c6-41ec5c7301e5`
- **Previous Stopped Session:** `dfa49825-9245-48ba-8889-5667279178ad`
- **Decision Authority:** Human Product Owner & Lead Maintainer explicit Stage L04A-T V2 Reauthorization (`2026-11-28T12:35:40Z`)
- **Worktree / Branch:** `/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04a` (`feature/loc-001-l04a-t4-variant-separation`)

## 1. Proposal Succession & Preservation

- **Rejected Historical V1 Proposal (Preserved Untouched):**
  - Path: `/home/quan/.gemini/antigravity-cli/brain/26bd4ed1-f821-4ba8-87c6-41ec5c7301e5/L04A_TRANSITION_AUTHORIZATION_PROPOSAL.json`
  - Raw SHA-256: `e06e279df88ec07b9ebacb3e123476ddf71669c681fbdfe92627e3fc2712ee52`
  - Prior `BLOCKED` record preserved: `L04A_T_HUMAN_AUTHORIZATION_RECORD.md` (`sha256: d20971748ac5086aa6b60f997462d97d6e404e6421e2d04e268f0c4041a33373`), `L04A_T_EVIDENCE_MANIFEST.json` (`sha256: 1c829b319ca47b28995be7fe1633c2db99ec5a61df73fcb7ac75c3a04aa63698`)
- **Explicitly Approved V2 Authorization Proposal:**
  - Path: `/home/quan/.gemini/antigravity-cli/brain/26bd4ed1-f821-4ba8-87c6-41ec5c7301e5/L04A_TRANSITION_AUTHORIZATION_PROPOSAL_V2.json`
  - Approved Raw SHA-256: `d57d1335a35a1a9bd07ac93264ac8939a68e49f7888e272e2d4b226a76594963`

## 2. Exact Authorized Coordinates (`LOC-001` rev `1.3.0`, Risk Tier `T4`)

- `candidate_sha`: `0a732564935a7828712ce91db5c1f2315c090107`
- `candidate_tree_sha`: `7f31920ee61f43219b85da753febbe5b6ad2d8b1`
- `parent_sha`: `e591f466f9efe3f81452348ce945d565c3410e76`
- `target_base_sha` (`origin/main`): `6f67aff9e04faa88a01f83eaf5d960802e14665a` (tree `28a074248ac52487a51647f81ad2dfa103f12120`)
- `policy_file`: `policies/checks.json`
- `canonical_policy_sha256`: `84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24` (15 required checks)
- `retired_policies`:
  1. `e688b6fef22290281facf91d26f42ae53ff527ca7f6b599a750d24d66873985e` (historical 7-check policy)
  2. `fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4` (retiring 11-check baseline policy; preserved active in `vars.APPROVED_POLICY_SHA256` throughout transition)

## 3. Focused V2 Preflight Verification: `PASS`

Verified all 9 focused preflight criteria cleanly before Phase C activation:
1. Unchanged candidate, tree, base, clean worktree, untouched root checkout, zero concurrent processes.
2. Exact V2 SHA-256 (`d57d1335...`) and untouched V1 SHA-256 (`e06e279d...`).
3. V2 preserves all 5 V1 identity/check fields verbatim and adds solely `policy_file` and `retired_policies`.
4. `policy_file == "policies/checks.json"`.
5. `retired_policies` includes both `e688b6fe...` and `fd870ee6...`.
6. Exactly `15` unique required check IDs matching `policies/checks.json`.
7. Unchanged `transition.py` (`pull_request`) and `evidence.py` contracts pass on V2 with `is_transition = True` and `retired_policies` enforced.
8. GitHub variables unchanged prior to Phase C (`APPROVED_POLICY_SHA256=fd870ee6...`, `TRANSITION_AUTHORIZATION` unset).
9. Preserved three minor finding dispositions in `L04A_T_MINOR_FINDINGS_DISPOSITION.json` (`MIN-L04A-01`..`MIN-L04A-03`), re-accepted by PO + Lead Maintainer V2 authorization without reopening implementation.

## 4. Authorized Downstream Scope & Hard Stops

- **Authorized:** Phase C V2 variable activation + read-back, Phase D local 15-check candidate verification, Phase E branch push + dedicated draft PR, Phase F remote 15/15 CI verification + evidence audit, Phase G independent G5 review.
- **Strictly Prohibited:** G6 merge, modifying `vars.APPROVED_POLICY_SHA256`, clearing `vars.TRANSITION_AUTHORIZATION`, candidate edits/new commits, `L04B` code, live robot / private capture access.

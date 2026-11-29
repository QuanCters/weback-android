# Autonomous agent execution contract

Read the [approval register](approval-register.md) and [adoption ADR](adoption-adr.md) before scheduling. The detailed REP, OBS and UX contracts referenced by the index take precedence over their WB summaries.

This is the permanent runbook, not a one-off master prompt. Read it after approved adoption; current root governance takes precedence until approved amendments are applied.

## Bootstrap once
1. Read root `AGENTS.md`, existing constitution/tech stack, `docs/reference/RE_BASELINE.md`, adoption decision and this product pack. Run `python3 specs/product/tools/check_pack.py` (structural validation only). Verify current `origin/main` and baseline divergence, preserve user work. If newer main or active sessions differ, reconcile not reset.
2. Stop/restore R4 only if you own it; otherwise coordinate with its owner. Verify old hardware APK/worktree intact. No ADB/network operation from ordinary feature lanes.
3. Run WB-001 inventory against actual frozen local catalog and source. For new legitimate catalog features not covered, create a delta spec using template; resolve material scope/security changes with PO/Lead, no guessing. Preserve existing FCT, LOC, REP/OBS/UX work. Resume the existing `progress.json` and reconcile status with actual evidence. The seed is an immutable schema fixture. Single writer for ledger and integration.

## Scheduler (agent executes this loop; not a background daemon)
```
while independent scoped work remains:
    refresh checkpoint, ownership, dependency and evidence states
    select highest priority ready feature (P0 first, then P1/P2/P3; stable ID)
    if real protocol missing: implement only safe independent interface/UI/fixture work;
        mark real activation BLOCKED and continue another ready feature
    create isolated worktree from approved integration base
    read requirements, plan, validation; resolve exact allowed paths and test IDs
    if scope/authority boundary missing: record blocker, continue independent work
    implement smallest vertical slice; run targeted tests and compile impacted variant
    on failure: reproduce → RED regression → fix → GREEN → impacted tests
    after bounded failures: quarantine slice, record blocker, choose next independent feature
    update ledger with actual results and SHA; prepare reviewable commit
    integrate reviewed compatible candidates at batch boundary (human merge approval)
    checkpoint and continue; do not pause for ordinary progress confirmation
```

## Scheduling detail
Dependencies in index refer to compatible tested interfaces/implementation, not global hardware gates. If only a contract/interface is ready, dependent fixture work can proceed with explicit provisional adapter and blocked real activation. Real activation requires all relevant real dependencies and feature-specific contract evidence plus authorization. A missing dependency cannot be silently ignored; record which portions are ready. Do not create cyclic dependency or duplicate core abstractions. WB-035 candidate integration waits for all catalog features to be terminal for the implementation cycle (basic pass, justified blocked/unsupported, research complete); final assurance is a separate cycle, not a blanket PASS.

## Shared resource locks
Lead assigns feature/branch/paths to each agent and records actual session ID. Exclusive writers for shared app repository, ViewModel, MapScreen, core factories and catalog; serialize shared edits. Hardware owner exclusively controls phone, robot, network. Heavy Gradle/CI resource queue; no concurrent expensive builds on constrained host. Do not force push or alter old worktrees. Keep commits small and feature-scoped.

## Human gates (only real need)
Batch adoption PO/Lead; new verified command/transport/identity/permission/storage contracts or material scope changes; physical experiments/owner credentials; protected policy transition; merge/release. If blocked, continue independent authorized work. Do not self-grant. No robot movement, provisioning, WAN isolation or live account requests from this runbook without separate explicit permission. No automatic production release.

## Artifacts and resume

Use the [recovery protocol](recovery-protocol.md) for ownership, atomic checkpoints and interrupted operations. progress.json holds the single blocker register and defect list.
Update `progress.json` after every completed/blocked slice, `bugs/` regression ledger, protocol contracts and concise `checkpoint.md` (current candidate, owners, ready/blocked, next actions, evidence paths). Use one publishing owner for sanitized reports only in `fct-004c-candidate:sessions/<actual conversation ID>/` or an approved evidence repository. Never push private raw evidence. No merge of evidence branch. End only when no independent ready work remains, required human action or execution limit; return exact blockers and checkpoint so a new session can resume without duplicate work.

## Result vocabulary
Implementation: NOT_STARTED_IN_THIS_PACK → RECONCILING → READY → IMPLEMENTING → IMPLEMENTED → BASIC_TEST_PASS; BLOCKED/UNSUPPORTED/RESEARCH_COMPLETE as appropriate. Assurance: NOT_RUN/BASIC_PASS/HARDWARE_PENDING/HARDWARE_CONFIRMED/DEFERRED/INCONCLUSIVE/FAIL. Activation independent. Candidate may be usable with unavailable features, not full parity. Final outcome: `PRODUCT_CANDIDATE_READY_FOR_INTEGRATION`, `PRODUCT_PARTIAL_BLOCKED`, or `AWAITING_AUTHORIZED_ACTION`; final release only through existing human gates.

# WB-003 — Synthetic replay clock semantics

The WB IDs below index product outcomes. Implement the complete [REP-001 contract](../../../../docs/engineering/REP-001/REP001_DESIGN.md) with its acceptance criteria, allowlist, oracles and review dispositions. The [adoption decisions](../../approval-register.md) govern the scoped exceptions. All detailed obligations apply, including those spanning multiple WB outcomes.

Status: PROPOSED_BATCH_SPEC · Priority: P1 · Risk: T2 · Baseline: KNOWN_DEFECT · Activation: LOCAL_ONLY

Dependencies (interface/implementation): WB-001. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Entry and ownership
Read requirements, validation and the product constitution; inspect the current branch and existing task/session artifacts. Reuse existing implementations. In a new feature worktree, resolve exact existing file paths and write a scoped change list before editing. Shared repository/VM/UI and DI files require coordinated ownership. If adoption or an activation approval is missing, work only within the currently permitted scope.

## Implementation sequence
1. Reproduce R3-FIND-02 with RED fake-clock test.
2. Define replay state transition table; separate watchdog ownership in repository, preserve live branches.
3. Update ViewModel label precedence; test cancellation and resume race.

## Integration contract
- Dependencies: WB-001. Require tested compatible interfaces for the implementation lane; require actual verified capability for real activation. Missing real protocol does not prevent safe design/fixture work but blocks the real action.
- Evidence gate: `LOCAL_ONLY`. For any actual new transport, command, account operation, persistence or network configuration change, complete the relevant protocol/privacy decision and obtain the required explicit approval.
- Keep source-specific adapters separate; do not expand the accepted `local` APK's write capabilities. No physical or production network calls in automated tests.
- Run tests from [validation](validation.md); record actual commands and results. Add regression for each confirmed new defect. Update product ledger and return to scheduler when done or blocked.

## Change boundary
Feature-specific app/domain/protocol/UI/test paths only as resolved above. No edits to `policies/`, `verification/`, `.github/`, shared root instructions, previous evidence, locked APK, or unrelated task code without authority. No new dependencies by default.

## Outputs
Candidate commit/worktree, requirement-to-test mapping, actual targeted test logs, any bug/regression references, status and remaining evidence/authorization blockers.

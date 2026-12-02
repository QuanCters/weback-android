# WB-023 — Map management and local snapshots

Status: PROPOSED_BATCH_SPEC · Priority: P2 · Risk: T3 · Baseline: UNCONFIRMED · Activation: LOCAL_ONLY

Dependencies (interface/implementation): WB-002, WB-019. See [roadmap](../../roadmap.md) and [activation gates](../../protocol-evidence.md).

## Entry and ownership
Read requirements, validation and the product constitution; inspect the current branch and existing task/session artifacts. Reuse existing implementations. In a new feature worktree, resolve exact existing file paths and write a scoped change list before editing. Shared repository/VM/UI and DI files require coordinated ownership. If adoption or an activation approval is missing, work only within the currently permitted scope.

## Implementation sequence
1. Inventory model-specific map management; design memory-only list first.
2. Define opt-in privacy decision before implementing storage ([storage amendment](storage-amendment-proposed.md)): explicit user-consented AES-256-GCM app-private persistence (`WBMAP v1`), keeping SAF export/import unavailable (`SafLocalOnlyUnavailable`) unless external provider local-only guarantees can be established.
3. Separate optional device mutations and require WB-012 contract if supported.

## Integration contract
- Dependencies: WB-002, WB-019. Require tested compatible interfaces for the implementation lane; require actual verified capability for real activation. Missing real protocol does not prevent safe design/fixture work but blocks the real action.
- Evidence gate: `LOCAL_ONLY`. For any actual new transport, command, account operation, persistence or network configuration change, complete the relevant protocol/privacy decision and obtain the required explicit approval.
- Keep source-specific adapters separate; do not expand the accepted `local` APK's write capabilities. No physical or production network calls in automated tests.
- Run tests from [validation](validation.md); record actual commands and results. Add regression for each confirmed new defect. Update product ledger and return to scheduler when done or blocked.

## Change boundary
Feature-specific app/domain/protocol/UI/test paths only as resolved above. No edits to `policies/`, `verification/`, `.github/`, shared root instructions, previous evidence, locked APK, or unrelated task code without authority. No new dependencies by default.

## Outputs
Candidate commit/worktree, requirement-to-test mapping, actual targeted test logs, any bug/regression references, status and remaining evidence/authorization blockers.

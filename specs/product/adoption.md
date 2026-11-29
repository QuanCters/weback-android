# Adoption — One-time governance transition

**Owner-approved, pending landing.** Use the [consolidated approval register](approval-register.md) to sign the exact adoption revision. The acceptance record below describes required fields. The register holds the only decision record.

**Approved package, not yet effective.** Current baseline `AGENTS.md`, `specs/constitution.md` C-002/C-003/C-006/C-007/C-012/C-013 and `specs/roadmap.md` impose verification-first gates and human approvals. LOC-001 Task 8 requires Task 7 passed and separate written authorization. The new files do not override those rules just by existing.

## Single adoption decision (PO + Lead)
Approve the product constitution, mission, roadmap, tech stack and feature specifications in this pack as the batch scope for ordinary offline/simulator implementation. Record approval with date, exact package digest/commit, identities and limitations. This replaces repeated per-feature scope/design approval only within this bounded package once existing governance is formally amended; it does not approve unknown protocol contracts, actual hardware mutations, variant widening, merge/release or policy weakening.

Prepare one reviewed adoption change (not dozens of governance rounds):
1. Add `specs/product/` and link it from root `AGENTS.md` reading order and `specs/roadmap.md`. Replace the prime directive's strict sequential workflow with batch-approved feature-first execution and explicit exceptions below. Keep existing security, role, anti-tampering and merge rules. Preserve historical original docs and IDs; record supersession scope in an ADR.
2. Amend C-006/C-012 and roadmap sequencing only for development progression: targeted validation required per slice; full existing mandatory gates still required at their defined integration/merge/release boundary; deferred extended assurance has truthful status and does not prevent independent development. C-002/003 still require approved requirements/design/oracles before code, fulfilled by approved feature specs where sufficient. C-007/013 unchanged.
3. Amend LOC-001 Task 8 prerequisite and AC-510.3 progression only: allow offline research, simulator/feature preparation and separately authorized physical experiments without formal L05 wire closure; do not change AC-510.2 acceptance proof or claim Task 7 passed. Confirmed model-specific protocol/identity/safety requirements must be approved before real capability activation. Real WAN isolation remains separately authorized. Keep AC-510.1 unsupported controls gate until approved feature-specific replacement; no enable-by-default.
4. Record explicit deferred items in `deferred-assurance.md`, preserve traceability `NOT_RUN`/INCONCLUSIVE where appropriate. No automatic status promotion. If the existing harness requires its own policy transition for the new spec location, propose the minimal compliant change to Lead; do not weaken checks or bypass required policies.
5. Stop L05-R4, restore only temporary hotspot/ICS/capture state, return phone to original Wi-Fi with owner assistance, verify no owned sockets. Preserve old APK and worktree, R0/R1/D1/R2/R3/D2/R4 artifacts. No new capture experiment as part of adoption.

## Explicit exclusions
No changes to protected `policies/`, `verification/`, `.github/` unless individually authorized with their existing transition protocol. No force-push, branch protection bypass, production release, new network permissions, live robot commands, firmware installation, broad scanning or real account automation. If adoption cannot be approved, existing policy prevails and only permitted specification preparation can continue.

## Acceptance record

Record both owner decisions and the exact revision in the [approval register](approval-register.md).

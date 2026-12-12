# WeBack Android — pstack workflow

## Scope and entry point

Implement and repair only features already reverse engineered, documented and approved for this project. Use the frozen catalog and existing requirement IDs. Keep unknown or unsupported behavior explicit. New product features are outside the current mandate.

Use the project-local `poteto-mode` skill as the single execution orchestrator. Read [pstack workflow](docs/engineering/pstack-workflow.md) and [current handoff](docs/engineering/pstack-handoff.md) first. In Codex invoke `$poteto-mode` and `$verify-weback-android`; skills live in `.agents/skills/`.

The user authorized Scenario 7 migration on 2026-12-12, followed by Scenario 5 for existing work. This replaces Superpowers and the execution-routing portions of `specs/product/agent-runbook.md` and `specs/product/recovery-protocol.md`. Legacy `.codex/execution.py`, owner events, session IDs, holds and admission receipts are historical evidence, not enrollment or scheduling requirements for pstack. Preserve their original bytes and outcomes.

## Read the relevant contract

- [RE baseline](docs/reference/RE_BASELINE.md) and [technology boundaries](specs/tech-stack.md).
- `specs/product/feature-index.json`, `approval-register.md`, `progress.json` and `deferred-assurance.md` for product work.
- The approved specification, design and independent oracle under `specs/changes/`. Detailed REP/OBS/UX contracts take precedence over summaries.
- [Quality gates](policies/quality-gates.md), [verification integrity](policies/verification-integrity.md) and [risk tiers](policies/risk-tiers.md). Existing constitution and product requirements remain applicable; only orchestration is replaced.

For library, SDK, API or CLI usage, fetch current documentation with ctx7: resolve the library first, then query the relevant concept.

## Work and evidence

- Use an isolated named branch/worktree for each writer. Preserve unrelated work. Coordinate actual concurrent edits; historical session IDs do not grant exclusive rights to future work.
- Reproduce defects, define independent regression oracles, fix minimally, run impacted checks. Preserve existing assertions, fixtures, goldens and coverage. Record expected RED separately from unexpected failures and compilation errors.
- Keep policies, verification harness, CI and dependencies unchanged unless the user authorizes that scope. Migration waives no product check.
- Record exact commit/tree, commands, exit codes, reports, defects and next action. Required SKIP, ERROR, NOT_RUN, TIMEOUT, missing evidence or dirty candidate blocks its gate. Targeted proof has only its declared scope.
- Use an independent reviewer for correctness, security, architecture and verification integrity. Human approval remains required for main merge, release, policy exceptions and physical/live activation.
- Keep artifacts under `sessions/<actual-conversation-id>/` and a sanitized project handoff. Query pending operations before repeating them. Avoid force pushes, resets and blanket cleanup.

## Offline and clean-room boundaries

Use synthetic fixtures, offline variants and loopback mocks. Device/cloud access, ADB, physical robot control and live networking need separate explicit authorization. Preserve receive-only HOSLAM, variant isolation and truthful simulator labels. Never invent protocol bytes or capability support.

Keep credentials, device identifiers, raw captures and private session histories out of Git. Preserve TLS and Keystore protection. Do not add deprecated encrypted preferences, vendor binaries, decompiled code or proprietary assets.

## Codex adaptation

Read `.agents/pstack-models.md` before upstream model defaults. All roles inherit the session model and reasoning effort; omit overrides. This project file takes precedence over upstream global setup instructions. Use supported task-history tools. Current user instructions, tool permissions and human gates take precedence over bundled autonomy rules. Disclose same-model review and prior exposure; never claim vendor diversity that did not occur.

Use `$maintain-verification-skill` when existing documented flows change. Overnight/swarm execution stays disabled until verification has proved reliable through ordinary work.

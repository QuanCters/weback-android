# WeBack pstack workflow

## Mandate

On 2026-12-12 the owner authorized Scenario 7 migration and subsequent Scenario 5 work on already reverse-engineered, documented features. Approved requirements, designs, independent oracles, quality gates and live/device boundaries remain in force. This changes orchestration, not product scope.

AGENTS.md is the active entry point. Use one pstack orchestrator per task. Workers use separate branches/worktrees and evidence directories. Coordinate real shared edits and serialize heavy builds. A new session needs no custom active-owner/session-ID enrollment.

## Installation and models

The Codex-compatible mirror is [backnotprop/pstack](https://github.com/backnotprop/pstack/tree/94ebba6275c36a116d99b2057deb94ae8123bcd4), derived from [cursor/plugins/pstack](https://github.com/cursor/plugins/tree/main/pstack). Project skills are pinned to `94ebba6275c36a116d99b2057deb94ae8123bcd4`. `.agents/pstack-install.json` records upstream files and hashes; `.agents/PSTACK-LICENSE` carries the MIT license. The local verification skill is separate from upstream.

Open a new Codex turn/session for discovery, invoke `$poteto-mode`, use `$how` for exploration, `$interrogate` for review and `$verify-weback-android` for offline proof. Slash-menu spellings in the general guide depend on the client.

Upstream setup writes a global model file. This migration explicitly reads project-local `.agents/pstack-models.md` through AGENTS.md instead. Every role uses inherit-parent without changing global settings or reasoning budget. Same-model reviewers are not a cross-vendor panel. Bundled skills cannot expand tool permissions, authorize messages to others, merge or release.

## Scenario 5 on existing scope

1. Choose an existing feature/requirement in `specs/product/feature-index.json` and read its detailed contract, approval record and current source. Legacy observations alone do not prove model support or approve insecure legacy behavior.
2. Use Bug fix for a defect, Refactoring for behavior-preserving cleanup, or the existing approved contract/oracle for a catalog item not yet implemented. Invent no new product behavior.
3. Record base/head, affected paths and independent expected results before editing. Use an isolated writer worktree and the smallest justified change.
4. Run targeted offline checks and drive mapped user paths. Preserve native evidence and label simulator/Compose scope. Keep hardware, external networking and release evidence separate.
5. Have an independent reviewer inspect the full relevant diff and evidence. Record adverse findings. Unexpected regressions stop affected work. Commit coherent changes; merge and release remain human decisions.

## Verification and resources

Keep `verification/run.py` and `policies/checks.json` as mechanical verification sources. Read the policy on the actual candidate. The qualified source candidate c1872cabe retains the same 15 required checks as c7984d6e; an older checkout has a different registry. Static migration checks, harness selftests and targeted UI proof are not full G4, G5 or live acceptance.

Use one heavy build at a time: observe actual processes, acquire the shared Gradle slot for the run and retain its resource record. This is a resource constraint, not a session identity gate. For full qualification use the existing candidate runner with exact native statuses/timeouts. A1 allows ordinary required-check failure to finish the lane; exceptions/deadlines still require stop and cleanup evidence. Never reset historical accounting.

The previous 300-minute G4/G5 allocation remains NOT_ADMITTED. Migration validation is separate: integrity/static checks plus the existing Debug dashboard Compose/Robolectric class, maximum 15 minutes per invocation, synthetic dependencies and isolated networking. The first invocation exposed a helper Java-home lock failure before UI setup; one additional invocation validates the concrete environment repair. Preserve both outcomes. It starts no old allocation clock. No retry without a concrete diagnosis.

## Retired routing and retained history

- Disable four custom `.codex/hooks.json` callbacks: SessionStart, UserPromptSubmit, Interrupt and Stop invoking execution.py hook.
- Preserve old utility, owner events, transaction receipts, inhibition tokens, holds, journal and checkpoint bytes/modes. The old utility may still describe historical RUNNING state; that state is no longer pstack authority.
- Supersede the legacy product scheduler and `execution_checkpoint`/`active_owner` routing in product agent-runbook/recovery-protocol. Preserve approvals, dependencies, feature status, accepted requirements and evidence in the pack.
- Remove Superpowers routing from active instructions. No Superpowers install was found in inspected local skill roots. Other projects and global configuration remain untouched.

The successor is [pstack handoff](pstack-handoff.md) plus `pstack-checkpoint.json`. It records status; it is not an executable authorization gate. Private artifacts remain in sessions under the actual conversation ID.

## Migration limits

Migration has its own branch based on the frozen source candidate. It does not imply source qualification or merge. Retain active specs in place and mark obsolete execution clauses superseded, protecting signed pack hashes.

The verification skill covers the dashboard, simulator settings and sample-history flows. The initial canary is recorded in `pstack-migration-validation.json`; subsequent full candidate proof and the 35-feature scope matrix are recorded in `pstack-offline-candidate.json` and `pstack-offline-candidate.md`. Emulator/device proof and ordinary product PR readiness remain separate. Scenario 6 automation remains disabled.

## Current offline qualification

The user subsequently authorized continuous work on all feasible approved offline scope. This authorization is separate from the historical unstarted allocation. On exact source candidate c1872cabe, G4-001 remains FAIL due to missing fixture evidence-directory configuration; G4-002 passed all 15 checks after that environment binding was supplied. No product assertion, policy or native timeout changed. The existing supplemental Release suite passed 481/481. PR #45 CI also passed on this source SHA. Review and later documentation subjects are recorded explicitly in the handoff; none grants merge, release or live/device permission.

For a future full local candidate run, use a fresh evidence directory and supply the fixture's required output environment before invoking the unchanged candidate runner:

```bash
WE_BACK_DETERMINISTIC_EVIDENCE_DIR="$PWD/sessions/${CODEX_THREAD_ID:?}/ui-case-evidence" \
python3 -B verification/run.py --lane candidate --base-ref BASE_SHA \
  --run-id UNIQUE_RUN_ID --output-dir "$PWD/sessions/$CODEX_THREAD_ID/verification"
```

Resolve `BASE_SHA` and `UNIQUE_RUN_ID` for that run. Execute through an independently checked bounded supervisor with isolated loopback, a writable Java user home, offline caches and the shared build slot. Keep its command/environment receipt, native statuses, fresh XML/HTML, APK subjects, process/slot cleanup and final seal. This illustrative command alone does not provide those containment or cleanup guarantees.

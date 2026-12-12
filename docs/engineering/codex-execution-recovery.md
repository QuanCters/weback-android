> Historical runbook. Custom owner/session execution hooks were retired by the owner-authorized pstack migration on 2026-12-12. Do not activate these hooks or resume the legacy scheduler for pstack work. Read [pstack workflow](pstack-workflow.md) and [handoff](pstack-handoff.md). The original instructions below explain preserved historical evidence.

# Recover the WeBack roadmap coordinator

Run the owner controls in QuanCters’ local terminal, from the primary checkout. The first resume deliberately enrolls the existing roadmap. A legacy RUNNING checkpoint alone leaves automatic continuation inactive.

```bash
cd /home/quan/workspace/project/weback-android
python3 .codex/execution.py status
```

## Activate and resume

1. Use the coordinator ID printed by status. If its Codex UI is already open, use that UI. To reopen the coordinator identified during setup, run the following command in the primary checkout.

   ```bash
   codex resume 01a22abb-3560-7e62-8681-b56df366be64
   ```

2. Open `/hooks`. Review the project script and trust the four project command hooks. Each points to the absolute primary-checkout path `.codex/execution.py`. Review hook changes again after upgrades. Use `/goal` to inspect the existing Goal. The coordinator’s Goal reported `blocked` during setup. Resolve its recorded blocker before using the native resume control.
3. In a separate local terminal, record the owner decision.

   ```bash
   cd /home/quan/workspace/project/weback-android
   python3 .codex/execution.py resume
   python3 .codex/execution.py status
   ```

4. In the coordinator, use `/goal resume` if the existing Goal needs resuming and its blocker is resolved. For an ordinary roadmap turn, send the following exact message. The hook uses the text to bind its optional continuation to a roadmap turn. Other prompts remain available for ordinary interaction.

   ```text
   Continue the approved offline roadmap.
   ```

The native CLI also supports `/goal <objective>`, `/goal edit`, `/goal pause` and `/goal clear`. Local execution controls leave Goal lifecycle decisions to the operator. The app-server exposes `thread/goal/get`, `thread/goal/set` and `thread/goal/clear`. The guard uses the read method.

## Pause

```bash
cd /home/quan/workspace/project/weback-android
python3 .codex/execution.py pause
python3 .codex/execution.py status
```

Use Escape in Codex to interrupt an in-flight turn and `/goal pause` to pause an active native Goal. The local command records the durable stop. Already-running builds and workers retain their owners. Resume restores an underlying BLOCKED or COMPLETED checkpoint if one was present before the pause.

## Reconcile after a handoff or compaction

Read the integration worktree’s `specs/product/recovery-protocol.md` and `specs/product/agent-runbook.md`. The tracker’s `execution_checkpoint` points into `sessions/` in the primary checkout. Its sibling `.execution.lock` serializes cooperating writers. Continue to verify Git state, allocations, pending operations and reports through the existing recovery protocol before changing anything. Only the checkpoint’s active coordinator schedules roadmap work.

Owner controls publish a numbered, read-only event under `.codex/owner-events/`, append to the existing execution journal and atomically replace the checkpoint under its lock. Each event includes a hash of its contents, the previous event ID, UTC timestamp, local owner UID, coordinator, project path, checkpoint path, approved package and restrictions. The published event sequence and checkpoint reference must agree. Historical conversation text has no write path to this history. The legacy checkpoint updater reserves owner fields and pause transitions after enrollment.

The trust boundary is the local owner account and the sandbox-protected project `.codex` directory. Copy the event directory together with the checkpoint when backing up this checkout. Keep the owner history and session evidence private. If a transactional owner command is interrupted, scheduling holds while its pending fence exists or its event/checkpoint/journal/receipt is inconsistent. Inspect status and the exact immutable intent; fix the I/O problem and use the owner-only recovery command with the original transaction UUID and independently retained intent digest. Do not repeat a fresh pause/resume/handoff to repair an admitted partial transaction. Missing or damaged intent/history requires exceptional owner investigation and a trusted backup, never manual JSON editing or a new grant.

## What the hooks do

| Event | Input used | Result |
| --- | --- | --- |
| SessionStart | Project cwd, session ID, source matching startup, resume or compact | Reads the checkpoint, tracker and owner history. Sends task, feature recovery action, verified integration, current authorization and any uncertainty in `hookSpecificOutput.additionalContext`. Observer sessions see their ownership boundary. |
| UserPromptSubmit | Session ID, turn ID and prompt | Refreshes owner context when a client reattaches to an already-loaded thread. Binds the exact roadmap request to this turn. A different request in the coordinator suspends automatic nudges for the event. |
| Interrupt | Coordinator session and interrupted turn ID | Records a one-way inhibition for this event, including when the checkpoint lock is busy. A new explicit local resume can enable nudges again. |
| Stop | Session ID, turn ID, permission mode and `stop_hook_active` | On eligible work returns `{"decision":"block","reason":"…"}`. Otherwise allows the ordinary stop. |

The CLI’s generated event enum also includes PreModelRequest, PostModelRequest, PreToolUse, PermissionRequest, PostToolUse, PreCompact, PostCompact, SessionEnd, SubagentStart and SubagentStop. The compact SessionStart matcher supplies context to the immediate continuation. Registering an extra compaction writer would duplicate that work. [Codex hooks reference](https://developers.openai.com/codex/hooks)

A Stop nudge asks only for a named read-only evidence or ownership check. The guard can inspect a landed candidate’s existing review and reports while later activation is gated. It can also select an independent READY or RECONCILING feature with an empty blocker list. The scheduler owns implementation and human gates. A missing candidate, dirty integration worktree, changed scope or head, unsafe ownership, active approval, interrupted turn or inactive Goal suppresses the nudge. Duplicate worker launches are outside the hook’s command set.

Stop checks the existing daemon through its local Unix socket using the installed Python `websockets` package (tested with 15.0.1). It reads the thread status, current turn and Goal. A timeout, unavailable daemon, missing library, oversized turn or unfamiliar response allows the normal stop. The guard records a recovery fingerprint before requesting continuation. It permits one request per distinct piece of evidence and at most three per owner event. An exact repeated prompt cannot lift an interruption or change of scope. Review status and the underlying work before issuing a fresh owner resume.

## Verification

```bash
cd /home/quan/workspace/project/weback-android
python3 -B -m unittest -v scripts.continuity.test_guard
```

The suite uses disposable execution checkpoints and fixture owner events. Its native test starts the installed CLI app-server with a private Codex home and loopback Responses API fixture, checks hook discovery and exact-command trust, completes an ordinary turn, compacts and verifies fresh owner context in the next request. It also reattaches to a loaded thread and reopens the saved thread after a fixture daemon restart. Socket tests require permission to bind local fixture sockets.

During setup, CLI 0.166.0 reported hooks and goals enabled. The shared daemon identified itself as 0.172.0 and listed all four installed project hooks pending trust, with zero configuration errors or warnings. The motivating reports describe two distinct upstream recovery failures. [Superseded pause replay](https://github.com/openai/codex/issues/60094) and [Goal context loss](https://github.com/openai/codex/issues/32922).


## Reviewed coordinator transfer (COORD-HO-001)

The owner-approved revision3 package is committed under `specs/changes/COORD-HO-001/`. Its original manifest digest is `e538eec5267ed37fed329166f404d56ab75267d51709a1b40850621e9836d70f`; the subsequent exact owner decision and adoption record preserve its pre-approval wording without changing the approved bytes. This specification approval is not executable qualification or installation. Activate only the independently reviewed and fully qualified implementation identified by the current owner activation package. Installation must update the supported utility and legacy checkpoint shim together, retaining backups and verifying both digests before any writer resumes. Review executable hook trust after an upgrade.

The handoff utility preserves one authoritative owner-event chain, execution checkpoint and append-only journal. It does not introduce a second scheduler or grant merge/release authority. The fixed checkpoint archive directory remains unchanged; only its active coordinator and exact allowed ownership metadata change. BLOCKED, COMPLETED and USER_PAUSED conditions, scope, task/evidence fields, approvals and deferred obligations survive transfer. An unconditional successor hold prevents transfer from counting as a resume. The native Goal is read-only to this utility.

| Interface | Purpose and authority |
| --- | --- |
| `status` | Read current owner/event/checkpoint and any pending/inconsistent transaction; no repair or grant. |
| `handoff-prepare` | Read-only exact-state request preparation with from/to sessions, unique request UUID and new output file. Validates a native read-only root-thread/cwd observation. A supplied UUID is never authentication. |
| `handoff` | Genuine local owner-terminal confirmation of the exact canonical request digest, stopped-old-writers assertion and nonempty UTF-8 quiescence evidence. Revalidates all bound state and installed-source identities. |
| `recover` | Genuine local owner-terminal completion of only the exact admitted transaction or unchanged unpublished preparation, with its UUID and independently retained intent digest. Never regenerate an event, overwrite newer progress or reuse a consumed request as a grant. |
| `pause` / `resume` | Existing explicit owner controls now use the same transaction protocol. A resume acknowledges only its fixed earlier inhibition-token snapshot. |
| legacy `checkpoint.py` | Delegates ordinary evidence updates to the authoritative utility. Current coordinator only; ownership/scope fields are reserved. No unfenced fallback. |

Handoff and handoff recovery acquire the existing checkpoint-directory `.execution.lock` first, then its existing `.gradle-slot`, exclusively and nonblocking. They retain both through final validation. Missing/unsafe/held locks refuse; never create replacement live locks, unlink active locks or terminate unrelated processes. Other cooperating authority writes use the execution lock and reject pending state. Read-only local process absence cannot prove external AGY shutdown. The owner must attest cessation of the old external coordinator and every old/preloaded/archival writer. Historical direct checkpoint/tracker scripts are unsupported and remain preserved as evidence; do not invoke them after activation. If a tracker-update interface is needed later, specify and approve its scoped delegation separately.

### Persistence, recovery and replay

Every admitted mutation records exact immutable intent bytes before a durable pending fence, then publishes its exact event if needed, appends the exact full-checkpoint JSONL record, publishes checkpoint/continuation postimages and an immutable completion witness, and clears the fence only after validation. Each file and directory has explicit durability barriers. This is fenced multi-file persistence, not a multi-file atomic operation.

An intent-only preparation with no fence or authority writes is inert PREPARED_UNPUBLISHED. Coherent old authority remains effective; later progress or interruption makes the preparation stale. Only exact owner recovery can adopt its unchanged postimages. Ordinary reapplication refuses consumed/prepared IDs. A crash during an append is recoverable only when the entire historical prefix matches its frozen length/hash and the observed suffix is an exact byte prefix of the single frozen intended record. Append only the missing bytes; never truncate, reserialize or guess a corrupt tail. Non-prefix or ambiguous state remains blocked for owner investigation.

A failed fsync is non-success even when bytes are visible. Recovery repeats required file/directory barriers before progressing. If fence unlink was visible but its directory fsync or response failed, the outcome is UNCERTAIN: the fence may be absent or reappear after a crash. Reconcile the exact completion evidence without issuing another grant. Replaying a completed transaction after later legitimate progress is a historical no-op; it cannot restore its older checkpoint or acknowledgement set.

### Interrupts across owner transitions

Interrupt and non-roadmap inputs add denial evidence without waiting on the execution lock. A unique immutable final token in `.codex/execution-inhibitions/` records the validated original context. Final publication is its stop linearization point; successful file/directory fsync establishes durability, while a visible token after a failed barrier remains conservative denial. The utility does not claim to cancel an already-admitted native/OS action.

An unacknowledged token blocks subsequent cooperating continuation across event turnover. Only a genuine explicit owner resume may acknowledge a fixed admission snapshot, with exact token IDs/raw digests. Later or missed tokens remain unacknowledged. Its current event hashes the owner transaction UUID; the immutable intent/completion binds the exact permitted acknowledgement set. Editing a mutable receipt into a self-consistent but unauthorized set is corruption. Hooks, pause, handoff and evidence updates cannot enlarge that set. Old markers and tokens are never deleted by transfer/recovery. A delayed callback writes only its frozen original marker targets, preventing a late marker from resurrecting an acknowledged stop on a successor.

### Qualification evidence and activation boundary

Require independently constructed executable oracles, observed semantic RED before implementation, GREEN, all required negative/mutation tests, persistence fault and subprocess-kill/reopen cases, real lock/concurrency probes, retained predecessor assertions and independent actual-source review. Inspect all classifications: SKIP, ERROR, NOT_RUN and TIMEOUT are not PASS. File integrity and equal trees do not prove behavior across a transaction or merge topology.

The exact current activation package supplies the owner-only copy-paste block after qualification, including installed source/preimage hashes, target/session evidence, quiescence statement, lock checks, backup paths and verified CLI syntax. Do not improvise a handoff using archived one-off scripts, unset agent markers or synthesize an owner PTY against live state. Test PTYs, fake daemon replies, copied utilities and synthetic identities are allowed only in explicitly isolated fixtures.

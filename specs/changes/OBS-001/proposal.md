# OBS-001 — Privacy-Safe Local Diagnostic Inspector

- **Change ID:** `OBS-001`
- **Revision:** `1.0.0 (Specification Handoff)`
- **Document ID:** `SPEC-PROP-REQ-OBS001`
- **Risk Tier:** `Proposed T3 (High)` — see §4 and [risk-assessment.md](risk-assessment.md)
- **Base Commit:** `68d2aea811b554a3a9dff4f9b02fe88394fd4c80` (`feat(local): implement LOC-001 Stage L04B live LAN read-only HOSLAM streaming (#23)`)
- **Spec Worktree / Branch:** `.worktrees/obs-001-spec` / `spec/OBS-001-local-diagnostics`
- **Status:** `SPEC_READY_FOR_APPROVAL` (pending independent review; see [OBS001_INDEPENDENT_SPEC_REVIEW.md](OBS001_INDEPENDENT_SPEC_REVIEW.md))
- **Evidence Source Session:** `fef3e52c-d588-4c00-ae3d-6cbb5e088d03` (`L05-D2`)

---

## 1. Problem Statement

During `L05-D2`, three owner-initiated live LAN sessions (`12:43:55..12:44:27 UTC`) against the
operator-owned Rapido R8S on `:9999` ended without a recoverable terminal cause:

1. The Android process (`PID 17152`) was `SIGKILL`ed via launcher Recents `remove task` at
   `12:53:15 UTC`, **30 s before** the first read-only ADB inspection.
2. `LocalDiagnosticLogger` is **intentionally memory-only** (bounded `200` entries x `512` chars
   `ArrayDeque<String>`), so no terminal enum survived process death.
3. Router conntrack PCAP truncated every `:9999` flow at `<= 10` packets (`9,996 B`), omitting
   frame tails and `FIN`/`RST` teardowns, so the wire could not disambiguate the reason either.

Result: `REMOTE_EOF`, `STREAM_IO_ERROR`, `CODEC_ERROR`, and `IN_FRAME_TIMEOUT` remain
indistinguishable retrospectively. `L05_D2_ROOT_CAUSE_REPORT.md` §7.3 records this ambiguity
honestly as `UNRECOVERABLE_RETROSPECTIVELY`.

The observational deficit is **not** a missing data source — the repository already computes every
relevant classification. The deficit is that the classifications are **only reachable through a
live, foreground, human-present UI glance** and are destroyed by ordinary process lifecycle events.
Operators and verification agents have no way to capture a bounded, privacy-safe record of what the
session actually reported.

`L05-D2_REMEDIATION_PROPOSAL.md` §3 explicitly deferred this as a *separate, formally approved
post-L05 spec change* limited to non-sensitive sanitized terminal enums. **OBS-001 is that change.**

---

## 2. Goal

Provide a **bounded, read-only, memory-first, user-initiated** Diagnostic Inspector that makes
existing and cheaply-derivable session diagnostics visible and exportable **without** creating any
new privacy surface, any new network capability, any new permission, or any automatic telemetry.

### 2.1 Observable Outcomes

| Outcome | Measurement |
| :--- | :--- |
| Terminal reason is durable enough to survive the inspection sequence `L05-D2` failed | Terminal classification remains visible in in-memory UI state after `DISCONNECTED`/`ERROR` **and** is included in an explicit user export |
| No recoverable-in-principle datum is lost to a single process kill | Optional, **separately approved** persistence decision documented (default: off) — see [`design.md` §7](design.md#7-persistence-policy-decision-locked-default-off) |
| Privacy posture is unchanged | Byte-identical allowlist enforcement: zero `String`/`Throwable`/`ByteArray` on the diagnostic model; existing `LocalPrivacyRedactionTest` assertions unmodified and still passing |
| Live TCP behaviour is unchanged | `ReceiveOnlyTcpSource` write-path-free structural guarantee preserved; zero new `OutputStream`, zero new sockets, zero new permissions |
| Verification agents can adjudicate an intermittent failure | Export contains typed enums, counters, and session-relative timings sufficient to discriminate the `8` candidate terminal causes enumerated in `L05_D2_TERMINAL_STATE_EVIDENCE.json` |

### 2.2 Explicit Non-Goals

1. **Not** a logcat reader, logcat re-plumbing, or `Log.*` bridge. No `android.util.Log` dependency.
2. **Not** a packet capture, PCAP writer, TUN/VPN, or `trafficStats`-based byte meter.
3. **Not** a raw frame viewer, raster viewer change, map viewer change, or map persistence feature.
4. **Not** a remote/cloud/telemetry pipeline. Zero network initiation of any kind.
5. **Not** an automatic crash-reporter or `WorkManager`/`JobScheduler` background exporter.
6. **Not** a fix for the intermittent `L05-D2` disconnects. `L05_D2_ISSUE_NOT_REPRODUCED` stands.
7. **Not** a replacement or modification of shared cloud `DiagnosticLogger`/`SecretRedactor`.
8. **Not** a change to any live TCP timeout, retry, reconnect, or framing semantic.
9. **Not** a merge, release, or APK rebuild. See §6 Hard Stop.

---

## 3. Relationship to Existing Requirements

OBS-001 is **additive and non-relaxing**. It clarifies, and does not amend, `LOC-001`:

| Existing ID | Constraint | OBS-001 Relationship |
| :--- | :--- | :--- |
| `AC-508.2` | `LocalDiagnosticEvent`/`Logger` `<= 200` entries, `<= 512` chars, fixed `Long` counters, zero IP/SSID/Throwable/payload fields | **Preserved verbatim.** Inspector reads an unchanged event model; caps are re-verified, not redefined |
| `AC-508.2` | "zero household map persistence, BIN/PCAPs, or real LAN IPs enter Git or CI artifacts" | **Preserved verbatim.** Default Inspector is memory-only; persistence is a separate, gated decision |
| `AC-507.1` | Zero socket `OutputStream`, zero writes, zero probes, zero heartbeats, zero discovery | **Preserved verbatim.** Inspector adds no socket interaction at all |
| `AC-507.2` | Operator-confirmed canonical RFC1918 literal `:9999`, per-session confirmation, zero automatic reconnect | **Preserved verbatim.** Inspector never reconnects, retries, or auto-starts a session |
| `AC-501.3` | Zero automatic fallback to simulator/cloud on EOF, codec, or viewer error | **Preserved verbatim.** Inspector never changes source selection |
| `AC-505.2` | Truthful source/state/age/counter labeling; `aux`/`traj` as opaque counts only | **Extended read-only.** Inspector adds no new semantic claim to `aux`/`traj` |
| `AC-510.1` | Unverified capabilities visibly `UNSUPPORTED` | **Respected.** Inspector ships with an explicit "not a protocol analyzer / not a capture" disclosure |
| `AC-510.2` | HIL claims require human authorization and real captures | **Respected.** OBS-001 makes zero HIL claim; all OBS-001 verification is JVM/simulator-only |

Per [Constitution C-008](../../constitution.md) and [policies/verification-integrity.md](../../../policies/verification-integrity.md),
**no existing test, assertion, fixture, or policy is deleted, disabled, weakened, or reinterpreted**
by OBS-001. The Inspector is a read-only consumer of state that already exists.

---

## 4. Proposed Risk Tier

**Proposed: `T3 (High)`** per [policies/risk-tiers.md](../../../policies/risk-tiers.md).

Rationale (anti-downgrade rule applied — `T2` explicitly rejected):

- The surface is **diagnostic observability of a live network protocol path**; the policy's `T3`
  definition names *network protocol* and *binary map decoder* work explicitly.
- The feature's entire reason to exist is **privacy-bounded evidence production**. A defect here
  publishes household data, LAN topology, or credentials. That is a `T3`-or-worse blast radius even
  though the diff is small.
- It is **not** proposed as `T4`: it introduces zero permissions, zero credentials, zero Keystore,
  zero `policies/` or `verification/` modification, and zero hardware scope. Any implementation that
  needs a protected-path change, a new permission, or disk persistence **must** escalate to `T4`
  with dual approval (see [`OBS001_ALLOWED_PATHS.json`](OBS001_ALLOWED_PATHS.json) `escalation_rules`).

Risk tier is a **Product Owner** decision at `G0`; this document records the proposal only.

---

## 5. Deliverable Index

| Deliverable | Purpose |
| :--- | :--- |
| [OBS001_CURRENT_OBSERVABILITY_AUDIT.md](OBS001_CURRENT_OBSERVABILITY_AUDIT.md) | Evidence-grounded audit of what is observable today vs. what requires new instrumentation |
| [OBS001_THREAT_MODEL.md](OBS001_THREAT_MODEL.md) | `T3` threat model: assets, adversaries, abuse cases, controls, residual risk |
| [requirements.md](requirements.md) | `REQ-OBS-601..610` + `AC-601.x..610.x` (observable, independently verifiable) |
| [design.md](design.md) | Interface boundaries, data model, read-only projection, FSM, export contract, persistence decision |
| [OBS001_UI_PROPOSAL.md](OBS001_UI_PROPOSAL.md) | Inspector screen composition, states, a11y, disclosure copy, test tags |
| [validation.md](validation.md) | `TEST-OBS-6xx` independent test oracles per acceptance criterion |
| [tasks.md](tasks.md) | Vertical slices `OBS001-T1..T6` with explicit non-scope |
| [traceability.json](traceability.json) | Machine-checkable `AC -> task/check/oracle` map (required by `spec_validator.py`) |
| [OBS001_ALLOWED_PATHS.json](OBS001_ALLOWED_PATHS.json) | Machine-readable write allowlist, forbidden paths, escalation rules |
| [OBS001_VALIDATION.md](OBS001_VALIDATION.md) | Verification strategy, fail-closed rules, evidence tiers, commands |
| [OBS001_INDEPENDENT_SPEC_REVIEW.md](OBS001_INDEPENDENT_SPEC_REVIEW.md) | Independent review record, findings, dispositions |
| [OBS001_CHECKPOINT.md](OBS001_CHECKPOINT.md) | Session checkpoint, anchor hashes, hard-stop attestation |
| [risk-assessment.md](risk-assessment.md) | Risk register and mitigations |
| [proposal.md](proposal.md) | This document |

---

## 6. Hard Stop (Binding on This Change)

This specification stage performs **none** of the following, and no implementation stage may perform
any of them without a new authorization:

1. No production implementation, no test implementation, no Gradle/manifest change.
2. No APK rebuild, no `assemble*`, no signing.
3. No `adb`, no device or robot connection, no hardware interaction.
4. No raw evidence publication (no PCAP, no raster, no logcat, no real LAN IP, no SSID/MAC).
5. No new Android permission, no `INTERNET` change, no manifest edit.
6. No modification to `policies/`, `verification/`, `.github/`, or any protected asset.
7. No merge to `main` or any long-lived branch; no force-push.
8. No interference with `L05-R4` (evidence session `27ece653-cbb4-4c9b-be96-ca17aac4847a`):
   OBS-001 touches no `L05` artifact, no `sessions/` directory other than its own, and no
   router/gateway capture workflow.
9. No disk persistence of diagnostics (§ [`design.md` §7](design.md#7-persistence-policy-decision-locked-default-off)).

---

## 7. Acceptance of This Specification

This specification is ready for approval when all of the following hold:

1. `python3 verification/checks/spec_validator.py --repo-root .` reports zero traceability errors and zero
   cross-spec ID collisions with `LOC-001`..`FCT-004C`, and zero link errors **other than** the two
   deliverables written last (`OBS001_INDEPENDENT_SPEC_REVIEW.md`, `OBS001_CHECKPOINT.md`). Those two
   self-references are the only permitted residual, because a review record cannot cite itself before it
   exists; the command must exit `0` once both are committed.
2. Every `AC-6xx.*` has exactly one `traceability.json` entry with a declared task, a policy check
   id, and a `TEST-OBS-*` oracle declared in [validation.md](validation.md).
3. Every observed metric in the Inspector is classified as `AVAILABLE_NOW`,
   `DERIVABLE_WITHOUT_NEW_INSTRUMENTATION`, or `REQUIRES_FUTURE_INSTRUMENTATION` in
   [OBS001_CURRENT_OBSERVABILITY_AUDIT.md](OBS001_CURRENT_OBSERVABILITY_AUDIT.md) — with zero
   metric asserted as available without a file-and-line citation.
4. The independent review in [OBS001_INDEPENDENT_SPEC_REVIEW.md](OBS001_INDEPENDENT_SPEC_REVIEW.md)
   reports zero unresolved `P0`/`P1` findings.
5. The privacy contract in [requirements.md](requirements.md) `REQ-OBS-603` is at least as strict as
   `AC-508.2`, and its oracle proves exclusion rather than asserting it.

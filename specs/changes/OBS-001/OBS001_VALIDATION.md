# OBS-001 — Verification Strategy and Evidence Plan

The [batch approval register](../../product/approval-register.md) proposes the reviewed §3.2 fallback. On acceptance, apply the 12-field scope, enum-only labels and clipboard delivery. The 14-field table and EOF oracle below describe the conditional T4 alternative.

- **Document ID:** `SPEC-VERIFY-OBS001`
- **Companion:** [validation.md](validation.md) holds the per-criterion oracle catalog. This document
  holds the **strategy**: what evidence tier each claim lives in, how the harness is invoked, what
  fail-closed means here, and what this specification explicitly cannot prove.
- **Risk Tier:** `Proposed T3 (High)`
- **Status:** `SPECIFIED` — zero verification executed in this stage.

---

## 1. Evidence Tiers (Honest Separation)

The project requires that specification, automated implementation, private-capture, and physical HIL
evidence be separated honestly (`AC-509.2`). OBS-001 lives almost entirely in the first two tiers.

| Tier | Definition | OBS-001 claims in this tier | Run in this stage? |
| :--- | :--- | :--- | :---: |
| **E1 — Specification** | Statement in an approved or proposed spec, with `path:line` citations | All of `OBS001_CURRENT_OBSERVABILITY_AUDIT.md`, all `REQ-OBS-*`/`AC-6xx.*`, all designs in `design.md` | **Yes** — documents authored and spec-hygiene verified |
| **E2 — Automated implementation** | JVM unit test or static source scan executed by the harness on a clean tree | `TEST-OBS-601`..`634` (designed, not implemented) | **No** — no tests exist yet, and this stage must not author production/test code |
| **E3 — Private capture** | Owner-supplied raw evidence (PCAP, BIN, logcat) | **None. Zero OBS-001 claim depends on E3.** | **No** — and none is requested |
| **E4 — Physical HIL** | Live device/robot acceptance | **None. OBS-001 makes no HIL claim.** | **No** — hard stop |

**Consequence:** nothing in OBS-001 is asserted from runtime behaviour of the base commit. Every
`AVAILABLE_NOW` verdict is a static code reading. This is a deliberate constraint, not a gap — the stage
prohibits builds and ADB.

---

## 2. What This Specification Actually Establishes

Being precise about the claim boundary prevents both over-claiming in review and under-claiming to the
Product Owner.

| Established | How |
| :--- | :--- |
| Which diagnostics already exist, and exactly where | `path:line` citations in the audit, all re-verified against the base tree |
| Which diagnostics do **not** exist and cannot be shown without new instrumentation | Audit §3.7, §6; `REQ-OBS-602` `AC-602.1` |
| That the proposed model cannot carry prohibited data | Closed field allowlist (`design.md` §3.1) + reflection/scan oracles |
| That live TCP, codec, and replay are untouched | Byte-identity oracles with recorded SHA-256 baselines (`validation.md` §3) |
| That the design answers the `L05-D2` failure mode | Audit §7 eight-way discrimination table; `OBS001_UI_PROPOSAL.md` §5 |
| That persistence is a deferred, explicitly-gated decision | `design.md` §7 `OBS001-D01` |

| **Not** established | Why |
| :--- | :--- |
| That the Inspector would have saved the `12:43:55..12:44:27 UTC` sessions | Requires a human present at the terminal moment; `R-01`/`RR-13` |
| That any metric is wire-accurate | No live byte counter exists (`REQ-OBS-602`) |
| That token scans are exhaustive | They are tripwires (`validation.md` §7.1, `RR-19`) |
| That the intermittent `L05-D2` disconnects are fixed | `L05_D2_ISSUE_NOT_REPRODUCED`; out of scope |
| That the export is safe against a determined local attacker with root | Out of threat model scope; the export is a user artifact |

---

## 3. Harness Invocation Plan (implementation stage only)

```text
Step 1  python3 verification/checks/spec_validator.py --repo-root .
        Expect: exit 0, 0 link errors, 0 untraced ACs, 0 cross-spec ID collisions.
        Gate:   AC-608.2 (TEST-OBS-626 path audit runs as part of the unit suites).

Step 2  ./gradlew testDebugUnitTest --no-daemon
        Expect: all OBS-001 common-source-set oracles execute here.

Step 3  ./gradlew testLocalUnitTest --no-daemon
        Expect: common oracles plus testLocal-only oracles.

Step 4  ./gradlew testPilotUnitTest --no-daemon
        Expect: common oracles; proves the Inspector has no local-variant coupling.

Step 5  python3 verification/run.py --lane candidate
        Expect: 15/15 checks PASS (current policies/checks.json), evidence report generated.
```

**Why three unit-test tasks:** OBS-001's production code is entirely in `src/main`, and its tests are
entirely in `app/src/test/java`. Placing tests in the common set makes the same oracle run under all three
variants, which is the cheapest available proof that the Inspector has zero variant coupling — including
under the `local` variant that carries `INTERNET`, where an accidental egress path would matter most.

**Not in the plan:** `assembleLocal`/APK/ADB/hardware. Those belong to a different change.

---

## 4. Fail-Closed Semantics For This Change

Per [Constitution C-012](../../constitution.md) and [policies/quality-gates.md](../../../policies/quality-gates.md) §2:

| Outcome | Gate effect |
| :--- | :--- |
| Any `TEST-OBS-6xx` `FAIL` | `G4` blocked |
| Any `TEST-OBS-6xx` `SKIP` / `NOT_RUN` / `ERROR` / `TIMEOUT` | `G4` blocked, classification retained (not relabelled) |
| Dirty working tree at verification | `G4` blocked |
| An OBS-001 oracle removed, renamed, or `@Ignore`d | **Hard `FAIL`**, non-waivable (`C-008`) |
| An existing test file's SHA-256 differs from `validation.md` §3 | **Hard `FAIL`**, non-waivable |
| A changed file outside `allowed_write_paths` | **Hard `FAIL`** (`AC-608.2`) |
| Any `forbidden_paths` entry touched | **Hard `FAIL`**; requires spec amendment, not a waiver |
| Implementation needs a new dependency, permission, or persistence | Work **stops**; escalate to `T4` per `OBS001_ALLOWED_PATHS.json` `escalation_rules` |

**No waiver path is proposed.** Per `policies/quality-gates.md` §4, a waiver cannot convert `FAIL` to
`PASS`, and the three OBS-001 properties most at risk (`RR-01`, `RR-02`, `RR-06`) fall under the
non-waivable secret-exposure / verification-tampering category.

---

## 5. Independent Review Requirements (`G5`)

| Review perspective | Focus for OBS-001 | Required evidence |
| :--- | :--- | :--- |
| **Correctness** | Does each `AVAILABLE_NOW` verdict match the base tree? Does the 8-way discrimination table actually discriminate? | `path:line` cross-check; `TEST-OBS-605` table |
| **Privacy / security** | Can any path carry `A1`..`A7`? Is `REQ-OBS-603` at least as strict as `AC-508.2`? | `TEST-OBS-607`..`611`; threat model AC-1..AC-6 |
| **Architecture** | Does the Inspector avoid becoming a second truth surface or a second store? | `design.md` §1/§4.2, `TEST-OBS-601`/`603` |
| **Verification integrity** | Are oracles independent (`C-004`)? Are bounds literal? Are existing tests unmodified? | `validation.md` §1/§3/§6 |
| **Scope / governance** | Any `forbidden_paths` touch, any silent persistence, any policy edit? | `OBS001_ALLOWED_PATHS.json`, `TEST-OBS-620`/`626` |

A reviewer signature for each perspective is required at `G5`; a single reviewer covering all five must
state so explicitly, because the constitution requires *multi-perspective* review.

---

## 6. What Would Change the Verdict

The specification verdict should be revisited if any of the following is decided differently:

1. **Persistence is approved at `G0`/`G1`.** Then `design.md` §7 becomes an active design surface, the tier
   becomes `T4`, and `REQ-OBS-606` needs amending with encryption and purge clauses. This document would
   return `OBS001_SPEC_CHANGES_REQUIRED`.
2. **The Lead Maintainer forbids the two additive `LocalMapRepositoryState` fields.** Then
   `terminalBytesConsumed`/`terminalFramesDelivered` are removed, `AC-601.1`'s `14`-field set becomes `12`,
   `AC-602.2` is dropped, `TEST-OBS-605` is rescoped, and `traceability.json` is updated. Verdict stays
   `READY` with a documented reduction of scope.
3. **The label-table extraction (`design.md` §4.2) is rejected.** Then the Inspector renders enum names
   only; `RR-09` becomes accepted rather than mitigated; `AC-605.3` still holds. Verdict stays `READY`.
4. **A dedicated policy check is requested.** That is a `T4` protected-policy transition; it must be a
   separate change, and OBS-001 must not be blocked on it.
5. **Any `forbidden_paths` edit becomes necessary.** Verdict becomes `BLOCKED` for OBS-001 and the work
   moves to a new change with an `LOC-001` amendment.

---

## 7. Declared Verification Limits

Stated once, prominently, so no reader infers more assurance than exists:

1. **No oracle proves the feature is used at the terminal moment.** That is behavioural, not testable.
2. **Token scans cannot prove absence of a capability**, only absence of known spellings.
3. **Reflection oracles constrain declared types**, not runtime object graphs.
4. **Byte-identity proves the listed files are unchanged**, not that no other file affects behaviour.
   The behavioural suites (`TEST-OBS-614`) are the complement.
5. **The `L05-D2` scenario is not reproducible here** (no device, no robot, no PCAP re-publication).
6. **No numeric coverage percentage is claimed**, because OBS-001 authors no production code in this
   stage and a percentage over zero lines would be meaningless.

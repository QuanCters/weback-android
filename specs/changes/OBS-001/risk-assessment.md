# OBS-001 — Risk Assessment

- **Document ID:** `SPEC-RISK-OBS001`
- **Risk Tier:** `Proposed T3 (High)` per [policies/risk-tiers.md](../../../policies/risk-tiers.md)
- **Base Commit:** `68d2aea811b554a3a9dff4f9b02fe88394fd4c80`
- **Reviewed against:** [proposal.md](proposal.md) | [requirements.md](requirements.md) | [design.md](design.md) | [OBS001_THREAT_MODEL.md](OBS001_THREAT_MODEL.md)

---

## 1. Tier Determination (Anti-Downgrade Record)

| Candidate tier | Considered? | Verdict |
| :--- | :---: | :--- |
| `T0` / `T1` | No | The change adds production code and a UI surface; not documentation or styling |
| `T2` | **Rejected** | Policy baseline for `T2` is "UI composables, new domain use cases". This feature's output is *privacy-sensitive session evidence about a live network protocol path*, and its failure mode is disclosure (`A1`..`A7`). `T3`'s definition names network protocol work explicitly. Applying `risk-tiers.md` §2.2 ("if ambiguity exists between T2 and T3, classify as T3"), `T2` cannot be justified |
| `T3` | **Proposed** | Adds a read-only diagnostic projection plus export over an existing FSM; touches 2 `LOC-001`-owned types additively; needs a threat model, negative privacy oracles, and independent review |
| `T4` | **Not proposed** | No permission, no credentials, no Keystore, no `policies/`/`verification/` edit, no hardware scope, no persistence. Any single item in `OBS001_ALLOWED_PATHS.json` `escalation_rules` promotes it to `T4` |

**Conclusion:** `T3`. Tier is the Product Owner's `G0` decision; this is the engineering proposal.

---

## 2. Risk Register

Likelihood / Impact: `L`=Low, `M`=Medium, `H`=High. `Score` is a qualitative product, not a fabricated
numeric index.

| ID | Risk | Category | L | I | Score | Mitigation | Residual |
| :--- | :--- | :--- | :---: | :---: | :--- | :--- | :--- |
| `RR-01` | **Raster or household geometry reaches the Inspector/export** (thumbnail, pixel sample, ASCII map, or `rasterSha256` fingerprint) | Privacy | L | H | **High** | `AC-603.3` token scan; `AC-603.1` reflection forbidding `ByteArray`/`RasterSnapshot`; threat-model abuse case AC-1; `forbidden_tokens.raster_or_bitmap` has `7` entries | Low: `TEST-OBS-609` fails closed, and the model has no field capable of carrying pixels |
| `RR-02` | **Silent disk persistence** introduced to "solve" the process-death problem | Privacy / Scope | **M** | H | **High** | `design.md` §7 records `OBS001-D01 = DEFERRED_PENDING_EXPLICIT_APPROVAL`; `AC-606.3` scans `17` persistence tokens; escalation rule 1 | Low: absence is asserted, and the decision is explicit rather than merely omitted |
| `RR-03` | **Silent upload / telemetry** added to "help support" | Privacy / Security | L | H | **High** | `AC-607.3` (`11` network tokens), `AC-607.4` (`8` telemetry tokens); escalation rule 3; threat-model abuse case AC-4 | Low |
| `RR-04` | **LAN endpoint / SSID / MAC disclosed** through a formatted string | Privacy | L | H | **High** | `AC-603.2` injects `6` probe literals through every state and reason; `AC-603.1` forbids `String` fields outright, so no formatting path exists | Low |
| `RR-05` | **Exception message / stack trace** reaches UI via a new field or `simpleName` reuse | Privacy | L | M | Medium | `AC-603.1` forbids `Throwable`-assignable fields; `LocalDiagnosticSanitizer` remains byte-identical (`AC-604.1`); threat-model abuse case AC-6 | Low |
| `RR-06` | **Existing privacy/lifecycle assertion bodies weakened** to accommodate the Inspector | Verification integrity | L | H | **High** | `AC-603.5` + `TEST-OBS-611` compare the two privacy test files against recorded SHA-256; `validation.md` §6 classifies any edit as `FAIL`; no OBS-001 escalation path can authorize it | Low: non-waivable |
| `RR-07` | **Live TCP behaviour drifts** (timeout, teardown, reconnect) | Functional / Safety | L | H | **High** | `AC-604.1` byte-identity of the `src/local` trio; `TEST-OBS-612` pins `3` SHA-256 values; escalation rule 2 | Low |
| `RR-08` | **Codec or replay semantics drift** | Functional | L | M | Medium | `AC-604.2` byte-identity of the codec/replay quartet; `TEST-OBS-613` | Low |
| `RR-09` | **Two truth surfaces diverge** (Inspector label vs map-screen label) | Correctness | **M** | L | Medium | `design.md` §4.2 shared label table; `AC-605.3`; fallback is enum-only rendering | Medium if extraction rejected — recorded as a `G2` blocking question |
| `RR-10` | **Stale generation presented as current** | Correctness | M | M | Medium | `AC-605.1`/`AC-605.2`/`AC-605.3`; `TEST-OBS-615`..`617`; export rejects with `STALE_GENERATION` | Low |
| `RR-11` | **Memory growth** from repeated Inspector opens | Resource | L | L | Low | `AC-606.2`: zero mutable-collection fields, `500`-open oracle | Low |
| `RR-12` | **Export unbounded / UI jank** | Resource | L | L | Low | `AC-609.2`: `131_072` char cap, `200` x `512` truncation, `truncated=true` | Low |
| `RR-13` | **Feature is not used at the terminal moment, so `L05-D2` repeats anyway** | Operational | **H** | M | **High** | UI: dedicated screen, export in non-scrolling header (`AC-610.2`); copy: memory-only disclosure first line (`AC-610.1`); documentation of `R-01` | **Medium-accepted** — not closable without persistence |
| `RR-14` | **Counters lost on `UserStop`** while user believes they are captured | Operational | M | M | Medium | `AC-610.3` requires `session-scoped` label; `OBS001_UI_PROPOSAL.md` §4.4 notice; hazard documented | Medium-accepted — fixing needs an `LOC-001` amendment |
| `RR-15` | **`IO_FAILURE` over-read as a diagnosis** | Truthfulness | M | M | Medium | `OBS001_UI_PROPOSAL.md` §4.3 mandatory honesty notice; audit §5.1 | Low |
| `RR-16` | **Operator label smuggles PII into an export** | Privacy | L | M | Medium | `AC-609.4`: `<= 64` chars, safe charset, newline removal, own line, never persisted | Low |
| `RR-17` | **Clipboard retention** exposes an export to another app | Privacy | L | M | Medium | Disclosure text; documented as `R-05`; alternative share-sheet route recorded | Medium-accepted (user's chosen channel) |
| `RR-18` | **New class accidentally enters a DEX rule set** and breaks variant separation | Build / Governance | L | M | Medium | New code placed only in `src/main` and `src/test`; no `src/local` addition; `AC-608.3` runs `LocalBuildSeparationTest` + `LocalSourceSecurityScanTest` | Low |
| `RR-19` | **Token scans create false confidence** (reflection/obfuscation evades them) | Verification | M | M | Medium | `validation.md` §7.1 states the limit explicitly; reflection oracles are structural, not textual | Medium-accepted and declared |
| `RR-20` | **Scope creep** into persistence, capture, protocol analysis, or `L05-R4` work | Governance | **M** | H | **High** | `OBS001_ALLOWED_PATHS.json` `forbidden_paths` (`24` entries) + `escalation_rules` (`8`) + `AC-608.2`; hard stop §6 of `proposal.md` | Low |
| `RR-21` | **`LocalMapRepositoryState` additive fields break an exhaustive `when` elsewhere** | Functional | L | M | Medium | The fields are nullable with defaults; Kotlin `data class` field addition does not break `when` on the class. `TEST-OBS-605` plus the full `LocalMapRepositoryTest` run is the gate | Low |
| `RR-22` | **A future reader treats this spec's `AVAILABLE_NOW` labels as permanent** after `LOC-001` evolves | Documentation | M | L | Low | Audit §4 matrix is commit-pinned and cites `path:line`; `TEST-OBS-601` breaks loudly if the field set changes | Low |

---

## 3. Highest-Scoring Risks and What Actually Reduces Them

`RR-01`, `RR-02`, `RR-03`, `RR-06`, `RR-07`, `RR-13`, `RR-20` are the `High` items.

- `RR-01`/`RR-02`/`RR-03` are **prevented by construction plus tripwire**. The model cannot hold the data;
  the token scans catch a mistaken reintroduction. This is the strongest posture available without a
  runtime sandbox.
- `RR-06` is **prevented by hash pinning** and is non-waivable.
- `RR-07` is **prevented by byte-identity**, which is stronger than behavioural testing.
- `RR-13` is **not preventable inside OBS-001**. It is the honest core of `R-01`: the feature reduces the
  *cost* of capture at the terminal moment, but a user who is absent still loses the evidence. Only
  persistence (`design.md` §7) would change that, and persistence is a `T4` decision this spec refuses to
  make silently.
- `RR-20` is **prevented by the allowlist contract** and is the reason `OBS001_ALLOWED_PATHS.json` is a
  deliverable rather than an appendix.

---

## 4. Risks Accepted by This Specification

Explicitly accepted, with authority and rationale, so that a reviewer does not mistake them for oversights:

| Accepted risk | Authority needed | Rationale |
| :--- | :--- | :--- |
| `RR-13` (feature unused at terminal moment) | Product Owner | The alternative (auto-persistence) is `T4` and was excluded by the brief's own privacy contract |
| `RR-14` (counters reset on stop) | Lead Maintainer | Fixing requires an `LOC-001` behavioural amendment, out of OBS-001 scope |
| `RR-17` (clipboard retention) | Lead Maintainer | Inherent to any user-mediated egress; the user's own deliberate act |
| `RR-19` (token-scan limits) | Lead Maintainer | Same technique already accepted project-wide by `LocalSourceSecurityScanTest`; OBS-001 is not weaker than baseline |
| `RR-15` (`IO_FAILURE` ambiguity) | Lead Maintainer | Removing it needs sanitizer subtype inspection, which is a privacy-classifier change (audit §6.1) |

---

## 5. Risk-to-Requirement Coverage Check

Every mitigation above cites a requirement that cites an oracle. Reverse check:

| Requirement | Mitigates | Oracle |
| :--- | :--- | :--- |
| `REQ-OBS-601` | `RR-09`, `RR-11`, `RR-21` | `TEST-OBS-601`..`603` |
| `REQ-OBS-602` | `RR-15`, `RR-22` | `TEST-OBS-604`..`606` |
| `REQ-OBS-603` | `RR-01`, `RR-04`, `RR-05`, `RR-16` | `TEST-OBS-607`..`611` |
| `REQ-OBS-604` | `RR-07`, `RR-08` | `TEST-OBS-612`..`614` |
| `REQ-OBS-605` | `RR-10` | `TEST-OBS-615`..`617` |
| `REQ-OBS-606` | `RR-02`, `RR-11`, `RR-12` | `TEST-OBS-618`..`620` |
| `REQ-OBS-607` | `RR-03`, `RR-12` | `TEST-OBS-621`..`624` |
| `REQ-OBS-608` | `RR-18`, `RR-20` | `TEST-OBS-625`..`627` |
| `REQ-OBS-609` | `RR-12`, `RR-16`, `RR-17` | `TEST-OBS-628`..`631` |
| `REQ-OBS-610` | `RR-13`, `RR-14`, `RR-15` | `TEST-OBS-632`..`634` |

**Zero mitigation is unoracled. Zero requirement is unmotivated.**

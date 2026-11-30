# WB-034 compatibility assessment — owner’s Rapido R8S

**Decision.** Zigma Free or other alternative-agent compatibility on the current target is **UNKNOWN**. Keep LF-015 **UNSUPPORTED** in the product and activation **NOT_AUTHORIZED**. Defer a deployment proposal. U01 and U09 remain open. The signed T4 scope covers offline research only. [Requirements](requirements.md) · [Plan](plan.md) · [Approval register, signature record](../../approval-register.md)

## Target decision table

| Question | Finding on this target | Evidence and decision limit |
|---|---|---|
| Which model? | **Rapido R8S**, owner-designated target | Primary checkout, `sessions/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_HARDWARE_IDENTITY.json`, field `robot_target.model`. At that gate `robot_target.current_endpoint_identity_status` was `CANDIDATE_UNCONFIRMED`. The owner-supplied static research also records WeBack 6.1.7 enum `ROBOT_RAPIDO_R8S("rapido-r8s-")` in `enums/p.java` (Rapido pack, `RESEARCH_DOSSIER.md`, “Source chain”, bullet 1). This identifies a client model profile. |
| Which board and chipset? | **UNKNOWN** for both board revision and SoC | U01 explicitly leaves both open. The frozen client research places robot MCU firmware and the onboard SLAM engine outside its observation boundary. The MCU families mentioned there cannot identify the owner’s board. |
| Which robot execution ABI? | **UNKNOWN** | The frozen baseline §2.2 indexes Android client native libraries. The dossier’s Zigma Free notes concern firmware-specific IPC, shared memory and files on studied devices. Neither source establishes the robot userspace ABI or a matching agent runtime. |
| Which stock firmware and supported agent release? | **UNKNOWN** for both | The frozen catalog’s WF-13 records a client OTA workflow. E-002 records a map stream. E-006 classifies alternative-agent research as reported. None supplies the installed robot build or a vendor-supported board/build/agent combination. |

**Source locations.** The primary checkout’s `docs/rapido_spec_pack/RESEARCH_DOSSIER.md` (source chain, bullets 1 and 5, and audit limitations), `EVIDENCE_REGISTER.md` (E-002, E-005, E-006), `UNKNOWN_REGISTER.md` (U01, U09) and `MASTER_SPECIFICATION.md` (LF-015, L006) preserve the original research. The frozen sibling workspace’s `weback/final/04_FEATURE_CATALOG.md` (WF-13) and `weback/final/10_COVERAGE_AND_LIMITATIONS.md` (OOS-01, OOS-02) delimit the APK findings. No first-party vendor document found in the consulted local material binds this unit to a board revision, ABI, firmware build and supported agent. [LOC-001 evidence §§1–3](../../../changes/LOC-001/hoslam-evidence-and-unknowns.md) · [Frozen baseline §§2, 5–7](../../../../docs/reference/RE_BASELINE.md)

## Prerequisites for a separate proposal

| Required evidence or authority | Current disposition |
|---|---|
| Owner-confirmed revision and target-specific vendor or maintainer documentation matching the board, ABI, installed firmware and proposed agent version | Model only. Hardware and software match unresolved. |
| Documented provenance and applicable rights for the agent, dependencies and any required vendor or recovery materials, including intended use and any redistribution | Target-specific rights unverified. The existing clean-room restriction on proprietary components applies. |
| Owner-controlled backup of the correct stock state, integrity evidence, an independently verified restoration result for that revision, and a documented recovery path and responsible owner if normal recovery fails | No qualifying backup, restore result or recovery evidence identified. Outstanding owner restoration of the L05-R4 network setup is a separate obligation. |
| Reviewed hazards for motion, docking and charging, safe stop and abort criteria, owner supervision, and a separately scoped written hardware decision by the owner and PO/Lead | Safety review and physical authorization outstanding. |

[LOC-001 ADR-L006 and LF-015](../../../changes/LOC-001/proposal.md) · [AC-510.1 and AC-510.3](../../../changes/LOC-001/requirements.md) · [Product constitution §§6–8, 11](../../constitution.md)

## Documentary validation

The expected decisions come from the [signed validation scenarios](validation.md). The following are desk checks against independent inputs on worktree base `63dffd0e20b36a12b0c3740420b6caf01dc43baf`.

| Requirement / oracle | Input reviewed | Result |
|---|---|---|
| REQ-01 / VAL-01 | Substitute a studied Zigma device with the same map format for the R8S. Separately, substitute generic embedded Linux or the client’s Android arm64 ABI for the robot ABI. | Rejected each substitution. Shared framing identifies data format, and neither architecture reference identifies the target userspace. Compatibility stays UNKNOWN. |
| REQ-02 / VAL-02 | Start with a complete hypothetical dossier. In separate cases, remove target-specific evidence for the board revision, robot ABI, installed firmware or proposed agent version while retaining every other prerequisite. With an exact target match, separately omit licensing, the stock backup, backup integrity evidence, verified stock restoration, recovery, safety review or written authority. | Each omission independently yields NOT_AUTHORIZED. Even a complete dossier would support only consideration of a separate proposal under this plan. |
| REQ-03 / VAL-03 | Review the worktree change and session operations. The sole authored file is this assessment. The session-local WB-034 execution transcript records the document and Git reads, the write to this file and its checks. The coordinator audited those commands against this change. | Zero firmware writes, device or network operations, binary inspection or builds. Hardware validation NOT_RUN. Research disposition DEFERRED for deployment. |

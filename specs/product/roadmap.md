# Product roadmap — Feature-first execution

## Starting point
L01–L04 merged at known baseline; L05 functional hardware evidence exists for original APK; full wire assurance remains incomplete. L05-R4 is to be stopped/restored by owner/agent. Existing FCT/LOC specs stay historical anchors. REP/OBS/UX parallel work must be reconciled rather than duplicated.

## Delivery waves
Waves are priority groupings, not global blockers. Pick any ready independent feature; no need to complete all research in one wave first. Dependency means a compatible tested interface for fixture implementation, and a confirmed capability for actual activation. A blocked protocol can still permit independent UI/domain/mock work; never count it as complete real feature.

### W0 — Adoption and inventory
- [WB-001 — Device capabilities and feature inventory](features/WB-001/requirements.md)

### W1 — Product usability and safety foundation
- [WB-002 — LAN map session and connection UX](features/WB-002/requirements.md)
- [WB-003 — Synthetic replay clock semantics](features/WB-003/requirements.md)
- [WB-004 — Local diagnostic inspector](features/WB-004/requirements.md)
- [WB-005 — Map-first screen and accessibility](features/WB-005/requirements.md)
- [WB-006 — Device identity and local transport trust](features/WB-006/requirements.md)
- [WB-007 — Cloud sign-in and session recovery](features/WB-007/requirements.md)

### W2 — Device data and transport
- [WB-008 — Device list, selection and management](features/WB-008/requirements.md)
- [WB-009 — Cloud WebSocket and shadow transport](features/WB-009/requirements.md)
- [WB-010 — Robot status and battery telemetry](features/WB-010/requirements.md)
- [WB-011 — Cleaning duration, area and progress](features/WB-011/requirements.md)
- [WB-019 — Map coordinate calibration and occupancy semantics](features/WB-019/requirements.md)
- [WB-032 — WAN-independent operation and transport selection](features/WB-032/requirements.md)

### W3 — Controls and mapping
- [WB-012 — Command dispatch foundation](features/WB-012/requirements.md)
- [WB-013 — Start, pause, resume and stop cleaning](features/WB-013/requirements.md)
- [WB-014 — Return to dock](features/WB-014/requirements.md)
- [WB-015 — Locate robot](features/WB-015/requirements.md)
- [WB-016 — Suction power](features/WB-016/requirements.md)
- [WB-017 — Water flow and mop settings](features/WB-017/requirements.md)
- [WB-018 — Cleaning mode selection](features/WB-018/requirements.md)
- [WB-020 — Trajectory overlay](features/WB-020/requirements.md)
- [WB-021 — Robot position and heading](features/WB-021/requirements.md)
- [WB-022 — Cloud map ingestion](features/WB-022/requirements.md)
- [WB-023 — Map management and local snapshots](features/WB-023/requirements.md)

### W4 — Management and advanced functions
- [WB-024 — Room selection and room cleaning](features/WB-024/requirements.md)
- [WB-025 — Zone and spot cleaning](features/WB-025/requirements.md)
- [WB-026 — No-go zones and virtual walls](features/WB-026/requirements.md)
- [WB-027 — Cleaning schedules](features/WB-027/requirements.md)
- [WB-028 — Cleaning history](features/WB-028/requirements.md)
- [WB-029 — Consumables and maintenance](features/WB-029/requirements.md)
- [WB-030 — Robot settings and device information](features/WB-030/requirements.md)
- [WB-031 — BLE and SoftAP provisioning](features/WB-031/requirements.md)
- [WB-034 — Firmware / alternative local agent compatibility assessment](features/WB-034/requirements.md)

### W5 — Product integration and assurance
- [WB-033 — Product dashboard, navigation and integration](features/WB-033/requirements.md)
- [WB-035 — Product candidate build and final assurance](features/WB-035/requirements.md)

## Parallel execution and ownership
- Lead: adoption, WB-001 registry, shared contracts and ledger; serial integration, merge approval remains human.
- Lane A: protocol/identity, auth, telemetry (WB-006..011, WB-030..032); no live traffic by default.
- Lane B: command foundation/controls/settings/schedules (WB-012..018, WB-024..029); fixture-only until verified capability and authorization.
- Lane C: mapping (WB-019..023); coordinate transform owns semantic contracts, no assumed float or occupancy meanings.
- Lane D: replay/diagnostics/UI (WB-002..005, WB-033). Shared repository, ViewModel, MapScreen changes serialized or staged by explicit file owner. Integrator owns shared DI/variant files.
- One heavy Gradle build at a time; one hardware owner. Each branch/worktree isolated, no main changes or shared scratch writes. Only one publisher updates evidence branch at a time.

## Completion checkpoints
1. Development candidate: all supported ready features implemented/basic tested, every blocked/unsupported item explained; source/variant integrity intact.
2. Real feature completion: separately evidenced physical functionality for intended model and transport, not mock-only. Continue unblocked work even if a feature is blocked.
3. Final assurance: WB-035 closes deferred verification, release restrictions and approvals. No release merely because implementation lane is exhausted.

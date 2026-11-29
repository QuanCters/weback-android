# Mission and product scope

## Mission
Deliver a usable, maintainable, local-first replacement for legacy WeBack 6.1.7 on the owner's Rapido R8S. Prioritize daily use: see status/map, operate supported cleaning actions, manage supported settings and schedules, understand failures. Preserve local observation when vendor cloud is unavailable wherever evidence supports it. Do not promise fully offline control without proof.

## Outcomes
- Working map-first application with real grayscale LAN map, explicit connection and Stop Live; source/freshness always truthful.
- Model-aware telemetry and controls using supported local or separately authorized cloud transport, not invented APIs.
- Usable settings, cleaning modes, room/zone/walls, history/schedules, consumables, device management/provisioning where genuinely supported.
- Clear distinction between unavailable capability and a bug. Simulator is available for deterministic development but never masquerades as physical device.
- Agentic delivery: spec → implement → targeted validation → defect regression → next feature; minimal human touch except authority boundaries.

## Scope boundaries
Initial target Rapido R8S and Android >=12. Legacy WeBack feature catalog is the input, not a guarantee all models support all functions. Cloud compatibility is conditional on owner accounts, current service availability and approved security contracts. Firmware and alternative local agent installation, proprietary SDKs, camera/audio P2P, unrelated smart devices and broad fleet support are excluded. WB-034 research only. Release readiness and extended verification deferred, not deleted.

## Success measures
Feature inventory coverage against frozen catalog; count of real capability states (implemented/basic/hardware separately); no unresolved P0 regression in integrated candidate; accepted source/candidate hash; documented blockers and deferred tests. No target PR count that rewards shallow or fake changes.

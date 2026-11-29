# Product Constitution — Feature-First SDD

Version 2.0-proposed · 2026-11-29 · PO/Lead adoption required. Supplement, not an automatic repeal, of `specs/constitution.md` C-001..014. See [adoption](adoption.md).

## Product rules

1. **Deliver vertical slices:** ship a real observable user outcome, not a report. Use existing code where it satisfies requirements; do not rewrite working LAN mapping.
2. **Spec before code:** approved requirements/plan/validation are the execution contract. A batch approval can authorize all scoped non-hardware implementation in this pack; agent may refine task breakdown but may not silently change acceptance criteria, transport/security contracts or expand scope.
3. **Evidence truth:** distinguish static legacy observation, live hardware evidence, simulator, engineering design and unknown. A supported UI is not proof of firmware support. Unknown fields/capabilities stay unknown/disabled. No guessed command bytes.
4. **Autonomous delivery:** select ready work, implement, test, repair, repeat until independent work exhausted. No redundant governance-only rounds. Block only the affected feature on missing evidence/permissions; keep other work moving.
5. **Defect → regression:** reproduce, identify cause, add deterministic failing test, fix minimally, pass new + impacted old tests, record evidence; never delete/skip/weaken assertions or compute expected values from implementation. If reproduction impossible record defect unresolved and observation plan, not a fabricated fix. See validation policy.
6. **Safety and separation:** HOSLAM TCP 9999 remains receive-only, no outbound app writes, manual literal endpoint consent, no automatic reconnect. Physical commands require separate evidenced transport, trust/identity binding, fresh capability/state and explicit owner authorization. No simulated ACK presented as robot execution. No unattended motion, fluid, schedule, firmware or provisioning actions.
7. **Privacy/security:** no raw credentials/maps/captures/device identifiers in Git or diagnostics; no telemetry SDK, global cleartext, certificate bypass, secret persistence or CAPTCHA bypass. Preserve Keystore and variant isolation. Default local raster memory-only. Owner-approved explicit export only under applicable policy.
8. **Clean-room:** independently authored Kotlin and fixtures; legacy code/assets are evidence only, not copied implementation. No vendor binaries or firmware changes. Scope Rapido R8S first; no smart-home peripherals, cameras or unrelated robots.
9. **Risk-based validation:** every feature must compile and pass relevant deterministic checks now; extended full-wire/reliability/mutation and comprehensive HIL deferred where explicitly adopted. Existing mandatory CI/security/merge gates still apply at integration. Deferred is never PASS. No release until applicable assurance and human approval.
10. **Resource ownership:** separate worktrees, one writer per shared component, one physical device/network owner, one heavy build at a time on constrained machine. No force push or destructive cleanup.
11. **Human authority:** PO/Lead approve adoption, protocol/safety transitions, merge/release and specific physical experiments. Agents can self-run tests, not self-approve these decisions. Do not require human approval for every ordinary in-scope implementation step after batch approval.
12. **Traceable state:** every feature has REQ/VAL IDs, dependency and evidence gate, actual status and commit. Preserve historical accepted APK and all prior evidence; changed binaries require their own evidence.

## Definition of done

`BASIC_TEST_PASS` means implemented code, actual successful scoped compilation/tests, all applicable requirements mapped, regression cases added for confirmed bugs, no new known critical defect. `HARDWARE_CONFIRMED` requires authorized actual evidence on exact candidate. `BLOCKED`, `UNSUPPORTED`, `NOT_RUN`, `DEFERRED`, `INCONCLUSIVE` are not done. Product candidate can contain accurately labeled unavailable features, but cannot be declared complete parity. Release is a separate human gate.

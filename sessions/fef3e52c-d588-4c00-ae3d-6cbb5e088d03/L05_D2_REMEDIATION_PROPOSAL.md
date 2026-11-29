# L05-D2 Remediation & Observability Proposal

- **Final Verdict:** **`L05_D2_ISSUE_NOT_REPRODUCED`**
- **Production Defect Confirmed?:** **NO** (zero source defects found in [`ReceiveOnlyTcpSource.kt`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/local/java/com/weback/robot/protocol/local/ReceiveOnlyTcpSource.kt), [`LocalMapRepository.kt`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt), [`MapViewModel.kt`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/ui/map/MapViewModel.kt), [`HoslamStreamFramer.kt`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/protocol/local/codec/HoslamStreamFramer.kt), [`HoslamFrameDecoder.kt`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFrameDecoder.kt), or [`LocalDiagnosticSanitizer.kt`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/local/java/com/weback/robot/security/LocalDiagnosticSanitizer.kt); live Android diagnostic streamed `64` consecutive `308x325` cycles over `140.8 s` cleanly).

---

## 1. Decision on Production Source Changes

Per **L05-D2 §8**: *"If no production defect is established, do not propose speculative code changes."*

1. **No production code changes are proposed.** Specifically, the following remain strictly rejected:
   - **No automatic retry or reconnect loops** (already prohibited by `LOC-001` safety contract and L05-D2 Hard Stop).
   - **No timeout relaxation** (`5 s` connect, `30 s` first-MAP, `10 s` stale, `15 s` in-frame, `180 s` session cap are already correctly ordered and verified).
   - **No checksum or decoder layout bypass.**
   - **No outbound protocol handshake or keepalive writes.**
   - **No APK rebuild** (keep accepted SHA-256 `f490a36451650d1f1cd2812cfb0336d7619eb60b6b274f6e940785c84096e0c9`).

---

## 2. Operational & Capture Guidance If Disconnection Recurs

1. **Preserve Terminal UI State Before Swiping/Killing Process:**
   - Because [`LocalDiagnosticLogger.kt`](file:///home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b/app/src/main/java/com/weback/robot/app/local/LocalDiagnosticLogger.kt) keeps events strictly in memory and swiping the app out of Recents (`remove task`) erases all UI state, do **not** close/remove the app after a premature disconnect until the `StatusTruthfulnessCard` banner (`DISCONNECTED / STALE` vs `ERROR / STALE (STREAM_IO_ERROR)` vs `ERROR / STALE (<CODEC_ERROR>)` vs `IDLE`) is photographed or dumped via `adb shell uiautomator dump`.
2. **Router Capture Limitation & `L05-R4` Provisioning:**
   - Do **not** rely on FPT AX3000HV2 `conntrack_storage` PCAP exports to debug mid-stream disconnects or close `HIL-03`, because every contiguous non-RST flow in the inspected export stopped at `<= 10` packets (`9,996` bytes for `:9999`), omitting frame tails and `FIN`/`RST` teardowns.
   - Full wire closure still follows [L05_R3_NETWORK_CAPTURE_FEASIBILITY.md](file:///home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/L05_R3_NETWORK_CAPTURE_FEASIBILITY.md) (untruncated switch SPAN / inline TAP / full `-s 0` packet capture outside conntrack's 10-packet cutoff, with owner authorization).

---

## 3. Optional Post-L05 Observability Consideration (Not Requested, Deferred)

- If future diagnostics still suffer from process-kill erasure before inspection, the **Product Owner** could optionally open a **separate, formally approved post-L05 spec change** (not part of `L05` and **NOT** proposed for immediate implementation) to log non-sensitive sanitized terminal category enums (`ConnectionState`, `terminalReason`, `codecErrorCode`, `streamErrorCode` — **never** IP addresses, MACs, SSIDs, or pixel data) under `LocalDiagnosticSanitizer`. No code edit or oracle is authorized under `L05-D2`.

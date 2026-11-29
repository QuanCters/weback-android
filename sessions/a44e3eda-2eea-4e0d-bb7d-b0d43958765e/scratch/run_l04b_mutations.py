#!/usr/bin/env python3
"""
Isolated single-fault mutation verification runner for Stage L04B (POL-INT-01).
Creates a temporary workspace copy, sequentially injects and reverts one fault
at a time, verifies behavioral assertion kills via Gradle unit tests, emits
full JSON evidence, and cleans up the temporary workspace automatically.
"""

from __future__ import annotations

import difflib
import json
import os
import shutil
import subprocess
import sys
import tempfile
from datetime import datetime, timezone
from pathlib import Path

SOURCE_WORKTREE = Path("/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b")
OUTPUT_JSON = Path("/home/quan/.gemini/antigravity-cli/brain/a44e3eda-2eea-4e0d-bb7d-b0d43958765e/L04B_MUTATION_EVIDENCE.json")

MUTANTS = [
    {
        "id": "M-L04B-01",
        "description": "Allow public/non-RFC1918 IPv4 in LocalLanTrustPolicy",
        "file": "app/src/local/java/com/weback/robot/security/LocalLanTrustPolicy.kt",
        "target": "        val isRfc1918 = (a == 10) ||\n            (a == 172 && b in 16..31) ||\n            (a == 192 && b == 168)",
        "replacement": "        val isRfc1918 = true",
        "test_filter": "com.weback.robot.security.LocalLanTrustPolicyTest",
    },
    {
        "id": "M-L04B-02",
        "description": "Allow .0 network and .255 broadcast last octets in LocalLanTrustPolicy",
        "file": "app/src/local/java/com/weback/robot/security/LocalLanTrustPolicy.kt",
        "target": "        if (d !in 1..254) {",
        "replacement": "        if (d !in 0..255) {",
        "test_filter": "com.weback.robot.security.LocalLanTrustPolicyTest",
    },
    {
        "id": "M-L04B-03",
        "description": "Bypass required port 9999 enforcement in LocalLanTrustPolicy",
        "file": "app/src/local/java/com/weback/robot/security/LocalLanTrustPolicy.kt",
        "target": "        if (port != requiredPort || requiredPort <= 0) {",
        "replacement": "        if (port <= 0) {",
        "test_filter": "com.weback.robot.security.LocalLanTrustPolicyTest",
    },
    {
        "id": "M-L04B-04",
        "description": "Bypass post-connect peer IP/port check in verifyConnectedPeer",
        "file": "app/src/local/java/com/weback/robot/security/LocalLanTrustPolicy.kt",
        "target": "        return inet4.address.contentEquals(expected.copyAddressBytes())",
        "replacement": "        return true",
        "test_filter": "com.weback.robot.security.LocalLanTrustPolicyTest",
    },
    {
        "id": "M-L04B-05",
        "description": "Leak raw literal IP in ValidatedEndpoint.toString()",
        "file": "app/src/local/java/com/weback/robot/security/LocalLanTrustPolicy.kt",
        "target": '        override fun toString(): String = "ValidatedEndpoint(redactedIpv4, port=$port)"',
        "replacement": '        override fun toString(): String = "ValidatedEndpoint($literalIp, port=$port)"',
        "test_filter": "com.weback.robot.security.LocalLanTrustPolicyTest",
    },
    {
        "id": "M-L04B-06",
        "description": "Write 1 outbound ping byte on socket before receiving frames",
        "file": "app/src/local/java/com/weback/robot/protocol/local/ReceiveOnlyTcpSource.kt",
        "target": "                send(LocalTelemetryEvent.Connected(peerVerified = true))",
        "replacement": "                send(LocalTelemetryEvent.Connected(peerVerified = true))\n                openedSocket.getOutputStream().write(0)",
        "test_filter": "com.weback.robot.protocol.local.ReceiveOnlyTcpBoundaryTest",
    },
    {
        "id": "M-L04B-07",
        "description": "Bypass pre-connect trust validation check and invoke socketOpener for 8.8.8.8",
        "file": "app/src/local/java/com/weback/robot/protocol/local/ReceiveOnlyTcpSource.kt",
        "target": """                val validation = trustPolicy.validate(targetHost, targetPort)
                if (validation !is LocalLanTrustPolicy.ValidationResult.Accepted) {
                    send(LocalTelemetryEvent.StreamFailure(LocalStreamFailureCode.TRUST_REJECTED))
                    return@launch
                }

                val endpoint = validation.endpoint""",
        "replacement": """                val validation = trustPolicy.validate(targetHost, targetPort)
                val endpoint = if (validation is LocalLanTrustPolicy.ValidationResult.Accepted) {
                    validation.endpoint
                } else {
                    LocalLanTrustPolicy.ValidatedEndpoint(targetHost, targetPort, byteArrayOf(8, 8, 8, 8))
                }""",
        "test_filter": "com.weback.robot.protocol.local.ReceiveOnlyTcpBoundaryTest",
    },
    {
        "id": "M-L04B-08",
        "description": "Close all generations on awaitClose instead of only cancelled sessionGeneration",
        "file": "app/src/local/java/com/weback/robot/protocol/local/ReceiveOnlyTcpSource.kt",
        "target": """        awaitClose {
            closeSessionSocket(sessionGeneration, markCancelled = true)
            readerJob.cancel()
        }""",
        "replacement": """        awaitClose {
            this@ReceiveOnlyTcpSource.close()
            readerJob.cancel()
        }""",
        "test_filter": "com.weback.robot.protocol.local.ReceiveOnlyTcpBoundaryTest",
    },
    {
        "id": "M-L04B-09",
        "description": "Collapse SocketTimeoutException classification to IO_FAILURE in LocalDiagnosticSanitizer",
        "file": "app/src/local/java/com/weback/robot/security/LocalDiagnosticSanitizer.kt",
        "target": "        is SocketTimeoutException -> LocalStreamFailureCode.CONNECT_TIMEOUT",
        "replacement": "        is SocketTimeoutException -> LocalStreamFailureCode.IO_FAILURE",
        "test_filter": "com.weback.robot.security.LocalPrivacyRedactionTest",
    },
    {
        "id": "M-L04B-10",
        "description": "Skip inline G5-P2-3 STALE promotion inside handleBytesChunkLocked",
        "file": "app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt",
        "target": """                evaluatePartialFrameDeadlineLocked(expectedGen, nowMs)
                updateMapAgeAndStalenessLocked(expectedGen, nowMs)""",
        "replacement": """                evaluatePartialFrameDeadlineLocked(expectedGen, nowMs)""",
        "test_filter": "com.weback.robot.app.local.LocalTimeoutAndEofTest",
    },
    {
        "id": "M-L04B-11",
        "description": "Omit G5-P2-1 codecError/codecErrorCode reset in disconnectAndClearSnapshotLocked",
        "file": "app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt",
        "target": """        val next = current.copy(
            connectionState = LocalMapConnectionState.DISCONNECTED,
            terminalReason = reason,
            codecError = null,
            codecErrorCode = LocalCodecErrorCode.NONE,
            streamErrorCode = null,""",
        "replacement": """        val next = current.copy(
            connectionState = LocalMapConnectionState.DISCONNECTED,
            terminalReason = reason,
            streamErrorCode = null,""",
        "test_filter": "com.weback.robot.app.local.LocalLifecycleTeardownTest",
    },
    {
        "id": "M-L04B-12",
        "description": "Omit inline overdue IN_FRAME_TIMEOUT check allowing late completing chunk to rescue stale partial frame",
        "file": "app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt",
        "target": """        val partialStartedAt = partialFrameStartedElapsedMs
        if (partialStartedAt != null && (nowMs - partialStartedAt) >= IN_FRAME_TIMEOUT_MS) {
            transitionToInFrameTimeoutLocked(nowMs)
            return
        }""",
        "replacement": "        val partialStartedAt: Long? = null",
        "test_filter": "com.weback.robot.app.local.LocalTimeoutAndEofTest",
    },
    {
        "id": "M-L04B-13",
        "description": "Retain household raster snapshot across live background/config-change disconnect",
        "file": "app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt",
        "target": """            replayState = SyntheticReplayPlaybackState.IDLE,
            currentSnapshot = null,
            lastValidMapElapsedMs = null,""",
        "replacement": """            replayState = SyntheticReplayPlaybackState.IDLE,
            currentSnapshot = current.currentSnapshot,
            lastValidMapElapsedMs = null,""",
        "test_filter": "com.weback.robot.app.local.LocalLifecycleTeardownTest",
    },
    {
        "id": "M-L04B-14",
        "description": "Remove G5-P2-2 viewModel.onScreenExit() inside MapScreen BackHandler",
        "file": "app/src/main/java/com/weback/robot/ui/map/MapScreen.kt",
        "target": """    BackHandler(enabled = true) {
        viewModel.onScreenExit()
        onNavigateBack()
    }""",
        "replacement": """    BackHandler(enabled = true) {
        onNavigateBack()
    }""",
        "test_filter": "com.weback.robot.app.local.LocalLifecycleTeardownTest",
    },
    {
        "id": "M-L04B-15",
        "description": "Fail to clear manual confirmation checkbox when target IP edits",
        "file": "app/src/main/java/com/weback/robot/ui/map/MapViewModel.kt",
        "target": """        liveInputs.value = LiveUiInputs(
            targetHostInput = input,
            isTargetConfirmed = false,
            targetValidationError = validationError
        )""",
        "replacement": """        liveInputs.value = LiveUiInputs(
            targetHostInput = input,
            isTargetConfirmed = liveInputs.value.isTargetConfirmed,
            targetValidationError = validationError
        )""",
        "test_filter": "com.weback.robot.app.local.LocalLifecycleTeardownTest",
    },
    {
        "id": "M-L04B-16",
        "description": "Reintroduce P1-1 L03A-R1-OBS-PARTIAL-FRAME bug by clearing partialFrameStartedElapsedMs only for Map frames",
        "file": "app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt",
        "target": """            is HoslamDecodeResult.Decoded -> {
                // Any previously accumulated partial frame just completed; clear its deadline so
                // evaluatePartialFrameDeadlineLocked anchors any trailing bytes to the new frame.
                partialFrameStartedElapsedMs = null
                inFrameJob?.cancel()
                inFrameJob = null
                when (val frame = decoded.frame) {
                    is HoslamFrame.Map -> {
                        frameGenerationCounter = candidateGeneration
                        firstMapJob?.cancel()
                        firstMapJob = null""",
        "replacement": """            is HoslamDecodeResult.Decoded -> {
                when (val frame = decoded.frame) {
                    is HoslamFrame.Map -> {
                        frameGenerationCounter = candidateGeneration
                        firstMapJob?.cancel()
                        firstMapJob = null
                        partialFrameStartedElapsedMs = null
                        inFrameJob?.cancel()
                        inFrameJob = null""",
        "test_filter": "com.weback.robot.app.local.LocalTimeoutAndEofTest",
    },
    {
        "id": "M-L04B-17",
        "description": "Reintroduce P1-2 blocked-connect teardown gap by registering socket only after connect() returns",
        "file": "app/src/local/java/com/weback/robot/protocol/local/ReceiveOnlyTcpSource.kt",
        "target": """                    val rawSocket = unconnectedSocketFactory()
                    if (!session.socket.compareAndSet(null, rawSocket)) {
                        closeQuietly(rawSocket)
                        return@launch
                    }
                    if (session.closedOrCancelled.get() || !isActive) {
                        closeSessionSocket(sessionGeneration, markCancelled = true)
                        return@launch
                    }
                    try {
                        rawSocket.connect(endpoint.toSocketAddress(), connectTimeoutMs)
                    } catch (t: Throwable) {
                        closeQuietly(rawSocket)
                        throw t
                    }
                    rawSocket""",
        "replacement": """                    val rawSocket = unconnectedSocketFactory()
                    rawSocket.connect(endpoint.toSocketAddress(), connectTimeoutMs)
                    if (!session.socket.compareAndSet(null, rawSocket)) {
                        closeQuietly(rawSocket)
                        return@launch
                    }
                    rawSocket""",
        "test_filter": "com.weback.robot.protocol.local.ReceiveOnlyTcpBoundaryTest",
    },
]


def run_gradle(workdir: Path, test_filter: str) -> tuple[int, str]:
    cmd = [
        "./gradlew",
        "testLocalUnitTest",
        "--tests",
        test_filter,
        "--console=plain",
        "--no-daemon",
    ]
    proc = subprocess.run(
        cmd,
        cwd=workdir,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
        timeout=180,
    )
    return proc.returncode, proc.stdout


def extract_failure_summary(output: str) -> str:
    lines = output.splitlines()
    interesting = [
        line
        for line in lines
        if any(
            marker in line
            for marker in (
                "FAILED",
                "AssertionError",
                "Exception",
                "expected:",
                "tests completed",
                "Compilation error",
            )
        )
    ]
    return "\n".join(interesting[:15]) if interesting else "\n".join(lines[-20:])


def main() -> int:
    for mutant in MUTANTS:
        src_text = (SOURCE_WORKTREE / mutant["file"]).read_text(encoding="utf-8")
        cnt = src_text.count(mutant["target"])
        if cnt != 1:
            raise RuntimeError(f"Preflight failed for {mutant['id']}: expected 1 match, got {cnt}")
    print(f"Preflight validated all {len(MUTANTS)} unique mutation targets.", flush=True)

    results = []
    with tempfile.TemporaryDirectory(prefix="l04b_mutation_") as tmpdir:
        temp_work = Path(tmpdir) / "repo"
        print(f"Copying worktree to isolated temp dir {temp_work}...", flush=True)
        shutil.copytree(
            SOURCE_WORKTREE,
            temp_work,
            symlinks=True,
            ignore=shutil.ignore_patterns(".git", ".gradle"),
        )

        # Ensure control suite compiles/passes inside isolated copy first? Let's verify compile works.
        for idx, mutant in enumerate(MUTANTS, 1):
            fpath = temp_work / mutant["file"]
            orig_text = fpath.read_text(encoding="utf-8")
            target = mutant["target"]
            replacement = mutant["replacement"]
            count = orig_text.count(target)
            if count != 1:
                raise RuntimeError(f"{mutant['id']}: expected 1 match for target in {mutant['file']}, found {count}")

            mutated_text = orig_text.replace(target, replacement, 1)
            diff_text = "".join(
                difflib.unified_diff(
                    orig_text.splitlines(keepends=True),
                    mutated_text.splitlines(keepends=True),
                    fromfile=f"a/{mutant['file']}",
                    tofile=f"b/{mutant['file']}",
                )
            )
            try:
                fpath.write_text(mutated_text, encoding="utf-8")
                rc, out = run_gradle(temp_work, mutant["test_filter"])
                summary = extract_failure_summary(out)
                compiled_clean = "compileLocalKotlin FAILED" not in out and "Compilation error" not in out
                killed_behaviorally = (rc != 0) and compiled_clean and ("FAILED" in out or "tests completed" in out)
                entry = {
                    "id": mutant["id"],
                    "description": mutant["description"],
                    "file": mutant["file"],
                    "test_filter": mutant["test_filter"],
                    "exit_code": rc,
                    "compiled_cleanly": compiled_clean,
                    "killed_behaviorally": killed_behaviorally,
                    "unified_diff": diff_text,
                    "failure_excerpt": summary,
                }
                results.append(entry)
                print(
                    f"[{idx}/{len(MUTANTS)}] {mutant['id']}: rc={rc} compiled={compiled_clean} killed={killed_behaviorally}",
                    flush=True,
                )
                if not killed_behaviorally:
                    print(f"WARNING: Mutant {mutant['id']} not cleanly killed!\n{out[-1200:]}", flush=True)
            finally:
                fpath.write_text(orig_text, encoding="utf-8")

    tested_sha = subprocess.check_output(
        ["git", "-C", str(SOURCE_WORKTREE), "rev-parse", "HEAD"], text=True
    ).strip()
    tested_tree_sha = subprocess.check_output(
        ["git", "-C", str(SOURCE_WORKTREE), "rev-parse", "HEAD^{tree}"], text=True
    ).strip()
    base_sha = subprocess.check_output(
        ["git", "-C", str(SOURCE_WORKTREE), "rev-parse", "HEAD^"], text=True
    ).strip()

    killed_count = sum(1 for r in results if r["killed_behaviorally"])
    payload = {
        "schema_version": "l04b-mutation-evidence-v2",
        "generated_at_utc": datetime.now(timezone.utc).isoformat(),
        "source_worktree": str(SOURCE_WORKTREE),
        "tested_sha": tested_sha,
        "tested_tree_sha": tested_tree_sha,
        "base_sha": base_sha,
        "total_mutants": len(results),
        "killed_behaviorally_count": killed_count,
        "all_killed": killed_count == len(results),
        "mutants": results,
    }
    OUTPUT_JSON.write_text(json.dumps(payload, indent=2) + "\n", encoding="utf-8")
    print(f"Mutation summary: {killed_count}/{len(results)} killed behaviorally -> {OUTPUT_JSON}", flush=True)
    return 0 if killed_count == len(results) else 1


if __name__ == "__main__":
    sys.exit(main())

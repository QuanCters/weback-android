#!/usr/bin/env python3
"""
Isolated single-fault mutation verification runner for Stage L04B-R2.
Revalidates all 9 prior L04B mutants whose target code or test oracles changed in R2
and executes 6 new R2 single-fault mutants (15 executed in R2; 8 unaffected historical
mutants from L04B 4d0c8205 are referenced with untouched-code justification).
"""

from __future__ import annotations

import difflib
import json
import shutil
import subprocess
import sys
import tempfile
from datetime import datetime, timezone
from pathlib import Path

SOURCE_WORKTREE = Path("/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04b")
PRIOR_EVIDENCE = Path("/home/quan/.gemini/antigravity-cli/brain/a44e3eda-2eea-4e0d-bb7d-b0d43958765e/L04B_MUTATION_EVIDENCE.json")
OUTPUT_JSON = Path("/home/quan/.gemini/antigravity-cli/brain/a44e3eda-2eea-4e0d-bb7d-b0d43958765e/L04B_R2_REGRESSION_AND_MUTATION_EVIDENCE.json")

R2_MUTANTS = [
    {
        "id": "M-L04B-06",
        "category": "REVALIDATED_PRIOR",
        "description": "Write 1 outbound ping byte on socket before receiving frames",
        "file": "app/src/local/java/com/weback/robot/protocol/local/ReceiveOnlyTcpSource.kt",
        "target": "                send(LocalTelemetryEvent.Connected(peerVerified = true))",
        "replacement": "                send(LocalTelemetryEvent.Connected(peerVerified = true))\n                openedSocket.getOutputStream().write(0)",
        "test_filter": "com.weback.robot.protocol.local.ReceiveOnlyTcpBoundaryTest",
    },
    {
        "id": "M-L04B-07",
        "category": "REVALIDATED_PRIOR",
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
        "category": "REVALIDATED_PRIOR",
        "description": "Close all generations on awaitClose instead of only cancelled sessionGeneration",
        "file": "app/src/local/java/com/weback/robot/protocol/local/ReceiveOnlyTcpSource.kt",
        "target": """        awaitClose {
            closeSession(sessionGeneration, session)
            readerJob.cancel()
        }""",
        "replacement": """        awaitClose {
            this@ReceiveOnlyTcpSource.close()
            readerJob.cancel()
        }""",
        "test_filter": "com.weback.robot.protocol.local.ReceiveOnlyTcpBoundaryTest",
    },
    {
        "id": "M-L04B-10",
        "category": "REVALIDATED_PRIOR",
        "description": "Skip inline G5-P2-3 STALE promotion inside handleBytesChunkLocked",
        "file": "app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt",
        "target": """                evaluatePartialFrameDeadlineLocked(expectedGen, nowMs)
                updateMapAgeAndStalenessLocked(expectedGen, nowMs)""",
        "replacement": """                evaluatePartialFrameDeadlineLocked(expectedGen, nowMs)""",
        "test_filter": "com.weback.robot.app.local.LocalTimeoutAndEofTest",
    },
    {
        "id": "M-L04B-11",
        "category": "REVALIDATED_PRIOR",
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
        "category": "REVALIDATED_PRIOR_REFACTORED",
        "description": "Omit overdue IN_FRAME_TIMEOUT evaluation in evaluateDueDeadlinesLocked allowing late chunk rescue",
        "file": "app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt",
        "target": """            partialFrameStartedElapsedMs?.let { firstByteAt ->
                consider(DueDeadlineKind.IN_FRAME_TIMEOUT, firstByteAt + IN_FRAME_TIMEOUT_MS)
            }""",
        "replacement": """            if (false) {
                partialFrameStartedElapsedMs?.let { firstByteAt ->
                    consider(DueDeadlineKind.IN_FRAME_TIMEOUT, firstByteAt + IN_FRAME_TIMEOUT_MS)
                }
            }""",
        "test_filter": "com.weback.robot.app.local.LocalTimeoutAndEofTest",
    },
    {
        "id": "M-L04B-13",
        "category": "REVALIDATED_PRIOR",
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
        "id": "M-L04B-16",
        "category": "REVALIDATED_PRIOR",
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
        "category": "REVALIDATED_PRIOR_REFACTORED",
        "description": "Reintroduce P1-2 blocked-connect teardown gap by registering socket only after connect() returns",
        "file": "app/src/local/java/com/weback/robot/protocol/local/ReceiveOnlyTcpSource.kt",
        "target": """                    val rawSocket = unconnectedSocketFactory()
                    if (!session.attachSocketIfOpen(rawSocket)) {
                        closeQuietly(rawSocket)
                        return@launch
                    }
                    if (session.isClosed() || !isActive) {
                        closeSession(sessionGeneration, session)
                        return@launch
                    }
                    try {
                        rawSocket.connect(endpoint.toSocketAddress(), connectTimeoutMs)
                    } catch (t: Throwable) {
                        closeQuietly(session.detachSocket(rawSocket))
                        throw t
                    }
                    rawSocket""",
        "replacement": """                    val rawSocket = unconnectedSocketFactory()
                    try {
                        rawSocket.connect(endpoint.toSocketAddress(), connectTimeoutMs)
                    } catch (t: Throwable) {
                        closeQuietly(rawSocket)
                        throw t
                    }
                    if (!session.attachSocketIfOpen(rawSocket)) {
                        closeQuietly(rawSocket)
                        return@launch
                    }
                    rawSocket""",
        "test_filter": "com.weback.robot.protocol.local.ReceiveOnlyTcpBoundaryTest",
    },
    {
        "id": "M-L04B-18",
        "category": "NEW_R2_P1_01",
        "description": "Reintroduce R2-P1-01 late-created socket leak by omitting closeQuietly(rawSocket) when attachSocketIfOpen fails after concurrent close()",
        "file": "app/src/local/java/com/weback/robot/protocol/local/ReceiveOnlyTcpSource.kt",
        "target": """                    val rawSocket = unconnectedSocketFactory()
                    if (!session.attachSocketIfOpen(rawSocket)) {
                        closeQuietly(rawSocket)
                        return@launch
                    }""",
        "replacement": """                    val rawSocket = unconnectedSocketFactory()
                    if (!session.attachSocketIfOpen(rawSocket)) {
                        // mutation: omit closeQuietly(rawSocket) leaving late factory socket open
                        return@launch
                    }""",
        "test_filter": "com.weback.robot.protocol.local.ReceiveOnlyTcpBoundaryTest",
    },
    {
        "id": "M-L04B-19",
        "category": "NEW_R2_P1_01",
        "description": "Reintroduce R2-P1-01 VariantStreamSource non-atomic clear removing newer activeHandle on old delegate completion",
        "file": "app/src/local/java/com/weback/robot/protocol/local/ReceiveOnlyTcpSource.kt",
        "target": """            }.onCompletion {
                handle.cancelAndClose()
                synchronized(ownershipLock) {
                    if (activeHandle === handle) {
                        activeHandle = null
                    }
                }
            }""",
        "replacement": """            }.onCompletion {
                handle.cancelAndClose()
                synchronized(ownershipLock) {
                    activeHandle = null
                }
            }""",
        "test_filter": "com.weback.robot.protocol.local.ReceiveOnlyTcpBoundaryTest",
    },
    {
        "id": "M-L04B-20",
        "category": "NEW_R2_P1_02",
        "description": "Omit CONNECT_TIMEOUT evaluation in evaluateDueDeadlinesLocked (R2-P1-02 Subcase A)",
        "file": "app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt",
        "target": """        if (current.connectionState == LocalMapConnectionState.CONNECTING) {
            connectDeadlineStartedElapsedMs?.let { started ->
                consider(DueDeadlineKind.CONNECT_TIMEOUT, started + CONNECT_TIMEOUT_MS)
            }
        } else {""",
        "replacement": """        if (current.connectionState == LocalMapConnectionState.CONNECTING) {
            if (false) {
                connectDeadlineStartedElapsedMs?.let { started ->
                    consider(DueDeadlineKind.CONNECT_TIMEOUT, started + CONNECT_TIMEOUT_MS)
                }
            }
        } else {""",
        "test_filter": "com.weback.robot.app.local.LocalTimeoutAndEofTest",
    },
    {
        "id": "M-L04B-21",
        "category": "NEW_R2_P1_02",
        "description": "Omit FIRST_MAP_TIMEOUT evaluation in evaluateDueDeadlinesLocked (R2-P1-02 Subcase B)",
        "file": "app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt",
        "target": """            if (current.connectionState == LocalMapConnectionState.WAITING_FOR_MAP) {
                connectedElapsedMs?.let { connectedAt ->
                    consider(DueDeadlineKind.FIRST_MAP_TIMEOUT, connectedAt + FIRST_MAP_TIMEOUT_MS)
                }
            }""",
        "replacement": """            if (false && current.connectionState == LocalMapConnectionState.WAITING_FOR_MAP) {
                connectedElapsedMs?.let { connectedAt ->
                    consider(DueDeadlineKind.FIRST_MAP_TIMEOUT, connectedAt + FIRST_MAP_TIMEOUT_MS)
                }
            }""",
        "test_filter": "com.weback.robot.app.local.LocalTimeoutAndEofTest",
    },
    {
        "id": "M-L04B-22",
        "category": "NEW_R2_P1_02",
        "description": "Omit SESSION_CAP evaluation in evaluateDueDeadlinesLocked (R2-P1-02 Subcases C & D)",
        "file": "app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt",
        "target": """            connectedElapsedMs?.let { connectedAt ->
                consider(DueDeadlineKind.SESSION_CAP, connectedAt + SESSION_CAP_MS)
            }""",
        "replacement": """            if (false) {
                connectedElapsedMs?.let { connectedAt ->
                    consider(DueDeadlineKind.SESSION_CAP, connectedAt + SESSION_CAP_MS)
                }
            }""",
        "test_filter": "com.weback.robot.app.local.LocalTimeoutAndEofTest",
    },
    {
        "id": "M-L04B-23",
        "category": "NEW_R2_V01",
        "description": "Freeze published frameGeneration to 1L on MAP decode (undetected by old <=20L predicate, killed by strengthened latest-gen oracle)",
        "file": "app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt",
        "target": "                            frameGeneration = frame.snapshot.frameGeneration,",
        "replacement": "                            frameGeneration = 1L,",
        "test_filter": "com.weback.robot.app.local.LocalBackpressureBoundsTest",
    },
]

UNAFFECTED_REUSED = [
    ("M-L04B-01", "LocalLanTrustPolicy.kt & LocalLanTrustPolicyTest.kt unmodified in R2"),
    ("M-L04B-02", "LocalLanTrustPolicy.kt & LocalLanTrustPolicyTest.kt unmodified in R2"),
    ("M-L04B-03", "LocalLanTrustPolicy.kt & LocalLanTrustPolicyTest.kt unmodified in R2"),
    ("M-L04B-04", "LocalLanTrustPolicy.kt & LocalLanTrustPolicyTest.kt unmodified in R2"),
    ("M-L04B-05", "LocalLanTrustPolicy.kt & LocalLanTrustPolicyTest.kt unmodified in R2"),
    ("M-L04B-09", "LocalDiagnosticSanitizer.kt & LocalPrivacyRedactionTest.kt unmodified in R2"),
    ("M-L04B-14", "MapScreen.kt & LocalLifecycleTeardownTest.kt unmodified in R2"),
    ("M-L04B-15", "MapViewModel.kt & LocalLifecycleTeardownTest.kt unmodified in R2"),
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
    for mutant in R2_MUTANTS:
        src_text = (SOURCE_WORKTREE / mutant["file"]).read_text(encoding="utf-8")
        cnt = src_text.count(mutant["target"])
        if cnt != 1:
            raise RuntimeError(f"Preflight failed for {mutant['id']}: expected 1 match, got {cnt}")
    print(f"Preflight validated all {len(R2_MUTANTS)} unique R2 mutation targets.", flush=True)

    results = []
    with tempfile.TemporaryDirectory(prefix="l04b_r2_mutation_") as tmpdir:
        temp_work = Path(tmpdir) / "repo"
        print(f"Copying worktree to isolated temp dir {temp_work}...", flush=True)
        shutil.copytree(
            SOURCE_WORKTREE,
            temp_work,
            symlinks=True,
            ignore=shutil.ignore_patterns(".git", ".gradle"),
        )

        for idx, mutant in enumerate(R2_MUTANTS, 1):
            fpath = temp_work / mutant["file"]
            orig_text = fpath.read_text(encoding="utf-8")
            mutated_text = orig_text.replace(mutant["target"], mutant["replacement"], 1)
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
                results.append(
                    {
                        "id": mutant["id"],
                        "category": mutant["category"],
                        "description": mutant["description"],
                        "file": mutant["file"],
                        "test_filter": mutant["test_filter"],
                        "exit_code": rc,
                        "compiled_cleanly": compiled_clean,
                        "killed_behaviorally": killed_behaviorally,
                        "unified_diff": diff_text,
                        "failure_excerpt": summary,
                    }
                )
                print(
                    f"[{idx}/{len(R2_MUTANTS)}] {mutant['id']} ({mutant['category']}): rc={rc} compiled={compiled_clean} killed={killed_behaviorally}",
                    flush=True,
                )
                if not killed_behaviorally:
                    print(f"WARNING: Mutant {mutant['id']} not cleanly killed!\n{out[-1200:]}", flush=True)
            finally:
                fpath.write_text(orig_text, encoding="utf-8")

    tested_sha = subprocess.check_output(["git", "-C", str(SOURCE_WORKTREE), "rev-parse", "HEAD"], text=True).strip()
    tested_tree_sha = subprocess.check_output(["git", "-C", str(SOURCE_WORKTREE), "rev-parse", "HEAD^{tree}"], text=True).strip()
    base_sha = subprocess.check_output(["git", "-C", str(SOURCE_WORKTREE), "rev-parse", "HEAD^"], text=True).strip()

    prior_data = json.loads(PRIOR_EVIDENCE.read_text(encoding="utf-8"))
    prior_map = {m["id"]: m for m in prior_data["mutants"]}
    reused_entries = []
    for mid, rationale in UNAFFECTED_REUSED:
        pm = prior_map[mid]
        reused_entries.append(
            {
                "id": mid,
                "category": "REUSED_UNAFFECTED_FROM_4D0C8205",
                "prior_tested_sha": prior_data["tested_sha"],
                "killed_behaviorally": pm["killed_behaviorally"],
                "compiled_cleanly": pm["compiled_cleanly"],
                "reuse_rationale": rationale,
            }
        )

    killed_exec = sum(1 for r in results if r["killed_behaviorally"])
    reused_killed = sum(1 for r in reused_entries if r["killed_behaviorally"])
    payload = {
        "schema_version": "l04b-r2-mutation-evidence-v1",
        "generated_at_utc": datetime.now(timezone.utc).isoformat(),
        "source_worktree": str(SOURCE_WORKTREE),
        "tested_sha": tested_sha,
        "tested_tree_sha": tested_tree_sha,
        "prior_parent_sha": base_sha,
        "prior_mutation_evidence_file": str(PRIOR_EVIDENCE),
        "r2_executed_mutants": len(results),
        "r2_killed_behaviorally": killed_exec,
        "reused_unaffected_mutants": len(reused_entries),
        "reused_killed_behaviorally": reused_killed,
        "combined_effective_coverage": f"{killed_exec + reused_killed}/{len(results) + len(reused_entries)}",
        "all_killed": (killed_exec == len(results)) and (reused_killed == len(reused_entries)),
        "executed_mutants": results,
        "reused_prior_mutants": reused_entries,
    }
    OUTPUT_JSON.write_text(json.dumps(payload, indent=2) + "\n", encoding="utf-8")
    print(
        f"R2 Mutation summary: executed {killed_exec}/{len(results)}, reused {reused_killed}/{len(reused_entries)}, total {killed_exec + reused_killed}/{len(results) + len(reused_entries)} -> {OUTPUT_JSON}",
        flush=True,
    )
    return 0 if payload["all_killed"] else 1


if __name__ == "__main__":
    sys.exit(main())

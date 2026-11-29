#!/usr/bin/env python3
"""
Isolated temporary-workspace mutation verification for LOC-001 Mutant M11b (Stage L03A).
Copies the candidate repo into a TemporaryDirectory outside git, injects single-fault M11b
mutations into LocalMapRepository.kt, executes LocalMapRepositoryTest via Gradle, asserts
clean compilation + deterministic AssertionError kill, and cleans up the temp workspace.
"""
import argparse
import json
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET


MUTANTS = [
    {
        "id": "M11b-AUX",
        "description": "Aux frame falsely resets map freshness timestamp and clears STALE to STREAMING",
        "target_file": "app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt",
        "old": """                    is HoslamFrame.Aux -> {
                        // Increment auxCount ONLY; MUST NOT update lastValidMapElapsedMs or clear STALE (M11b).
                        val ageMs = currentMapAgeMsLocked(current, nowMs)
                        val nextState = current.copy(
                            auxCount = current.auxCount + 1L,
                            mapAgeMs = ageMs
                        )""",
        "new": """                    is HoslamFrame.Aux -> {
                        // MUTANT M11b-AUX: falsely reset map freshness and state to STREAMING on AUX
                        val nextState = current.copy(
                            connectionState = LocalMapConnectionState.STREAMING,
                            lastValidMapElapsedMs = nowMs,
                            auxCount = current.auxCount + 1L,
                            mapAgeMs = 0L
                        )""",
    },
    {
        "id": "M11b-TRAJ",
        "description": "Trajectory frame falsely resets map freshness timestamp and clears STALE to STREAMING",
        "target_file": "app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt",
        "old": """                    is HoslamFrame.Trajectory -> {
                        // Increment trajectoryCount ONLY; MUST NOT update lastValidMapElapsedMs or clear STALE (M11b).
                        val ageMs = currentMapAgeMsLocked(current, nowMs)
                        val nextState = current.copy(
                            trajectoryCount = current.trajectoryCount + 1L,
                            mapAgeMs = ageMs
                        )""",
        "new": """                    is HoslamFrame.Trajectory -> {
                        // MUTANT M11b-TRAJ: falsely reset map freshness and state to STREAMING on TRAJECTORY
                        val nextState = current.copy(
                            connectionState = LocalMapConnectionState.STREAMING,
                            lastValidMapElapsedMs = nowMs,
                            trajectoryCount = current.trajectoryCount + 1L,
                            mapAgeMs = 0L
                        )""",
    },
    {
        "id": "M11b-ZERO-MAP-ACCEPT",
        "description": "Zero-map EndOfStream falsely accepts map view despite mapCount == 0",
        "target_file": "app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt",
        "old": """                val hasAcceptedMap = current.mapCount > 0L && current.currentSnapshot != null""",
        "new": """                val hasAcceptedMap = true // MUTANT M11b-ZERO-MAP-ACCEPT""",
    },
]


def copy_clean_workspace(src: Path, dst: Path) -> None:
    def ignore_fn(_dir: str, names: list[str]) -> set[str]:
        ignored = {".git", ".gradle", "build", "artifacts"}
        return {n for n in names if n in ignored}

    shutil.copytree(src, dst, ignore=ignore_fn, dirs_exist_ok=True)


def run_repo_tests(work_dir: Path) -> tuple[int, str, list[dict]]:
    res = subprocess.run(
        [
            "./gradlew",
            "testDebugUnitTest",
            "--tests",
            "com.weback.robot.app.local.LocalMapRepositoryTest",
            "--no-daemon",
        ],
        cwd=str(work_dir),
        capture_output=True,
        text=True,
    )
    xml_path = (
        work_dir
        / "app/build/test-results/testDebugUnitTest/TEST-com.weback.robot.app.local.LocalMapRepositoryTest.xml"
    )
    failures: list[dict] = []
    if xml_path.is_file():
        root = ET.fromstring(xml_path.read_text(encoding="utf-8"))
        for tc in root.findall("testcase"):
            for tag in ("failure", "error"):
                elem = tc.find(tag)
                if elem is not None:
                    failures.append(
                        {
                            "test": tc.get("name"),
                            "type": elem.get("type"),
                            "message": elem.get("message", ""),
                        }
                    )
    return res.returncode, res.stdout + "\n" + res.stderr, failures


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--repo-dir", required=True)
    parser.add_argument("--output-json", required=True)
    args = parser.parse_args()

    repo_dir = Path(args.repo_dir).resolve()
    report = {"repo_dir": str(repo_dir), "mutants": [], "all_killed": False}

    with tempfile.TemporaryDirectory(prefix="l03a_m11b_") as td:
        tmp_repo = Path(td) / "repo"
        copy_clean_workspace(repo_dir, tmp_repo)

        target_path = tmp_repo / "app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt"
        original_text = target_path.read_text(encoding="utf-8")

        control_rc, control_out, control_failures = run_repo_tests(tmp_repo)
        report["control"] = {
            "exit_code": control_rc,
            "failures": control_failures,
        }
        if control_rc != 0:
            Path(args.output_json).write_text(json.dumps(report, indent=2), encoding="utf-8")
            print(f"Control run failed unexpectedly: {control_out}", file=sys.stderr)
            return 1

        all_killed = True
        for mutant in MUTANTS:
            if mutant["old"] not in original_text:
                print(f"Target snippet not found for {mutant['id']}", file=sys.stderr)
                return 2
            mutated_text = original_text.replace(mutant["old"], mutant["new"], 1)
            target_path.write_text(mutated_text, encoding="utf-8")
            try:
                rc, output, failures = run_repo_tests(tmp_repo)
            finally:
                target_path.write_text(original_text, encoding="utf-8")

            compiled = "compileDebugKotlin FAILED" not in output and "compileDebugUnitTestKotlin FAILED" not in output
            killed_by_assertion = rc != 0 and compiled and any(
                f.get("type") == "java.lang.AssertionError" for f in failures
            )
            if not killed_by_assertion:
                all_killed = False
            report["mutants"].append(
                {
                    "id": mutant["id"],
                    "description": mutant["description"],
                    "exit_code": rc,
                    "compiled": compiled,
                    "killed_by_assertion": killed_by_assertion,
                    "failures": failures,
                }
            )
            print(
                f"[{mutant['id']}] exit={rc} compiled={compiled} killed_by_assertion={killed_by_assertion} failures={len(failures)}"
            )

        report["all_killed"] = all_killed

    Path(args.output_json).write_text(json.dumps(report, indent=2), encoding="utf-8")
    return 0 if report["all_killed"] else 1


if __name__ == "__main__":
    sys.exit(main())

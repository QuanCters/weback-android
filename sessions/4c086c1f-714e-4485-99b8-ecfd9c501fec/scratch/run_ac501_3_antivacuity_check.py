#!/usr/bin/env python3
"""
Isolated temporary-workspace anti-vacuity challenge for LOC-001 AC-501.3 / TEST-LOCAL-513 (Stage L03A-R1).
Copies the remediated worktree into a TemporaryDirectory outside git, injects real single-fault
unauthorized dependency-selection / automatic-fallback probes into MainActivity.kt (reaching the
actual AppContainer / Navigation resolution boundaries), executes LocalMapActivityNavigationTest
via Gradle, and verifies clean compilation + deterministic AssertionError detection on every probe.
"""
import argparse
import json
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET


PROBES = [
    {
        "id": "AV-1-CACHED-ROBOT-TRANSPORT-SELECTION",
        "description": (
            "Injects unauthorized cached AppContainer.robotTransport retrieval during MapScreen "
            "display without invoking RobotTransport.sendCommand() (tests cached singleton visibility)"
        ),
        "target_file": "app/src/main/java/com/weback/robot/MainActivity.kt",
        "old": """                    if (showLocalMapViewer && !showPilotSheet) {
                        Surface(modifier = Modifier.fillMaxSize()) {""",
        "new": """                    if (showLocalMapViewer && !showPilotSheet) {
                        val leakedSimulatorRead = app.container.robotTransport.robotState.value
                        check(leakedSimulatorRead.name.isNotEmpty())
                        Surface(modifier = Modifier.fillMaxSize()) {""",
    },
    {
        "id": "AV-2-AUTH-GATEWAY-PROVIDER-RESOLUTION",
        "description": (
            "Injects unauthorized lazy AppContainer.sessionCoordinator / authGatewayProvider resolution "
            "during MapScreen display without calling AuthGateway.signIn()"
        ),
        "target_file": "app/src/main/java/com/weback/robot/MainActivity.kt",
        "old": """                    if (showLocalMapViewer && !showPilotSheet) {
                        Surface(modifier = Modifier.fillMaxSize()) {""",
        "new": """                    if (showLocalMapViewer && !showPilotSheet) {
                        val leakedSessionState = app.container.sessionCoordinator.sessionState.value
                        check(leakedSessionState.toString().isNotEmpty())
                        Surface(modifier = Modifier.fillMaxSize()) {""",
    },
    {
        "id": "AV-3-REALTIME-TRANSPORT-PROVIDER-RESOLUTION",
        "description": (
            "Injects unauthorized lazy AppContainer.realtimeTransport / realtimeTransportProvider "
            "resolution during MapScreen display without calling RealtimeSessionTransport.connect()"
        ),
        "target_file": "app/src/main/java/com/weback/robot/MainActivity.kt",
        "old": """                    if (showLocalMapViewer && !showPilotSheet) {
                        Surface(modifier = Modifier.fillMaxSize()) {""",
        "new": """                    if (showLocalMapViewer && !showPilotSheet) {
                        val leakedRealtime = app.container.realtimeTransport.connectionState.value
                        check(leakedRealtime.toString().isNotEmpty())
                        Surface(modifier = Modifier.fillMaxSize()) {""",
    },
    {
        "id": "AV-4-AUTO-NAV-FALLBACK-ON-ZERO-MAP-EOF",
        "description": (
            "Injects unauthorized automatic fallback navigation back to Simulator UI on zero-map clean EOF"
        ),
        "target_file": "app/src/main/java/com/weback/robot/MainActivity.kt",
        "old": """            LaunchedEffect(liveSessionActive) {
                if (liveSessionActive) {
                    showPilotSheet = true
                    showLocalMapViewer = false
                }
            }""",
        "new": """            LaunchedEffect(liveSessionActive) {
                if (liveSessionActive) {
                    showPilotSheet = true
                    showLocalMapViewer = false
                }
            }
            LaunchedEffect(mapUiState.connectionState, mapUiState.acceptanceStatusLabel) {
                if (showLocalMapViewer &&
                    mapUiState.acceptanceStatusLabel.startsWith("Map View Not Accepted")
                ) {
                    showLocalMapViewer = false
                }
            }""",
    },
]


def copy_clean_workspace(src: Path, dst: Path) -> None:
    def ignore_fn(_dir: str, names: list[str]) -> set[str]:
        ignored = {".git", ".gradle", "build", "artifacts"}
        return {n for n in names if n in ignored}

    shutil.copytree(src, dst, ignore=ignore_fn, dirs_exist_ok=True)


def run_nav_tests(work_dir: Path) -> tuple[int, str, list[dict]]:
    res = subprocess.run(
        [
            "./gradlew",
            "testDebugUnitTest",
            "--tests",
            "com.weback.robot.ui.map.LocalMapActivityNavigationTest",
            "--no-daemon",
        ],
        cwd=str(work_dir),
        capture_output=True,
        text=True,
    )
    xml_path = (
        work_dir
        / "app/build/test-results/testDebugUnitTest/TEST-com.weback.robot.ui.map.LocalMapActivityNavigationTest.xml"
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
    report = {"repo_dir": str(repo_dir), "probes": [], "all_detected": False}

    with tempfile.TemporaryDirectory(prefix="l03a_r1_av_") as td:
        tmp_repo = Path(td) / "repo"
        copy_clean_workspace(repo_dir, tmp_repo)

        control_rc, control_out, control_failures = run_nav_tests(tmp_repo)
        report["control"] = {
            "exit_code": control_rc,
            "failures": control_failures,
        }
        if control_rc != 0:
            Path(args.output_json).write_text(json.dumps(report, indent=2), encoding="utf-8")
            print(f"Control run failed unexpectedly:\n{control_out[-3000:]}", file=sys.stderr)
            return 1

        all_detected = True
        for probe in PROBES:
            target_path = tmp_repo / probe["target_file"]
            original_text = target_path.read_text(encoding="utf-8")
            if probe["old"] not in original_text:
                print(f"Target snippet not found for {probe['id']}", file=sys.stderr)
                return 2
            target_path.write_text(
                original_text.replace(probe["old"], probe["new"], 1),
                encoding="utf-8",
            )
            try:
                rc, output, failures = run_nav_tests(tmp_repo)
            finally:
                target_path.write_text(original_text, encoding="utf-8")

            compiled = (
                "compileDebugKotlin FAILED" not in output
                and "compileDebugUnitTestKotlin FAILED" not in output
            )
            detected_by_assertion = (
                rc != 0
                and compiled
                and any(f.get("type") == "java.lang.AssertionError" for f in failures)
            )
            if not detected_by_assertion:
                all_detected = False
            report["probes"].append(
                {
                    "id": probe["id"],
                    "description": probe["description"],
                    "target_file": probe["target_file"],
                    "exit_code": rc,
                    "compiled": compiled,
                    "detected_by_assertion": detected_by_assertion,
                    "failures": failures,
                }
            )

        report["all_detected"] = all_detected
        Path(args.output_json).write_text(json.dumps(report, indent=2), encoding="utf-8")
        return 0 if all_detected else 3


if __name__ == "__main__":
    raise SystemExit(main())

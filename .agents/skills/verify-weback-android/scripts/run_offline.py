#!/usr/bin/env python3
"""Run one existing offline UI test class, retaining native evidence and cleanup."""
import argparse
import datetime
import fcntl
import hashlib
import json
import os
from pathlib import Path
import shutil
import signal
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

EXPECTED_COUNTS = {
    "com.weback.robot.ui.screens.DashboardCommandOutcomeScreenTest": 5,
    "com.weback.robot.ui.screens.SimulatorSettingsPanelTest": 6,
    "com.weback.robot.ui.history.CleaningHistoryPanelTest": 2,
}

def stamp():
    return {"utc": datetime.datetime.now(datetime.timezone.utc).isoformat(), "monotonic_ns": time.monotonic_ns()}


def save(path, data):
    with path.open("w") as stream:
        json.dump(data, stream, indent=2)
        stream.write("\n")
        stream.flush()
        os.fsync(stream.fileno())
    fd = os.open(path.parent, os.O_RDONLY | os.O_DIRECTORY)
    try:
        os.fsync(fd)
    finally:
        os.close(fd)


def git(repo, *args):
    return subprocess.check_output(["git", "-C", str(repo), *args], text=True).strip()


def group_exists(pgid):
    try:
        os.killpg(pgid, 0)
        return True
    except ProcessLookupError:
        return False


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo", required=True, type=Path)
    parser.add_argument("--class", dest="test_class", required=True,
                        choices=["com.weback.robot.ui.screens.DashboardCommandOutcomeScreenTest",
                                 "com.weback.robot.ui.screens.SimulatorSettingsPanelTest",
                                 "com.weback.robot.ui.history.CleaningHistoryPanelTest"])
    parser.add_argument("--evidence", required=True, type=Path)
    parser.add_argument("--slot", required=True, type=Path)
    parser.add_argument("--timeout-seconds", type=int, default=900)
    args = parser.parse_args()
    repo, evidence = args.repo.resolve(), args.evidence.resolve()
    if not 60 <= args.timeout_seconds <= 900:
        parser.error("timeout must be 60..900 seconds including cleanup")
    # Never reuse a result directory; existing evidence is immutable to this run.
    evidence.mkdir(parents=True, exist_ok=False)
    result = {"scope": "SCOPED_OFFLINE_COMPOSE_ROBOLECTRIC_ONLY", "g4": "NOT_RUN", "g5": "NOT_RUN",
              "started": stamp(), "test_class": args.test_class, "status": "ERROR", "launch_attempts": 0,
              "cleanup": {"process_group_gone": None, "slot_released": None}}
    deadline = time.monotonic() + args.timeout_seconds
    slot = None
    process = None
    acquired = False
    old_handlers = {}
    def interrupted(signum, _frame):
        raise InterruptedError(f"signal {signum}")
    try:
        for sig in (signal.SIGTERM, signal.SIGINT):
            old_handlers[sig] = signal.signal(sig, interrupted)
        result["commit"] = git(repo, "rev-parse", "HEAD")
        result["tree"] = git(repo, "rev-parse", "HEAD^{tree}")
        result["dirty_paths"] = git(repo, "status", "--porcelain=v1", "-uall")
        if result["dirty_paths"]:
            raise RuntimeError("clean committed checkout required; this is not a G4 run")
        sdk = Path(os.environ.get("ANDROID_HOME", str(Path.home() / ".android/sdk"))).resolve()
        gradle_cache = Path(os.environ.get("GRADLE_USER_HOME", str(Path.home() / ".gradle"))).resolve()
        if not (sdk / "platforms/android-35/android.jar").is_file() or not gradle_cache.is_dir():
            raise RuntimeError("cached SDK35/Gradle environment missing")
        results = repo / "app/build/test-results/testDebugUnitTest"
        if results.exists() and any(results.glob("TEST-*.xml")):
            raise RuntimeError("existing JUnit evidence present; use a fresh worktree or preserve it before running")
        args.slot.parent.mkdir(parents=True, exist_ok=True)
        slot = args.slot.open("a+")
        fcntl.flock(slot, fcntl.LOCK_EX | fcntl.LOCK_NB)
        acquired = True
        result["slot_acquired"] = stamp()
        java_user_dir = evidence / "java-user"
        writable = [repo / "app/build", repo / "build", repo / ".gradle", repo / ".kotlin",
                    evidence, evidence / "android-user", java_user_dir, gradle_cache]
        for path in writable:
            path.mkdir(parents=True, exist_ok=True)
        maven_repo = Path.home() / ".m2/repository"
        (java_user_dir / ".m2").mkdir()
        (java_user_dir / ".m2/repository").symlink_to(maven_repo, target_is_directory=True)
        java_options = os.environ.get("JAVA_TOOL_OPTIONS", "")
        java_options += f" -Duser.home={java_user_dir} -Dmaven.repo.local={maven_repo} -Drobolectric.offline=true -Drobolectric.dependency.dir={evidence / 'robolectric-jars'}"
        cached_android_jars = list((maven_repo / "org/robolectric/android-all-instrumented").glob("*/*.jar"))
        if not cached_android_jars:
            raise RuntimeError("cached Robolectric Android jars missing")
        (evidence / "robolectric-jars").mkdir()
        for jar in cached_android_jars:
            (evidence / "robolectric-jars" / jar.name).symlink_to(jar)
        env = dict(os.environ, ANDROID_HOME=str(sdk), ANDROID_USER_HOME=str(evidence / "android-user"),
                   GRADLE_USER_HOME=str(gradle_cache), JAVA_TOOL_OPTIONS=java_options.strip(),
                   XDG_DATA_HOME=str(java_user_dir / ".local/share"),
                   PYTHONDONTWRITEBYTECODE="1", PYTHONUNBUFFERED="1",
                   DBUS_SESSION_BUS_ADDRESS="unix:path=/tmp/weback-pstack/no-bus",
                   DBUS_SYSTEM_BUS_ADDRESS="unix:path=/tmp/weback-pstack/no-bus")
        command = ["/usr/bin/bwrap", "--die-with-parent", "--unshare-net", "--unshare-pid",
                   "--ro-bind", "/", "/", "--dev-bind", "/dev", "/dev", "--proc", "/proc",
                   "--tmpfs", "/tmp", "--tmpfs", "/run"]
        for path in writable:
            command += ["--bind", str(path), str(path)]
        command += ["--chdir", str(repo), "--", sys.executable, "-B", "-m",
                    "verification.checks.gradle_test_adapter", "--results-dir", str(results), "--",
                    "./gradlew", ":app:testDebugUnitTest", "--tests", args.test_class, "--offline",
                    "--no-daemon", "--max-workers=2", "--rerun-tasks"]
        save(evidence / "command.json", {"argv": command, "timeout_seconds": args.timeout_seconds,
              "network": "bwrap --unshare-net", "process_isolation": "bwrap --unshare-pid",
              "cleanup_reserve_seconds": 30, "slot": str(args.slot.resolve())})
        result["invocation_started"] = stamp()
        with (evidence / "console.log").open("w") as console:
            process = subprocess.Popen(command, cwd=repo, env=env, stdout=console,
                                       stderr=subprocess.STDOUT, start_new_session=True)
            result["process_group"] = process.pid
            result["launch_attempts"] = 1
            save(evidence / "result.json", result)
            result["native_exit"] = process.wait(timeout=max(1, deadline - time.monotonic() - 30))
        result["invocation_ended"] = stamp()
        junit = list(results.glob("TEST-*.xml"))
        cases = []
        for path in junit:
            root = ET.parse(path).getroot()
            for case in root.iter("testcase"):
                cases.append({"class": case.get("classname"), "name": case.get("name"),
                              "outcome": "FAIL" if case.find("failure") is not None else
                              "ERROR" if case.find("error") is not None else
                              "SKIP" if case.find("skipped") is not None else "PASS"})
        result["test_cases"] = cases
        result["expected_tests"] = EXPECTED_COUNTS[args.test_class]
        identities = {(c["class"], c["name"]) for c in cases}
        valid = (len(cases) == result["expected_tests"] == len(identities)
                 and all(c["class"] == args.test_class and c["outcome"] == "PASS" for c in cases))
        result["status"] = "PASS" if result["native_exit"] == 0 and valid else "FAIL"
    except BaseException as exc:
        result["status"] = "TIMEOUT" if isinstance(exc, subprocess.TimeoutExpired) else "ERROR"
        result["error"] = f"{type(exc).__name__}: {exc}"
    finally:
        # Cleanup remains inside the bound and runs even if preflight/launch/sealing fails.
        for sig in old_handlers:
            signal.signal(sig, signal.SIG_IGN)
        try:
            if process is not None:
                if group_exists(process.pid):
                    os.killpg(process.pid, signal.SIGTERM)
                    until = min(deadline - 5, time.monotonic() + 10)
                    while group_exists(process.pid) and time.monotonic() < until:
                        process.poll()
                        time.sleep(0.1)
                    if group_exists(process.pid):
                        os.killpg(process.pid, signal.SIGKILL)
                process.wait(timeout=max(1, deadline - time.monotonic()))
                result["cleanup"]["process_group_gone"] = not group_exists(process.pid)
            else:
                result["cleanup"]["process_group_gone"] = True
        except Exception as exc:
            result["cleanup"]["error"] = str(exc)
            result["cleanup"]["process_group_gone"] = False
        finally:
            if slot is not None:
                if acquired:
                    fcntl.flock(slot, fcntl.LOCK_UN)
                slot.close()
            try:
                if acquired:
                    with args.slot.open("a+") as probe:
                        fcntl.flock(probe, fcntl.LOCK_EX | fcntl.LOCK_NB)
                        fcntl.flock(probe, fcntl.LOCK_UN)
                result["cleanup"]["slot_released"] = True
            except OSError:
                result["cleanup"]["slot_released"] = False
        try:
            for source, target in [(repo / "app/build/test-results/testDebugUnitTest", evidence / "junit"),
                                   (repo / "app/build/reports/tests/testDebugUnitTest", evidence / "html")]:
                if source.exists():
                    shutil.copytree(source, target)
        except Exception as exc:
            result["evidence_copy_error"] = str(exc)
            result["status"] = "ERROR"
        result["ended"] = stamp()
        result["elapsed_seconds"] = (result["ended"]["monotonic_ns"] - result["started"]["monotonic_ns"]) / 1e9
        if not all(result["cleanup"].get(key) is True for key in ("process_group_gone", "slot_released")):
            result["status"] = "ERROR"
        if time.monotonic() > deadline:
            result["status"] = "TIMEOUT"
        result["sealing_started"] = stamp()
        save(evidence / "result.json", result)
        artifacts = [{"path": str(p.relative_to(evidence)), "sha256": hashlib.sha256(p.read_bytes()).hexdigest()}
                     for p in sorted(evidence.rglob('*')) if p.is_file() and not p.is_symlink()]
        save(evidence / "manifest.json", {"artifacts": artifacts, "sealed": stamp()})
        # This terminal receipt follows durable native evidence and manifest sealing.
        # Keep it outside the manifest to avoid a self-referential digest.
        completed = stamp()
        completion = {"evidence_sealed": completed,
                      "total_elapsed_seconds": (completed["monotonic_ns"] - result["started"]["monotonic_ns"]) / 1e9,
                      "status": "TIMEOUT" if time.monotonic() > deadline else result["status"]}
        save(evidence / "completion.json", completion)
        if time.monotonic() > deadline and completion["status"] != "TIMEOUT":
            completion.update(status="TIMEOUT", deadline_exceeded_during_receipt=stamp())
            save(evidence / "completion.json", completion)
        result["status"] = completion["status"]
        result["completion"] = completion
        for sig, handler in old_handlers.items():
            signal.signal(sig, handler)
    print(json.dumps(result))
    return 0 if result["status"] == "PASS" else 1


if __name__ == "__main__":
    raise SystemExit(main())

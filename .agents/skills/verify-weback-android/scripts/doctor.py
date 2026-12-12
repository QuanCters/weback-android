#!/usr/bin/env python3
"""Inspect offline Compose verification prerequisites without starting Gradle."""

import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import time
from datetime import datetime, timezone


TESTS = {
    "com.weback.robot.ui.screens.DashboardCommandOutcomeScreenTest": ("ui/screens/DashboardCommandOutcomeScreenTest.kt", 5),
    "com.weback.robot.ui.screens.SimulatorSettingsPanelTest": ("ui/screens/SimulatorSettingsPanelTest.kt", 6),
    "com.weback.robot.ui.history.CleaningHistoryPanelTest": ("ui/history/CleaningHistoryPanelTest.kt", 2),
}


def capture(argv, cwd):
    env = dict(os.environ, GIT_OPTIONAL_LOCKS="0", PYTHONDONTWRITEBYTECODE="1")
    result = subprocess.run(argv, cwd=cwd, env=env, capture_output=True, text=True, timeout=15)
    if result.returncode:
        raise RuntimeError(f"{argv[0]} exited {result.returncode}: {result.stderr.strip()}")
    return (result.stdout or result.stderr).strip()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo", type=Path, default=Path(__file__).resolve().parents[4])
    parser.add_argument("--class", dest="test_class", choices=sorted(TESTS),
                        default="com.weback.robot.ui.screens.DashboardCommandOutcomeScreenTest")
    args = parser.parse_args()
    repo = args.repo.resolve()
    report = {
        "schema_version": 1,
        "utc": datetime.now(timezone.utc).isoformat(),
        "monotonic_seconds": time.monotonic(),
        "repo": str(repo),
        "test_class": args.test_class,
        "scope": "offline Debug Compose/Robolectric readiness; not G4/G5 or device acceptance",
        "checks": [],
        "file_sha256": {},
        "dependency_resolution_verified": False,
    }

    def check(name, ok, detail):
        report["checks"].append({"name": name, "ok": bool(ok), "detail": detail})

    try:
        report["git"] = {
            "head": capture(["git", "rev-parse", "HEAD"], repo),
            "tree": capture(["git", "rev-parse", "HEAD^{tree}"], repo),
            "branch": capture(["git", "branch", "--show-current"], repo),
        }
        status = capture(["git", "status", "--porcelain=v1", "--untracked-files=normal"], repo)
        report["git"]["status_porcelain"] = status.splitlines()
        check("clean_checkout", not status, "clean" if not status else "uncommitted changes are present")
        common_dir = Path(capture(["git", "rev-parse", "--git-common-dir"], repo))
        common_dir = (repo / common_dir).resolve() if not common_dir.is_absolute() else common_dir.resolve()
        report["shared_build_slot"] = str(common_dir.parent / ".gradle-slot")
    except (OSError, RuntimeError, subprocess.TimeoutExpired) as error:
        check("git_identity", False, str(error))

    source, expected_count = TESTS[args.test_class]
    required = [
        "gradlew", "gradle/wrapper/gradle-wrapper.jar", "gradle/wrapper/gradle-wrapper.properties",
        "policies/checks.json", "verification/run.py", "verification/checks/gradle_test_adapter.py",
        ".agents/skills/poteto-mode/SKILL.md", ".agents/skills/create-verification-skill/SKILL.md",
        ".agents/skills/verify-weback-android/SKILL.md",
        ".agents/skills/verify-weback-android/scripts/run_offline.py",
        "app/src/test/java/com/weback/robot/" + source,
    ]
    for relative in required:
        path = repo / relative
        exists = path.is_file()
        check("file:" + relative, exists, relative)
        if exists:
            report["file_sha256"][relative] = hashlib.sha256(path.read_bytes()).hexdigest()
    report["expected_test_count"] = expected_count
    report["test_source"] = "app/src/test/java/com/weback/robot/" + source

    try:
        registry = json.loads((repo / "policies/checks.json").read_text())
        ids = [item["id"] for item in registry["checks"] if item.get("required")]
        report["required_check_ids"] = ids
        check("policy_registry", bool(ids) and len(ids) == len(set(ids)), f"{len(ids)} required checks; canary does not execute this lane")
    except (OSError, KeyError, TypeError, json.JSONDecodeError) as error:
        check("policy_registry", False, str(error))

    java = Path(os.environ["JAVA_HOME"]) / "bin/java" if os.environ.get("JAVA_HOME") else shutil.which("java")
    try:
        version = capture([str(java), "-version"], repo) if java else ""
        report["java_version"] = version
        check("jdk_21", bool(re.search(r'version "21(?:\.|\")', version)), version.splitlines()[0] if version else "java absent")
    except (OSError, RuntimeError, subprocess.TimeoutExpired) as error:
        check("jdk_21", False, str(error))

    sdk_candidates = [Path(os.environ[key]) for key in ("ANDROID_HOME", "ANDROID_SDK_ROOT") if os.environ.get(key)]
    local_properties = repo / "local.properties"
    if local_properties.is_file():
        match = re.search(r"(?m)^sdk\.dir=(.+)$", local_properties.read_text())
        if match:
            sdk_candidates.append(Path(match.group(1).replace("\\:", ":").replace("\\ ", " ")))
    sdk_candidates.append(Path.home() / ".android/sdk")
    sdk = next((path.resolve() for path in sdk_candidates if (path / "platforms/android-35/android.jar").is_file()), None)
    report["android_sdk"] = str(sdk) if sdk else None
    check("sdk_35", sdk is not None, "platforms/android-35/android.jar must exist")

    gradle_home = Path(os.environ.get("GRADLE_USER_HOME", str(Path.home() / ".gradle"))).resolve()
    report["gradle_user_home"] = str(gradle_home)
    properties = repo / "gradle/wrapper/gradle-wrapper.properties"
    version_match = re.search(r"gradle-([0-9.]+)-bin\.zip", properties.read_text()) if properties.is_file() else None
    gradle_version = version_match.group(1) if version_match else None
    distributions = list((gradle_home / "wrapper/dists" / f"gradle-{gradle_version}-bin").glob(f"*/gradle-{gradle_version}/bin/gradle")) if gradle_version else []
    report["gradle_version"] = gradle_version
    report["gradle_cached_distributions"] = [str(path) for path in distributions]
    check("cached_gradle_distribution", bool(distributions), "wrapper distribution must be cached for --offline")
    check("dependency_cache", (gradle_home / "caches/modules-2/files-2.1").is_dir(), "cache presence is not proof all required dependencies are cached")
    robolectric = list((Path.home() / ".m2/repository/org/robolectric/android-all-instrumented").glob("*/*.jar"))
    robolectric += list((gradle_home / "caches/modules-2/files-2.1/org.robolectric/android-all-instrumented").glob("*/*/*.jar"))
    report["robolectric_android_jars"] = [str(path) for path in robolectric]
    check("cached_robolectric_android", bool(robolectric), "offline Robolectric runtime artifact must be cached")
    check("bwrap", bool(shutil.which("bwrap")), "launcher requires network namespace isolation")
    ready = all(item["ok"] for item in report["checks"])
    report["status"] = "READY_FOR_OFFLINE_CANARY" if ready else "PREREQUISITE_MISSING"
    print(json.dumps(report, indent=2))
    return 0 if ready else 1


if __name__ == "__main__":
    raise SystemExit(main())

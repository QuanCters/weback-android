#!/usr/bin/env python3
"""Exercise readiness with isolated cache layouts without starting Gradle."""
import argparse
import contextlib
import importlib.util
import io
import json
import os
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch

loader = importlib.util.spec_from_file_location("offline_doctor", Path(__file__).with_name("doctor.py"))
doctor = importlib.util.module_from_spec(loader)
loader.loader.exec_module(doctor)


class DoctorRuntimeCacheTest(unittest.TestCase):
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory(dir=ARTIFACTS)
        self.addCleanup(self.directory.cleanup)
        self.home = Path(self.directory.name)
        self.gradle = self.home / ".gradle"
        distribution = self.gradle / "wrapper/dists/gradle-8.10.2-bin/fixture/gradle-8.10.2/bin/gradle"
        distribution.parent.mkdir(parents=True)
        distribution.touch()
        (self.gradle / "caches/modules-2/files-2.1").mkdir(parents=True)
        self.sdk = self.home / "sdk"
        (self.sdk / "platforms/android-35").mkdir(parents=True)
        (self.sdk / "platforms/android-35/android.jar").touch()

    def jar(self, relative):
        path = self.home / relative
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(b"presence-only fixture; never executed")
        return path

    def run_doctor(self):
        def capture(argv, cwd):
            if argv[-1] == "-version":
                return 'openjdk version "21.0.1"'
            if "status" in argv:
                return ""
            if "--git-common-dir" in argv:
                return str(self.home / "repo/.git")
            return "fixture-git-identity"
        output = io.StringIO()
        with patch.object(Path, "home", return_value=self.home), \
             patch.dict(os.environ, GRADLE_USER_HOME=str(self.gradle), ANDROID_HOME=str(self.sdk)), \
             patch.object(doctor, "capture", side_effect=capture), \
             patch.object(doctor.shutil, "which", return_value="/fixture/executable"), \
             patch.object(sys, "argv", ["doctor", "--repo", str(REPO)]), \
             contextlib.redirect_stdout(output):
            code = doctor.main()
        return code, json.loads(output.getvalue())

    def test_gradle_only_runtime_cannot_report_ready(self):
        self.jar(".gradle/caches/modules-2/files-2.1/org.robolectric/android-all-instrumented/version/digest/runtime.jar")
        code, result = self.run_doctor()
        self.assertEqual(1, code)
        self.assertEqual("PREREQUISITE_MISSING", result["status"])
        self.assertEqual([], result["robolectric_android_jars"])
        self.assertEqual(["cached_robolectric_android"], [c["name"] for c in result["checks"] if not c["ok"]])

    def test_maven_runtime_satisfies_launcher_prerequisite(self):
        expected = self.jar(".m2/repository/org/robolectric/android-all-instrumented/version/runtime.jar")
        code, result = self.run_doctor()
        self.assertEqual(0, code)
        self.assertEqual("READY_FOR_OFFLINE_CANARY", result["status"])
        self.assertEqual([str(expected)], result["robolectric_android_jars"])

    def test_gradle_cache_does_not_enter_launcher_runtime_list(self):
        self.jar(".gradle/caches/modules-2/files-2.1/org.robolectric/android-all-instrumented/version/digest/gradle-only.jar")
        expected = self.jar(".m2/repository/org/robolectric/android-all-instrumented/version/maven-runtime.jar")
        code, result = self.run_doctor()
        self.assertEqual(0, code)
        self.assertEqual([str(expected)], result["robolectric_android_jars"])


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--artifacts", required=True, type=Path)
    options, remaining = parser.parse_known_args()
    ARTIFACTS = options.artifacts.resolve()
    ARTIFACTS.mkdir(parents=True, exist_ok=True)
    REPO = Path(__file__).resolve().parents[4]
    unittest.main(argv=[sys.argv[0], *remaining])

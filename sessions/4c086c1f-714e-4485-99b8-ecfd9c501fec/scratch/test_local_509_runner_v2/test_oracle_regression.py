#!/usr/bin/env python3
"""
Regression test suite for TEST-LOCAL-509 MAP-vs-STREAM checksum oracle selection.

Tests the actual Python reference parser/walk and compiled production Kotlin
HoslamStreamFramer + HoslamFrameDecoder driver against five required scenarios:
1. A stream ending in MAP.
2. A stream containing MAP followed by AUX and TRAJECTORY.
3. A stream containing multiple MAP frames (with trailing AUX/TRAJECTORY).
4. Multiple MAP frames sharing an additive checksum (distinct pixels, stream-order selection).
5. A stream with no MAP frames (AUX+TRAJECTORY only, and empty 0-byte stream).
"""

from __future__ import annotations

import argparse
import hashlib
import importlib.util
import json
import struct
import sys
import tempfile
import unittest
from pathlib import Path
from typing import Any

DEFAULT_REPO = Path("/home/quan/workspace/project/weback-android")
RUNNER_DIR: Path | None = None


def load_runner_module(runner_dir: Path):
    script_path = runner_dir / "run_test_local_509.py"
    spec = importlib.util.spec_from_file_location("test_local_509_runner_mod", script_path)
    if spec is None or spec.loader is None:
        raise RuntimeError(f"Unable to load runner module from {script_path}")
    mod = importlib.util.module_from_spec(spec)
    sys.modules["test_local_509_runner_mod"] = mod
    spec.loader.exec_module(mod)
    return mod


def build_frame(kind: str, body: bytes) -> tuple[bytes, int]:
    magic = {
        "MAP": b"hoslmap\0",
        "AUX": b"hoslcac\0",
        "TRAJECTORY": b"hosltraj",
    }[kind]
    total_len = 12 + len(body) + 4
    prefix = magic + struct.pack("<I", total_len) + body
    checksum = sum(prefix) & 0xFFFFFFFF
    return prefix + struct.pack("<I", checksum), checksum


def build_map_frame(width: int, height: int, pixels: bytes, meta: bytes | None = None) -> tuple[bytes, int, str]:
    assert len(pixels) == width * height
    if meta is None:
        meta = bytes(16)
    assert len(meta) == 16
    end = 36 + width * height
    aligned = (end + 3) & ~3
    pad = bytes(aligned - end)
    body = meta + struct.pack("<II", width, height) + pixels + pad
    raw, checksum = build_frame("MAP", body)
    return raw, checksum, hashlib.sha256(pixels).hexdigest()


class TestLocal509OracleSelectionRegression(unittest.TestCase):
    runner_mod: Any = None
    tmp_dir_obj: tempfile.TemporaryDirectory | None = None
    tmp_dir: Path
    classes_dir: Path
    kotlin_stdlib: Path
    verify_capture_path: Path

    @classmethod
    def setUpClass(cls) -> None:
        assert RUNNER_DIR is not None, "RUNNER_DIR must be configured"
        cls.runner_mod = load_runner_module(RUNNER_DIR)
        cls.tmp_dir_obj = tempfile.TemporaryDirectory(prefix="tl509_reg_")
        cls.tmp_dir = Path(cls.tmp_dir_obj.name)
        src_dir = cls.tmp_dir / "src"
        cls.classes_dir = cls.tmp_dir / "classes"

        jars = cls.runner_mod.find_kotlin_jars()
        cls.kotlin_stdlib = jars["kotlin-stdlib"]
        repo_info = cls.runner_mod.verify_canonical_repo_and_extract_kotlin(DEFAULT_REPO, src_dir)
        cls.verify_capture_path = repo_info["verify_capture_path"]
        cls.runner_mod.compile_kotlin_runner(repo_info["extracted_paths"], cls.classes_dir, jars)

    @classmethod
    def tearDownClass(cls) -> None:
        if cls.tmp_dir_obj is not None:
            cls.tmp_dir_obj.cleanup()

    def _run_stream(self, name: str, data: bytes) -> tuple[dict[str, Any], dict[str, Any], dict[str, Any]]:
        bin_path = self.tmp_dir / f"{name}.bin"
        vc_out = self.tmp_dir / f"{name}_vc.json"
        kt_out = self.tmp_dir / f"{name}_kt.json"
        bin_path.write_bytes(data)

        vc_rc, vc_log, vc_data = self.runner_mod.run_verify_capture_subprocess(
            self.verify_capture_path, bin_path, vc_out, private_capture=False
        )
        self.assertEqual(0, vc_rc, f"verify_capture.py failed on {name}: {vc_log}")
        assert vc_data is not None

        py_data = self.runner_mod.python_independent_walk(bin_path)
        kt_rc, kt_log, kt_data = self.runner_mod.run_kotlin_driver(
            self.classes_dir, self.kotlin_stdlib, bin_path, kt_out, "valid"
        )
        self.assertEqual(0, kt_rc, f"Kotlin driver failed on {name}: {kt_log}")
        assert kt_data is not None
        self.assertEqual("PASS", kt_data.get("status"))

        diff = self.runner_mod.differential_compare(
            vc_data, py_data, kt_data, self.runner_mod.REQUIRED_CHUNKING_STRATEGIES
        )
        self.assertEqual(0, diff["mismatch_count"], f"Differential mismatches on {name}: {diff['mismatches']}")
        return vc_data, py_data, kt_data

    @staticmethod
    def _reported_first_and_last_map_checksums(data: dict[str, Any]) -> tuple[int | None, int | None]:
        # v2 exposes explicit first_map_checksum/last_map_checksum; v1 exposed first_checksum/last_checksum
        if "last_map_checksum" in data:
            return data.get("first_map_checksum"), data.get("last_map_checksum")
        return data.get("first_checksum"), data.get("last_checksum")

    def test_1_stream_ending_in_map(self) -> None:
        map1, c1, sha1 = build_map_frame(2, 2, bytes([10, 20, 30, 40]))
        _, py_data, kt_data = self._run_stream("case1_ends_map", map1)

        py_first, py_last = self._reported_first_and_last_map_checksums(py_data)
        kt_first, kt_last = self._reported_first_and_last_map_checksums(kt_data)
        self.assertEqual(c1, py_first)
        self.assertEqual(c1, py_last)
        self.assertEqual(c1, kt_first)
        self.assertEqual(c1, kt_last)
        self.assertEqual(sha1, kt_data["final_raster_sha256"])

    def test_2_map_followed_by_aux_and_trajectory(self) -> None:
        map1, c_map, sha1 = build_map_frame(3, 2, bytes([100, 110, 120, 130, 140, 150]))
        aux1, c_aux = build_frame("AUX", b"\x01\x02\x03\x04")
        traj1, c_traj = build_frame("TRAJECTORY", bytes(range(16)))
        self.assertNotEqual(c_map, c_traj)
        self.assertNotEqual(c_map, c_aux)

        _, py_data, kt_data = self._run_stream("case2_map_aux_traj", map1 + aux1 + traj1)

        py_first, py_last = self._reported_first_and_last_map_checksums(py_data)
        kt_first, kt_last = self._reported_first_and_last_map_checksums(kt_data)
        self.assertEqual(c_map, py_first)
        self.assertEqual(c_map, py_last, "Python last_map_checksum must select MAP frame, not trailing TRAJECTORY")
        self.assertEqual(c_map, kt_first)
        self.assertEqual(c_map, kt_last, "Kotlin last_map_checksum must select MAP frame, not trailing TRAJECTORY")
        self.assertEqual(sha1, kt_data["final_raster_sha256"])
        if "last_stream_checksum" in kt_data:
            self.assertEqual(c_traj, kt_data["last_stream_checksum"])
            self.assertEqual(c_traj, py_data["last_stream_checksum"])

    def test_3_multiple_maps_followed_by_aux_and_trajectory(self) -> None:
        map1, c1, _ = build_map_frame(2, 1, bytes([1, 2]))
        aux1, _ = build_frame("AUX", b"\x00\x00\x00\x01")
        map2, c2, _ = build_map_frame(2, 1, bytes([50, 60]))
        traj1, _ = build_frame("TRAJECTORY", bytes(8))
        map3, c3, sha3 = build_map_frame(2, 2, bytes([200, 201, 202, 203]))
        aux2, _ = build_frame("AUX", b"\x00\x00\x00\x02")
        traj2, c_traj2 = build_frame("TRAJECTORY", bytes([7] * 24))
        self.assertEqual(3, len({c1, c2, c3}))
        self.assertNotEqual(c3, c_traj2)

        stream = map1 + aux1 + map2 + traj1 + map3 + aux2 + traj2
        _, py_data, kt_data = self._run_stream("case3_multi_map_tail", stream)

        py_first, py_last = self._reported_first_and_last_map_checksums(py_data)
        kt_first, kt_last = self._reported_first_and_last_map_checksums(kt_data)
        self.assertEqual(c1, py_first)
        self.assertEqual(c3, py_last)
        self.assertEqual(c1, kt_first)
        self.assertEqual(c3, kt_last)
        self.assertEqual(sha3, kt_data["final_raster_sha256"])

    def test_4_multiple_maps_sharing_additive_checksum(self) -> None:
        # Subcase A: MAP_1 and MAP_2 share identical additive checksum via permuted pixels, followed by TRAJ_tail
        pixels_a = bytes([10, 200, 30, 40])
        pixels_b = bytes([40, 30, 200, 10])  # same byte sum, different raster SHA-256
        map_a, c_shared, sha_a = build_map_frame(2, 2, pixels_a)
        map_b, c_shared_b, sha_b = build_map_frame(2, 2, pixels_b)
        self.assertEqual(c_shared, c_shared_b)
        self.assertNotEqual(sha_a, sha_b)
        aux1, _ = build_frame("AUX", b"\x05\x06\x07\x08")
        traj_tail, c_tail = build_frame("TRAJECTORY", bytes([9] * 16))
        self.assertNotEqual(c_shared, c_tail)

        _, py_data, kt_data = self._run_stream("case4a_shared_cksum", map_a + aux1 + map_b + traj_tail)
        _, py_last = self._reported_first_and_last_map_checksums(py_data)
        _, kt_last = self._reported_first_and_last_map_checksums(kt_data)
        self.assertEqual(c_shared, py_last)
        self.assertEqual(c_shared, kt_last)
        self.assertEqual(sha_b, kt_data["final_raster_sha256"])

        # Subcase B: Earlier MAP_1 has c_shared, final MAP_c has DIFFERENT checksum c_final, followed by TRAJ_tail.
        # Proves runner selects the final MAP frame by stream order and never searches arbitrary earlier frames.
        map_c, c_final, sha_c = build_map_frame(2, 2, bytes([1, 2, 3, 4]))
        self.assertNotEqual(c_shared, c_final)
        _, py_b, kt_b = self._run_stream("case4b_order_not_search", map_a + aux1 + map_c + traj_tail)
        _, py_b_last = self._reported_first_and_last_map_checksums(py_b)
        _, kt_b_last = self._reported_first_and_last_map_checksums(kt_b)
        self.assertEqual(c_final, py_b_last)
        self.assertEqual(c_final, kt_b_last)
        self.assertNotEqual(c_shared, kt_b_last)
        self.assertEqual(sha_c, kt_b["final_raster_sha256"])

    def test_5_stream_with_no_map_frames_fails_map_oracle(self) -> None:
        aux1, _ = build_frame("AUX", b"\x11\x22\x33\x44")
        traj1, _ = build_frame("TRAJECTORY", bytes([0x33] * 16))

        for label, payload in (("no_map_aux_traj", aux1 + traj1), ("empty_0_bytes", b"")):
            bin_path = self.tmp_dir / f"{label}.bin"
            vc_out = self.tmp_dir / f"{label}_vc.json"
            kt_out = self.tmp_dir / f"{label}_kt.json"
            bin_path.write_bytes(payload)

            vc_rc, _, _ = self.runner_mod.run_verify_capture_subprocess(
                self.verify_capture_path, bin_path, vc_out, private_capture=False
            )
            self.assertNotEqual(0, vc_rc, f"verify_capture.py must reject 0-MAP stream {label}")

            with self.assertRaises(ValueError):
                self.runner_mod.python_independent_walk(bin_path)

            kt_rc, _, kt_data = self.runner_mod.run_kotlin_driver(
                self.classes_dir, self.kotlin_stdlib, bin_path, kt_out, "valid"
            )
            self.assertNotEqual(0, kt_rc, f"Kotlin driver must fail 0-MAP stream {label}")
            assert kt_data is not None
            self.assertEqual("FAIL", kt_data.get("status"))


def main() -> int:
    global RUNNER_DIR
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--runner-dir", type=Path, required=True)
    args, remaining = parser.parse_known_args()
    RUNNER_DIR = args.runner_dir.resolve()
    suite = unittest.defaultTestLoader.loadTestsFromTestCase(TestLocal509OracleSelectionRegression)
    runner = unittest.TextTestRunner(verbosity=2)
    result = runner.run(suite)
    return 0 if result.wasSuccessful() else 1


if __name__ == "__main__":
    sys.exit(main())

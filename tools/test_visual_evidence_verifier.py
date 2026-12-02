import hashlib
from pathlib import Path
import struct
import sys
import tempfile
import unittest

TOOLS_DIR = Path(__file__).resolve().parent
if str(TOOLS_DIR) not in sys.path:
    sys.path.insert(0, str(TOOLS_DIR))

from visual_evidence_verifier import PNG_SIG, validate_capture_record


def write_fake_png(path: Path, width: int, height: int) -> str:
    ihdr = struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0)
    data = PNG_SIG + struct.pack(">I", len(ihdr)) + b"IHDR" + ihdr + b"\x00\x00\x00\x00"
    path.write_bytes(data)
    return hashlib.sha256(data).hexdigest()


def write_xml(path: Path, xml_body: str) -> str:
    path.write_text(xml_body, encoding="utf-8")
    return hashlib.sha256(xml_body.encode("utf-8")).hexdigest()


class VisualEvidenceVerifierTest(unittest.TestCase):
    def setUp(self) -> None:
        self._tmp = tempfile.TemporaryDirectory()
        self.root = Path(self._tmp.name)

    def tearDown(self) -> None:
        self._tmp.cleanup()

    def _base_record(self, png_name: str, xml_name: str, png_sha: str, xml_sha: str) -> dict:
        return {
            "id": "CAP-TEST",
            "expected_package": "com.weback.robot.local",
            "focused_window_package": "com.weback.robot.local",
            "expected_screen": "MAP",
            "expected_nodes": [
                "Trình xem bản đồ cục bộ chỉ đọc",
                "Dừng quan sát trực tiếp",
            ],
            "expected_locale": "vi",
            "actual_locale": "vi-VN",
            "expected_orientation": "landscape",
            "expected_font_scale": 2.0,
            "actual_font_scale": 2.0,
            "overlay_clean": True,
            "png_captured_epoch": 1733140000.0,
            "xml_captured_epoch": 1733140001.5,
            "candidate_commit": "5ddb16828f05e959a877cdb2e75823f93f786d15",
            "candidate_tree": "ec342cd8384801ea7830adf6837cb598cd6a8cae",
            "expected_apk_sha256": "d55c016f597d12ae9727afbd5351a38f5584e185a6368ed653feea4a00dad30b",
            "device_apk_sha256": "d55c016f597d12ae9727afbd5351a38f5584e185a6368ed653feea4a00dad30b",
            "png_path": png_name,
            "xml_path": xml_name,
            "png_sha256": png_sha,
            "xml_sha256": xml_sha,
        }

    def test_accepts_valid_map_landscape_capture(self) -> None:
        png_sha = write_fake_png(self.root / "map.png", 2340, 1080)
        xml_sha = write_xml(
            self.root / "map.xml",
            '<hierarchy rotation="1">'
            '<node package="com.weback.robot.local" text="Trình xem bản đồ cục bộ chỉ đọc" bounds="[100,72][900,240]" />'
            '<node package="com.weback.robot.local" text="Dừng quan sát trực tiếp" bounds="[268,264][1127,408]" />'
            "</hierarchy>",
        )
        res = validate_capture_record(self._base_record("map.png", "map.xml", png_sha, xml_sha), self.root)
        self.assertTrue(res.passed, msg=f"Unexpected errors: {res.errors}")
        self.assertEqual("MAP", res.detected_screen)

    def test_negative_rejects_dashboard_when_map_expected(self) -> None:
        png_sha = write_fake_png(self.root / "bad_map.png", 2340, 1080)
        xml_sha = write_xml(
            self.root / "bad_map.xml",
            '<hierarchy rotation="1">'
            '<node package="com.weback.robot.local" text="Điều khiển rô-bốt WeBack" bounds="[129,108][1312,228]" />'
            '<node package="com.weback.robot.local" text="NGOẠI TUYẾN" bounds="[183,325][680,410]" />'
            '<node package="com.weback.robot.local" text="Xem lịch sử mẫu" bounds="[165,800][828,960]" />'
            "</hierarchy>",
        )
        res = validate_capture_record(self._base_record("bad_map.png", "bad_map.xml", png_sha, xml_sha), self.root)
        self.assertFalse(res.passed)
        self.assertEqual("DASHBOARD", res.detected_screen)
        self.assertTrue(any("Screen identity mismatch" in e for e in res.errors))

    def test_negative_rejects_foreign_package_overlay_scale_locale_and_apk_mismatch(self) -> None:
        png_sha = write_fake_png(self.root / "diag.png", 1080, 2340)
        xml_sha = write_xml(
            self.root / "diag.xml",
            '<hierarchy rotation="0">'
            '<node package="com.github.android" text="No verification requests found" bounds="[10,10][900,500]" />'
            "</hierarchy>",
        )
        rec = self._base_record("diag.png", "diag.xml", png_sha, xml_sha)
        rec.update(
            {
                "expected_screen": "DIAGNOSTICS",
                "expected_nodes": ["Chép tóm tắt"],
                "actual_locale": "en-US",
                "actual_font_scale": 1.0,
                "overlay_clean": False,
                "device_apk_sha256": "0" * 64,
            }
        )
        res = validate_capture_record(rec, self.root)
        self.assertFalse(res.passed)
        joined = "\n".join(res.errors)
        for token in ("Package mismatch", "APK digest mismatch", "PNG orientation mismatch", "Font scale mismatch", "Locale mismatch", "overlay_clean must be explicitly true"):
            self.assertIn(token, joined)

    def test_negative_fails_closed_when_provenance_or_hierarchy_fields_omitted(self) -> None:
        png_sha = write_fake_png(self.root / "empty.png", 2340, 1080)
        xml_sha = write_xml(self.root / "empty.xml", "<hierarchy />")
        rec = self._base_record("empty.png", "empty.xml", png_sha, xml_sha)
        for key in ("candidate_tree", "png_sha256", "xml_sha256", "png_captured_epoch", "xml_captured_epoch", "focused_window_package", "overlay_clean"):
            rec.pop(key)
        res = validate_capture_record(rec, self.root)
        self.assertFalse(res.passed)
        joined = "\n".join(res.errors)
        for expected_err in (
            "Invalid or missing candidate_tree",
            "Missing or invalid png_sha256",
            "Missing or invalid xml_sha256",
            "Missing required png_captured_epoch",
            "UI hierarchy contains zero target-package nodes",
            "Missing required focused_window_package",
            "overlay_clean must be explicitly true",
            "Missing XML <hierarchy rotation='...'> attribute",
            "Missing or non-visible expected UI node",
        ):
            self.assertIn(expected_err, joined)


if __name__ == "__main__":
    unittest.main()

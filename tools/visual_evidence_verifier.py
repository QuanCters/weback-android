#!/usr/bin/env python3
"""
Campaign Visual Evidence Verifier (Stdlib-only).

Prevents physical-device UAT evidence from being accepted when actual screen identity,
target package, required nodes, locale, orientation, font scale, overlay cleanliness,
screenshot/XML provenance, candidate commit, or installed APK digest mismatches the
intended scenario.
"""
from __future__ import annotations

import argparse
from dataclasses import dataclass, field
import hashlib
import json
from pathlib import Path
import re
import struct
import sys
import xml.etree.ElementTree as ET
from typing import Any, Optional

HEX40_RE = re.compile(r"^[0-9a-fA-F]{40}$")
HEX64_RE = re.compile(r"^[0-9a-fA-F]{64}$")
BOUNDS_RE = re.compile(r"^\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]$")
PNG_SIG = b"\x89PNG\r\n\x1a\n"

ALLOWED_SYSTEM_IDS = {
    "android:id/statusBarBackground",
    "android:id/navigationBarBackground",
}

SCREEN_MARKERS: dict[str, dict[str, tuple[str, ...]]] = {
    "DASHBOARD": {
        "any_of": (
            "Điều khiển rô-bốt WeBack",
            "WeBack Simulator Robot",
            "WeBack Robot Control",
            "WeBack Robot Local Map",
            "WeBack Robot Pilot",
            "Trạng thái rô-bốt",
            "Robot Telemetry",
            "Xem lịch sử mẫu",
            "View Sample History",
        ),
        "forbid": (
            "Trình xem bản đồ cục bộ chỉ đọc",
            "Local Read-Only Map Viewer",
            "Lý do kết thúc",
            "Terminal reason",
            "Chuẩn bị thí điểm chỉ đọc",
        ),
    },
    "MAP": {
        "any_of": (
            "Trình xem bản đồ cục bộ chỉ đọc",
            "Local Read-Only Map Viewer",
            "Chưa nhận được bản đồ raster hợp lệ",
            "No valid map raster received",
            "Dừng quan sát trực tiếp",
            "Stop Live",
            "Thu phóng:",
            "Zoom:",
        ),
        "forbid": (
            "Lý do kết thúc",
            "Terminal reason",
            "Xem lịch sử mẫu",
            "Chuẩn bị thí điểm chỉ đọc",
        ),
    },
    "DIAGNOSTICS": {
        "any_of": (
            "Chép tóm tắt",
            "Copy summary",
            "Xuất chi tiết",
            "Export details",
            "Lý do kết thúc",
            "Terminal reason",
        ),
        "forbid": (
            "Trình xem bản đồ cục bộ chỉ đọc",
            "Local Read-Only Map Viewer",
            "Xem lịch sử mẫu",
        ),
    },
    "PILOT_SHEET": {
        "any_of": (
            "Chuẩn bị thí điểm chỉ đọc",
            "Pilot Readiness",
            "Bản thí điểm",
            "OFFLINE_DEFAULT",
        ),
        "forbid": (),
    },
}

LOCALE_MARKERS: dict[str, tuple[str, ...]] = {
    "vi": (
        "Điều khiển",
        "NGOẠI TUYẾN",
        "Trình xem bản đồ",
        "Chẩn đoán",
        "Về bản đồ",
        "Chép tóm tắt",
        "Dừng quan sát",
        "Chuẩn bị thí điểm",
    ),
    "en": (
        "Robot Telemetry",
        "OFFLINE",
        "Local Read-Only Map Viewer",
        "Diagnostics",
        "Back to Map",
        "Copy summary",
        "Stop Live",
        "Simulator Mode",
    ),
}


@dataclass
class VerificationResult:
    passed: bool
    detected_screen: str
    detected_packages: list[str]
    png_dimensions: Optional[tuple[int, int]]
    xml_rotation: Optional[int]
    errors: list[str] = field(default_factory=list)


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        while True:
            chunk = f.read(65536)
            if not chunk:
                break
            h.update(chunk)
    return h.hexdigest()


def parse_png_dimensions(png_path: Path) -> tuple[int, int]:
    data = png_path.read_bytes()
    if len(data) < 24 or data[:8] != PNG_SIG or data[12:16] != b"IHDR":
        raise ValueError(f"Invalid PNG header: {png_path}")
    width, height = struct.unpack(">II", data[16:24])
    if width <= 0 or height <= 0:
        raise ValueError(f"Invalid PNG dimensions {width}x{height}: {png_path}")
    return width, height


def parse_bounds(raw: str) -> Optional[tuple[int, int, int, int]]:
    m = BOUNDS_RE.match(raw or "")
    if not m:
        return None
    return int(m.group(1)), int(m.group(2)), int(m.group(3)), int(m.group(4))


def collect_xml_facts(xml_path: Path) -> tuple[Optional[int], set[str], list[dict[str, Any]]]:
    tree = ET.parse(xml_path)
    root = tree.getroot()
    rot_raw = root.attrib.get("rotation")
    rotation = int(rot_raw) if rot_raw is not None and rot_raw.isdigit() else None
    packages: set[str] = set()
    nodes: list[dict[str, Any]] = []
    for elem in root.iter("node"):
        pkg = elem.attrib.get("package", "")
        res_id = elem.attrib.get("resource-id", "")
        text = elem.attrib.get("text", "")
        desc = elem.attrib.get("content-desc", "")
        bounds = parse_bounds(elem.attrib.get("bounds", ""))
        if pkg and res_id not in ALLOWED_SYSTEM_IDS:
            packages.add(pkg)
        nodes.append(
            {
                "package": pkg,
                "resource_id": res_id,
                "text": text,
                "content_desc": desc,
                "bounds": bounds,
            }
        )
    return rotation, packages, nodes


def classify_screen(nodes: list[dict[str, Any]]) -> str:
    corpus = " | ".join(
        part
        for n in nodes
        for part in (n["text"], n["content_desc"])
        if part
    )
    matches: list[str] = []
    for screen, rules in SCREEN_MARKERS.items():
        if any(m in corpus for m in rules["any_of"]) and not any(
            f in corpus for f in rules["forbid"]
        ):
            matches.append(screen)
    if len(matches) == 1:
        return matches[0]
    # Tie-breaker when Diagnostics button on MapScreen isn't conflicted:
    for screen in ("DIAGNOSTICS", "PILOT_SHEET", "MAP", "DASHBOARD"):
        if screen in matches:
            return screen
    return "UNKNOWN"


def validate_capture_record(record: dict[str, Any], base_dir: Optional[Path] = None) -> VerificationResult:
    errors: list[str] = []
    root_dir = base_dir or Path.cwd()

    # 1. Commit & APK provenance format and equality
    cand_sha = str(record.get("candidate_commit", ""))
    tree_sha = str(record.get("candidate_tree", ""))
    exp_apk = str(record.get("expected_apk_sha256", ""))
    dev_apk = str(record.get("device_apk_sha256", ""))
    if not HEX40_RE.match(cand_sha):
        errors.append(f"Invalid candidate_commit: '{cand_sha}'")
    if not HEX40_RE.match(tree_sha):
        errors.append(f"Invalid or missing candidate_tree: '{tree_sha}'")
    if not HEX64_RE.match(exp_apk):
        errors.append(f"Invalid expected_apk_sha256: '{exp_apk}'")
    if not HEX64_RE.match(dev_apk):
        errors.append(f"Invalid device_apk_sha256: '{dev_apk}'")
    elif HEX64_RE.match(exp_apk) and exp_apk.lower() != dev_apk.lower():
        errors.append(f"APK digest mismatch: expected '{exp_apk}', device has '{dev_apk}'")

    # 2. Required files & hashes
    png_rel = record.get("png_path")
    xml_rel = record.get("xml_path")
    if not png_rel or not xml_rel:
        return VerificationResult(False, "UNKNOWN", [], None, None, errors + ["Missing png_path or xml_path"])

    png_path = (root_dir / png_rel) if not Path(png_rel).is_absolute() else Path(png_rel)
    xml_path = (root_dir / xml_rel) if not Path(xml_rel).is_absolute() else Path(xml_rel)

    png_dims: Optional[tuple[int, int]] = None
    exp_png_sha = str(record.get("png_sha256", ""))
    if not HEX64_RE.match(exp_png_sha):
        errors.append(f"Missing or invalid png_sha256: '{exp_png_sha}'")
    if not png_path.is_file() or png_path.stat().st_size == 0:
        errors.append(f"Missing or empty PNG: {png_path}")
    else:
        try:
            png_dims = parse_png_dimensions(png_path)
        except Exception as e:
            errors.append(str(e))
        if HEX64_RE.match(exp_png_sha):
            actual_png_sha = sha256_file(png_path)
            if actual_png_sha.lower() != exp_png_sha.lower():
                errors.append(f"PNG SHA-256 mismatch: expected {exp_png_sha}, actual {actual_png_sha}")

    rotation: Optional[int] = None
    packages: set[str] = set()
    nodes: list[dict[str, Any]] = []
    exp_xml_sha = str(record.get("xml_sha256", ""))
    if not HEX64_RE.match(exp_xml_sha):
        errors.append(f"Missing or invalid xml_sha256: '{exp_xml_sha}'")
    if not xml_path.is_file() or xml_path.stat().st_size == 0:
        errors.append(f"Missing or empty XML: {xml_path}")
    else:
        try:
            rotation, packages, nodes = collect_xml_facts(xml_path)
        except Exception as e:
            errors.append(f"Invalid XML '{xml_path}': {e}")
        if HEX64_RE.match(exp_xml_sha):
            actual_xml_sha = sha256_file(xml_path)
            if actual_xml_sha.lower() != exp_xml_sha.lower():
                errors.append(f"XML SHA-256 mismatch: expected {exp_xml_sha}, actual {actual_xml_sha}")

    # 3. Timestamp provenance sync (fail closed if missing)
    png_ts = record.get("png_captured_epoch")
    xml_ts = record.get("xml_captured_epoch")
    max_skew = float(record.get("max_timestamp_skew_seconds", 10.0))
    if png_ts is None or xml_ts is None or isinstance(png_ts, bool) or isinstance(xml_ts, bool):
        errors.append("Missing required png_captured_epoch or xml_captured_epoch provenance timestamps")
    else:
        if abs(float(xml_ts) - float(png_ts)) > max_skew:
            errors.append(f"Screenshot/XML capture skew {abs(float(xml_ts) - float(png_ts)):.2f}s > {max_skew}s")

    # 4. Target package & foreign window/overlay check (fail closed)
    expected_pkg = str(record.get("expected_package", ""))
    if not expected_pkg:
        errors.append("Missing expected_package")
    else:
        if not packages:
            errors.append("UI hierarchy contains zero target-package nodes")
        else:
            if expected_pkg not in packages:
                errors.append(f"Package mismatch: expected '{expected_pkg}', found {sorted(packages)}")
            foreign = sorted(p for p in packages if p != expected_pkg)
            if foreign:
                errors.append(f"Unexpected foreign package nodes present in UI hierarchy: {foreign}")
    focused_pkg = record.get("focused_window_package")
    if not focused_pkg:
        errors.append("Missing required focused_window_package")
    elif expected_pkg and focused_pkg != expected_pkg:
        errors.append(f"Focused window package mismatch: expected '{expected_pkg}', got '{focused_pkg}'")

    if record.get("overlay_detected") is True or record.get("overlay_clean") is not True:
        errors.append("Visual cleanliness failed: overlay_clean must be explicitly true and overlay_detected must not be true")

    # 5. Orientation consistency (PNG dimensions + XML rotation, both mandatory)
    expected_orient = str(record.get("expected_orientation", "")).lower()
    if expected_orient not in ("portrait", "landscape"):
        errors.append(f"Unsupported expected_orientation: '{expected_orient}'")
    else:
        if png_dims is not None:
            w, h = png_dims
            actual_png_orient = "landscape" if w > h else "portrait"
            if actual_png_orient != expected_orient:
                errors.append(f"PNG orientation mismatch: expected {expected_orient}, got {actual_png_orient} ({w}x{h})")
        if rotation is None:
            errors.append("Missing XML <hierarchy rotation='...'> attribute")
        else:
            actual_xml_orient = "landscape" if rotation in (1, 3) else "portrait"
            if actual_xml_orient != expected_orient:
                errors.append(f"XML rotation orientation mismatch: expected {expected_orient}, got {actual_xml_orient} (rotation={rotation})")

    # 6. Font scale & locale checks
    exp_scale = record.get("expected_font_scale")
    act_scale = record.get("actual_font_scale")
    if exp_scale is None or act_scale is None:
        errors.append("Missing expected_font_scale or actual_font_scale")
    elif abs(float(act_scale) - float(exp_scale)) > 0.01:
        errors.append(f"Font scale mismatch: expected {exp_scale}, actual {act_scale}")

    exp_locale = str(record.get("expected_locale", "")).lower()
    act_locale = str(record.get("actual_locale", "")).lower()
    if not exp_locale or not act_locale:
        errors.append("Missing expected_locale or actual_locale")
    else:
        exp_lang = exp_locale.split("-")[0].split("_")[0]
        act_lang = act_locale.split("-")[0].split("_")[0]
        if exp_lang != act_lang:
            errors.append(f"Locale mismatch: expected '{exp_locale}', actual '{act_locale}'")
        if nodes and exp_lang in LOCALE_MARKERS:
            corpus = " | ".join(p for n in nodes for p in (n["text"], n["content_desc"]) if p)
            if not any(m in corpus for m in LOCALE_MARKERS[exp_lang]):
                errors.append(f"Locale UI text mismatch: no '{exp_lang}' markers found in UI hierarchy")

    # 7. Screen identity & expected screen-specific UI nodes with on-screen bounds
    expected_screen = str(record.get("expected_screen", "")).upper()
    detected_screen = classify_screen(nodes) if nodes else "UNKNOWN"
    if not expected_screen:
        errors.append("Missing expected_screen")
    elif detected_screen != expected_screen:
        errors.append(f"Screen identity mismatch: expected '{expected_screen}', detected '{detected_screen}'")

    expected_nodes = record.get("expected_nodes", [])
    if not isinstance(expected_nodes, list) or len(expected_nodes) == 0:
        errors.append("expected_nodes must be a non-empty list of required screen markers")
    else:
        for req_text in expected_nodes:
            matched_visible = False
            for n in nodes:
                if req_text in (n["text"] or "") or req_text in (n["content_desc"] or ""):
                    b = n["bounds"]
                    if b is not None:
                        x1, y1, x2, y2 = b
                        if x2 > x1 and y2 > y1:
                            if png_dims is None or (x1 < png_dims[0] and y1 < png_dims[1] and x2 > 0 and y2 > 0):
                                matched_visible = True
                                break
            if not matched_visible:
                errors.append(f"Missing or non-visible expected UI node: '{req_text}'")

    return VerificationResult(
        passed=len(errors) == 0,
        detected_screen=detected_screen,
        detected_packages=sorted(packages),
        png_dimensions=png_dims,
        xml_rotation=rotation,
        errors=errors,
    )


def main() -> int:
    parser = argparse.ArgumentParser(description="Validate captured Android UAT visual evidence manifest")
    parser.add_argument("--manifest", required=True, help="Path to JSON capture manifest (single record or list of records)")
    parser.add_argument("--base-dir", default=".", help="Base directory for relative paths")
    args = parser.parse_args()

    payload = json.loads(Path(args.manifest).read_text(encoding="utf-8"))
    records = payload["captures"] if isinstance(payload, dict) and "captures" in payload else (
        payload if isinstance(payload, list) else [payload]
    )
    base_dir = Path(args.base_dir)
    all_ok = True
    for idx, rec in enumerate(records):
        name = rec.get("id", f"record[{idx}]")
        res = validate_capture_record(rec, base_dir=base_dir)
        status = "PASS" if res.passed else "FAIL"
        print(f"[{status}] {name}: screen={res.detected_screen} pkgs={res.detected_packages} dims={res.png_dimensions} rot={res.xml_rotation}")
        for err in res.errors:
            print(f"    [-] {err}")
        if not res.passed:
            all_ok = False
    return 0 if all_ok else 1


if __name__ == "__main__":
    sys.exit(main())

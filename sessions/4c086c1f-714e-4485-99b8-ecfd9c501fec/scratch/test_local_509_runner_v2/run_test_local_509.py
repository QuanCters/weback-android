#!/usr/bin/env python3
"""
Isolated External Owner Verification Runner v2 for TEST-LOCAL-509 (Stage L02B-H-FIX).

Fixes the final-checksum oracle selection defect from v1 by explicitly selecting the
first and last validated MAP frame checksums (`first_map_checksum` / `last_map_checksum`)
by frame kind and stream order, while separately tracking stream-wide checksum validity
(`all_frame_checksums_valid`) and per-frame differential parity.

Exit codes:
  0 -> PASS
  1 -> FAIL
  2 -> NOT_RUN (e.g., private capture path omitted or absent in private mode)
"""

from __future__ import annotations

import argparse
import collections
import hashlib
import json
import os
import shutil
import struct
import subprocess
import sys
import tempfile
from pathlib import Path
from typing import Any

RUNNER_VERSION = "2.0.0"
DEFAULT_REPO = Path("/home/quan/workspace/project/weback-android")
CANONICAL_MAIN_SHA = "f36eece7a19a4d3d1017fd88c29756f534d1e74a"
CANONICAL_TREE_SHA = "70af6aba3fb34a9b24626b7b1a91acab05976f2c"
VERIFY_CAPTURE_SHA256 = "3d824265c2a07b5eb42c8941234fedd9f3ad6f343c6d58d0d9a2e3dc7ab09e3a"

MAX_FRAME = 2 * 1024 * 1024
MAGICS = {
    b"hoslmap\0": "MAP",
    b"hoslcac\0": "AUX",
    b"hosltraj": "TRAJECTORY",
}

REQUIRED_CHUNKING_STRATEGIES = [
    "single_coalesced",
    "fixed_1_byte",
    "fixed_7_byte",
    "fixed_12_byte",
    "reusable_mutated_17_byte",
    "seeded_prng_1337_small",
    "seeded_prng_509_mixed",
]

E002_ORACLE = {
    "sha256": "f31a89d74346ec7f9d5e74970d454cd69c3a66759dff907d6150cfaeeb41358a",
    "bytes_consumed": 4602152,
    "total_frames": 230,
    "counts": {"MAP": 77, "AUX": 77, "TRAJECTORY": 76},
    "dimensions": {"278x213": 28, "278x214": 49},
    "padding": {"0": 49, "2": 28},
    "unique_rasters": 73,
    "first_raster_sha256": "68b8eded37f3c157e8741579c19e4e2fde3e7000c732a4ebcc096ae8d12e3037",
    "final_raster_sha256": "cdd52f8227a4143cae9278ceb9dde3458b4ace979b777f9d1869c07e51148acb",
    "first_map_checksum": 9293083,
    "last_map_checksum": 9343415,
}

PINNED_PRODUCTION_KOTLIN = [
    (
        "app/src/main/java/com/weback/robot/domain/map/HoslamFrame.kt",
        "47150d15ee96658abec155e12f5f07233673675d",
        "a018d0d364dbe67a00d79e9c1fc663f0c938ac9ffa9d8059e2ce37ef4e7d536b",
    ),
    (
        "app/src/main/java/com/weback/robot/domain/map/HoslamFrameKind.kt",
        "d061899839571df443040483a98376d2b79b0c05",
        "c58f8b7c0df85f7b3e0068848104c03b999a7f7dbf06049df7d29ccbe5500a75",
    ),
    (
        "app/src/main/java/com/weback/robot/domain/map/LocalCodecError.kt",
        "181345b6e7f05d8cefe494efba26dbe8c0399464",
        "29bdf1469468d7dcf05b431d25a01aa4fd98bdf4e583446164fe96a6426538b3",
    ),
    (
        "app/src/main/java/com/weback/robot/domain/map/RasterSnapshot.kt",
        "e7621ddcb54b9e66af1db36f5760e917e004ef77",
        "fd654905f07230ba673bc1b036bd3882687bf1676c5b3b654114770105f2e0b9",
    ),
    (
        "app/src/main/java/com/weback/robot/domain/map/RawHoslamFrame.kt",
        "d9bcac8b9378db51056fe0241e664de6f41616dd",
        "ea2e98da5661f0659fc4d4db80740bc9ad6299868feb08f06d334b2bb2a0b6ac",
    ),
    (
        "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamByteUtils.kt",
        "ee0805552ede6597396d1c7d89024e8eb7ff1641",
        "9700a3dd1d0dbdf30b6802f4b6c78ed32a3af6924e5f86dba6c6df24cbc27180",
    ),
    (
        "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamDecodeResult.kt",
        "08fb8abe06851d50eaae3624a8e24d7849cb8429",
        "2be24aa14b22fccbd252a6ba7b3dc8fd1db44b16a13da148acfb50c8324ed2ef",
    ),
    (
        "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFeedResult.kt",
        "208cff73f588707ae070eb53a28e88c19288e1cb",
        "20145fafc31672d78a76451c6e51682a1f3217b6c0ae895e45b4e1057b8b1037",
    ),
    (
        "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFinishResult.kt",
        "98c335f2aa0a27d57b538b5ed2a688737c9a3abf",
        "aae01c5866a80a8827d44fc5aaa23c775bf5575045fdf34f3308d11b9dcdb21b",
    ),
    (
        "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFrameDecoder.kt",
        "a70e85d587bbe2e6843c441af317214fc06c872f",
        "2f1734d6c1fcf49815c84ce1f975ba5574457092b212c9b6e721b0b55f2a8303",
    ),
    (
        "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamStreamFramer.kt",
        "8748fcad6a8d230d43d1477a1c2eef12c76a288c",
        "9addde184ae3942b679c9ba2c4784fe24a9fe9fb1ac666e9f77c542f839405d6",
    ),
]

PINNED_SYNTHETIC_FIXTURES = {
    "valid_mixed.bin": (220, "631aa7fabc331da5b9245a193a4f00c0a242096e487db96dfca2707835a46fe5"),
    "bad_checksum.bin": (44, "47c0c4c613ddf1ac444c8fee89234fcec7d6236efd95c64c60cd7e3a791f5c82"),
    "bad_padding.bin": (44, "197a8fb2ccc787dfa6ae9018cb060ab399ecab8c277c4bc507384dd8eb6d74d7"),
    "truncated.bin": (43, "73bfe975102a62cac5e14fb2012e0176d36de4d08560bf3923760faa8e701743"),
    "oversized_header.bin": (12, "9a27de4e74dca8188e505429a0abaf0e67bf8e46a5c8f91ce6de88ea3c4b9890"),
    "unknown_magic.bin": (16, "afa798ad53b0e767064ac78da97455039e5f98db0c2777eb518c7bb4e95e6431"),
    "zero_width.bin": (40, "40996e4c94c3a2d4f25cbdb24bc0f3b677b8bd5cee666329d602b5e749dc842c"),
    "manifest.json": (2140, "a7adc22e4a639f9e6a3f5e2b0c4e97b2e39821fd47e9ae86ab7e5f73ec5bec93"),
}

EXPECTED_NEGATIVE_KOTLIN_ERRORS = {
    "bad_checksum.bin": ("framer_feed", "InvalidChecksum", {"frame_start_offset": "0"}),
    "bad_padding.bin": ("decoder_decode", "InvalidPadding", {"frame_start_offset": "0"}),
    "truncated.bin": (
        "framer_finish",
        "TruncatedFrame",
        {"frame_start_offset": "0", "bytes_read_in_frame": "43"},
    ),
    "oversized_header.bin": (
        "framer_feed",
        "FrameTooLarge",
        {"frame_start_offset": "0", "declared_length": "2097153"},
    ),
    "unknown_magic.bin": ("framer_feed", "InvalidMagic", {"frame_start_offset": "0"}),
    "zero_width.bin": (
        "decoder_decode",
        "InvalidDimensions",
        {"frame_start_offset": "0", "width": "0", "height": "1"},
    ),
}

PINNED_COMPILER_JARS = {
    "kotlin-compiler-embeddable": (
        "org.jetbrains.kotlin/kotlin-compiler-embeddable/2.1.21/*/kotlin-compiler-embeddable-2.1.21.jar",
        "67a2e3673765f097725608cc7c843b0d8fdd94bd9af41327211361614aa57d49",
    ),
    "kotlin-stdlib": (
        "org.jetbrains.kotlin/kotlin-stdlib/2.1.21/*/kotlin-stdlib-2.1.21.jar",
        "263bdc679e1f62012db7b091796279b6d71cf36f4797a98ff1ace05835f201c8",
    ),
    "kotlin-script-runtime": (
        "org.jetbrains.kotlin/kotlin-script-runtime/2.1.21/*/kotlin-script-runtime-2.1.21.jar",
        "d8221f445854f30ac92c248d543609e0ecb5d85bb5ba34c043684b013cb5b897",
    ),
    "kotlin-reflect": (
        "org.jetbrains.kotlin/kotlin-reflect/1.6.10/*/kotlin-reflect-1.6.10.jar",
        "3277ac102ae17aad10a55abec75ff5696c8d109790396434b496e75087854203",
    ),
    "kotlin-daemon-embeddable": (
        "org.jetbrains.kotlin/kotlin-daemon-embeddable/2.1.21/*/kotlin-daemon-embeddable-2.1.21.jar",
        "9401effd82de8606df3289308a275cc1d3573768665ca5edd09dc319c71715f4",
    ),
    "trove4j": (
        "org.jetbrains.intellij.deps/trove4j/1.0.20200330/*/trove4j-1.0.20200330.jar",
        "c5fd725bffab51846bf3c77db1383c60aaaebfe1b7fe2f00d23fe1b7df0a439d",
    ),
    "kotlinx-coroutines-core-jvm": (
        "org.jetbrains.kotlinx/kotlinx-coroutines-core-jvm/1.8.0/*/kotlinx-coroutines-core-jvm-1.8.0.jar",
        "9860906a1937490bf5f3b06d2f0e10ef451e65b95b269f22daf68a3d1f5065c5",
    ),
    "annotations": (
        "org.jetbrains/annotations/13.0/*/annotations-13.0.jar",
        "ace2a10dc8e2d5fd34925ecac03e4988b2c0f851650c94b8cef49ba1bd111478",
    ),
}


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def sha256_file_stream(path: Path) -> tuple[str, int]:
    digest = hashlib.sha256()
    total = 0
    with path.open("rb") as fh:
        while True:
            chunk = fh.read(65536)
            if not chunk:
                break
            digest.update(chunk)
            total += len(chunk)
    return digest.hexdigest(), total


def git_stdout(repo: Path, args: list[str]) -> str:
    proc = subprocess.run(
        ["git", "-C", str(repo), *args],
        capture_output=True,
        text=True,
        check=True,
    )
    return proc.stdout.strip()


def git_show_bytes(repo: Path, spec: str) -> bytes:
    proc = subprocess.run(
        ["git", "-C", str(repo), "show", spec],
        capture_output=True,
        check=True,
    )
    return proc.stdout


def find_kotlin_jars() -> dict[str, Path]:
    gradle_home = Path(os.environ.get("GRADLE_USER_HOME", str(Path.home() / ".gradle")))
    cache_root = gradle_home / "caches/modules-2/files-2.1"
    if not cache_root.is_dir():
        raise RuntimeError(f"Gradle module cache directory missing: {cache_root}")

    resolved: dict[str, Path] = {}
    for name, (glob_pat, expected_sha) in PINNED_COMPILER_JARS.items():
        matches = sorted(cache_root.glob(glob_pat))
        if not matches:
            raise RuntimeError(f"Missing pinned compiler jar {name} ({glob_pat}) in {cache_root}")
        jar_path = matches[0]
        actual_sha, _ = sha256_file_stream(jar_path)
        if actual_sha != expected_sha:
            raise RuntimeError(
                f"Compiler jar SHA-256 mismatch for {name}: {actual_sha} != {expected_sha}"
            )
        resolved[name] = jar_path
    return resolved


def verify_canonical_repo_and_extract_kotlin(repo: Path, src_dir: Path) -> dict[str, Any]:
    if not (repo / ".git").exists():
        raise RuntimeError(f"Not a git repository: {repo}")

    commit_type = git_stdout(repo, ["cat-file", "-t", CANONICAL_MAIN_SHA])
    if commit_type != "commit":
        raise RuntimeError(f"Canonical commit missing: {CANONICAL_MAIN_SHA}")

    origin_main_sha = git_stdout(repo, ["rev-parse", "origin/main"])
    if origin_main_sha != CANONICAL_MAIN_SHA:
        raise RuntimeError(
            f"origin/main mismatch: {origin_main_sha} != {CANONICAL_MAIN_SHA}"
        )

    tree_sha = git_stdout(repo, ["rev-parse", f"{CANONICAL_MAIN_SHA}^{{tree}}"])
    if tree_sha != CANONICAL_TREE_SHA:
        raise RuntimeError(f"Canonical tree mismatch: {tree_sha} != {CANONICAL_TREE_SHA}")

    val_md = git_show_bytes(repo, f"{CANONICAL_MAIN_SHA}:specs/changes/LOC-001/validation.md").decode("utf-8")
    trace_json = json.loads(
        git_show_bytes(repo, f"{CANONICAL_MAIN_SHA}:specs/changes/LOC-001/traceability.json").decode("utf-8")
    )
    if "TEST-LOCAL-509" not in val_md or "f31a89" not in val_md:
        raise RuntimeError("Canonical validation.md missing TEST-LOCAL-509 contract")
    if trace_json.get("change_id") != "LOC-001":
        raise RuntimeError("Canonical traceability.json change_id mismatch")

    verify_capture_path = Path(__file__).resolve().parent / "verify_capture.py"
    if not verify_capture_path.is_file():
        raise RuntimeError(f"Missing reference verifier: {verify_capture_path}")
    vc_sha, _ = sha256_file_stream(verify_capture_path)
    if vc_sha != VERIFY_CAPTURE_SHA256:
        raise RuntimeError(
            f"verify_capture.py SHA-256 mismatch: {vc_sha} != {VERIFY_CAPTURE_SHA256}"
        )

    extracted_paths: list[Path] = []
    for rel_path, expected_oid, expected_sha in PINNED_PRODUCTION_KOTLIN:
        actual_oid = git_stdout(repo, ["rev-parse", f"{CANONICAL_MAIN_SHA}:{rel_path}"])
        if actual_oid != expected_oid:
            raise RuntimeError(
                f"Git blob OID mismatch for {rel_path}: {actual_oid} != {expected_oid}"
            )
        content = git_show_bytes(repo, f"{CANONICAL_MAIN_SHA}:{rel_path}")
        actual_sha = sha256_bytes(content)
        if actual_sha != expected_sha:
            raise RuntimeError(
                f"SHA-256 mismatch for {rel_path}: {actual_sha} != {expected_sha}"
            )
        dest = src_dir / rel_path
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_bytes(content)
        extracted_paths.append(dest)

    return {
        "canonical_commit": origin_main_sha,
        "canonical_tree": tree_sha,
        "production_kotlin_files_verified": len(extracted_paths),
        "verify_capture_sha256": vc_sha,
        "extracted_paths": extracted_paths,
        "verify_capture_path": verify_capture_path,
    }


def compile_kotlin_runner(
    extracted_paths: list[Path],
    classes_dir: Path,
    jars: dict[str, Path],
) -> None:
    java_bin = shutil.which("java")
    if not java_bin:
        raise RuntimeError("java executable not found in PATH")

    driver_kt = Path(__file__).resolve().parent / "OwnerDifferentialDriver.kt"
    if not driver_kt.is_file():
        raise RuntimeError(f"Missing Kotlin driver: {driver_kt}")

    classes_dir.mkdir(parents=True, exist_ok=True)
    compiler_cp = ":".join(
        str(jars[k])
        for k in (
            "kotlin-compiler-embeddable",
            "kotlin-stdlib",
            "kotlin-script-runtime",
            "kotlin-reflect",
            "kotlin-daemon-embeddable",
            "trove4j",
            "kotlinx-coroutines-core-jvm",
            "annotations",
        )
    )
    cmd = [
        java_bin,
        "-cp",
        compiler_cp,
        "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler",
        "-jvm-target",
        "17",
        "-no-stdlib",
        "-no-reflect",
        "-classpath",
        str(jars["kotlin-stdlib"]),
        "-d",
        str(classes_dir),
        *[str(p) for p in extracted_paths],
        str(driver_kt),
    ]
    proc = subprocess.run(cmd, capture_output=True, text=True)
    if proc.returncode != 0:
        raise RuntimeError(
            f"Kotlin compilation failed (exit {proc.returncode}): {proc.stderr.strip()}"
        )


def python_independent_walk(path: Path) -> dict[str, Any]:
    digest = hashlib.sha256()
    counts = collections.Counter()
    dims = collections.Counter()
    pads = collections.Counter()
    unique_rasters: set[str] = set()
    frames: list[dict[str, Any]] = []
    pos = 0
    idx = 0

    with path.open("rb") as stream:
        while True:
            hdr = stream.read(12)
            if not hdr:
                break
            if len(hdr) != 12:
                raise ValueError(f"truncated header at {pos}")
            magic, size = struct.unpack("<8sI", hdr)
            if magic not in MAGICS:
                raise ValueError(f"invalid magic at {pos}")
            if not (16 <= size <= MAX_FRAME):
                raise ValueError(f"invalid length {size} at {pos}")
            body = stream.read(size - 12)
            if len(body) != size - 12:
                raise ValueError(f"truncated body at {pos}")
            frame = hdr + body
            expected_checksum = int.from_bytes(frame[-4:], "little")
            computed_checksum = sum(frame[:-4]) & 0xFFFFFFFF
            if computed_checksum != expected_checksum:
                raise ValueError(f"checksum mismatch at {pos}")

            kind = MAGICS[magic]
            raw_frame_sha256 = sha256_bytes(frame)
            rec: dict[str, Any] = {
                "frame_index": idx,
                "frame_start_offset": pos,
                "kind": kind,
                "total_length": size,
                "checksum": expected_checksum,
                "checksum_valid": True,
                "raw_frame_sha256": raw_frame_sha256,
                "width": None,
                "height": None,
                "pixel_count": None,
                "padding_bytes": None,
                "raster_sha256": None,
                "opaque_metadata_sha256": None,
                "aux_opaque_payload_bytes": None,
                "traj_opaque_slot_count": None,
                "traj_opaque_payload_bytes": None,
            }

            if kind == "MAP":
                if size < 40:
                    raise ValueError(f"short map at {pos}")
                w, h = struct.unpack_from("<II", frame, 28)
                if not (1 <= w <= 1024 and 1 <= h <= 1024 and w * h <= 1048576):
                    raise ValueError(f"invalid dimensions {w}x{h} at {pos}")
                end = 36 + w * h
                aligned = (end + 3) & ~3
                if aligned + 4 != size:
                    raise ValueError(f"layout length mismatch at {pos}")
                if any(frame[end:-4]):
                    raise ValueError(f"non-zero padding at {pos}")
                pad_bytes = aligned - end
                raster_sha = sha256_bytes(frame[36:end])
                meta_sha = sha256_bytes(frame[12:28])
                dims[f"{w}x{h}"] += 1
                pads[str(pad_bytes)] += 1
                unique_rasters.add(raster_sha)
                rec["width"] = w
                rec["height"] = h
                rec["pixel_count"] = w * h
                rec["padding_bytes"] = pad_bytes
                rec["raster_sha256"] = raster_sha
                rec["opaque_metadata_sha256"] = meta_sha
            elif kind == "AUX":
                if size != 20:
                    raise ValueError(f"invalid aux size {size} at {pos}")
                rec["aux_opaque_payload_bytes"] = 4
            elif kind == "TRAJECTORY":
                if (size - 16) % 8 != 0:
                    raise ValueError(f"invalid trajectory size {size} at {pos}")
                slots = (size - 16) // 8
                rec["traj_opaque_slot_count"] = slots
                rec["traj_opaque_payload_bytes"] = size - 16

            digest.update(frame)
            counts[kind] += 1
            frames.append(rec)
            pos += size
            idx += 1

    if counts["MAP"] == 0:
        raise ValueError("no MAP frames found")

    map_frames = [f for f in frames if f["kind"] == "MAP"]
    all_checksums_valid = len(frames) > 0 and all(f["checksum_valid"] for f in frames)
    return {
        "stream_sha256": digest.hexdigest(),
        "bytes_consumed": pos,
        "frames_delivered": len(frames),
        "all_frame_checksums_valid": all_checksums_valid,
        "counts": {
            "MAP": counts["MAP"],
            "AUX": counts["AUX"],
            "TRAJECTORY": counts["TRAJECTORY"],
        },
        "dimensions": dict(dims),
        "padding": dict(pads),
        "unique_rasters": len(unique_rasters),
        "first_raster_sha256": map_frames[0]["raster_sha256"],
        "final_raster_sha256": map_frames[-1]["raster_sha256"],
        "first_map_checksum": map_frames[0]["checksum"],
        "last_map_checksum": map_frames[-1]["checksum"],
        "first_stream_checksum": frames[0]["checksum"],
        "last_stream_checksum": frames[-1]["checksum"],
        "frames": frames,
    }


def run_verify_capture_subprocess(
    verify_capture_path: Path,
    input_path: Path,
    json_out: Path,
    private_capture: bool,
) -> tuple[int, str, dict[str, Any] | None]:
    cmd = [sys.executable, str(verify_capture_path), str(input_path), "--json", str(json_out)]
    if private_capture:
        cmd.append("--private-capture")
    proc = subprocess.run(cmd, capture_output=True, text=True)
    combined = (proc.stdout + "\n" + proc.stderr).strip()
    parsed = json.loads(json_out.read_text(encoding="utf-8")) if json_out.is_file() else None
    return proc.returncode, combined, parsed


def run_kotlin_driver(
    classes_dir: Path,
    kotlin_stdlib: Path,
    input_path: Path,
    out_json: Path,
    mode: str,
) -> tuple[int, str, dict[str, Any] | None]:
    java_bin = shutil.which("java")
    if not java_bin:
        raise RuntimeError("java executable not found")
    cp = f"{classes_dir}:{kotlin_stdlib}"
    cmd = [
        java_bin,
        "-cp",
        cp,
        "com.weback.robot.owner.verify.OwnerDifferentialDriverKt",
        "--input",
        str(input_path),
        "--out",
        str(out_json),
        "--mode",
        mode,
    ]
    proc = subprocess.run(cmd, capture_output=True, text=True)
    combined = (proc.stdout + "\n" + proc.stderr).strip()
    parsed = json.loads(out_json.read_text(encoding="utf-8")) if out_json.is_file() else None
    return proc.returncode, combined, parsed


def differential_compare(
    vc_data: dict[str, Any],
    py_data: dict[str, Any],
    kt_data: dict[str, Any],
    required_strategies: list[str],
) -> dict[str, Any]:
    mismatches: list[dict[str, Any]] = []

    if kt_data.get("status") != "PASS":
        mismatches.append({"scope": "kotlin_status", "expected": "PASS", "actual": kt_data.get("status")})

    vc_counts_normalized = {
        "MAP": vc_data.get("counts", {}).get("map", 0),
        "AUX": vc_data.get("counts", {}).get("aux", 0),
        "TRAJECTORY": vc_data.get("counts", {}).get("trajectory", 0),
    }
    vc_padding_normalized = {str(k): v for k, v in vc_data.get("padding", {}).items()}

    summary_checks = [
        ("stream_sha256", vc_data.get("sha256"), py_data["stream_sha256"], kt_data.get("stream_sha256")),
        ("bytes_consumed", vc_data.get("bytes"), py_data["bytes_consumed"], kt_data.get("bytes_consumed")),
        ("counts", vc_counts_normalized, py_data["counts"], kt_data.get("counts")),
        ("dimensions", vc_data.get("dimensions"), py_data["dimensions"], kt_data.get("dimensions")),
        ("padding", vc_padding_normalized, py_data["padding"], kt_data.get("padding")),
        ("unique_rasters", vc_data.get("unique_rasters"), py_data["unique_rasters"], kt_data.get("unique_rasters")),
    ]
    for field, vc_val, py_val, kt_val in summary_checks:
        if not (vc_val == py_val == kt_val):
            mismatches.append(
                {
                    "scope": f"summary.{field}",
                    "verify_capture": vc_val,
                    "python_walk": py_val,
                    "kotlin": kt_val,
                }
            )

    for field in (
        "frames_delivered",
        "all_frame_checksums_valid",
        "first_raster_sha256",
        "final_raster_sha256",
        "first_map_checksum",
        "last_map_checksum",
        "first_stream_checksum",
        "last_stream_checksum",
    ):
        if py_data[field] != kt_data.get(field):
            mismatches.append(
                {
                    "scope": f"summary.{field}",
                    "python_walk": py_data[field],
                    "kotlin": kt_data.get(field),
                }
            )

    strat_map = {s["strategy"]: s for s in kt_data.get("chunking_strategies", [])}
    for strat in required_strategies:
        sr = strat_map.get(strat)
        if sr is None:
            mismatches.append({"scope": f"chunking.{strat}", "error": "missing_strategy"})
        elif (
            not sr.get("passed")
            or sr.get("frames_delivered") != py_data["frames_delivered"]
            or sr.get("bytes_consumed") != py_data["bytes_consumed"]
        ):
            mismatches.append({"scope": f"chunking.{strat}", "strategy_result": sr})

    py_frames = py_data["frames"]
    kt_frames = kt_data.get("frames", [])
    if len(py_frames) != len(kt_frames):
        mismatches.append(
            {
                "scope": "frame_count",
                "python_walk": len(py_frames),
                "kotlin": len(kt_frames),
            }
        )
    else:
        compared_fields = [
            "frame_index",
            "frame_start_offset",
            "kind",
            "total_length",
            "checksum",
            "raw_frame_sha256",
            "width",
            "height",
            "pixel_count",
            "padding_bytes",
            "raster_sha256",
            "opaque_metadata_sha256",
            "aux_opaque_payload_bytes",
            "traj_opaque_slot_count",
            "traj_opaque_payload_bytes",
        ]
        for i, (pf, kf) in enumerate(zip(py_frames, kt_frames)):
            for key in compared_fields:
                if pf.get(key) != kf.get(key):
                    mismatches.append(
                        {
                            "scope": f"frame[{i}].{key}",
                            "python": pf.get(key),
                            "kotlin": kf.get(key),
                        }
                    )

    vc_maps = vc_data.get("maps", [])
    kt_maps = [f for f in kt_frames if f.get("kind") == "MAP"]
    if len(vc_maps) != len(kt_maps):
        mismatches.append(
            {
                "scope": "verify_capture.maps.len",
                "verify_capture": len(vc_maps),
                "kotlin": len(kt_maps),
            }
        )
    else:
        for i, (vm, km) in enumerate(zip(vc_maps, kt_maps)):
            for vm_k, km_k in (
                ("offset", "frame_start_offset"),
                ("width", "width"),
                ("height", "height"),
                ("raster_sha256", "raster_sha256"),
            ):
                if vm.get(vm_k) != km.get(km_k):
                    mismatches.append(
                        {
                            "scope": f"verify_capture.maps[{i}].{vm_k}",
                            "verify_capture": vm.get(vm_k),
                            "kotlin": km.get(km_k),
                        }
                    )

    all_checksums_ok = (
        bool(py_data.get("all_frame_checksums_valid"))
        and bool(kt_data.get("all_frame_checksums_valid"))
        and len(mismatches) == 0
    )

    return {
        "frames_compared": min(len(py_frames), len(kt_frames)),
        "map_frames_compared": min(len(vc_maps), len(kt_maps)),
        "mismatch_count": len(mismatches),
        "all_frame_checksums_valid": all_checksums_ok,
        "mismatches": mismatches,
        "chunking_strategies_verified": [
            {
                "strategy": s["strategy"],
                "passed": s["passed"],
                "chunk_count": s["chunk_count"],
                "duration_ms": s["duration_ms"],
            }
            for s in kt_data.get("chunking_strategies", [])
        ],
    }


def make_synthetic_frame(kind: str, body: bytes) -> bytes:
    magic = {
        "MAP": b"hoslmap\0",
        "AUX": b"hoslcac\0",
        "TRAJECTORY": b"hosltraj",
    }[kind]
    total_len = 12 + len(body) + 4
    header_plus_body = magic + struct.pack("<I", total_len) + body
    checksum = sum(header_plus_body) & 0xFFFFFFFF
    return header_plus_body + struct.pack("<I", checksum)


def build_synthetic_scale_stream() -> tuple[bytes, dict[str, Any]]:
    chunks: list[bytes] = []
    map_idx = 0
    aux_idx = 0
    traj_idx = 0
    unique_patterns = 73
    first_map_cksum: int | None = None
    last_map_cksum: int | None = None

    def synthetic_pixels(w: int, h: int, pattern_id: int) -> bytes:
        size = w * h
        tile = bytes(((pattern_id * 29 + j * 17 + 7) & 0xFF) for j in range(251))
        return (tile * ((size // len(tile)) + 1))[:size]

    for _ in range(77):
        pattern_id = map_idx if map_idx < unique_patterns else (map_idx - 4)
        if map_idx < 28:
            w, h, pad = 278, 213, b"\x00\x00"
        else:
            w, h, pad = 278, 214, b""
        meta = bytes(((map_idx + j * 3) & 0xFF) for j in range(16))
        body = meta + struct.pack("<II", w, h) + synthetic_pixels(w, h, pattern_id) + pad
        map_frame = make_synthetic_frame("MAP", body)
        map_cksum = int.from_bytes(map_frame[-4:], "little")
        if first_map_cksum is None:
            first_map_cksum = map_cksum
        last_map_cksum = map_cksum
        chunks.append(map_frame)
        map_idx += 1

        aux_body = struct.pack("<I", 0x1000_0000 + aux_idx)
        chunks.append(make_synthetic_frame("AUX", aux_body))
        aux_idx += 1

        if traj_idx < 76:
            slots = 1 + ((traj_idx * 19) % 144)
            traj_body = bytes(((traj_idx + j) & 0xFF) for j in range(slots * 8))
            chunks.append(make_synthetic_frame("TRAJECTORY", traj_body))
            traj_idx += 1

    stream = b"".join(chunks)
    return stream, {
        "bytes_consumed": len(stream),
        "total_frames": 230,
        "counts": {"MAP": 77, "AUX": 77, "TRAJECTORY": 76},
        "dimensions": {"278x213": 28, "278x214": 49},
        "padding": {"2": 28, "0": 49},
        "unique_rasters": 73,
        "first_map_checksum": first_map_cksum,
        "last_map_checksum": last_map_cksum,
    }


def run_private_mode(
    repo: Path,
    capture_arg: str | None,
    summary_out: Path | None,
    local_detail_out: Path | None,
) -> tuple[int, dict[str, Any]]:
    base_summary: dict[str, Any] = {
        "test_id": "TEST-LOCAL-509",
        "runner_version": RUNNER_VERSION,
        "mode": "private_capture",
        "status": "NOT_RUN",
        "canonical_repo_commit": CANONICAL_MAIN_SHA,
        "canonical_tree": CANONICAL_TREE_SHA,
        "production_kotlin_sources_verified": False,
        "capture_sha256_precheck": "NOT_RUN",
        "python_reference_verdict": "NOT_RUN",
        "kotlin_codec_verdict": "NOT_RUN",
        "all_frame_checksums_valid": False,
        "differential_match_all_frames": False,
        "differential_frames_compared": 0,
        "differential_per_frame_mismatches": 0,
        "bytes_consumed": None,
        "total_frames": None,
        "frame_counts": None,
        "map_dimensions": None,
        "map_padding_bytes": None,
        "unique_raster_sha256_count": None,
        "first_raster_sha256_verified": False,
        "final_raster_sha256_verified": False,
        "first_map_checksum_verified": False,
        "last_map_checksum_verified": False,
        "chunking_strategies_verified": [],
        "failure_reason": None,
    }

    if not capture_arg or not capture_arg.strip():
        base_summary["failure_reason"] = (
            "PRIVATE_CAPTURE_NOT_SUPPLIED: pass --capture /path/to/hoslmap_20261127_075438.bin"
        )
        emit_summary(base_summary, summary_out)
        return 2, base_summary

    capture_path = Path(capture_arg).expanduser()
    if not capture_path.exists():
        base_summary["failure_reason"] = "PRIVATE_CAPTURE_NOT_FOUND_AT_SUPPLIED_PATH"
        emit_summary(base_summary, summary_out)
        return 2, base_summary

    if not capture_path.is_file():
        base_summary["status"] = "FAIL"
        base_summary["failure_reason"] = "SUPPLIED_CAPTURE_IS_NOT_REGULAR_FILE"
        emit_summary(base_summary, summary_out)
        return 1, base_summary

    try:
        jars = find_kotlin_jars()
        with tempfile.TemporaryDirectory(prefix="tl509_v2_private_") as tmp:
            tmp_dir = Path(tmp)
            src_dir = tmp_dir / "src"
            classes_dir = tmp_dir / "classes"

            repo_info = verify_canonical_repo_and_extract_kotlin(repo, src_dir)
            base_summary["production_kotlin_sources_verified"] = (
                repo_info["production_kotlin_files_verified"] == len(PINNED_PRODUCTION_KOTLIN)
            )

            # MANDATORY: Verify capture SHA-256 BEFORE any parsing!
            actual_sha256, actual_size = sha256_file_stream(capture_path)
            if actual_sha256 != E002_ORACLE["sha256"]:
                base_summary["status"] = "FAIL"
                base_summary["capture_sha256_precheck"] = "FAIL"
                base_summary["failure_reason"] = (
                    f"CAPTURE_SHA256_MISMATCH: expected={E002_ORACLE['sha256']} actual={actual_sha256}"
                )
                emit_summary(base_summary, summary_out)
                return 1, base_summary

            base_summary["capture_sha256_precheck"] = "PASS"
            base_summary["capture_sha256"] = actual_sha256

            if actual_size != E002_ORACLE["bytes_consumed"]:
                base_summary["status"] = "FAIL"
                base_summary["failure_reason"] = (
                    f"CAPTURE_SIZE_MISMATCH: expected={E002_ORACLE['bytes_consumed']} actual={actual_size}"
                )
                emit_summary(base_summary, summary_out)
                return 1, base_summary

            compile_kotlin_runner(repo_info["extracted_paths"], classes_dir, jars)

            vc_json_path = tmp_dir / "verify_capture_out.json"
            vc_rc, vc_log, vc_data = run_verify_capture_subprocess(
                repo_info["verify_capture_path"],
                capture_path,
                vc_json_path,
                private_capture=True,
            )
            if vc_rc != 0 or vc_data is None or "PASS" not in vc_log:
                base_summary["status"] = "FAIL"
                base_summary["python_reference_verdict"] = "FAIL"
                base_summary["failure_reason"] = f"VERIFY_CAPTURE_FAILED: rc={vc_rc}"
                emit_summary(base_summary, summary_out)
                return 1, base_summary
            base_summary["python_reference_verdict"] = "PASS"

            py_data = python_independent_walk(capture_path)

            kt_json_path = tmp_dir / "kotlin_out.json"
            kt_rc, _, kt_data = run_kotlin_driver(
                classes_dir, jars["kotlin-stdlib"], capture_path, kt_json_path, "valid"
            )
            if kt_rc != 0 or kt_data is None or kt_data.get("status") != "PASS":
                base_summary["status"] = "FAIL"
                base_summary["kotlin_codec_verdict"] = "FAIL"
                base_summary["failure_reason"] = f"KOTLIN_DRIVER_FAILED: rc={kt_rc}"
                emit_summary(base_summary, summary_out)
                return 1, base_summary
            base_summary["kotlin_codec_verdict"] = "PASS"

            diff = differential_compare(vc_data, py_data, kt_data, REQUIRED_CHUNKING_STRATEGIES)

            oracle_mismatches: list[str] = []
            if kt_data.get("bytes_consumed") != E002_ORACLE["bytes_consumed"]:
                oracle_mismatches.append("bytes_consumed")
            if kt_data.get("frames_delivered") != E002_ORACLE["total_frames"]:
                oracle_mismatches.append("total_frames")
            if kt_data.get("counts") != E002_ORACLE["counts"]:
                oracle_mismatches.append("counts")
            if kt_data.get("dimensions") != E002_ORACLE["dimensions"]:
                oracle_mismatches.append("dimensions")
            if kt_data.get("padding") != E002_ORACLE["padding"]:
                oracle_mismatches.append("padding")
            if kt_data.get("unique_rasters") != E002_ORACLE["unique_rasters"]:
                oracle_mismatches.append("unique_rasters")

            first_raster_ok = (
                kt_data.get("first_raster_sha256") == E002_ORACLE["first_raster_sha256"]
                and py_data.get("first_raster_sha256") == E002_ORACLE["first_raster_sha256"]
            )
            final_raster_ok = (
                kt_data.get("final_raster_sha256") == E002_ORACLE["final_raster_sha256"]
                and py_data.get("final_raster_sha256") == E002_ORACLE["final_raster_sha256"]
            )
            first_map_cksum_ok = (
                kt_data.get("first_map_checksum") == E002_ORACLE["first_map_checksum"]
                and py_data.get("first_map_checksum") == E002_ORACLE["first_map_checksum"]
            )
            last_map_cksum_ok = (
                kt_data.get("last_map_checksum") == E002_ORACLE["last_map_checksum"]
                and py_data.get("last_map_checksum") == E002_ORACLE["last_map_checksum"]
            )
            if not first_raster_ok:
                oracle_mismatches.append("first_raster_sha256")
            if not final_raster_ok:
                oracle_mismatches.append("final_raster_sha256")
            if not first_map_cksum_ok:
                oracle_mismatches.append("first_map_checksum")
            if not last_map_cksum_ok:
                oracle_mismatches.append("last_map_checksum")

            if local_detail_out is not None:
                local_detail_out.parent.mkdir(parents=True, exist_ok=True)
                local_detail_payload = {
                    "warning": "PRIVATE LOCAL DIFFERENTIAL DETAIL ONLY — DO NOT COMMIT TO GIT OR UPLOAD TO CI/LOGS",
                    "runner_version": RUNNER_VERSION,
                    "capture_sha256": actual_sha256,
                    "oracle_mismatches": oracle_mismatches,
                    "differential_summary": diff,
                    "kotlin_per_frame_records": kt_data.get("frames", []),
                }
                local_detail_out.write_text(
                    json.dumps(local_detail_payload, indent=2) + "\n", encoding="utf-8"
                )

            base_summary["bytes_consumed"] = kt_data.get("bytes_consumed")
            base_summary["total_frames"] = kt_data.get("frames_delivered")
            base_summary["frame_counts"] = kt_data.get("counts")
            base_summary["map_dimensions"] = kt_data.get("dimensions")
            base_summary["map_padding_bytes"] = kt_data.get("padding")
            base_summary["unique_raster_sha256_count"] = kt_data.get("unique_rasters")
            base_summary["first_raster_sha256_verified"] = first_raster_ok
            base_summary["final_raster_sha256_verified"] = final_raster_ok
            base_summary["first_map_checksum_verified"] = first_map_cksum_ok
            base_summary["last_map_checksum_verified"] = last_map_cksum_ok
            base_summary["all_frame_checksums_valid"] = diff["all_frame_checksums_valid"]
            base_summary["chunking_strategies_verified"] = diff["chunking_strategies_verified"]
            base_summary["differential_frames_compared"] = diff["frames_compared"]
            base_summary["differential_per_frame_mismatches"] = diff["mismatch_count"]
            base_summary["differential_match_all_frames"] = diff["mismatch_count"] == 0

            passed = (
                diff["mismatch_count"] == 0
                and diff["all_frame_checksums_valid"]
                and len(oracle_mismatches) == 0
            )
            base_summary["status"] = "PASS" if passed else "FAIL"
            if not passed:
                base_summary["failure_reason"] = (
                    f"ORACLE_OR_DIFFERENTIAL_MISMATCH: oracle={oracle_mismatches} diff_mismatches={diff['mismatch_count']}"
                )
            emit_summary(base_summary, summary_out)
            return (0 if passed else 1), base_summary

    except Exception as exc:
        msg = str(exc)
        for secret_path in (capture_arg, str(capture_path), str(capture_path.resolve())):
            if secret_path:
                msg = msg.replace(secret_path, "<PRIVATE_CAPTURE_PATH>")
        base_summary["status"] = "FAIL"
        base_summary["failure_reason"] = f"EXCEPTION: {type(exc).__name__}: {msg}"
        emit_summary(base_summary, summary_out)
        return 1, base_summary


def run_synthetic_mode(repo: Path, summary_out: Path | None) -> tuple[int, dict[str, Any]]:
    report: dict[str, Any] = {
        "suite": "TEST_LOCAL_509_RUNNER_V2_SYNTHETIC_VALIDATION",
        "runner_version": RUNNER_VERSION,
        "test_local_509_status": "NOT_RUN",
        "status": "FAIL",
        "canonical_repo_commit": CANONICAL_MAIN_SHA,
        "canonical_tree": CANONICAL_TREE_SHA,
        "production_kotlin_sources_verified": False,
        "verify_capture_sha256": None,
        "synthetic_valid_mixed": None,
        "synthetic_negative_vectors": [],
        "synthetic_scale_vector": None,
        "oracle_selection_regression_tests": None,
        "gate_negative_controls": None,
        "failure_reason": None,
    }

    try:
        jars = find_kotlin_jars()
        with tempfile.TemporaryDirectory(prefix="tl509_v2_synth_") as tmp:
            tmp_dir = Path(tmp)
            src_dir = tmp_dir / "src"
            classes_dir = tmp_dir / "classes"
            fix_dir = tmp_dir / "fixtures"
            fix_dir.mkdir(parents=True, exist_ok=True)

            repo_info = verify_canonical_repo_and_extract_kotlin(repo, src_dir)
            report["production_kotlin_sources_verified"] = (
                repo_info["production_kotlin_files_verified"] == len(PINNED_PRODUCTION_KOTLIN)
            )
            report["verify_capture_sha256"] = repo_info["verify_capture_sha256"]

            compile_kotlin_runner(repo_info["extracted_paths"], classes_dir, jars)

            for fname, (exp_size, exp_sha) in PINNED_SYNTHETIC_FIXTURES.items():
                raw = git_show_bytes(repo, f"{CANONICAL_MAIN_SHA}:app/src/test/resources/hoslam/{fname}")
                if len(raw) != exp_size or sha256_bytes(raw) != exp_sha:
                    raise RuntimeError(f"Synthetic fixture integrity failure for {fname}")
                (fix_dir / fname).write_bytes(raw)

            manifest = json.loads((fix_dir / "manifest.json").read_text(encoding="utf-8"))

            # 1. Valid synthetic fixture (valid_mixed.bin)
            valid_bin = fix_dir / "valid_mixed.bin"
            vc_rc, vc_log, vc_data = run_verify_capture_subprocess(
                repo_info["verify_capture_path"], valid_bin, tmp_dir / "vc_valid.json", private_capture=False
            )
            if vc_rc != 0 or vc_data is None or "PASS" not in vc_log:
                raise RuntimeError(f"verify_capture.py failed on valid_mixed.bin: {vc_log}")
            py_valid = python_independent_walk(valid_bin)
            kt_rc, kt_log, kt_valid = run_kotlin_driver(
                classes_dir, jars["kotlin-stdlib"], valid_bin, tmp_dir / "kt_valid.json", "valid"
            )
            if kt_rc != 0 or kt_valid is None:
                raise RuntimeError(f"Kotlin driver failed on valid_mixed.bin: {kt_log}")
            diff_valid = differential_compare(
                vc_data,
                py_valid,
                kt_valid,
                REQUIRED_CHUNKING_STRATEGIES + ["all_two_split_points"],
            )
            if diff_valid["mismatch_count"] != 0:
                raise RuntimeError(f"Differential mismatch on valid_mixed.bin: {diff_valid['mismatches']}")

            expected_maps = manifest["maps"]
            kt_maps = [f for f in kt_valid["frames"] if f["kind"] == "MAP"]
            if len(kt_maps) != len(expected_maps):
                raise RuntimeError("valid_mixed map count mismatch vs manifest.json")
            for idx, (exp_m, act_m) in enumerate(zip(expected_maps, kt_maps)):
                if (
                    act_m["width"] != exp_m["width"]
                    or act_m["height"] != exp_m["height"]
                    or act_m["total_length"] != exp_m["length"]
                    or act_m["checksum"] != exp_m["checksum"]
                    or act_m["raster_sha256"] != exp_m["raster_sha256"]
                ):
                    raise RuntimeError(f"manifest.json mismatch at map {idx}")

            # Verify first/last MAP checksum selection on valid_mixed.bin (1424 first MAP, 1167 last MAP)
            if (
                kt_valid.get("first_map_checksum") != expected_maps[0]["checksum"]
                or kt_valid.get("last_map_checksum") != expected_maps[-1]["checksum"]
            ):
                raise RuntimeError("valid_mixed map checksum selection mismatch")

            report["synthetic_valid_mixed"] = {
                "status": "PASS",
                "bytes_consumed": kt_valid["bytes_consumed"],
                "frames_delivered": kt_valid["frames_delivered"],
                "counts": kt_valid["counts"],
                "padding": kt_valid["padding"],
                "unique_rasters": kt_valid["unique_rasters"],
                "all_frame_checksums_valid": diff_valid["all_frame_checksums_valid"],
                "first_map_checksum": kt_valid["first_map_checksum"],
                "last_map_checksum": kt_valid["last_map_checksum"],
                "differential_frames_compared": diff_valid["frames_compared"],
                "differential_per_frame_mismatches": diff_valid["mismatch_count"],
                "chunking_strategies_verified": diff_valid["chunking_strategies_verified"],
            }

            # 2. Negative synthetic fixtures (all 6)
            neg_results = []
            for fname, (exp_stage, exp_err, exp_details) in EXPECTED_NEGATIVE_KOTLIN_ERRORS.items():
                fpath = fix_dir / fname
                vc_n_rc, _, _ = run_verify_capture_subprocess(
                    repo_info["verify_capture_path"], fpath, tmp_dir / f"vc_{fname}.json", private_capture=False
                )
                if vc_n_rc == 0:
                    raise RuntimeError(f"verify_capture.py unexpectedly passed negative fixture {fname}")
                kt_n_rc, _, kt_n = run_kotlin_driver(
                    classes_dir, jars["kotlin-stdlib"], fpath, tmp_dir / f"kt_{fname}.json", "negative"
                )
                if kt_n_rc != 0 or kt_n is None or kt_n.get("status") != "FAILED_AS_EXPECTED":
                    raise RuntimeError(f"Kotlin negative test failed on {fname}: {kt_n}")
                if (
                    kt_n.get("stage") != exp_stage
                    or kt_n.get("error_type") != exp_err
                    or any(kt_n.get("details", {}).get(k) != v for k, v in exp_details.items())
                ):
                    raise RuntimeError(f"Unexpected negative error details for {fname}: {kt_n}")
                neg_results.append(
                    {
                        "fixture": fname,
                        "verify_capture_exit": vc_n_rc,
                        "kotlin_stage": kt_n["stage"],
                        "kotlin_error_type": kt_n["error_type"],
                        "kotlin_details": kt_n["details"],
                        "status": "PASS",
                    }
                )
            report["synthetic_negative_vectors"] = neg_results

            # 3. Synthetic 230-frame scale vector (ends on TRAJECTORY #230, last MAP is #228)
            scale_bytes, scale_exp = build_synthetic_scale_stream()
            scale_path = tmp_dir / "synthetic_scale.bin"
            scale_path.write_bytes(scale_bytes)
            vc_s_rc, vc_s_log, vc_s_data = run_verify_capture_subprocess(
                repo_info["verify_capture_path"], scale_path, tmp_dir / "vc_scale.json", private_capture=False
            )
            if vc_s_rc != 0 or vc_s_data is None or "PASS" not in vc_s_log:
                raise RuntimeError(f"verify_capture.py failed on synthetic scale vector: {vc_s_log}")
            py_scale = python_independent_walk(scale_path)
            kt_s_rc, kt_s_log, kt_scale = run_kotlin_driver(
                classes_dir, jars["kotlin-stdlib"], scale_path, tmp_dir / "kt_scale.json", "valid"
            )
            if kt_s_rc != 0 or kt_scale is None:
                raise RuntimeError(f"Kotlin driver failed on synthetic scale vector: {kt_s_log}")
            diff_scale = differential_compare(
                vc_s_data, py_scale, kt_scale, REQUIRED_CHUNKING_STRATEGIES
            )
            if diff_scale["mismatch_count"] != 0:
                raise RuntimeError(f"Differential mismatch on synthetic scale vector: {diff_scale['mismatches']}")
            for k, v in scale_exp.items():
                actual_k = "frames_delivered" if k == "total_frames" else k
                if kt_scale.get(actual_k) != v:
                    raise RuntimeError(f"Scale vector expectation mismatch on {k}: {kt_scale.get(actual_k)} != {v}")
            # Confirm last_map_checksum differs from last_stream_checksum (trailing TRAJECTORY)
            if kt_scale.get("last_map_checksum") == kt_scale.get("last_stream_checksum"):
                raise RuntimeError("Scale vector should distinguish last_map_checksum from trailing TRAJECTORY")

            report["synthetic_scale_vector"] = {
                "status": "PASS",
                "bytes_consumed": kt_scale["bytes_consumed"],
                "frames_delivered": kt_scale["frames_delivered"],
                "counts": kt_scale["counts"],
                "dimensions": kt_scale["dimensions"],
                "padding": kt_scale["padding"],
                "unique_rasters": kt_scale["unique_rasters"],
                "all_frame_checksums_valid": diff_scale["all_frame_checksums_valid"],
                "first_map_checksum_matched": kt_scale["first_map_checksum"] == scale_exp["first_map_checksum"],
                "last_map_checksum_matched": kt_scale["last_map_checksum"] == scale_exp["last_map_checksum"],
                "last_map_distinct_from_last_stream": kt_scale["last_map_checksum"] != kt_scale["last_stream_checksum"],
                "differential_frames_compared": diff_scale["frames_compared"],
                "differential_per_frame_mismatches": diff_scale["mismatch_count"],
                "chunking_strategies_verified": diff_scale["chunking_strategies_verified"],
            }

            # 4. Run dedicated MAP-vs-STREAM oracle selection regression suite against v2 runner
            reg_script = Path(__file__).resolve().parent / "test_oracle_regression.py"
            if not reg_script.is_file():
                raise RuntimeError(f"Missing regression test script: {reg_script}")
            p_reg = subprocess.run(
                [sys.executable, str(reg_script), "--runner-dir", str(Path(__file__).resolve().parent)],
                capture_output=True,
                text=True,
            )
            if p_reg.returncode != 0:
                raise RuntimeError(f"Oracle selection regression suite failed:\n{p_reg.stdout}\n{p_reg.stderr}")
            report["oracle_selection_regression_tests"] = {
                "status": "PASS",
                "cases_verified": [
                    "test_1_stream_ending_in_map",
                    "test_2_map_followed_by_aux_and_trajectory",
                    "test_3_multiple_maps_followed_by_aux_and_trajectory",
                    "test_4_multiple_maps_sharing_additive_checksum",
                    "test_5_stream_with_no_map_frames_fails_map_oracle",
                ],
            }

            # 5. Gate controls
            self_script = Path(__file__).resolve()
            p_omitted = subprocess.run(
                [sys.executable, str(self_script), "--repo", str(repo)],
                capture_output=True,
                text=True,
            )
            omitted_json = json.loads(p_omitted.stdout)
            if p_omitted.returncode != 2 or omitted_json.get("status") != "NOT_RUN":
                raise RuntimeError(f"Omitted capture check failed: rc={p_omitted.returncode} out={omitted_json}")

            p_missing = subprocess.run(
                [sys.executable, str(self_script), "--repo", str(repo), "--capture", str(tmp_dir / "nonexistent_capture.bin")],
                capture_output=True,
                text=True,
            )
            missing_json = json.loads(p_missing.stdout)
            if p_missing.returncode != 2 or missing_json.get("status") != "NOT_RUN":
                raise RuntimeError(f"Missing capture check failed: rc={p_missing.returncode} out={missing_json}")

            p_wrong_sha = subprocess.run(
                [sys.executable, str(self_script), "--repo", str(repo), "--capture", str(valid_bin)],
                capture_output=True,
                text=True,
            )
            wrong_sha_json = json.loads(p_wrong_sha.stdout)
            if (
                p_wrong_sha.returncode != 1
                or wrong_sha_json.get("status") != "FAIL"
                or wrong_sha_json.get("capture_sha256_precheck") != "FAIL"
                or wrong_sha_json.get("python_reference_verdict") != "NOT_RUN"
                or wrong_sha_json.get("kotlin_codec_verdict") != "NOT_RUN"
            ):
                raise RuntimeError(f"Wrong SHA pre-check failed: rc={p_wrong_sha.returncode} out={wrong_sha_json}")

            report["gate_negative_controls"] = {
                "omitted_capture_returns_not_run_exit_2": True,
                "missing_capture_returns_not_run_exit_2": True,
                "mismatched_sha256_aborts_before_parsing_exit_1": True,
            }
            report["status"] = "PASS"
            emit_summary(report, summary_out)
            return 0, report

    except Exception as exc:
        report["status"] = "FAIL"
        report["failure_reason"] = f"EXCEPTION: {type(exc).__name__}: {exc}"
        emit_summary(report, summary_out)
        return 1, report


def emit_summary(payload: dict[str, Any], summary_out: Path | None) -> None:
    text = json.dumps(payload, indent=2) + "\n"
    if summary_out is not None:
        summary_out.parent.mkdir(parents=True, exist_ok=True)
        summary_out.write_text(text, encoding="utf-8")
    sys.stdout.write(text)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--repo",
        type=Path,
        default=DEFAULT_REPO,
        help="Path to canonical weback-android Git repository (read-only access)",
    )
    parser.add_argument(
        "--capture",
        type=str,
        default=None,
        help="Explicit owner-supplied path to private E-002 capture (hoslmap_20261127_075438.bin)",
    )
    parser.add_argument(
        "--synthetic",
        action="store_true",
        help="Validate the corrected runner using synthetic fixtures and regression tests only",
    )
    parser.add_argument(
        "--summary-out",
        type=Path,
        default=None,
        help="Optional path to write the sanitized summary JSON",
    )
    parser.add_argument(
        "--local-detail-out",
        type=Path,
        default=None,
        help="Optional owner-only local path to save per-frame differential details (do not commit/share)",
    )
    args = parser.parse_args()

    if args.synthetic:
        if args.capture is not None:
            sys.stderr.write("ERROR: --synthetic cannot be combined with --capture\n")
            return 1
        rc, _ = run_synthetic_mode(args.repo.resolve(), args.summary_out)
        return rc

    rc, _ = run_private_mode(
        args.repo.resolve(),
        args.capture,
        args.summary_out,
        args.local_detail_out,
    )
    return rc


if __name__ == "__main__":
    sys.exit(main())

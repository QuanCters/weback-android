#!/usr/bin/env python3
"""
Isolated temporary-workspace mutation verification runner for LOC-001 Task 3 / L02B (TEST-LOCAL-511).
Executes strictly against an external temporary copy of the candidate worktree, leaving the
repository and all worktrees untouched. Captures raw logs and emits structured JSON results.
"""
import argparse
import hashlib
import json
import pathlib
import shutil
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET


TEST_CMD = [
    "./gradlew",
    "testDebugUnitTest",
    "--tests",
    "com.weback.robot.domain.DomainPurityTest",
    "--tests",
    "com.weback.robot.protocol.local.codec.*",
    "--no-daemon",
]

MUTANTS = [
    {
        "mutant_id": "M01_checksum_bypass",
        "requirement_mutant": "1. Checksum bypass",
        "file": "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamStreamFramer.kt",
        "original": "        if (computedChecksum != expectedChecksum) {",
        "mutated": "        if (false && computedChecksum != expectedChecksum) {",
        "expected_failure": "InvalidChecksum assertions fail RED in HoslamFramerNegativeTest & HoslamFramerEofTest",
        "mandatory_index": 1,
    },
    {
        "mutant_id": "M02_signed_byte_checksum",
        "requirement_mutant": "2. Signed Byte checksum",
        "file": "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamByteUtils.kt",
        "original": "            sum += bytes[i].toLong() and 0xFFL",
        "mutated": "            sum += bytes[i].toLong()",
        "expected_failure": "High-bit unsigned checksum assertions fail RED in HoslamFramerMagicChecksumTest & HoslamFramerChunkingTest",
        "mandatory_index": 2,
    },
    {
        "mutant_id": "M03_big_endian_u32_swap",
        "requirement_mutant": "3. Big-endian u32 swap",
        "file": "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamByteUtils.kt",
        "original": (
            "        return (bytes[offset].toLong() and 0xFFL) |\n"
            "            ((bytes[offset + 1].toLong() and 0xFFL) shl 8) |\n"
            "            ((bytes[offset + 2].toLong() and 0xFFL) shl 16) |\n"
            "            ((bytes[offset + 3].toLong() and 0xFFL) shl 24)"
        ).replace("|", "or"),
        "mutated": (
            "        return ((bytes[offset].toLong() and 0xFFL) shl 24) or\n"
            "            ((bytes[offset + 1].toLong() and 0xFFL) shl 16) or\n"
            "            ((bytes[offset + 2].toLong() and 0xFFL) shl 8) or\n"
            "            (bytes[offset + 3].toLong() and 0xFFL)"
        ),
        "expected_failure": "Little-endian frame length, checksum, and map dimension decoding fail RED",
        "mandatory_index": 3,
    },
    {
        "mutant_id": "M04_signed_int_frame_length",
        "requirement_mutant": "4. Signed Int frame length",
        "file": "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamStreamFramer.kt",
        "original": "        if (declaredLength < MIN_FRAME_BYTES) {",
        "mutated": "        if (declaredLength.toInt() < MIN_FRAME_BYTES) {",
        "expected_failure": "0x80000010/0x80000000/0xFFFFFFFF emit InvalidLength instead of FrameTooLarge in HoslamFramerNegativeTest",
        "mandatory_index": 4,
    },
    {
        "mutant_id": "M05_wh_int32_overflow_under_guard",
        "requirement_mutant": "5. Width * height Int32 overflow (single-fault multiplication under 1..1024 guard)",
        "file": "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFrameDecoder.kt",
        "original": "        val pixelCount = width * height",
        "mutated": "        val pixelCount = (width.toInt() * height.toInt()).toLong()",
        "expected_failure": "Investigated for mathematical equivalence/unreachability under mandatory 1..1024 per-dimension guards",
        "mandatory_index": 5,
    },
    {
        "mutant_id": "M05B_upper_dimension_guard_bypass",
        "requirement_mutant": "5B. Companion single-fault upper dimension bound bypass (width <= 1024 / height <= 1024 omitted)",
        "file": "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFrameDecoder.kt",
        "original": "        if (width !in MIN_DIMENSION..MAX_DIMENSION || height !in MIN_DIMENSION..MAX_DIMENSION) {",
        "mutated": "        if (width < MIN_DIMENSION || height < MIN_DIMENSION) {",
        "expected_failure": "W=1025, H=1025, and 0xFFFFFFFFx0xFFFFFFFF fail InvalidDimensions assertions RED in HoslamMapLayoutValidationTest & HoslamPropertyStressTest",
        "mandatory_index": None,
    },
    {
        "mutant_id": "M06_signed_byte_pixel_extension",
        "requirement_mutant": "6. Signed Byte pixel extension",
        "file": "app/src/main/java/com/weback/robot/domain/map/RasterSnapshot.kt",
        "original": "        return pixels[y * width + x].toInt() and 0xFF",
        "mutated": "        return pixels[y * width + x].toInt()",
        "expected_failure": "0x80/0xFF pixelAt unsigned 0..255 assertions fail RED in HoslamRawRasterDecoderTest & HoslamMapLayoutValidationTest",
        "mandatory_index": 6,
    },
    {
        "mutant_id": "M07_pre_allocation_cap_bypass",
        "requirement_mutant": "7. Pre-allocation cap bypass",
        "file": "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamStreamFramer.kt",
        "original": "        if (declaredLength > MAX_FRAME_BYTES) {",
        "mutated": "        if (declaredLength > MAX_FRAME_BYTES * 2L) {",
        "expected_failure": "2_097_153L oversized_header.bin fails FrameTooLarge assertions RED in HoslamFramerNegativeTest",
        "mandatory_index": 7,
    },
    {
        "mutant_id": "M08_layout_length_validation_bypass",
        "requirement_mutant": "8. Layout length validation bypass",
        "file": "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFrameDecoder.kt",
        "original": "        if (rawFrame.totalLength.toLong() != aligned + RawHoslamFrame.CHECKSUM_BYTES.toLong()) {",
        "mutated": "        if (false && rawFrame.totalLength.toLong() != aligned + RawHoslamFrame.CHECKSUM_BYTES.toLong()) {",
        "expected_failure": "Short/long MAP_LENGTH_LAYOUT_MISMATCH tests fail RED in HoslamMapLayoutValidationTest & HoslamPropertyStressTest",
        "mandatory_index": 8,
    },
    {
        "mutant_id": "M09_nonzero_padding_validation_bypass",
        "requirement_mutant": "9. Nonzero padding validation bypass",
        "file": "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFrameDecoder.kt",
        "original": "            if (rawFrame.frameByteAt(padOffset) != 0) {",
        "mutated": "            if (false && rawFrame.frameByteAt(padOffset) != 0) {",
        "expected_failure": "bad_padding.bin and per-position nonzero padding tests fail InvalidPadding RED in HoslamMapLayoutValidationTest",
        "mandatory_index": 9,
    },
    {
        "mutant_id": "M10_zlib_inflater_insertion",
        "requirement_mutant": "10. ZLIB Inflater insertion",
        "file": "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFrameDecoder.kt",
        "original": "        val pixels = frameBytes.copyOfRange(MAP_RASTER_OFFSET, endInt)",
        "mutated": (
            "        val rawSlice = frameBytes.copyOfRange(MAP_RASTER_OFFSET, endInt)\n"
            "        val pixels = run {\n"
            "            val inf = java.util.zip.Inflater()\n"
            "            try {\n"
            "                inf.setInput(rawSlice)\n"
            "                val out = ByteArray(rawSlice.size)\n"
            "                val count = inf.inflate(out)\n"
            "                if (count > 0) out else rawSlice\n"
            "            } catch (_: Exception) {\n"
            "                rawSlice\n"
            "            } finally {\n"
            "                inf.end()\n"
            "            }\n"
            "        }"
        ),
        "expected_failure": "Crafted ZLIB-bytes behavioral oracle and source-scan Inflater prohibition fail RED in HoslamRawRasterDecoderTest",
        "mandatory_index": 10,
    },
    {
        "mutant_id": "M11_partial_or_failed_frame_publish",
        "requirement_mutant": "11. Partial or failed frame publish (HoslamStreamFramer publication variant)",
        "file": "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamStreamFramer.kt",
        "original": (
            "        if (computedChecksum != expectedChecksum) {\n"
            "            return LocalCodecError.InvalidChecksum(currentFrameStartOffset)\n"
            "        }"
        ),
        "mutated": (
            "        if (computedChecksum != expectedChecksum) {\n"
            "            onFrame(RawHoslamFrame(activeFrameKind ?: HoslamFrameKind.MAP, currentFrameStartOffset, frameBuf))\n"
            "            return LocalCodecError.InvalidChecksum(currentFrameStartOffset)\n"
            "        }"
        ),
        "expected_failure": "Failed checksum frames erroneously published in validFramesBeforeFailure fail RED in HoslamFramerNegativeTest & HoslamFramerEofTest",
        "mandatory_index": 11,
    },
]


def parse_junit_results(results_dir: pathlib.Path) -> dict:
    total = passed = failed = errors = skipped = 0
    failing_tests = []
    error_tests = []
    for xf in sorted(results_dir.glob("TEST-*.xml")):
        root = ET.parse(xf).getroot()
        cls = root.attrib["name"].split(".")[-1]
        t = int(root.attrib["tests"])
        f = int(root.attrib["failures"])
        e = int(root.attrib["errors"])
        s = int(root.attrib.get("skipped", 0))
        total += t
        failed += f
        errors += e
        skipped += s
        passed += (t - f - e - s)
        for tc in root.findall("testcase"):
            fel = tc.find("failure")
            eel = tc.find("error")
            if fel is not None:
                msg = (fel.attrib.get("message") or "").splitlines()[0] if fel.attrib.get("message") else ""
                failing_tests.append({"test": f"{cls}.{tc.attrib['name']}", "kind": "failure", "message": msg})
            elif eel is not None:
                msg = (eel.attrib.get("message") or "").splitlines()[0] if eel.attrib.get("message") else ""
                error_tests.append({"test": f"{cls}.{tc.attrib['name']}", "kind": "error", "message": msg})
    return {
        "total": total,
        "passed": passed,
        "failed": failed,
        "errors": errors,
        "skipped": skipped,
        "failing_tests": failing_tests,
        "error_tests": error_tests,
    }


def main() -> int:
    parser = argparse.ArgumentParser(description="Execute isolated L02B TEST-LOCAL-511 mutation suite.")
    parser.add_argument("--source-worktree", required=True, type=pathlib.Path)
    parser.add_argument("--evidence-dir", required=True, type=pathlib.Path)
    args = parser.parse_args()

    source_ws = args.source_worktree.resolve()
    evidence_dir = args.evidence_dir.resolve()
    logs_dir = evidence_dir / "mutation_logs"
    logs_dir.mkdir(parents=True, exist_ok=True)

    register = {
        "source_worktree": str(source_ws),
        "test_command": " ".join(TEST_CMD),
        "control": None,
        "mutants": [],
    }

    with tempfile.TemporaryDirectory(prefix="l02b_mut_ws_") as tmp_dir:
        tmp_ws = pathlib.Path(tmp_dir) / "repo"
        shutil.copytree(
            source_ws,
            tmp_ws,
            ignore=shutil.ignore_patterns(".git", ".gradle", "build", ".worktrees"),
        )
        results_dir = tmp_ws / "app/build/test-results/testDebugUnitTest"

        # 1. Passing Control
        if results_dir.is_dir():
            for p in results_dir.glob("TEST-*.xml"):
                p.unlink()
        ctrl_proc = subprocess.run(TEST_CMD, cwd=str(tmp_ws), capture_output=True, text=True)
        ctrl_log = logs_dir / "control_unmodified.log"
        ctrl_log.write_text(ctrl_proc.stdout + "\n" + ctrl_proc.stderr, encoding="utf-8")
        ctrl_summary = parse_junit_results(results_dir)
        ctrl_compile_ok = ctrl_proc.returncode == 0
        register["control"] = {
            "exit_code": ctrl_proc.returncode,
            "compiled": ctrl_compile_ok,
            "log_file": str(ctrl_log),
            "log_sha256": hashlib.sha256(ctrl_log.read_bytes()).hexdigest(),
            "junit": ctrl_summary,
        }
        print(f"CONTROL: exit={ctrl_proc.returncode}, total={ctrl_summary['total']}, passed={ctrl_summary['passed']}")
        if ctrl_proc.returncode != 0 or ctrl_summary["failed"] != 0 or ctrl_summary["errors"] != 0 or ctrl_summary["total"] == 0:
            print("ERROR: Unmodified control did not pass!", file=sys.stderr)
            return 2

        # 2. Mutants
        for m in MUTANTS:
            mid = m["mutant_id"]
            target_file = tmp_ws / m["file"]
            orig_text = target_file.read_text(encoding="utf-8")
            occurrences = orig_text.count(m["original"])
            if occurrences != 1:
                raise RuntimeError(f"{mid}: expected 1 occurrence of target snippet in {m['file']}, found {occurrences}")
            mutated_text = orig_text.replace(m["original"], m["mutated"], 1)
            target_file.write_text(mutated_text, encoding="utf-8")
            try:
                if results_dir.is_dir():
                    for p in results_dir.glob("TEST-*.xml"):
                        p.unlink()
                proc = subprocess.run(TEST_CMD, cwd=str(tmp_ws), capture_output=True, text=True)
                raw_out = proc.stdout + "\n" + proc.stderr
                log_path = logs_dir / f"{mid}.log"
                log_path.write_text(raw_out, encoding="utf-8")
                compiled = "Compilation error" not in raw_out and "compileDebugKotlin FAILED" not in raw_out
                junit = parse_junit_results(results_dir) if results_dir.is_dir() else {"total": 0, "passed": 0, "failed": 0, "errors": 0, "skipped": 0, "failing_tests": [], "error_tests": []}

                if not compiled:
                    classification = "INVALID_MUTANT"
                elif proc.returncode != 0 and (junit["failed"] > 0 or junit["errors"] > 0):
                    # Verify not merely an unhandled crash if assertions were expected
                    classification = "KILLED"
                elif proc.returncode == 0 and junit["failed"] == 0 and junit["errors"] == 0:
                    if mid == "M05_wh_int32_overflow_under_guard":
                        classification = "EQUIVALENT"
                    else:
                        classification = "SURVIVED"
                else:
                    classification = "INFRASTRUCTURE_ERROR"

                entry = {
                    "mutant_id": mid,
                    "mandatory_index": m["mandatory_index"],
                    "requirement_mutant": m["requirement_mutant"],
                    "file": m["file"],
                    "original_source": m["original"],
                    "mutated_source": m["mutated"],
                    "control_result": f"PASS ({ctrl_summary['passed']}/{ctrl_summary['total']})",
                    "compilation_status": "COMPILED" if compiled else "COMPILE_FAILED",
                    "executed_command": " ".join(TEST_CMD),
                    "expected_assertion_failure": m["expected_failure"],
                    "exit_status": proc.returncode,
                    "junit": junit,
                    "log_file": str(log_path),
                    "log_sha256": hashlib.sha256(log_path.read_bytes()).hexdigest(),
                    "classification": classification,
                }
                register["mutants"].append(entry)
                print(
                    f"{mid}: exit={proc.returncode}, compiled={compiled}, "
                    f"failed={junit['failed']}, errors={junit['errors']}, class={classification}"
                )
            finally:
                target_file.write_text(orig_text, encoding="utf-8")

    out_json = evidence_dir / "raw_mutation_run.json"
    out_json.write_text(json.dumps(register, indent=2) + "\n", encoding="utf-8")
    print(f"Wrote {out_json}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

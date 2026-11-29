#!/usr/bin/env python3
"""
STAGE L02B-D Mutation Evidence Reconciliation Script (TEST-LOCAL-511).
Extracts exact committed candidate b9c0bed06dfbfdf04cb94d356b1fef37df82ce2d via git archive
into an external temporary directory, executes full :app:testDebugUnitTest (all 217 tests)
on the unmodified control and each single-fault mutant (including strict M05 equivalence probe
without removing the 1..1024 dimension guard), and saves patches, raw Gradle logs, extracted
JUnit XML failure details, JSON summary, and SHA256SUMS.txt outside the repository.
"""
import difflib
import hashlib
import json
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import time
import xml.etree.ElementTree as ET

REPO_WORKTREE = Path("/home/quan/workspace/project/weback-android/.worktrees/loc-001-l02b")
EXPECTED_CANDIDATE_SHA = "b9c0bed06dfbfdf04cb94d356b1fef37df82ce2d"
OUT_ROOT = Path("/home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_mutation_evidence")

MUTANTS = [
    {
        "id": "M01",
        "name": "checksum_bypass",
        "file": "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamStreamFramer.kt",
        "target": (
            "        if (computedChecksum != expectedChecksum) {\n"
            "            return LocalCodecError.InvalidChecksum(currentFrameStartOffset)\n"
            "        }"
        ),
        "replacement": (
            "        if (false && computedChecksum != expectedChecksum) {\n"
            "            return LocalCodecError.InvalidChecksum(currentFrameStartOffset)\n"
            "        }"
        ),
    },
    {
        "id": "M02",
        "name": "signed_byte_checksum",
        "file": "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamByteUtils.kt",
        "target": "            sum += bytes[i].toLong() and 0xFFL",
        "replacement": "            sum += bytes[i].toLong()",
    },
    {
        "id": "M03",
        "name": "big_endian_u32_swap",
        "file": "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamByteUtils.kt",
        "target": (
            "        return (bytes[offset].toLong() and 0xFFL) or\n"
            "            ((bytes[offset + 1].toLong() and 0xFFL) shl 8) or\n"
            "            ((bytes[offset + 2].toLong() and 0xFFL) shl 16) or\n"
            "            ((bytes[offset + 3].toLong() and 0xFFL) shl 24)"
        ),
        "replacement": (
            "        return ((bytes[offset].toLong() and 0xFFL) shl 24) or\n"
            "            ((bytes[offset + 1].toLong() and 0xFFL) shl 16) or\n"
            "            ((bytes[offset + 2].toLong() and 0xFFL) shl 8) or\n"
            "            (bytes[offset + 3].toLong() and 0xFFL)"
        ),
    },
    {
        "id": "M04",
        "name": "signed_int_frame_length_0x80000010",
        "file": "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamStreamFramer.kt",
        "target": "        val declaredLength = HoslamByteUtils.readU32Le(headerBuffer, 8)",
        "replacement": "        val declaredLength = HoslamByteUtils.readU32Le(headerBuffer, 8).toInt().toLong()",
    },
    {
        "id": "M05",
        "name": "wh_int32_overflow_strict_under_approved_guards",
        "file": "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFrameDecoder.kt",
        "target": "        val pixelCount = width * height",
        "replacement": "        val pixelCount = (width.toInt() * height.toInt()).toLong()",
    },
    {
        "id": "M06",
        "name": "signed_byte_pixel_extension",
        "file": "app/src/main/java/com/weback/robot/domain/map/RasterSnapshot.kt",
        "target": "        return pixels[y * width + x].toInt() and 0xFF",
        "replacement": "        return pixels[y * width + x].toInt()",
    },
    {
        "id": "M07",
        "name": "prealloc_cap_bypass",
        "file": "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamStreamFramer.kt",
        "target": "        if (declaredLength > MAX_FRAME_BYTES) {",
        "replacement": "        if (declaredLength > 4_194_304L) {",
    },
    {
        "id": "M08",
        "name": "total_length_aligned_plus_4_bypass",
        "file": "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFrameDecoder.kt",
        "target": "        if (rawFrame.totalLength.toLong() != aligned + RawHoslamFrame.CHECKSUM_BYTES.toLong()) {",
        "replacement": "        if (false && rawFrame.totalLength.toLong() != aligned + RawHoslamFrame.CHECKSUM_BYTES.toLong()) {",
    },
    {
        "id": "M09",
        "name": "nonzero_padding_bypass",
        "file": "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFrameDecoder.kt",
        "target": "            if (rawFrame.frameByteAt(padOffset) != 0) {",
        "replacement": "            if (false && rawFrame.frameByteAt(padOffset) != 0) {",
    },
    {
        "id": "M10",
        "name": "zlib_inflater_insertion",
        "file": "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFrameDecoder.kt",
        "target": "        val pixels = frameBytes.copyOfRange(MAP_RASTER_OFFSET, endInt)",
        "replacement": (
            "        val rawPixels = frameBytes.copyOfRange(MAP_RASTER_OFFSET, endInt)\n"
            "        val pixels = run {\n"
            "            val inflater = java.util.zip.Inflater()\n"
            "            try {\n"
            "                inflater.setInput(rawPixels)\n"
            "                val out = ByteArray(1024)\n"
            "                val n = inflater.inflate(out)\n"
            "                if (n > 0) out.copyOf(n) else rawPixels\n"
            "            } catch (_: Exception) {\n"
            "                rawPixels\n"
            "            } finally {\n"
            "                inflater.end()\n"
            "            }\n"
            "        }"
        ),
    },
    {
        "id": "M11a",
        "name": "partial_or_failed_frame_publish_in_framer",
        "file": "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamStreamFramer.kt",
        "target": (
            "        if (computedChecksum != expectedChecksum) {\n"
            "            return LocalCodecError.InvalidChecksum(currentFrameStartOffset)\n"
            "        }"
        ),
        "replacement": (
            "        if (computedChecksum != expectedChecksum) {\n"
            "            activeFrameKind?.let { k ->\n"
            "                onFrame(RawHoslamFrame(k, currentFrameStartOffset, frameBuf))\n"
            "            }\n"
            "            return LocalCodecError.InvalidChecksum(currentFrameStartOffset)\n"
            "        }"
        ),
    },
]


def sha256_file(p: Path) -> str:
    return hashlib.sha256(p.read_bytes()).hexdigest()


def parse_junit_results(results_dir: Path) -> dict:
    total = skipped = failures = errors = 0
    failed_cases = []
    if not results_dir.is_dir():
        return {"total": 0, "skipped": 0, "failures": 0, "errors": 0, "failed_cases": []}
    for xml_path in sorted(results_dir.glob("TEST-*.xml")):
        root = ET.parse(xml_path).getroot()
        total += int(root.attrib["tests"])
        skipped += int(root.attrib["skipped"])
        failures += int(root.attrib["failures"])
        errors += int(root.attrib["errors"])
        for tc in root.findall("testcase"):
            for tag in ("failure", "error"):
                el = tc.find(tag)
                if el is not None:
                    failed_cases.append({
                        "classname": tc.attrib["classname"],
                        "name": tc.attrib["name"],
                        "kind": tag,
                        "type": el.attrib.get("type", ""),
                        "message": el.attrib.get("message", ""),
                        "text_head": (el.text or "").strip().splitlines()[:6],
                    })
    return {
        "total": total,
        "skipped": skipped,
        "failures": failures,
        "errors": errors,
        "failed_cases": failed_cases,
    }


def run_full_unit_tests(workdir: Path) -> tuple[int, str, float]:
    # Clean previous XMLs so every mutant produces strictly fresh JUnit XMLs
    res_dir = workdir / "app/build/test-results/testDebugUnitTest"
    if res_dir.exists():
        shutil.rmtree(res_dir)
    t0 = time.monotonic()
    proc = subprocess.run(
        ["./gradlew", "testDebugUnitTest", "--no-daemon", "--console=plain"],
        cwd=str(workdir),
        capture_output=True,
        text=True,
        timeout=300,
    )
    dt = time.monotonic() - t0
    combined = (proc.stdout or "") + "\n--- STDERR ---\n" + (proc.stderr or "")
    return proc.returncode, combined, dt


def main() -> int:
    head_sha = subprocess.check_output(
        ["git", "-C", str(REPO_WORKTREE), "rev-parse", "HEAD"], text=True
    ).strip()
    if head_sha != EXPECTED_CANDIDATE_SHA:
        print(f"ERROR: HEAD={head_sha} != {EXPECTED_CANDIDATE_SHA}", file=sys.stderr)
        return 2

    if OUT_ROOT.exists():
        shutil.rmtree(OUT_ROOT)
    patches_dir = OUT_ROOT / "patches"
    logs_dir = OUT_ROOT / "logs"
    patches_dir.mkdir(parents=True, exist_ok=True)
    logs_dir.mkdir(parents=True, exist_ok=True)

    summary = {
        "candidate_sha": head_sha,
        "base_sha": subprocess.check_output(
            ["git", "-C", str(REPO_WORKTREE), "rev-parse", "origin/main"], text=True
        ).strip(),
        "results": [],
    }

    with tempfile.TemporaryDirectory(prefix="l02b_mut_verify_") as tmp:
        tmp_path = Path(tmp)
        tar_path = tmp_path / "candidate.tar"
        workdir = tmp_path / "repo"
        workdir.mkdir()
        subprocess.run(
            ["git", "-C", str(REPO_WORKTREE), "archive", "--format=tar", "-o", str(tar_path), head_sha],
            check=True,
        )
        subprocess.run(["tar", "-xf", str(tar_path), "-C", str(workdir)], check=True)
        # Copy local.properties if present in worktree so ANDROID_HOME / SDK matches if needed
        lp = REPO_WORKTREE / "local.properties"
        if lp.is_file():
            shutil.copy2(lp, workdir / "local.properties")

        # Unmodified control run
        base_rc, base_log, base_dt = run_full_unit_tests(workdir)
        base_junit = parse_junit_results(workdir / "app/build/test-results/testDebugUnitTest")
        base_log_path = logs_dir / "BASELINE_control.log"
        base_log_path.write_text(base_log, encoding="utf-8")
        print(f"[BASELINE] exit={base_rc} total={base_junit['total']} dt={base_dt:.2f}s")
        summary["baseline"] = {
            "exit_code": base_rc,
            "duration_seconds": round(base_dt, 2),
            "junit": base_junit,
            "log_file": str(base_log_path),
            "log_sha256": sha256_file(base_log_path),
        }
        if base_rc != 0:
            print("BASELINE FAILED!", file=sys.stderr)
            return 1

        for mut in MUTANTS:
            target_path = workdir / mut["file"]
            original_text = target_path.read_text(encoding="utf-8")
            assert original_text.count(mut["target"]) == 1, f"{mut['id']} target count != 1"
            mutated_text = original_text.replace(mut["target"], mut["replacement"], 1)

            patch_text = "".join(
                difflib.unified_diff(
                    original_text.splitlines(keepends=True),
                    mutated_text.splitlines(keepends=True),
                    fromfile=f"a/{mut['file']}",
                    tofile=f"b/{mut['file']}",
                )
            )
            patch_path = patches_dir / f"{mut['id']}_{mut['name']}.patch"
            patch_path.write_text(patch_text, encoding="utf-8")

            target_path.write_text(mutated_text, encoding="utf-8")
            try:
                rc, log_text, dt = run_full_unit_tests(workdir)
                junit = parse_junit_results(workdir / "app/build/test-results/testDebugUnitTest")
                compile_ok = "Task :app:compileDebugKotlin" in log_text and "Task :app:compileDebugKotlin FAILED" not in log_text
                log_path = logs_dir / f"{mut['id']}_{mut['name']}.log"
                log_path.write_text(log_text, encoding="utf-8")

                if mut["id"] == "M05":
                    classification = "EQUIVALENT" if rc == 0 else "KILLED"
                else:
                    classification = "KILLED" if (rc != 0 and compile_ok and junit["failures"] + junit["errors"] > 0) else "INVALID_OR_SURVIVED"

                print(
                    f"[{mut['id']}] {mut['name']}: exit={rc} compile_ok={compile_ok} "
                    f"tests={junit['total']} fail={junit['failures']} err={junit['errors']} "
                    f"class={classification} ({dt:.2f}s)"
                )
                summary["results"].append({
                    "id": mut["id"],
                    "name": mut["name"],
                    "file": mut["file"],
                    "exit_code": rc,
                    "compile_succeeded": compile_ok,
                    "duration_seconds": round(dt, 2),
                    "classification": classification,
                    "junit": junit,
                    "patch_file": str(patch_path),
                    "patch_sha256": sha256_file(patch_path),
                    "log_file": str(log_path),
                    "log_sha256": sha256_file(log_path),
                })
            finally:
                target_path.write_text(original_text, encoding="utf-8")

    summary_path = OUT_ROOT / "mutation_results.json"
    summary_path.write_text(json.dumps(summary, indent=2) + "\n", encoding="utf-8")

    sha_lines = []
    for p in sorted(OUT_ROOT.rglob("*")):
        if p.is_file() and p.name != "SHA256SUMS.txt":
            sha_lines.append(f"{sha256_file(p)}  {p.relative_to(OUT_ROOT)}")
    (OUT_ROOT / "SHA256SUMS.txt").write_text("\n".join(sha_lines) + "\n", encoding="utf-8")
    print(f"Evidence written cleanly to {OUT_ROOT}")
    return 0


if __name__ == "__main__":
    sys.exit(main())

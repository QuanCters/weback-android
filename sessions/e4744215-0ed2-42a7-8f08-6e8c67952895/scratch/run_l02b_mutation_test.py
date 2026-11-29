#!/usr/bin/env python3
"""
TEST-LOCAL-511: Isolated Temporary-Workspace Mutation Protocol (POL-INT-01 §4 Step 8, L02B).
Copies the L02B candidate worktree into tempfile.TemporaryDirectory(), sequentially injects
single-fault mutants into production codec/domain files, verifies each mutant fails RED
under Gradle unit tests, restores cleanly between mutants, and deletes the temporary directory.
"""
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import time

SOURCE_REPO = Path("/home/quan/workspace/project/weback-android/.worktrees/loc-001-l02b")

MUTANTS = [
    {
        "id": "M01",
        "name": "checksum_bypass",
        "file": "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamStreamFramer.kt",
        "target": "        if (computedChecksum != expectedChecksum) {\n            return LocalCodecError.InvalidChecksum(currentFrameStartOffset)\n        }",
        "replacement": "        if (false && computedChecksum != expectedChecksum) {\n            return LocalCodecError.InvalidChecksum(currentFrameStartOffset)\n        }",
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
        "name": "wh_int32_overflow",
        "file": "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFrameDecoder.kt",
        "target": (
            "        if (width !in MIN_DIMENSION..MAX_DIMENSION || height !in MIN_DIMENSION..MAX_DIMENSION) {\n"
            "            return HoslamDecodeResult.Failed(\n"
            "                LocalCodecError.InvalidDimensions(\n"
            "                    frameStartOffset = rawFrame.frameStartOffset,\n"
            "                    width = width,\n"
            "                    height = height\n"
            "                )\n"
            "            )\n"
            "        }\n\n"
            "        val pixelCount = width * height\n"
            "        if (pixelCount > MAX_PIXEL_COUNT) {"
        ),
        "replacement": (
            "        val pixelCount = (width.toInt() * height.toInt()).toLong()\n"
            "        if (width < MIN_DIMENSION || height < MIN_DIMENSION || pixelCount > MAX_PIXEL_COUNT) {"
        ),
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


def ignore_dirs(_dir: str, names: list[str]) -> set[str]:
    ignored = {".git", ".gradle", ".kotlin", "build", "artifacts"}
    return {n for n in names if n in ignored}


def run_codec_tests(workdir: Path) -> tuple[int, str]:
    proc = subprocess.run(
        [
            "./gradlew",
            "testDebugUnitTest",
            "--tests",
            "com.weback.robot.protocol.local.codec.*",
            "--no-daemon",
            "--console=plain",
        ],
        cwd=str(workdir),
        capture_output=True,
        text=True,
        timeout=180,
    )
    output = (proc.stdout or "") + "\n" + (proc.stderr or "")
    return proc.returncode, output


def main() -> int:
    with tempfile.TemporaryDirectory(prefix="l02b_mut_") as tmp:
        workdir = Path(tmp) / "repo"
        shutil.copytree(SOURCE_REPO, workdir, ignore=ignore_dirs)

        # Baseline sanity check inside temp workspace before mutating
        t0 = time.monotonic()
        base_rc, base_out = run_codec_tests(workdir)
        print(f"BASELINE exit={base_rc} ({time.monotonic() - t0:.2f}s)")
        if base_rc != 0:
            print(base_out[-2000:])
            return 1

        failures = []
        for mut in MUTANTS:
            target_path = workdir / mut["file"]
            original_text = target_path.read_text(encoding="utf-8")
            if original_text.count(mut["target"]) != 1:
                print(f"[{mut['id']}] ERROR: target count={original_text.count(mut['target'])} in {mut['file']}")
                failures.append(mut["id"])
                continue

            mutated_text = original_text.replace(mut["target"], mut["replacement"], 1)
            target_path.write_text(mutated_text, encoding="utf-8")
            try:
                t1 = time.monotonic()
                rc, out = run_codec_tests(workdir)
                dt = time.monotonic() - t1
                status = "KILLED (RED)" if rc != 0 else "SURVIVED (GREEN)"
                print(f"[{mut['id']}] {mut['name']}: {status} exit={rc} ({dt:.2f}s)")
                if rc == 0:
                    failures.append(mut["id"])
                else:
                    failed_lines = [line for line in out.splitlines() if "FAILED" in line or "error:" in line.lower() or "AssertionError" in line]
                    for line in failed_lines[:4]:
                        print(f"    {line}")
            finally:
                target_path.write_text(original_text, encoding="utf-8")

        if failures:
            print(f"MUTATION_PROTOCOL_FAIL: surviving/errored mutants={failures}")
            return 1
        print("MUTATION_PROTOCOL_PASS: 11/11 L02B-applicable mutants killed RED in isolated temp workspace.")
        print("NOTE: Mutant 11b (LocalMapRepository aux/traj freshness reset) applies in Stage L03A when LocalMapRepository is introduced.")
        return 0


if __name__ == "__main__":
    sys.exit(main())

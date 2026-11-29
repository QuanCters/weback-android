#!/usr/bin/env python3
"""
Archived L02A-G5 targeted single-fault mutation probe runner.
Intended strictly for isolated temporary copies outside the canonical repository.
Does NOT represent or satisfy Task 3 / L02B TEST-LOCAL-511 (11-mutant contract).
"""
import argparse
import pathlib
import subprocess
import xml.etree.ElementTree as ET


MUTANT_SPECS = [
    (
        "M1_signed_u32_lane3",
        "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamByteUtils.kt",
        "((bytes[offset + 3].toLong() and 0xFFL) shl 24)",
        "(bytes[offset + 3].toLong() shl 24)",
    ),
    (
        "M2_signed_int_length_cast",
        "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamStreamFramer.kt",
        "val declaredLength = HoslamByteUtils.readU32Le(headerBuffer, 8)\n        if (declaredLength < MIN_FRAME_BYTES) {",
        "val declaredLength = HoslamByteUtils.readU32Le(headerBuffer, 8)\n        if (declaredLength.toInt() < MIN_FRAME_BYTES) {",
    ),
    (
        "M3_checksum_bypass",
        "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamStreamFramer.kt",
        "if (computedChecksum != expectedChecksum) {",
        "if (false && computedChecksum != expectedChecksum) {",
    ),
    (
        "M4_compilable_terminal_bypass",
        "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamStreamFramer.kt",
        "        val existingError = terminalError\n        if (existingError != null) {\n            return HoslamFeedResult.Failed(emptyList(), existingError)\n        }",
        "        // Mutant M4: bypass terminalError guard in feed()",
    ),
    (
        "M5_raw_frame_no_defensive_copy",
        "app/src/main/java/com/weback/robot/domain/map/RawHoslamFrame.kt",
        "private val bytes: ByteArray = rawFrameBytes.copyOf()",
        "private val bytes: ByteArray = rawFrameBytes",
    ),
    (
        "M6_max_plus_one_off_by_one",
        "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamStreamFramer.kt",
        "if (declaredLength > MAX_FRAME_BYTES) {",
        "if (declaredLength > MAX_FRAME_BYTES + 1L) {",
    ),
]


def main() -> int:
    parser = argparse.ArgumentParser(description="Run L02A-G5 targeted single-fault mutation probes in an isolated workspace.")
    parser.add_argument("--workspace", required=True, type=pathlib.Path, help="Isolated temporary workspace copy")
    args = parser.parse_args()
    ws = args.workspace.resolve()

    all_killed = True
    for mid, rel_path, old_s, new_s in MUTANT_SPECS:
        target = ws / rel_path
        orig_text = target.read_text(encoding="utf-8")
        assert old_s in orig_text, f"Target snippet missing for {mid} in {target}"
        target.write_text(orig_text.replace(old_s, new_s, 1), encoding="utf-8")
        try:
            results_dir = ws / "app/build/test-results/testDebugUnitTest"
            for xml_path in results_dir.glob("TEST-*.xml"):
                xml_path.unlink()
            proc = subprocess.run(
                ["./gradlew", "testDebugUnitTest", "--tests", "com.weback.robot.protocol.local.codec.*", "--no-daemon"],
                cwd=str(ws),
                capture_output=True,
                text=True,
            )
            failed = []
            for xf in sorted(results_dir.glob("TEST-com.weback.robot.protocol.local.codec.*.xml")):
                root = ET.parse(xf).getroot()
                cls = root.attrib["name"].split(".")[-1]
                for tc in root.findall("testcase"):
                    if tc.find("failure") is not None or tc.find("error") is not None:
                        failed.append(f"{cls}.{tc.attrib['name']}")
            killed = proc.returncode != 0 and len(failed) > 0
            all_killed = all_killed and killed
            print(f"MUTANT {mid}: gradle_exit={proc.returncode}, killed={killed}, failing_tests={len(failed)}")
            for ft in failed:
                print(f"    killed_by: {ft}")
        finally:
            target.write_text(orig_text, encoding="utf-8")

    return 0 if all_killed else 1


if __name__ == "__main__":
    raise SystemExit(main())

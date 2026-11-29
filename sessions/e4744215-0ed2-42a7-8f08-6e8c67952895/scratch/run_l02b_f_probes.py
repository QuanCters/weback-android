#!/usr/bin/env python3
"""External verification probes for STAGE L02B-F (Phases 2 & 3).

Executes entirely outside the repository using `git archive` of candidate
b9c0bed06dfbfdf04cb94d356b1fef37df82ce2d:
1. Unmodified control run of `:app:testDebugUnitTest` + `javap` bytecode dump.
2. Strict M05 patch (`(width.toInt() * height.toInt()).toLong()` under unchanged
   1..1024 dimension guards) compilation + full unit test run + `javap` diff.
3. Executable domain & JVM bytecode equivalence check across all 1,048,576 pairs
   in [1..1024] x [1..1024] plus 144 invalid/overflow-prone u32 boundary pairs.
4. Supplemental `M05-GUARD` probe (`width < MIN_DIMENSION || height < MIN_DIMENSION`)
   single-fault isolation test proving behavioral assertion kill when upper
   dimension bound is bypassed while preserving Long multiplication & MAX_PIXEL_COUNT.
"""

from __future__ import annotations

import difflib
import hashlib
import json
import os
import shutil
import subprocess
import sys
import tempfile
import time
import xml.etree.ElementTree as ET
from pathlib import Path

REPO_WORKTREE = Path("/home/quan/workspace/project/weback-android/.worktrees/loc-001-l02b")
CANDIDATE_SHA = "b9c0bed06dfbfdf04cb94d356b1fef37df82ce2d"
DECODER_REL = "app/src/main/java/com/weback/robot/protocol/local/codec/HoslamFrameDecoder.kt"
DECODER_CLASS_REL = (
    "app/build/tmp/kotlin-classes/debug/com/weback/robot/protocol/local/codec/HoslamFrameDecoder.class"
)
OUT_DIR = Path(
    "/home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence"
)


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def sha256_file(path: Path) -> str:
    return sha256_bytes(path.read_bytes())


def make_unified_diff(rel_path: str, old_text: str, new_text: str) -> str:
    old_lines = old_text.splitlines(keepends=True)
    new_lines = new_text.splitlines(keepends=True)
    diff = difflib.unified_diff(
        old_lines,
        new_lines,
        fromfile=f"a/{rel_path}",
        tofile=f"b/{rel_path}",
    )
    return "".join(diff)


def parse_junit_dir(xml_dir: Path) -> dict:
    total = 0
    failures = 0
    errors = 0
    skipped = 0
    failed_cases = []
    xml_files = sorted(xml_dir.glob("TEST-*.xml"))
    for xml_path in xml_files:
        root = ET.parse(xml_path).getroot()
        total += int(root.attrib.get("tests", 0))
        failures += int(root.attrib.get("failures", 0))
        errors += int(root.attrib.get("errors", 0))
        skipped += int(root.attrib.get("skipped", 0))
        for tc in root.findall("testcase"):
            for tag in ("failure", "error"):
                elem = tc.find(tag)
                if elem is not None:
                    text = elem.text or ""
                    failed_cases.append(
                        {
                            "classname": tc.attrib.get("classname", ""),
                            "name": tc.attrib.get("name", ""),
                            "kind": tag,
                            "type": elem.attrib.get("type", ""),
                            "message": elem.attrib.get("message", ""),
                            "text_head": text.splitlines()[:8],
                        }
                    )
    return {
        "xml_file_count": len(xml_files),
        "total": total,
        "failures": failures,
        "errors": errors,
        "skipped": skipped,
        "passed": total - failures - errors - skipped,
        "failed_cases": failed_cases,
    }


def extract_decode_map_javap(class_file: Path) -> str:
    proc = subprocess.run(
        ["javap", "-c", "-p", str(class_file)],
        capture_output=True,
        text=True,
        check=True,
    )
    lines = proc.stdout.splitlines()
    captured = []
    in_method = False
    for line in lines:
        if "decodeMap(" in line:
            in_method = True
        if in_method:
            if captured and line.strip() == "":
                # Check if next section is another method; keep going until empty line after Code block
                captured.append(line)
                continue
            if (
                captured
                and not line.startswith(" ")
                and line.strip() != ""
                and line.strip() != "}"
            ):
                break
            captured.append(line)
            if line.strip() == "}":
                break
    # Better parser: capture from "decodeMap(" until the next method declaration header
    result = []
    recording = False
    for line in lines:
        if not recording:
            if "decodeMap(" in line:
                recording = True
                result.append(line)
        else:
            stripped = line.strip()
            if (
                stripped
                and not line.startswith("        ")
                and not stripped.startswith("Code:")
                and not stripped.startswith("StackMapTable:")
                and not stripped.startswith("LineNumberTable:")
                and not stripped.startswith("LocalVariableTable:")
                and not stripped[0].isdigit()
                and "(" in stripped
                and ";" in stripped
            ):
                break
            if stripped == "}":
                break
            result.append(line)
    return "\n".join(result).rstrip() + "\n"


def run_gradle_unit_tests(work_dir: Path, log_path: Path) -> dict:
    junit_dir = work_dir / "app/build/test-results/testDebugUnitTest"
    if junit_dir.exists():
        shutil.rmtree(junit_dir)
    t0 = time.monotonic()
    proc = subprocess.run(
        ["./gradlew", "testDebugUnitTest", "--no-daemon", "--console=plain"],
        cwd=work_dir,
        capture_output=True,
        text=True,
    )
    duration = round(time.monotonic() - t0, 2)
    combined_log = proc.stdout
    if proc.stderr:
        combined_log += "\n--- STDERR ---\n" + proc.stderr
    log_path.write_text(combined_log, encoding="utf-8")

    compile_succeeded = True
    for marker in (
        "Execution failed for task ':app:compileDebugKotlin'",
        "Execution failed for task ':app:compileDebugUnitTestKotlin'",
        "> Compilation error",
    ):
        if marker in combined_log:
            compile_succeeded = False
            break

    junit = parse_junit_dir(junit_dir) if junit_dir.exists() else {
        "xml_file_count": 0,
        "total": 0,
        "failures": 0,
        "errors": 0,
        "skipped": 0,
        "passed": 0,
        "failed_cases": [],
    }
    return {
        "exit_code": proc.returncode,
        "duration_seconds": duration,
        "compile_succeeded": compile_succeeded,
        "junit": junit,
        "log_file": str(log_path),
        "log_sha256": sha256_file(log_path),
    }


def run_equivalence_executable_check(work_dir: Path, out_file: Path) -> dict:
    lines = []
    lines.append("=== M05 EXECUTABLE DOMAIN & BYTECODE EQUIVALENCE CHECK ===")
    lines.append(f"Candidate SHA: {CANDIDATE_SHA}")
    lines.append("")

    # 1. Exhaustive Python verification over all 1..1024 x 1..1024 pairs
    min_dim, max_dim = 1, 1024
    max_pixel_count = 1_048_576
    int32_max = 0x7FFF_FFFF

    def to_int32(u: int) -> int:
        u32 = u & 0xFFFF_FFFF
        return u32 - 0x1_0000_0000 if u32 >= 0x8000_0000 else u32

    def int32_mul_as_long(w: int, h: int) -> int:
        return to_int32(to_int32(w) * to_int32(h))

    checked_pairs = 0
    mismatches = 0
    min_prod = None
    max_prod = None
    for w in range(min_dim, max_dim + 1):
        for h in range(min_dim, max_dim + 1):
            orig = w * h
            mut = int32_mul_as_long(w, h)
            checked_pairs += 1
            if orig != mut or orig <= 0 or orig > max_pixel_count or orig >= int32_max:
                mismatches += 1
            if min_prod is None or orig < min_prod:
                min_prod = orig
            if max_prod is None or orig > max_prod:
                max_prod = orig

    lines.append("[1] Python Exhaustive Bounded Domain Check ([1..1024] x [1..1024]):")
    lines.append(f"    Pairs evaluated         : {checked_pairs}")
    lines.append(f"    Mismatches              : {mismatches}")
    lines.append(f"    Observed min(width*h)   : {min_prod}")
    lines.append(f"    Observed max(width*h)   : {max_prod} (strictly < Int.MAX_VALUE={int32_max})")

    # 2. Boundary / overflow-prone u32 inputs outside [1..1024] x [1..1024]
    boundary_vals = [
        0,
        1,
        1024,
        1025,
        46340,
        46341,
        65535,
        65536,
        0x1000_0000,
        0x7FFF_FFFF,
        0x8000_0000,
        0xFFFF_FFFF,
    ]
    rejected_before_mul = 0
    accepted_boundary = 0
    divergent_if_unguarded = []
    for w in boundary_vals:
        for h in boundary_vals:
            in_domain = (min_dim <= w <= max_dim) and (min_dim <= h <= max_dim)
            if in_domain:
                accepted_boundary += 1
            else:
                rejected_before_mul += 1
                orig = w * h
                mut = int32_mul_as_long(w, h)
                if orig != mut:
                    divergent_if_unguarded.append((hex(w), hex(h), orig, mut))

    lines.append("")
    lines.append("[2] Boundary & Overflow-Prone u32 Guard Short-Circuit Check (12x12 = 144 pairs):")
    lines.append(f"    In-domain pairs checked : {accepted_boundary}")
    lines.append(f"    Out-of-domain pairs     : {rejected_before_mul} (all exit at HoslamFrameDecoder.kt:74 before line 84)")
    lines.append(f"    Unreachable Int32 overflows prevented by line 74 guard (sample): {len(divergent_if_unguarded)} of {rejected_before_mul}")
    for sample in divergent_if_unguarded[:8]:
        lines.append(f"      - w={sample[0]}, h={sample[1]}: long_mul={sample[2]} vs i32_mul={sample[3]} (never reached due to line 74 return)")

    # 3. Real JVM compiled arithmetic equivalence check via javac/java
    java_src = work_dir / "_m05_jvm_check" / "M05DomainCheck.java"
    java_src.parent.mkdir(parents=True, exist_ok=True)
    java_src.write_text(
        """public final class M05DomainCheck {
    public static void main(String[] args) {
        long count = 0L;
        long mismatches = 0L;
        long minProd = Long.MAX_VALUE;
        long maxProd = Long.MIN_VALUE;
        for (long w = 1L; w <= 1024L; w++) {
            for (long h = 1L; h <= 1024L; h++) {
                long orig = w * h; // lmul
                long mut = (long) ((int) w * (int) h); // l2i; l2i; imul; i2l
                count++;
                if (orig != mut || orig < 1L || orig > 1_048_576L || orig >= Integer.MAX_VALUE) {
                    mismatches++;
                }
                if (orig < minProd) minProd = orig;
                if (orig > maxProd) maxProd = orig;
            }
        }
        System.out.println("jvm_pairs=" + count);
        System.out.println("jvm_mismatches=" + mismatches);
        System.out.println("jvm_min=" + minProd);
        System.out.println("jvm_max=" + maxProd);
        if (mismatches != 0L || count != 1_048_576L) {
            System.exit(2);
        }
    }
}
""",
        encoding="utf-8",
    )
    subprocess.run(["javac", str(java_src)], check=True)
    java_run = subprocess.run(
        ["java", "-cp", str(java_src.parent), "M05DomainCheck"],
        capture_output=True,
        text=True,
        check=True,
    )
    lines.append("")
    lines.append("[3] Real HotSpot JVM Execution (`long*long` vs `(long)((int)w*(int)h)` over 1,048,576 pairs):")
    for line in java_run.stdout.strip().splitlines():
        lines.append(f"    {line}")

    text = "\n".join(lines) + "\n"
    out_file.write_text(text, encoding="utf-8")
    return {
        "checked_pairs": checked_pairs,
        "mismatches": mismatches,
        "min_prod": min_prod,
        "max_prod": max_prod,
        "rejected_boundary_pairs": rejected_before_mul,
        "divergent_if_unguarded_count": len(divergent_if_unguarded),
        "jvm_stdout": java_run.stdout.strip().splitlines(),
        "report_file": str(out_file),
        "report_sha256": sha256_file(out_file),
    }


def main() -> int:
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    resolved_head = subprocess.run(
        ["git", "-C", str(REPO_WORKTREE), "rev-parse", "HEAD"],
        capture_output=True,
        text=True,
        check=True,
    ).stdout.strip()
    if resolved_head != CANDIDATE_SHA:
        raise RuntimeError(f"HEAD mismatch: {resolved_head} != {CANDIDATE_SHA}")

    with tempfile.TemporaryDirectory(prefix="l02b_f_probe_") as tmp:
        tmp_path = Path(tmp)
        tar_path = tmp_path / "candidate.tar"
        repo_dir = tmp_path / "repo"
        repo_dir.mkdir(parents=True, exist_ok=True)

        subprocess.run(
            [
                "git",
                "-C",
                str(REPO_WORKTREE),
                "archive",
                "--format=tar",
                "-o",
                str(tar_path),
                CANDIDATE_SHA,
            ],
            check=True,
        )
        subprocess.run(["tar", "-xf", str(tar_path), "-C", str(repo_dir)], check=True)
        tar_path.unlink()

        local_props = REPO_WORKTREE / "local.properties"
        if local_props.exists():
            shutil.copy2(local_props, repo_dir / "local.properties")

        decoder_path = repo_dir / DECODER_REL
        original_decoder = decoder_path.read_text(encoding="utf-8")

        # 1. Baseline control run + bytecode extraction
        print("[1/4] Running unmodified control :app:testDebugUnitTest ...", flush=True)
        baseline_res = run_gradle_unit_tests(repo_dir, OUT_DIR / "BASELINE_control.log")
        if baseline_res["exit_code"] != 0:
            raise RuntimeError("Baseline control run failed!")
        baseline_javap = extract_decode_map_javap(repo_dir / DECODER_CLASS_REL)
        (OUT_DIR / "decodeMap_baseline_javap.txt").write_text(baseline_javap, encoding="utf-8")

        # 2. Strict M05-only control run + bytecode extraction
        print("[2/4] Running strict M05-only probe (under unchanged 1..1024 guards) ...", flush=True)
        old_line = "        val pixelCount = width * height\n"
        new_m05_line = "        val pixelCount = (width.toInt() * height.toInt()).toLong()\n"
        if original_decoder.count(old_line) != 1:
            raise RuntimeError("Unexpected occurrence count of `val pixelCount = width * height`")
        m05_source = original_decoder.replace(old_line, new_m05_line, 1)
        m05_patch = make_unified_diff(DECODER_REL, original_decoder, m05_source)
        m05_patch_path = OUT_DIR / "M05_strict.patch"
        m05_patch_path.write_text(m05_patch, encoding="utf-8")

        decoder_path.write_text(m05_source, encoding="utf-8")
        time.sleep(0.05)
        m05_res = run_gradle_unit_tests(repo_dir, OUT_DIR / "M05_strict_execution.log")
        m05_javap = extract_decode_map_javap(repo_dir / DECODER_CLASS_REL)
        (OUT_DIR / "decodeMap_m05_javap.txt").write_text(m05_javap, encoding="utf-8")
        m05_javap_diff = "".join(
            difflib.unified_diff(
                baseline_javap.splitlines(keepends=True),
                m05_javap.splitlines(keepends=True),
                fromfile="decodeMap_baseline.javap",
                tofile="decodeMap_m05.javap",
            )
        )
        (OUT_DIR / "decodeMap_javap.diff").write_text(m05_javap_diff, encoding="utf-8")

        # 3. Executable bounded-domain + JVM check
        print("[3/4] Running executable M05 domain equivalence check ...", flush=True)
        equiv_res = run_equivalence_executable_check(repo_dir, OUT_DIR / "m05_equivalence_check.txt")

        # 4. Supplemental M05-GUARD single-fault upper-bound bypass probe
        print("[4/4] Running supplemental M05-GUARD probe (upper dimension bound bypass) ...", flush=True)
        old_guard = "        if (width !in MIN_DIMENSION..MAX_DIMENSION || height !in MIN_DIMENSION..MAX_DIMENSION) {\n"
        new_guard = "        if (width < MIN_DIMENSION || height < MIN_DIMENSION) {\n"
        if original_decoder.count(old_guard) != 1:
            raise RuntimeError("Unexpected occurrence count of upper+lower dimension guard line")
        m05_guard_source = original_decoder.replace(old_guard, new_guard, 1)
        m05_guard_patch = make_unified_diff(DECODER_REL, original_decoder, m05_guard_source)
        m05_guard_patch_path = OUT_DIR / "M05-GUARD_dimension_upper_bound_bypass.patch"
        m05_guard_patch_path.write_text(m05_guard_patch, encoding="utf-8")

        decoder_path.write_text(m05_guard_source, encoding="utf-8")
        time.sleep(0.05)
        m05_guard_res = run_gradle_unit_tests(
            repo_dir, OUT_DIR / "M05-GUARD_dimension_upper_bound_bypass.log"
        )
        m05_guard_javap = extract_decode_map_javap(repo_dir / DECODER_CLASS_REL)
        (OUT_DIR / "decodeMap_m05_guard_javap.txt").write_text(m05_guard_javap, encoding="utf-8")

        summary = {
            "candidate_sha": CANDIDATE_SHA,
            "baseline_control": baseline_res,
            "m05_strict": {
                "patch_file": str(m05_patch_path),
                "patch_sha256": sha256_file(m05_patch_path),
                "decodeMap_javap_diff_sha256": sha256_file(OUT_DIR / "decodeMap_javap.diff"),
                **m05_res,
            },
            "m05_equivalence_check": equiv_res,
            "m05_guard_supplemental": {
                "id": "M05-GUARD",
                "name": "dimension_upper_bound_bypass",
                "target_file": DECODER_REL,
                "patch_file": str(m05_guard_patch_path),
                "patch_sha256": sha256_file(m05_guard_patch_path),
                "classification": (
                    "KILLED"
                    if m05_guard_res["compile_succeeded"] and m05_guard_res["exit_code"] != 0
                    else "UNEXPECTED"
                ),
                **m05_guard_res,
            },
        }
        summary_path = OUT_DIR / "l02b_f_probe_summary.json"
        summary_path.write_text(json.dumps(summary, indent=2) + "\n", encoding="utf-8")
        print(f"Summary written to {summary_path}", flush=True)

    return 0


if __name__ == "__main__":
    sys.exit(main())

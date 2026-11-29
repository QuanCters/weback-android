#!/usr/bin/env python3
"""Prepare and dry-run validate proposed Phase 4-5 LOC-001 spec correction patches.

Zero modifications are made inside the git repository. All patches are written
externally under scratch/l02b_f_evidence/ and validated in an external temporary
workspace exported from b9c0bed06dfbfdf04cb94d356b1fef37df82ce2d using
verification/checks/spec_validator.py.
"""

from __future__ import annotations

import difflib
import hashlib
import json
import subprocess
import sys
import tempfile
from pathlib import Path

REPO_WORKTREE = Path("/home/quan/workspace/project/weback-android/.worktrees/loc-001-l02b")
CANDIDATE_SHA = "b9c0bed06dfbfdf04cb94d356b1fef37df82ce2d"
VAL_REL = "specs/changes/LOC-001/validation.md"
TRACE_REL = "specs/changes/LOC-001/traceability.json"
OUT_DIR = Path(
    "/home/quan/.gemini/antigravity-cli/brain/e4744215-0ed2-42a7-8f08-6e8c67952895/scratch/l02b_f_evidence"
)


def sha256_file(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def make_unified_diff(rel_path: str, old_text: str, new_text: str) -> str:
    return "".join(
        difflib.unified_diff(
            old_text.splitlines(keepends=True),
            new_text.splitlines(keepends=True),
            fromfile=f"a/{rel_path}",
            tofile=f"b/{rel_path}",
        )
    )


def main() -> int:
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    orig_val = (REPO_WORKTREE / VAL_REL).read_text(encoding="utf-8")
    orig_trace = (REPO_WORKTREE / TRACE_REL).read_text(encoding="utf-8")

    # 1. Proposed validation.md correction (Phase 4)
    old_511_row = (
        "| `TEST-LOCAL-511` | `V-P10` | `AC-503.2` | Isolated Temp-Workspace Mutation Protocol "
        "(`POL-INT-01` §4 Step 8, `L02B`) | Copies candidate into temporary workspace "
        "(`tempfile.TemporaryDirectory`), sequentially injects 11 concrete single-fault mutants "
        "into production `HoslamStreamFramer` / `HoslamFrameDecoder` / `LocalMapRepository` "
        "(1: checksum bypass; 2: signed `Byte` checksum; 3: big-endian u32 swap; 4: signed `Int` "
        "frame length `0x80000010`; 5: `W*H` Int32 overflow; 6: signed `Byte` pixel extension; "
        "7: pre-alloc cap bypass; 8: `totalLength != aligned + 4` bypass; 9: nonzero padding bypass; "
        "10: ZLIB `Inflater` insertion; 11: partial/failed frame publish or `aux`/`traj` freshness "
        "reset), runs unit suite proving all 11 fail RED, and deletes temp workspace (zero "
        "mutations in `main`, no tautological self-reference). | `android-unit-tests` |"
    )
    new_511_row = (
        "| `TEST-LOCAL-511` | `V-P10` | `AC-503.2` | Isolated Temp-Workspace Mutation Protocol "
        "(`POL-INT-01` §4 Step 8, `L02B`) | Copies candidate into temporary workspace "
        "(`tempfile.TemporaryDirectory`), sequentially evaluates 11 concrete single-fault mutant "
        "definitions in production `HoslamStreamFramer` / `HoslamFrameDecoder` / `LocalMapRepository` "
        "(1: checksum bypass; 2: signed `Byte` checksum; 3: big-endian u32 swap; 4: signed `Int` "
        "frame length `0x80000010`; 5: `W*H` Int32 overflow; 6: signed `Byte` pixel extension; "
        "7: pre-alloc cap bypass; 8: `totalLength != aligned + 4` bypass; 9: nonzero padding bypass; "
        "10: ZLIB `Inflater` insertion; 11: partial/failed frame publish or `aux`/`traj` freshness "
        "reset) under Section 3 rules (every non-equivalent mutant killed by an approved oracle; "
        "any `EQUIVALENT` classification strictly gated on 5-condition proof plus supplemental "
        "`M05-GUARD` kill; `M11a` evaluated in `L02B` with `M11b` freshness reset deferred to "
        "`L03A`), and deletes temp workspace (zero mutations in `main`, no tautological "
        "self-reference). | `android-unit-tests` |"
    )
    if orig_val.count(old_511_row) != 1:
        raise RuntimeError("Could not uniquely match TEST-LOCAL-511 row in validation.md")

    section3 = """
---

## 3. Governed Mutation Evaluation & Equivalent-Mutant Rules (`TEST-LOCAL-511`)

Under `POL-INT-01`, every required mutation definition (`1`..`11` above) MUST be independently evaluated via an isolated single-fault patch over the unmodified passing control, and every non-equivalent mutant MUST be killed by an approved oracle:

1. **Valid vs. Invalid Kills:** Valid mutation kills require behavioral test assertion failures (or an explicitly authorized structural invariant oracle such as the zero-compression/`Inflater` source scan alongside runtime raster length checks for mutant `10`). Compilation errors, missing dependencies, unexecuted/skipped suites, infrastructure errors, and unauthorized process crashes MUST NOT be counted as valid mutation kills. Combined multi-fault mutations (such as removing upstream `1..1024` dimension guards alongside mutant `5`) are strictly prohibited and MUST NOT be counted as single-fault kills.
2. **Scoped Equivalent-Mutant Acceptance Criteria (Mutant 5 Only — No Blanket Waiver):** An `EQUIVALENT` classification is permitted solely for specifically proven guarded constructs — here mutant `5` (`(width.toInt() * height.toInt()).toLong()` inside `HoslamFrameDecoder.decodeMap` while `1..1024` unsigned dimension bounds remain active) — and ONLY when ALL five conditions hold and are recorded:
   1. **Exact Single-Fault Documentation:** The isolated single-fault diff is precisely documented as a unified patch without removing unrelated guards or injecting secondary faults.
   2. **Domain & Reachable-Path Proof:** Semantic equivalence between the original implementation and the isolated mutant is proved across the relevant reachable input domain (`1 <= width <= 1024`, `1 <= height <= 1024`, `1 <= width * height <= 1_048_576 < Int.MAX_VALUE`) and for all rejected inputs returning before multiplication.
   3. **Reproducible Executable Evidence:** Exhaustive bounded-domain execution checks plus compiled isolated unit-test runs on both the unmodified control and strict single-fault mutant establish unchanged behavior across reachable paths.
   4. **Independent Reviewer Sign-Off:** An independent reviewer verifies the mathematical/bytecode equivalence proof and all supporting executable artifacts.
   5. **Supplemental Guard-Bypass Probe (`M05-GUARD`):** When equivalence results from an upstream guard, a supplemental single-fault guard-bypass probe (`M05-GUARD`, bypassing `MAX_DIMENSION` upper bounds while preserving `Long` multiplication and `MAX_PIXEL_COUNT`) is executed separately and deterministically killed by behavioral test assertions, proving the protecting guard itself is enforced.
3. **Fail-Closed Default:** Until Conditions `1`–`5` are satisfied, independently verified, and formally approved per `POL-INT-01` §3.2, `TEST-LOCAL-511` remains `BLOCKED / PENDING_APPROVAL` and MUST NOT be marked `PASS`.
"""

    new_val = orig_val.replace(old_511_row, new_511_row, 1).rstrip("\n") + "\n\n" + section3.lstrip("\n")

    # 2. Proposed traceability.json post-approval update (Phase 5, POST-APPROVAL ONLY)
    old_desc = (
        '          "description": "Raster at offset 36 decodes directly as row-major u8 grayscale '
        '(v,v,v,255) with zero ZLIB Inflater, defensive RasterSnapshot buffer copy + content '
        'equals/redacted toString, synthetic + isolated temp-workspace mutation-kill proofs, '
        'and optional private capture oracle (NOT_RUN in CI).",\n'
    )
    old_ev = (
        '          "evidence_ref": "app/src/test/java/com/weback/robot/protocol/local/codec/'
        'HoslamRawRasterDecoderTest.kt (PASS) + isolated tempfile.TemporaryDirectory mutation '
        'run killing 11/11 L02B-applicable mutants (LocalMapRepository freshness-reset mutant '
        'deferred to L03A); TEST-LOCAL-509 private BIN remains NOT_RUN when absent",\n'
    )
    old_status = '          "status": "VERIFIED"\n'
    if (
        orig_trace.count(old_desc) != 1
        or orig_trace.count(old_ev) != 1
    ):
        raise RuntimeError("Could not uniquely match AC-503.2 description/evidence_ref")

    new_desc = (
        '          "description": "Raster at offset 36 decodes directly as row-major u8 grayscale '
        '(v,v,v,255) with zero ZLIB Inflater, defensive RasterSnapshot buffer copy + content '
        'equals/redacted toString, synthetic + governed isolated temp-workspace mutation proofs, '
        'and optional private capture oracle (NOT_RUN in CI).",\n'
    )
    new_ev = (
        '          "evidence_ref": "app/src/test/java/com/weback/robot/protocol/local/codec/'
        'HoslamRawRasterDecoderTest.kt (PASS) + governed TEST-LOCAL-511 evaluation on b9c0bed '
        'across all 11 definitions: 10 non-equivalent L02B mutants KILLED (M01-M04, M06-M10, '
        'M11a; 0 survived), 1 verified EQUIVALENT (M05 W*H Int32 mul under 1..1024 dimension '
        'guards per validation.md §3 proof + independent review), supplemental M05-GUARD '
        'upper-bound bypass KILLED (4 AssertionErrors, separate from 11 definitions); M11b '
        'LocalMapRepository freshness-reset deferred to L03A; TEST-LOCAL-509 private BIN '
        'remains NOT_RUN when absent",\n'
    )
    new_trace = orig_trace.replace(old_desc, new_desc, 1).replace(old_ev, new_ev, 1)
    json.loads(new_trace)  # Verify valid JSON

    # 2a. Optional fail-closed interim option prior to validation.md PR approval
    interim_ev = (
        '          "evidence_ref": "app/src/test/java/com/weback/robot/protocol/local/codec/'
        'HoslamRawRasterDecoderTest.kt (PASS); reconciled TEST-LOCAL-511 candidate b9c0bed '
        'evaluation: 10 non-equivalent L02B mutants KILLED (M01-M04, M06-M10, M11a), M05 '
        'EQUIVALENT under 1..1024 guards + M05-GUARD KILLED (4 AssertionErrors), M11b '
        'deferred to L03A; TEST-LOCAL-511 PENDING_GOVERNANCE_APPROVAL of validation.md '
        'amendment; TEST-LOCAL-509 private BIN remains NOT_RUN when absent",\n'
    )
    interim_status = '          "status": "BLOCKED"\n'
    ac5032_marker = '          "ac_id": "AC-503.2",\n'
    pos = orig_trace.index(ac5032_marker)
    status_pos = orig_trace.index(old_status, pos)
    interim_trace = (
        orig_trace[:status_pos] + interim_status + orig_trace[status_pos + len(old_status) :]
    ).replace(old_ev, interim_ev, 1)
    json.loads(interim_trace)

    val_patch = make_unified_diff(VAL_REL, orig_val, new_val)
    trace_patch = make_unified_diff(TRACE_REL, orig_trace, new_trace)
    interim_trace_patch = make_unified_diff(TRACE_REL, orig_trace, interim_trace)
    combined_patch = val_patch + trace_patch

    val_patch_path = OUT_DIR / "01_proposed_validation_md.patch"
    trace_patch_path = OUT_DIR / "02_proposed_traceability_json.patch"
    interim_patch_path = OUT_DIR / "02a_interim_blocked_traceability_json.patch"
    combined_patch_path = OUT_DIR / "proposed_spec_correction.patch"

    val_patch_path.write_text(val_patch, encoding="utf-8")
    trace_patch_path.write_text(trace_patch, encoding="utf-8")
    interim_patch_path.write_text(interim_trace_patch, encoding="utf-8")
    combined_patch_path.write_text(combined_patch, encoding="utf-8")

    # 3. External dry-run validation via spec_validator.py on:
    #    (a) validation.md patch alone (Spec-Amendment PR route step 1)
    #    (b) combined validation.md + traceability.json patch (Spec-Amendment + L02B final state)
    dry_run_logs = []
    with tempfile.TemporaryDirectory(prefix="l02b_f_specval_") as tmp:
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

        # Route step 1: validation.md only
        (repo_dir / VAL_REL).write_text(new_val, encoding="utf-8")
        r1 = subprocess.run(
            ["python3", "verification/checks/spec_validator.py", "--repo-root", str(repo_dir)],
            cwd=repo_dir,
            capture_output=True,
            text=True,
        )
        dry_run_logs.append(f"=== Route Step 1 (validation.md only): exit={r1.returncode} ===")
        dry_run_logs.append(r1.stdout.strip())
        if r1.stderr:
            dry_run_logs.append(r1.stderr.strip())
        if r1.returncode != 0:
            raise RuntimeError(f"spec_validator failed on validation.md alone: {r1.stdout}\n{r1.stderr}")

        # Route step 2: combined validation.md + traceability.json
        (repo_dir / TRACE_REL).write_text(new_trace, encoding="utf-8")
        r2 = subprocess.run(
            ["python3", "verification/checks/spec_validator.py", "--repo-root", str(repo_dir)],
            cwd=repo_dir,
            capture_output=True,
            text=True,
        )
        dry_run_logs.append("")
        dry_run_logs.append(
            f"=== Route Step 2 (validation.md + traceability.json): exit={r2.returncode} ==="
        )
        dry_run_logs.append(r2.stdout.strip())
        if r2.stderr:
            dry_run_logs.append(r2.stderr.strip())
        if r2.returncode != 0:
            raise RuntimeError(f"spec_validator failed on combined patch: {r2.stdout}\n{r2.stderr}")

        # Route step 2a: interim fail-closed traceability.json prior to validation.md approval
        (repo_dir / VAL_REL).write_text(orig_val, encoding="utf-8")
        (repo_dir / TRACE_REL).write_text(interim_trace, encoding="utf-8")
        r3 = subprocess.run(
            ["python3", "verification/checks/spec_validator.py", "--repo-root", str(repo_dir)],
            cwd=repo_dir,
            capture_output=True,
            text=True,
        )
        dry_run_logs.append("")
        dry_run_logs.append(
            f"=== Route Step 2a (interim BLOCKED traceability.json): exit={r3.returncode} ==="
        )
        dry_run_logs.append(r3.stdout.strip())
        if r3.stderr:
            dry_run_logs.append(r3.stderr.strip())
        if r3.returncode != 0:
            raise RuntimeError(f"spec_validator failed on interim traceability patch: {r3.stdout}\n{r3.stderr}")

    # Verify patch applies cleanly via `git apply --check` in another fresh archive
    with tempfile.TemporaryDirectory(prefix="l02b_f_apply_") as tmp2:
        tmp2_path = Path(tmp2)
        tar2 = tmp2_path / "cand.tar"
        repo2 = tmp2_path / "repo2"
        repo2.mkdir(parents=True, exist_ok=True)
        subprocess.run(
            ["git", "-C", str(REPO_WORKTREE), "archive", "--format=tar", "-o", str(tar2), CANDIDATE_SHA],
            check=True,
        )
        subprocess.run(["tar", "-xf", str(tar2), "-C", str(repo2)], check=True)
        tar2.unlink()
        subprocess.run(["git", "init", "-q"], cwd=repo2, check=True)
        subprocess.run(
            ["git", "apply", "--check", str(val_patch_path)],
            cwd=repo2,
            capture_output=True,
            text=True,
            check=True,
        )
        subprocess.run(
            ["git", "apply", "--check", str(interim_patch_path)],
            cwd=repo2,
            capture_output=True,
            text=True,
            check=True,
        )
        subprocess.run(
            ["git", "apply", "--check", str(combined_patch_path)],
            cwd=repo2,
            capture_output=True,
            text=True,
            check=True,
        )
        dry_run_logs.append("")
        dry_run_logs.append("=== git apply --check ===")
        dry_run_logs.append("01_proposed_validation_md.patch: exit=0")
        dry_run_logs.append("02a_interim_blocked_traceability_json.patch: exit=0")
        dry_run_logs.append("proposed_spec_correction.patch: exit=0")

    dry_log_path = OUT_DIR / "spec_validator_dry_run.log"
    dry_log_path.write_text("\n".join(dry_run_logs) + "\n", encoding="utf-8")

    patch_summary = {
        "base_candidate_sha": CANDIDATE_SHA,
        "validation_md_original_sha256": sha256_file(REPO_WORKTREE / VAL_REL),
        "traceability_json_original_sha256": sha256_file(REPO_WORKTREE / TRACE_REL),
        "patches": {
            "01_proposed_validation_md.patch": sha256_file(val_patch_path),
            "02_proposed_traceability_json.patch": sha256_file(trace_patch_path),
            "02a_interim_blocked_traceability_json.patch": sha256_file(interim_patch_path),
            "proposed_spec_correction.patch": sha256_file(combined_patch_path),
        },
        "spec_validator_dry_run_log": str(dry_log_path),
        "spec_validator_dry_run_log_sha256": sha256_file(dry_log_path),
    }
    (OUT_DIR / "spec_patch_summary.json").write_text(
        json.dumps(patch_summary, indent=2) + "\n", encoding="utf-8"
    )
    print(json.dumps(patch_summary, indent=2))
    return 0


if __name__ == "__main__":
    sys.exit(main())

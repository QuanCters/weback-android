#!/usr/bin/env python3
"""
Generates L03A_G6_FINAL_EVIDENCE_MANIFEST.json for merged origin/main 948c0b23a70a73a83bf2d8cb02e88e071618e2d4.
Never accesses private captures outside test_local_509_v2_sanitized_summary.json.
"""
import hashlib
import json
from pathlib import Path
import subprocess


MAIN_REPO = Path("/home/quan/workspace/project/weback-android")
WORKTREE = Path("/home/quan/workspace/project/weback-android/.worktrees/loc-001-l03a")
BRAIN = Path("/home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec")
OUT = BRAIN / "L03A_G6_FINAL_EVIDENCE_MANIFEST.json"


def sha256_file(path: Path) -> dict:
    data = path.read_bytes()
    return {
        "path": str(path),
        "size_bytes": len(data),
        "sha256": hashlib.sha256(data).hexdigest(),
    }


def git_out(repo: Path, *args: str) -> str:
    return subprocess.check_output(["git", "-C", str(repo), *args], text=True).strip()


def main() -> int:
    merged_sha = git_out(MAIN_REPO, "rev-parse", "origin/main")
    merged_tree = git_out(MAIN_REPO, "rev-parse", "origin/main^{tree}")
    merged_parents = git_out(MAIN_REPO, "rev-list", "--parents", "-n", "1", "origin/main").split()[1:]
    prior_base = "f36eece7a19a4d3d1017fd88c29756f534d1e74a"
    merged_files = [
        line.split("\t", 1)
        for line in git_out(MAIN_REPO, "diff", "--name-status", f"{prior_base}..{merged_sha}").splitlines()
        if line.strip()
    ]

    artifact_paths = [
        BRAIN / "L03A_G3_PREFLIGHT_AND_BASELINE_EVIDENCE.md",
        BRAIN / "L03A_G5_DELIVERY_EVIDENCE.md",
        BRAIN / "L03A_G6_FINAL_ACCEPTANCE_REPORT.md",
        BRAIN / "L03A_G6_MERGE_AND_L04A_HANDOFF.md",
        BRAIN / "scratch/l03a_g6_evidence_manifest.json",
        BRAIN / "scratch/l03a_p2_carry_forward_register.json",
        BRAIN / "L03A_R1_REMEDIATION_AND_DELIVERY_REPORT.md",
        BRAIN / "L03A_R1_FALLBACK_ORACLE_EVIDENCE.json",
        BRAIN / "L03A_R1_G5_DELTA_REVIEW.md",
        BRAIN / "L03A_R1_P2_DISPOSITION_REGISTER.json",
        BRAIN / "L03A_R1_EVIDENCE_MANIFEST.json",
        BRAIN / "L03A_R1_L04A_TEST_MIGRATION_COMPATIBILITY_NOTE.md",
        BRAIN / "L03A_R2_FINAL_CLOSURE_REPORT.md",
        BRAIN / "L03A_R2_G5_DELTA_REVIEW.md",
        BRAIN / "L03A_R2_P2_DISPOSITION_REGISTER.json",
        BRAIN / "L03A_R2_JUNIT_RELOCATION_MAPPING.json",
        BRAIN / "L03A_R2_EVIDENCE_MANIFEST.json",
        BRAIN / "L03A_G6_FINAL_MERGE_REPORT.md",
        BRAIN / "L03A_G6_OFFLINE_APK_UAT_GUIDE.md",
        BRAIN / "L04A_T4_READINESS_HANDOFF.md",
        BRAIN / "scratch/l03a_g6_final_241_test_inventory.json",
        BRAIN / "scratch/ac501_3_antivacuity_evidence.json",
        BRAIN / "scratch/l03a_r1_m11b_mutation_evidence.json",
        BRAIN / "scratch/l03a_r2_candidate_01_report.json",
        BRAIN / "scratch/ci_46121285064/verification-evidence/ci-46121285064-1/report.json",
        BRAIN / "scratch/ci_46122833404/verification-evidence/ci-46122833404-1/report.json",
        WORKTREE / "policies/checks.json",
        WORKTREE / "policies/checks.baseline.json",
        WORKTREE / "specs/changes/LOC-001/traceability.json",
        WORKTREE / "app/build/outputs/apk/debug/app-debug.apk",
        WORKTREE / "app/build/outputs/apk/pilot/app-pilot.apk",
        Path("/home/quan/playground/temp/rapido-research/private/test_local_509_v2_sanitized_summary.json"),
    ]

    manifest = {
        "schema_version": 1,
        "stage": "L03A-G6-FINAL",
        "merged_git_identity": {
            "pr_number": 20,
            "merged_commit_sha": merged_sha,
            "merged_tree_sha": merged_tree,
            "sole_parent_sha": merged_parents,
            "prior_canonical_base_sha": prior_base,
            "accepted_candidate_sha": "10bba30269a93d87f6a8ef38b57a734449f67c49",
            "candidate_tree_equals_merged_tree": merged_tree == "397db62c2a865c25390e3dd4fb6ec3901257502d",
            "historical_candidate_chain": [
                "54df3dd685a0913f3343bf37ea60285449486cee",
                "7a254b3d7ada8b93d883623a1d91376ebfff81bf",
                "10bba30269a93d87f6a8ef38b57a734449f67c49",
            ],
            "root_repo_head_untouched": git_out(MAIN_REPO, "rev-parse", "HEAD"),
            "perf_a_branch_sha": git_out(MAIN_REPO, "rev-parse", "perf/opt-a-ci-diagnostic-cache"),
            "perf_b_branch_sha": git_out(MAIN_REPO, "rev-parse", "perf/opt-b-gradle-harness-tests"),
        },
        "merged_diff_files": [{"status": s, "path": p} for s, p in merged_files],
        "file_digests": [sha256_file(p) for p in artifact_paths if p.is_file()],
        "missing_expected_files": [str(p) for p in artifact_paths if not p.is_file()],
    }

    OUT.write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
    print(f"Wrote {OUT} ({len(manifest['file_digests'])} files hashed, {len(manifest['missing_expected_files'])} missing)")
    return 0 if not manifest["missing_expected_files"] else 1


if __name__ == "__main__":
    raise SystemExit(main())

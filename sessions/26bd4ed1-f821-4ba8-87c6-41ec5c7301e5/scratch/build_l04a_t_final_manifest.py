#!/usr/bin/env python3
"""Build machine-generated final L04A-T evidence manifest preserving all prior L04A/V1/V2 artifacts."""
import hashlib
import json
import subprocess
from datetime import datetime, timezone
from pathlib import Path

BRAIN = Path("/home/quan/.gemini/antigravity-cli/brain/26bd4ed1-f821-4ba8-87c6-41ec5c7301e5")
WORKTREE = Path("/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04a")
OUT = BRAIN / "L04A_T_FINAL_EVIDENCE_MANIFEST.json"


def sha256_file(p: Path) -> str:
    h = hashlib.sha256()
    with p.open("rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def rec(p: Path) -> dict:
    return {"path": str(p), "size_bytes": p.stat().st_size, "sha256": sha256_file(p)}


def main() -> None:
    head_sha = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=WORKTREE, text=True).strip()
    head_tree = subprocess.check_output(["git", "rev-parse", "HEAD^{tree}"], cwd=WORKTREE, text=True).strip()
    parent_sha = subprocess.check_output(["git", "rev-parse", "HEAD^"], cwd=WORKTREE, text=True).strip()
    base_sha = subprocess.check_output(["git", "rev-parse", "origin/main"], cwd=WORKTREE, text=True).strip()
    dirty = subprocess.check_output(["git", "status", "--porcelain", "--untracked-files=all"], cwd=WORKTREE, text=True).strip()

    local_rep_p = WORKTREE / "artifacts/verification/l04a-t-local-transition-15/report.json"
    remote_rep_p = BRAIN / "scratch/remote-ci-46146340518/evidence_attempt2/ci-46146340518-2/report.json"
    local_rep = json.loads(local_rep_p.read_text(encoding="utf-8"))
    remote_rep = json.loads(remote_rep_p.read_text(encoding="utf-8"))
    remote_meta = json.loads((BRAIN / "scratch/remote-ci-46146340518/run_meta_attempt2.json").read_text(encoding="utf-8"))
    pr_view = json.loads(
        subprocess.check_output(
            ["gh", "pr", "view", "22", "--repo", "QuanCters/weback-android", "--json", "number,url,isDraft,state,headRefOid,baseRefName,baseRefOid"],
            text=True,
        )
    )
    approved_var = subprocess.check_output(
        ["gh", "variable", "get", "APPROVED_POLICY_SHA256", "--repo", "QuanCters/weback-android"],
        text=True,
    ).strip()
    trans_var = subprocess.check_output(
        ["gh", "variable", "get", "TRANSITION_AUTHORIZATION", "--repo", "QuanCters/weback-android"],
        text=True,
    )

    artifact_names = [
        "L04A_G3_T4_PREFLIGHT_AND_AUTHORIZATION_RECORD.md",
        "L04A_SOURCE_OWNERSHIP_RECONCILIATION.md",
        "L04A_APK_DEX_ISOLATION_REPORT.md",
        "L04A_JUNIT_IDENTITY_PRESERVATION_AUDIT.md",
        "L04A_VALIDATOR_NEGATIVE_ORACLE_EVIDENCE.json",
        "L04A_POLICY_TRANSITION_DIFF_AUDIT.md",
        "L04A_INDEPENDENT_PRE_AUTHORIZATION_REVIEW.md",
        "L04A_TRANSITION_AUTHORIZATION_PROPOSAL.json",
        "L04A_EVIDENCE_MANIFEST.json",
        "L04A_HUMAN_ACTIVATION_GUIDE.md",
        "L04A_T_MINOR_FINDINGS_DISPOSITION.json",
        "L04A_T_HUMAN_AUTHORIZATION_RECORD.md",
        "L04A_T_EVIDENCE_MANIFEST.json",
        "L04A_TRANSITION_AUTHORIZATION_PROPOSAL_V2.json",
        "L04A_T_HUMAN_AUTHORIZATION_RECORD_V2.md",
        "L04A_T_ACTIVATION_EVIDENCE.json",
        "L04A_T_AUTHORITATIVE_LOCAL_VERIFICATION.md",
        "L04A_T_REMOTE_CI_EVIDENCE.md",
        "L04A_T_FINAL_G5_REVIEW.md",
    ]

    manifest = {
        "schema_version": 1,
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "stage": "L04A-T",
        "change_id": "LOC-001",
        "revision": "1.3.0",
        "risk_tier": "T4",
        "execution_owner_session": "26bd4ed1-f821-4ba8-87c6-41ec5c7301e5",
        "prior_stopped_session": "dfa49825-9245-48ba-8889-5667279178ad",
        "pre_authorization_reviewer_session": "3ea170ec-07b8-4439-9cb7-4eae3944e2a6",
        "formal_g5_reviewer_session": "84980f0b-77bf-4be7-9ac6-eb6ceb3a2f82",
        "final_verdict": "READY_FOR_L04A_G6_T4_MERGE_APPROVAL",
        "git": {
            "worktree": str(WORKTREE),
            "branch": "feature/loc-001-l04a-t4-variant-separation",
            "candidate_sha": head_sha,
            "candidate_tree_sha": head_tree,
            "parent_sha": parent_sha,
            "target_base_sha": base_sha,
            "working_tree_clean": dirty == "",
        },
        "pull_request": pr_view,
        "repository_variables": {
            "APPROVED_POLICY_SHA256": approved_var,
            "TRANSITION_AUTHORIZATION_sha256_canonical_json": hashlib.sha256(trans_var.rstrip("\n").encode("utf-8")).hexdigest(),
            "TRANSITION_AUTHORIZATION_parsed": json.loads(trans_var),
        },
        "policies": {
            "checks_baseline_json": rec(WORKTREE / "policies/checks.baseline.json"),
            "checks_json": rec(WORKTREE / "policies/checks.json"),
        },
        "authoritative_transition_runs": {
            "local_transition_15": {
                "run_id": local_rep["run_id"],
                "lane": local_rep["lane"],
                "verdict": local_rep["verdict"],
                "policy_sha256": local_rep["policy_sha256"],
                "checks_passed": sum(1 for c in local_rep["checks"] if c["status"] == "PASS"),
                "checks_total": len(local_rep["checks"]),
                "report": rec(local_rep_p),
            },
            "remote_ci_attempt_1_preserved_transient_failure": {
                "workflow_run_id": 46146340518,
                "attempt": 1,
                "meta": rec(BRAIN / "scratch/remote-ci-46146340518/run_meta_attempt1.json"),
                "log": rec(BRAIN / "scratch/remote-ci-46146340518/run_full_attempt1.log"),
            },
            "remote_ci_attempt_2_authoritative": {
                "workflow_run_id": remote_meta["databaseId"],
                "attempt": remote_meta["attempt"],
                "run_id": remote_rep["run_id"],
                "url": remote_meta["url"],
                "status": remote_meta["status"],
                "conclusion": remote_meta["conclusion"],
                "lane": remote_rep["lane"],
                "verdict": remote_rep["verdict"],
                "policy_sha256": remote_rep["policy_sha256"],
                "checks_passed": sum(1 for c in remote_rep["checks"] if c["status"] == "PASS"),
                "checks_total": len(remote_rep["checks"]),
                "report": rec(remote_rep_p),
            },
        },
        "deliverables": {
            name: rec(BRAIN / name) for name in artifact_names
        },
    }
    OUT.write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
    print("WROTE:", OUT)
    print("FINAL_MANIFEST_SHA256:", sha256_file(OUT))


if __name__ == "__main__":
    main()

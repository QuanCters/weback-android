#!/usr/bin/env python3
"""Generate machine-verified L04A_EVIDENCE_MANIFEST.json with exact SHA-256 digests."""
import hashlib
import json
import subprocess
from datetime import datetime, timezone
from pathlib import Path

BRAIN = Path("/home/quan/.gemini/antigravity-cli/brain/26bd4ed1-f821-4ba8-87c6-41ec5c7301e5")
WORKTREE = Path("/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04a")
MANIFEST_PATH = BRAIN / "L04A_EVIDENCE_MANIFEST.json"


def sha256_file(p: Path) -> str:
    h = hashlib.sha256()
    with p.open("rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def file_record(p: Path) -> dict:
    return {
        "path": str(p),
        "size_bytes": p.stat().st_size,
        "sha256": sha256_file(p),
    }


def main() -> None:
    head_sha = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=WORKTREE, text=True).strip()
    head_tree = subprocess.check_output(["git", "rev-parse", "HEAD^{tree}"], cwd=WORKTREE, text=True).strip()
    parent_sha = subprocess.check_output(["git", "rev-parse", "HEAD^"], cwd=WORKTREE, text=True).strip()
    base_sha = subprocess.check_output(["git", "rev-parse", "origin/main"], cwd=WORKTREE, text=True).strip()
    base_tree = subprocess.check_output(["git", "rev-parse", "origin/main^{tree}"], cwd=WORKTREE, text=True).strip()
    dirty = subprocess.check_output(["git", "status", "--porcelain", "--untracked-files=all"], cwd=WORKTREE, text=True).strip()

    baseline_rep = json.loads((WORKTREE / "artifacts/verification/l04a-final-baseline-11/report.json").read_text())
    diag_rep = json.loads((WORKTREE / "artifacts/verification/l04a-final-proposed-15-diag/report.json").read_text())
    audit_data = json.loads((BRAIN / "scratch/final_l04a_audit.json").read_text())
    mutant_data = json.loads((BRAIN / "L04A_VALIDATOR_NEGATIVE_ORACLE_EVIDENCE.json").read_text())

    deliverable_files = [
        "L04A_G3_T4_PREFLIGHT_AND_AUTHORIZATION_RECORD.md",
        "L04A_SOURCE_OWNERSHIP_RECONCILIATION.md",
        "L04A_APK_DEX_ISOLATION_REPORT.md",
        "L04A_JUNIT_IDENTITY_PRESERVATION_AUDIT.md",
        "L04A_VALIDATOR_NEGATIVE_ORACLE_EVIDENCE.json",
        "L04A_POLICY_TRANSITION_DIFF_AUDIT.md",
        "L04A_INDEPENDENT_PRE_AUTHORIZATION_REVIEW.md",
        "L04A_TRANSITION_AUTHORIZATION_PROPOSAL.json",
        "L04A_HUMAN_ACTIVATION_GUIDE.md",
    ]

    manifest = {
        "schema_version": 1,
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "stage": "L04A",
        "change_id": "LOC-001",
        "task_id": "Task 5",
        "execution_owner_session": "26bd4ed1-f821-4ba8-87c6-41ec5c7301e5",
        "prior_owner_session": "dfa49825-9245-48ba-8889-5667279178ad",
        "final_verdict": "AWAITING_CANDIDATE_BOUND_TRANSITION_AUTHORIZATION",
        "independent_review_verdict": "APPROVED_FOR_TRANSITION_PROPOSAL",
        "git": {
            "worktree": str(WORKTREE),
            "branch": "feature/loc-001-l04a-t4-variant-separation",
            "candidate_sha": head_sha,
            "candidate_tree_sha": head_tree,
            "prior_candidate_sha": parent_sha,
            "target_base_sha": base_sha,
            "target_base_tree_sha": base_tree,
            "working_tree_clean": dirty == "",
        },
        "policies": {
            "checks_baseline_json": {
                **file_record(WORKTREE / "policies/checks.baseline.json"),
                "check_count": 11,
            },
            "checks_json": {
                **file_record(WORKTREE / "policies/checks.json"),
                "check_count": 15,
            },
        },
        "verification_runs": {
            "authoritative_baseline_11": {
                "run_id": baseline_rep["run_id"],
                "lane": baseline_rep["lane"],
                "classification": "AUTHORITATIVE_BASELINE_CANDIDATE_PASS",
                "verdict": baseline_rep["verdict"],
                "checks_passed": sum(1 for c in baseline_rep["checks"] if c["status"] == "PASS"),
                "checks_total": len(baseline_rep["checks"]),
                "report": file_record(WORKTREE / "artifacts/verification/l04a-final-baseline-11/report.json"),
            },
            "proposed_15_diagnostic": {
                "run_id": diag_rep["run_id"],
                "lane": diag_rep["lane"],
                "classification": "TECHNICAL_DIAGNOSTIC_ONLY_NOT_G4_ACCEPTANCE",
                "verdict": diag_rep["verdict"],
                "checks_passed": sum(1 for c in diag_rep["checks"] if c["status"] == "PASS"),
                "checks_total": len(diag_rep["checks"]),
                "report": file_record(WORKTREE / "artifacts/verification/l04a-final-proposed-15-diag/report.json"),
            },
        },
        "built_apks": {
            variant: {
                "path": str(WORKTREE / meta["path"]),
                "size_bytes": meta["size_bytes"],
                "sha256": meta["sha256"],
                "total_unique_classes": meta["total_unique_classes"],
                "weback_count": meta["weback_count"],
                "cloud_rule_match_count": meta["cloud_rule_match_count"],
                "local_live_matches": len(meta["local_live_matches"]),
                "prohibited_pkg_matches": len(meta["prohibited_pkg_matches"]),
            }
            for variant, meta in audit_data["dex_audit"]["variants"].items()
        } | {
            "pilot_android_test": {
                **file_record(WORKTREE / "app/build/outputs/apk/androidTest/pilot/app-pilot-androidTest.apk"),
            }
        },
        "dex_reconciliation_summary": {
            "in_pilot_not_local_count": audit_data["dex_audit"]["in_pilot_not_local_count"],
            "in_debug_not_local_count": audit_data["dex_audit"]["in_debug_not_local_count"],
            "uncovered_pilot_only": len(audit_data["dex_audit"]["uncovered_pilot_only"]),
            "uncovered_debug_only": len(audit_data["dex_audit"]["uncovered_debug_only"]),
            "local_minus_release_count": len(audit_data["dex_audit"]["local_minus_release"]),
            "release_minus_local_count": len(audit_data["dex_audit"]["release_minus_local"]),
            "pilot_ui_workflow_root_hits": audit_data["dex_audit"]["rule_hits"]["Lcom/weback/robot/PilotUiWorkflow"],
            "pilot_ui_workflow_core_hits": audit_data["dex_audit"]["rule_hits"]["Lcom/weback/robot/core/PilotUiWorkflow"],
        },
        "junit_identity_summary": {
            "debug_total": audit_data["junit_audit"]["debug"]["tests"],
            "debug_missing_baseline": len(audit_data["junit_audit"]["missing_from_debug"]),
            "pilot_total": audit_data["junit_audit"]["pilot"]["tests"],
            "pilot_missing_baseline": len(audit_data["junit_audit"]["missing_from_pilot"]),
            "local_total": audit_data["junit_audit"]["local"]["tests"],
            "local_missing_baseline": len(audit_data["junit_audit"]["missing_from_local"]),
            "excluded_present_in_local": len(audit_data["junit_audit"]["excluded_present_in_local"]),
        },
        "validator_mutation_summary": {
            "mutants_run": mutant_data["mutants_run"],
            "mutants_killed": mutant_data["mutants_killed"],
            "all_expectations_met": mutant_data["all_expectations_met"],
        },
        "deliverables": {
            name: file_record(BRAIN / name) for name in deliverable_files
        },
    }

    MANIFEST_PATH.write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
    print("WROTE:", MANIFEST_PATH)
    print("PROPOSAL_SHA256:", manifest["deliverables"]["L04A_TRANSITION_AUTHORIZATION_PROPOSAL.json"]["sha256"])
    print("MANIFEST_SHA256:", sha256_file(MANIFEST_PATH))


if __name__ == "__main__":
    main()

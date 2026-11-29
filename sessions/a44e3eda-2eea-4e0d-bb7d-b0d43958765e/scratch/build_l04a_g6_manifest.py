#!/usr/bin/env python3
"""Machine-generate L04A_G6_FINAL_EVIDENCE_MANIFEST.json from verified files on disk."""
import datetime
import hashlib
import json
from pathlib import Path

G6_DIR = Path("/home/quan/.gemini/antigravity-cli/brain/a44e3eda-2eea-4e0d-bb7d-b0d43958765e")
PRIOR_DIR = Path("/home/quan/.gemini/antigravity-cli/brain/26bd4ed1-f821-4ba8-87c6-41ec5c7301e5")
WT_DIR = Path("/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04a")


def file_entry(path: Path) -> dict:
    data = path.read_bytes()
    return {
        "path": str(path),
        "size_bytes": len(data),
        "sha256": hashlib.sha256(data).hexdigest(),
    }


def main() -> None:
    manifest = {
        "schema_version": 1,
        "generated_at": datetime.datetime.now(datetime.timezone.utc).isoformat(),
        "stage": "L04A-G6",
        "change_id": "LOC-001",
        "revision": "1.3.0",
        "risk_tier": "T4",
        "execution_owner_session": "a44e3eda-2eea-4e0d-bb7d-b0d43958765e",
        "prior_revoked_owner_session": "26bd4ed1-f821-4ba8-87c6-41ec5c7301e5",
        "earlier_stopped_session": "dfa49825-9245-48ba-8889-5667279178ad",
        "formal_g5_reviewer_session": "84980f0b-77bf-4be7-9ac6-eb6ceb3a2f82",
        "final_verdict": "L04A_MERGED_POLICY_SYNCHRONIZED_AWAITING_L04B_G3_T4_AUTHORIZATION",
        "git_provenance": {
            "repository": "QuanCters/weback-android",
            "pull_request_number": 22,
            "pull_request_state": "MERGED",
            "merged_at": "2026-11-28T13:24:35Z",
            "accepted_candidate_sha": "0a732564935a7828712ce91db5c1f2315c090107",
            "accepted_candidate_tree_sha": "7f31920ee61f43219b85da753febbe5b6ad2d8b1",
            "accepted_candidate_parent_sha": "e591f466f9efe3f81452348ce945d565c3410e76",
            "prior_canonical_base_sha": "6f67aff9e04faa88a01f83eaf5d960802e14665a",
            "prior_canonical_base_tree_sha": "28a074248ac52487a51647f81ad2dfa103f12120",
            "merged_main_sha": "d52d685de768cf187d7156a925e825f17ea91111",
            "merged_main_tree_sha": "7f31920ee61f43219b85da753febbe5b6ad2d8b1",
            "merged_main_parent_shas": [
                "6f67aff9e04faa88a01f83eaf5d960802e14665a"
            ],
            "changed_files_count": 94,
            "preserved_worktree": str(WT_DIR),
            "preserved_branch": "feature/loc-001-l04a-t4-variant-separation",
        },
        "repository_variables_final": {
            "APPROVED_POLICY_SHA256": "84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24",
            "TRANSITION_AUTHORIZATION": None,
        },
        "landed_policies": {
            "checks_json": file_entry(WT_DIR / "policies/checks.json"),
            "checks_baseline_json": file_entry(WT_DIR / "policies/checks.baseline.json"),
        },
        "built_local_and_debug_apks": {
            "app_local_apk": file_entry(WT_DIR / "app/build/outputs/apk/local/app-local.apk"),
            "app_debug_apk": file_entry(WT_DIR / "app/build/outputs/apk/debug/app-debug.apk"),
            "app_pilot_apk": file_entry(WT_DIR / "app/build/outputs/apk/pilot/app-pilot.apk"),
            "app_release_unsigned_apk": file_entry(WT_DIR / "app/build/outputs/apk/release/app-release-unsigned.apk"),
        },
        "preserved_prior_evidence": {
            "L04A_TRANSITION_AUTHORIZATION_PROPOSAL_V1": file_entry(PRIOR_DIR / "L04A_TRANSITION_AUTHORIZATION_PROPOSAL.json"),
            "L04A_TRANSITION_AUTHORIZATION_PROPOSAL_V2": file_entry(PRIOR_DIR / "L04A_TRANSITION_AUTHORIZATION_PROPOSAL_V2.json"),
            "L04A_T_FINAL_G5_REVIEW": file_entry(PRIOR_DIR / "L04A_T_FINAL_G5_REVIEW.md"),
            "L04A_T_FINAL_EVIDENCE_MANIFEST": file_entry(PRIOR_DIR / "L04A_T_FINAL_EVIDENCE_MANIFEST.json"),
            "local_transition_15_report": file_entry(WT_DIR / "artifacts/verification/l04a-t-local-transition-15/report.json"),
            "pr22_ci_attempt2_report": file_entry(PRIOR_DIR / "scratch/remote-ci-46146340518/evidence_attempt2/ci-46146340518-2/report.json"),
            "pr22_ci_attempt1_failed_meta": file_entry(PRIOR_DIR / "scratch/remote-ci-46146340518/run_meta_attempt1.json"),
            "pr22_ci_attempt1_failed_log": file_entry(PRIOR_DIR / "scratch/remote-ci-46146340518/run_full_attempt1.log"),
        },
        "post_merge_ci_runs": {
            "phase_c_transition_push_attempt1": {
                "workflow_run_id": 46149476856,
                "attempt": 1,
                "job_id": 140992752727,
                "run_id": "ci-46149476856-1",
                "is_transition": True,
                "policy_file": "policies/checks.json",
                "verdict": "PASS",
                "checks_passed": 15,
                "checks_total": 15,
                "run_meta": file_entry(G6_DIR / "scratch/post-merge-transition-46149476856-attempt1/run_meta.json"),
                "job_log": file_entry(G6_DIR / "scratch/post-merge-transition-46149476856-attempt1/job_140992752727.log"),
                "report_json": file_entry(G6_DIR / "scratch/post-merge-transition-46149476856-attempt1/evidence/ci-46149476856-1/report.json"),
            },
            "phase_e_steady_state_push_attempt2": {
                "workflow_run_id": 46149476856,
                "attempt": 2,
                "job_id": 140995636982,
                "run_id": "ci-46149476856-2",
                "is_transition": False,
                "policy_file": "policies/checks.json",
                "baseline_fallback": False,
                "verdict": "PASS",
                "checks_passed": 15,
                "checks_total": 15,
                "run_meta": file_entry(G6_DIR / "scratch/steady-state-46149476856-attempt2/run_meta.json"),
                "job_log": file_entry(G6_DIR / "scratch/steady-state-46149476856-attempt2/job_140995636982.log"),
                "candidate_report_json": file_entry(G6_DIR / "scratch/steady-state-46149476856-attempt2/evidence/ci-46149476856-2/report.json"),
                "diagnostic_report_json": file_entry(G6_DIR / "scratch/steady-state-46149476856-attempt2/evidence/ci-46149476856-2-diagnostic/report.json"),
            },
        },
        "g6_deliverables": {
            "L04A_G6_FINAL_MERGE_REPORT.md": file_entry(G6_DIR / "L04A_G6_FINAL_MERGE_REPORT.md"),
            "L04A_G6_POST_MERGE_TRANSITION_EVIDENCE.json": file_entry(G6_DIR / "L04A_G6_POST_MERGE_TRANSITION_EVIDENCE.json"),
            "L04A_G6_POLICY_SYNCHRONIZATION_RECORD.json": file_entry(G6_DIR / "L04A_G6_POLICY_SYNCHRONIZATION_RECORD.json"),
            "L04A_G6_STEADY_STATE_VERIFICATION.md": file_entry(G6_DIR / "L04A_G6_STEADY_STATE_VERIFICATION.md"),
            "L04A_G6_TRACEABILITY_CLOSURE_PROPOSAL.md": file_entry(G6_DIR / "L04A_G6_TRACEABILITY_CLOSURE_PROPOSAL.md"),
            "L04B_IMPLEMENTATION_READINESS_HANDOFF.md": file_entry(G6_DIR / "L04B_IMPLEMENTATION_READINESS_HANDOFF.md"),
            "L04A_CHECKPOINT.md": file_entry(G6_DIR / "L04A_CHECKPOINT.md"),
        },
    }
    out_path = G6_DIR / "L04A_G6_FINAL_EVIDENCE_MANIFEST.json"
    out_path.write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
    print("WROTE:", out_path)
    print("MANIFEST_SHA256:", hashlib.sha256(out_path.read_bytes()).hexdigest())


if __name__ == "__main__":
    main()

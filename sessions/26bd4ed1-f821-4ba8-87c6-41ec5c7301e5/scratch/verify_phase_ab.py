#!/usr/bin/env python3
"""Verify Phase A/B proposal contracts without mutating repo/GitHub and emit L04A_T_EVIDENCE_MANIFEST.json."""
import hashlib
import json
import sys
from datetime import datetime, timezone
from pathlib import Path

BRAIN = Path("/home/quan/.gemini/antigravity-cli/brain/26bd4ed1-f821-4ba8-87c6-41ec5c7301e5")
WORKTREE = Path("/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04a")
sys.path.insert(0, str(WORKTREE))

from verification.checks.transition import resolve_verification_context, validate_transition_authorization
from verification.checks.evidence import resolve_transition_context

CANDIDATE_SHA = "0a732564935a7828712ce91db5c1f2315c090107"
BASE_SHA = "6f67aff9e04faa88a01f83eaf5d960802e14665a"
TREE_SHA = "7f31920ee61f43219b85da753febbe5b6ad2d8b1"
PROPOSED_POLICY_SHA = "84b500ca257ae5bbf75718f86d62f9a64daff7780b3ef92d9638102fe908ea24"
RETIRING_11_SHA = "fd870ee6b2b324aa1d2bfbe84d9282df13708821cb7d291d2560d0a80a77bbc4"
HISTORICAL_7_SHA = "e688b6fef22290281facf91d26f42ae53ff527ca7f6b599a750d24d66873985e"
REQUIRED_15 = [
    "spec-hygiene",
    "harness-selftests",
    "gradle-wrapper-validation",
    "android-lint",
    "android-unit-tests",
    "android-build",
    "apk-validation",
    "pilot-android-lint",
    "pilot-android-unit-tests",
    "pilot-android-build",
    "pilot-apk-validation",
    "local-android-lint",
    "local-android-unit-tests",
    "local-android-build",
    "local-apk-validation",
]


def sha256_file(p: Path) -> str:
    return hashlib.sha256(p.read_bytes()).hexdigest()


def audit_proposal(p: Path) -> dict:
    raw = p.read_text(encoding="utf-8")
    obj = json.loads(raw)
    required_phase_b = {
        "candidate_sha",
        "target_base_sha",
        "candidate_tree_sha",
        "canonical_policy_sha256",
        "policy_file",
        "required_checks",
        "retired_policies",
    }
    missing = sorted(required_phase_b - set(obj.keys()))
    git_ctx = {
        "event_name": "pull_request",
        "candidate_sha": CANDIDATE_SHA,
        "base_sha": BASE_SHA,
        "tree_sha": TREE_SHA,
        "run_id": "phase-b-contract-audit",
    }
    ok_t, errs_t = validate_transition_authorization(obj, git_ctx, WORKTREE)
    ctx_t = resolve_verification_context(
        {"TRANSITION_AUTHORIZATION": raw, "APPROVED_POLICY_SHA256": RETIRING_11_SHA},
        git_ctx,
        WORKTREE,
    )
    t_sha, t_reqs, t_path, t_retired, errs_e = resolve_transition_context(
        expected_sha=CANDIDATE_SHA,
        expected_base_sha=BASE_SHA,
        expected_policy_sha256=RETIRING_11_SHA,
        required_check_ids=REQUIRED_15[:11],
        policy_path=WORKTREE / "policies/checks.json",
        transition_auth=obj,
        event_name="pull_request",
        expected_tree_sha=TREE_SHA,
    )
    retired_ok = {HISTORICAL_7_SHA, RETIRING_11_SHA}.issubset({h.lower() for h in t_retired})
    policy_file_ok = obj.get("policy_file") == "policies/checks.json"
    reqs_ok = len(obj.get("required_checks", [])) == 15 and len(set(obj.get("required_checks", []))) == 15 and obj.get("required_checks") == REQUIRED_15
    return {
        "path": str(p),
        "size_bytes": p.stat().st_size,
        "sha256": sha256_file(p),
        "keys": sorted(obj.keys()),
        "missing_phase_b_fields": missing,
        "policy_file_explicit_and_exact": policy_file_ok,
        "retired_policies_includes_7_and_11": retired_ok,
        "required_checks_exact_15_unique": reqs_ok,
        "transition_py_valid": ok_t,
        "transition_py_errors": errs_t,
        "transition_py_resolved": {
            "is_transition": ctx_t.is_transition,
            "policy_file": ctx_t.policy_file,
            "expected_policy_sha256": ctx_t.expected_policy_sha256,
            "required_checks_count": len(ctx_t.expected_required_checks),
        },
        "evidence_py_resolved": {
            "effective_policy_sha256": t_sha,
            "effective_policy_path": str(t_path),
            "effective_required_checks_count": len(t_reqs or []),
            "retired_policies": sorted(t_retired),
            "errors": errs_e,
        },
        "phase_b_pass": (len(missing) == 0 and policy_file_ok and retired_ok and reqs_ok and ok_t and len(errs_e) == 0),
    }


def main() -> None:
    orig_p = BRAIN / "L04A_TRANSITION_AUTHORIZATION_PROPOSAL.json"
    v2_p = BRAIN / "L04A_TRANSITION_AUTHORIZATION_PROPOSAL_V2.json"
    orig_audit = audit_proposal(orig_p)
    v2_audit = audit_proposal(v2_p)

    # Also test post-squash-merge push ancestry contract with V2 proposal
    push_ctx = {
        "event_name": "push",
        "candidate_sha": "9" * 40,
        "base_sha": BASE_SHA,
        "tree_sha": TREE_SHA,
        "parent_shas": [BASE_SHA],
        "run_id": "phase-b-push-contract-audit",
    }
    v2_obj = json.loads(v2_p.read_text(encoding="utf-8"))
    ok_push, errs_push = validate_transition_authorization(v2_obj, push_ctx, WORKTREE)

    deliverable_files = [
        "L04A_T_HUMAN_AUTHORIZATION_RECORD.md",
        "L04A_T_MINOR_FINDINGS_DISPOSITION.json",
        "L04A_TRANSITION_AUTHORIZATION_PROPOSAL.json",
        "L04A_TRANSITION_AUTHORIZATION_PROPOSAL_V2.json",
    ]
    manifest = {
        "schema_version": 1,
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "stage": "L04A-T",
        "execution_owner_session": "26bd4ed1-f821-4ba8-87c6-41ec5c7301e5",
        "prior_stopped_session": "dfa49825-9245-48ba-8889-5667279178ad",
        "final_verdict": "BLOCKED",
        "blocking_phase": "Phase B (Validate exact external authorization proposal)",
        "blocking_reason": "Human-approved L04A_TRANSITION_AUTHORIZATION_PROPOSAL.json (sha256: e06e279df88ec07b9ebacb3e123476ddf71669c681fbdfe92627e3fc2712ee52) omits required Phase B fields 'policy_file' and 'retired_policies'; halted prior to external variable mutation to avoid either activating an incomplete authorization or substituting an unapproved edited payload.",
        "phase_a_preflight": "PASS",
        "phase_b_validation": "BLOCKED",
        "phase_c_activation": "NOT_EXECUTED",
        "phase_d_local_transition_verification": "NOT_EXECUTED",
        "phase_e_push_and_pr": "NOT_EXECUTED",
        "phase_f_remote_ci": "NOT_EXECUTED",
        "phase_g_formal_g5_review": "NOT_EXECUTED",
        "git": {
            "worktree": str(WORKTREE),
            "branch": "feature/loc-001-l04a-t4-variant-separation",
            "candidate_sha": CANDIDATE_SHA,
            "candidate_tree_sha": TREE_SHA,
            "target_base_sha": BASE_SHA,
            "working_tree_clean": True,
        },
        "proposal_contract_audits": {
            "approved_original_proposal": orig_audit,
            "remediated_v2_proposal_awaiting_approval": v2_audit,
            "v2_post_squash_push_contract_valid": {"ok": ok_push, "errors": errs_push},
        },
        "l04a_t_artifacts": {
            name: {
                "path": str(BRAIN / name),
                "size_bytes": (BRAIN / name).stat().st_size,
                "sha256": sha256_file(BRAIN / name),
            }
            for name in deliverable_files
        },
    }
    out = BRAIN / "L04A_T_EVIDENCE_MANIFEST.json"
    out.write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
    print("ORIG phase_b_pass:", orig_audit["phase_b_pass"], "missing:", orig_audit["missing_phase_b_fields"])
    print("V2 phase_b_pass:", v2_audit["phase_b_pass"], "push_ok:", ok_push, "V2_SHA256:", v2_audit["sha256"])
    print("MANIFEST_SHA256:", sha256_file(out))


if __name__ == "__main__":
    main()

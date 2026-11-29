#!/usr/bin/env python3
"""
Machine-generated evidence manifest for LOC-001 Stage L03A Gate G6 final acceptance.
Reads actual committed Git objects, local files, JUnit XMLs, APKs, and CI JSONs directly.
"""
import hashlib
import json
import os
from pathlib import Path
import subprocess
import xml.etree.ElementTree as ET
import zipfile


REPO = Path("/home/quan/workspace/project/weback-android/.worktrees/loc-001-l03a")
BRAIN = Path("/home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec")
BASE_SHA = "f36eece7a19a4d3d1017fd88c29756f534d1e74a"
CAND_SHA = "54df3dd685a0913f3343bf37ea60285449486cee"


def sha256_file(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def git_out(*args: str, cwd: Path = REPO) -> str:
    return subprocess.check_output(["git", *args], cwd=str(cwd), text=True).strip()


def extract_xml_ids(xml_dir: Path) -> dict:
    cases = []
    failures = errors = skipped = 0
    for f in sorted(xml_dir.glob("TEST-*.xml")):
        root = ET.parse(f).getroot()
        for tc in root.findall("testcase"):
            cases.append(f"{tc.get('classname')}#{tc.get('name')}")
            if tc.find("failure") is not None:
                failures += 1
            if tc.find("error") is not None:
                errors += 1
            if tc.find("skipped") is not None:
                skipped += 1
    return {
        "count": len(cases),
        "unique_count": len(set(cases)),
        "failures": failures,
        "errors": errors,
        "skipped": skipped,
        "ids": sorted(cases),
    }


def main() -> None:
    diff_lines = git_out("diff", "--name-status", f"{BASE_SHA}..{CAND_SHA}").splitlines()
    changed_files = []
    for line in diff_lines:
        status, rel_path = line.split("\t", 1)
        blob_bytes = subprocess.check_output(["git", "show", f"{CAND_SHA}:{rel_path}"], cwd=str(REPO))
        changed_files.append(
            {
                "status": status,
                "path": rel_path,
                "size_bytes": len(blob_bytes),
                "sha256": hashlib.sha256(blob_bytes).hexdigest(),
            }
        )

    debug_apk = REPO / "app/build/outputs/apk/debug/app-debug.apk"
    pilot_apk = REPO / "app/build/outputs/apk/pilot/app-pilot.apk"

    apk_assets = {}
    with zipfile.ZipFile(debug_apk, "r") as zf:
        for name in sorted(zf.namelist()):
            if name.startswith("assets/"):
                data = zf.read(name)
                apk_assets[name] = {
                    "bytes": len(data),
                    "sha256": hashlib.sha256(data).hexdigest(),
                }

    base_debug = extract_xml_ids(
        Path("/home/quan/workspace/project/weback-android/.worktrees/loc-001-l02b-delivery/app/build/test-results/testDebugUnitTest")
    )
    base_pilot = extract_xml_ids(
        Path("/home/quan/workspace/project/weback-android/.worktrees/loc-001-l02b-delivery/app/build/test-results/testPilotUnitTest")
    )
    cand_debug = extract_xml_ids(REPO / "app/build/test-results/testDebugUnitTest")
    cand_pilot = extract_xml_ids(REPO / "app/build/test-results/testPilotUnitTest")

    local_report_p = REPO / "artifacts/verification/l03a-candidate-01/report.json"
    ci_report_p = BRAIN / "scratch/ci_46101339930/verification-evidence/ci-46101339930-1/report.json"
    m11b_p = BRAIN / "scratch/m11b_mutation_evidence.json"
    t509_p = Path("/home/quan/playground/temp/rapido-research/private/test_local_509_v2_sanitized_summary.json")

    manifest = {
        "schema_version": 1,
        "stage": "L03A-G6",
        "git_identity": {
            "worktree": str(REPO),
            "branch": git_out("rev-parse", "--abbrev-ref", "HEAD"),
            "head_sha": git_out("rev-parse", "HEAD"),
            "head_tree_sha": git_out("rev-parse", "HEAD^{tree}"),
            "sole_parent_sha": git_out("rev-parse", "HEAD^@"),
            "origin_main_sha": git_out("rev-parse", "origin/main"),
            "origin_main_tree_sha": git_out("rev-parse", "origin/main^{tree}"),
            "working_tree_dirty": git_out("status", "--short", "--untracked-files=all").splitlines(),
        },
        "protected_assets": {
            "policies/checks.json": sha256_file(REPO / "policies/checks.json"),
            "policies/checks.baseline.json": sha256_file(REPO / "policies/checks.baseline.json"),
        },
        "changed_files_count": len(changed_files),
        "changed_files": changed_files,
        "evidence_files_sha256": {
            "L03A_G3_PREFLIGHT_AND_BASELINE_EVIDENCE.md": sha256_file(BRAIN / "L03A_G3_PREFLIGHT_AND_BASELINE_EVIDENCE.md"),
            "L03A_G5_DELIVERY_EVIDENCE.md": sha256_file(BRAIN / "L03A_G5_DELIVERY_EVIDENCE.md"),
            "l03a_candidate_01_report.json": sha256_file(local_report_p),
            "ci_46101339930_report.json": sha256_file(ci_report_p),
            "run_m11b_mutation_check.py": sha256_file(BRAIN / "scratch/run_m11b_mutation_check.py"),
            "m11b_mutation_evidence.json": sha256_file(m11b_p),
            "test_local_509_v2_sanitized_summary.json": sha256_file(t509_p),
        },
        "apk_artifacts": {
            "debug_apk": {
                "path": str(debug_apk),
                "bytes": debug_apk.stat().st_size,
                "sha256": sha256_file(debug_apk),
                "assets": apk_assets,
            },
            "pilot_apk": {
                "path": str(pilot_apk),
                "bytes": pilot_apk.stat().st_size,
                "sha256": sha256_file(pilot_apk),
            },
        },
        "test_identity_preservation": {
            "baseline_l02b_delivery_matches_f36eece_app_src": git_out("diff", "--stat", "2aa0661..f36eece7a19a4d3d1017fd88c29756f534d1e74a", "--", "app/src/") == "",
            "baseline_debug_count": base_debug["count"],
            "baseline_pilot_count": base_pilot["count"],
            "candidate_debug_count": cand_debug["count"],
            "candidate_pilot_count": cand_pilot["count"],
            "candidate_debug_failures_errors_skipped": [cand_debug["failures"], cand_debug["errors"], cand_debug["skipped"]],
            "candidate_pilot_failures_errors_skipped": [cand_pilot["failures"], cand_pilot["errors"], cand_pilot["skipped"]],
            "missing_from_candidate_debug": sorted(set(base_debug["ids"]) - set(cand_debug["ids"])),
            "missing_from_candidate_pilot": sorted(set(base_pilot["ids"]) - set(cand_pilot["ids"])),
            "added_l03a_tests": sorted(set(cand_debug["ids"]) - set(base_debug["ids"])),
        },
        "local_candidate_report": json.loads(local_report_p.read_text(encoding="utf-8")),
        "remote_ci_report": json.loads(ci_report_p.read_text(encoding="utf-8")),
        "m11b_mutation_report": json.loads(m11b_p.read_text(encoding="utf-8")),
        "owner_test_local_509_summary": json.loads(t509_p.read_text(encoding="utf-8")),
    }

    out = BRAIN / "scratch/l03a_g6_evidence_manifest.json"
    out.write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
    print("WROTE:", out, "sha256:", sha256_file(out))


if __name__ == "__main__":
    main()

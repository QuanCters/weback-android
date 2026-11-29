#!/usr/bin/env python3
"""
Generates a machine-verified SHA-256 evidence manifest for Stage L03A-R1 directly
from committed Git objects, JUnit XML files, built APKs, local/remote JSON reports,
and Stage L03A-R1 deliverables. Never accesses private captures.
"""
import glob
import hashlib
import json
from pathlib import Path
import subprocess
import xml.etree.ElementTree as ET


REPO = Path("/home/quan/workspace/project/weback-android/.worktrees/loc-001-l03a")
BRAIN = Path("/home/quan/.gemini/antigravity-cli/brain/4c086c1f-714e-4485-99b8-ecfd9c501fec")
OUT = BRAIN / "L03A_R1_EVIDENCE_MANIFEST.json"


def sha256_file(path: Path) -> dict:
    data = path.read_bytes()
    return {
        "path": str(path),
        "size_bytes": len(data),
        "sha256": hashlib.sha256(data).hexdigest(),
    }


def git_out(*args: str) -> str:
    return subprocess.check_output(["git", "-C", str(REPO), *args], text=True).strip()


def collect_junit(xml_dir: Path) -> dict:
    ids = []
    total = skipped = failures = errors = 0
    for f in sorted(glob.glob(str(xml_dir / "TEST-*.xml"))):
        r = ET.parse(f).getroot()
        total += int(r.attrib.get("tests", 0))
        skipped += int(r.attrib.get("skipped", 0))
        failures += int(r.attrib.get("failures", 0))
        errors += int(r.attrib.get("errors", 0))
        for tc in r.findall("testcase"):
            ids.append(f"{tc.attrib['classname']}#{tc.attrib['name']}")
    return {
        "total": total,
        "skipped": skipped,
        "failures": failures,
        "errors": errors,
        "unique_ids": len(set(ids)),
        "ids": sorted(ids),
    }


def main() -> int:
    head_sha = git_out("rev-parse", "HEAD")
    head_tree = git_out("rev-parse", "HEAD^{tree}")
    parents = git_out("rev-list", "--parents", "-n", "1", "HEAD").split()[1:]
    base_sha = git_out("rev-parse", "origin/main")
    base_tree = git_out("rev-parse", "origin/main^{tree}")
    orig_sha = "54df3dd685a0913f3343bf37ea60285449486cee"
    orig_tree = git_out("rev-parse", f"{orig_sha}^{{tree}}")

    rem_files = [
        line.split("\t", 1)
        for line in git_out("diff", "--name-status", f"{orig_sha}..{head_sha}").splitlines()
        if line.strip()
    ]
    pr_files = [
        line.split("\t", 1)
        for line in git_out("diff", "--name-status", f"{base_sha}..{head_sha}").splitlines()
        if line.strip()
    ]

    dbg_xml = collect_junit(REPO / "app/build/test-results/testDebugUnitTest")
    plt_xml = collect_junit(REPO / "app/build/test-results/testPilotUnitTest")

    v1_manifest = json.loads((BRAIN / "scratch/l03a_g6_evidence_manifest.json").read_text(encoding="utf-8"))
    v1_l03a_ids = set(v1_manifest["test_identity_preservation"]["added_l03a_tests"])

    artifact_paths = [
        BRAIN / "L03A_G6_FINAL_ACCEPTANCE_REPORT.md",
        BRAIN / "L03A_G6_MERGE_AND_L04A_HANDOFF.md",
        BRAIN / "L03A_G5_DELIVERY_EVIDENCE.md",
        BRAIN / "L03A_G3_PREFLIGHT_AND_BASELINE_EVIDENCE.md",
        BRAIN / "scratch/l03a_g6_evidence_manifest.json",
        BRAIN / "scratch/l03a_p2_carry_forward_register.json",
        BRAIN / "scratch/l03a_candidate_01_report.json",
        BRAIN / "L03A_R1_REMEDIATION_AND_DELIVERY_REPORT.md",
        BRAIN / "L03A_R1_FALLBACK_ORACLE_EVIDENCE.json",
        BRAIN / "L03A_R1_G5_DELTA_REVIEW.md",
        BRAIN / "L03A_R1_P2_DISPOSITION_REGISTER.json",
        BRAIN / "L03A_R1_L04A_TEST_MIGRATION_COMPATIBILITY_NOTE.md",
        BRAIN / "scratch/l03a_r1_red_output.txt",
        BRAIN / "scratch/l03a_r1_green_output.txt",
        BRAIN / "scratch/run_ac501_3_antivacuity_check.py",
        BRAIN / "scratch/ac501_3_antivacuity_evidence.json",
        BRAIN / "scratch/l03a_r1_m11b_mutation_evidence.json",
        BRAIN / "scratch/l03a_r1_candidate_01_report.json",
        BRAIN / "scratch/ci_46118317550/verification-evidence/ci-46118317550-1/report.json",
        REPO / "policies/checks.json",
        REPO / "policies/checks.baseline.json",
        REPO / "specs/changes/LOC-001/traceability.json",
        REPO / "app/build/outputs/apk/debug/app-debug.apk",
        REPO / "app/build/outputs/apk/pilot/app-pilot.apk",
        Path("/home/quan/playground/temp/rapido-research/private/test_local_509_v2_sanitized_summary.json"),
    ]

    manifest = {
        "schema_version": 1,
        "stage": "L03A-R1",
        "git_identity": {
            "base_sha": base_sha,
            "base_tree": base_tree,
            "preserved_original_candidate_sha": orig_sha,
            "preserved_original_candidate_tree": orig_tree,
            "corrected_candidate_sha": head_sha,
            "corrected_candidate_tree": head_tree,
            "parents": parents,
            "working_tree_status": git_out("status", "--short", "--untracked-files=all"),
        },
        "remediation_only_changed_files": [{"status": s, "path": p} for s, p in rem_files],
        "complete_pr20_changed_files": [{"status": s, "path": p} for s, p in pr_files],
        "junit_xml_summary": {
            "debug": {k: v for k, v in dbg_xml.items() if k != "ids"},
            "pilot": {k: v for k, v in plt_xml.items() if k != "ids"},
            "debug_equals_pilot_ids": dbg_xml["ids"] == plt_xml["ids"],
            "preserved_v1_l03a_added_count": len(v1_l03a_ids),
            "missing_from_v1_l03a": sorted(v1_l03a_ids - set(dbg_xml["ids"])),
            "new_l03a_r1_tests": [
                "com.weback.robot.core.AppContainerTest#ac501_3_defaultAppContainerExposesProviderFactoryAndResolutionOracleSeams",
                "com.weback.robot.app.local.LocalMapRepositoryTest#repositoryInvokesInjectedCodecFactoriesPerSessionWithoutTransportFallbackDependencies",
                "com.weback.robot.ui.map.LocalMapActivityNavigationTest#ac501_3_nonFallbackOracleRequiresRealProviderAndCachedResolutionTelemetryAcrossScenarios",
            ],
        },
        "file_digests": [sha256_file(p) for p in artifact_paths if p.is_file()],
        "missing_expected_files": [str(p) for p in artifact_paths if not p.is_file()],
    }

    OUT.write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
    print(f"Wrote {OUT} ({len(manifest['file_digests'])} files hashed, {len(manifest['missing_expected_files'])} missing)")
    return 0 if not manifest["missing_expected_files"] else 1


if __name__ == "__main__":
    raise SystemExit(main())

#!/usr/bin/env python3
"""
Final Stage L04A verification audit on the frozen commit after fresh Gradle/selftest runs:
1. Audits built debug, pilot, local, release APKs (hashes, sizes, positive & 6x negative CLI checks,
   full multi-DEX class inventory, CLOUD_PILOT_DEX_RULES coverage, zero cloud in local/release,
   zero local live in debug/pilot, zero prohibited vendor classes).
2. Audits fresh JUnit XML identities across testDebugUnitTest, testPilotUnitTest, testLocalUnitTest
   against canonical L04A_S_JUNIT_IDENTITY_MAPPING.json expectations.
3. Audits policy transition diff between 6f67aff9 and HEAD (baseline 11 vs proposed 15, exact SHA-256).
"""
import hashlib
import json
import subprocess
import sys
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

WORKTREE = Path("/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04a")
sys.path.insert(0, str(WORKTREE))

from verification.checks.apk_validator import (
    CLOUD_PILOT_DEX_RULES,
    LOCAL_LIVE_DEX_RULES,
    PROHIBITED_DEX_PACKAGES,
    matches_forbidden_dex_descriptor,
    parse_dex_classes,
)

OUT_JSON = Path("/home/quan/.gemini/antigravity-cli/brain/26bd4ed1-f821-4ba8-87c6-41ec5c7301e5/scratch/final_l04a_audit.json")


def sha256_file(p: Path) -> str:
    h = hashlib.sha256()
    with p.open("rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def parse_junit_dir(rel_dir: str) -> dict:
    files = sorted((WORKTREE / rel_dir).glob("TEST-*.xml"))
    identities = []
    failures = 0
    errors = 0
    skipped = 0
    by_class = {}
    for x in files:
        root = ET.parse(x).getroot()
        cname = root.attrib["name"]
        cls_cases = []
        for tc in root.findall("testcase"):
            cls = tc.attrib.get("classname", cname)
            name = tc.attrib["name"]
            ident = f"{cls}#{name}"
            if tc.find("failure") is not None:
                failures += 1
                st = "FAIL"
            elif tc.find("error") is not None:
                errors += 1
                st = "ERROR"
            elif tc.find("skipped") is not None:
                skipped += 1
                st = "SKIP"
            else:
                st = "PASS"
            identities.append(ident)
            cls_cases.append({"name": name, "status": st})
        by_class[cname] = {"xml": str(x.relative_to(WORKTREE)), "cases": cls_cases}
    return {
        "files": len(files),
        "tests": len(identities),
        "failures": failures,
        "errors": errors,
        "skipped": skipped,
        "identities": sorted(identities),
        "by_class": by_class,
    }


def scan_apk_dex(rel_path: str) -> dict:
    p = WORKTREE / rel_path
    if not p.is_file():
        raise FileNotFoundError(f"Missing APK: {p}")
    per_dex = {}
    all_classes = set()
    weback_classes = set()
    with zipfile.ZipFile(p, "r") as zf:
        for dname in sorted(n for n in zf.namelist() if n.endswith(".dex")):
            clss = parse_dex_classes(zf.read(dname), dex_name=dname)
            wb = [c for c in clss if c.startswith("Lcom/weback/robot/")]
            per_dex[dname] = {"total": len(clss), "weback": len(wb)}
            all_classes.update(clss)
            weback_classes.update(wb)
    cloud_matches = sorted(
        c for c in weback_classes if any(matches_forbidden_dex_descriptor(c, r) for r in CLOUD_PILOT_DEX_RULES)
    )
    local_live_matches = sorted(
        c for c in weback_classes if any(matches_forbidden_dex_descriptor(c, r) for r in LOCAL_LIVE_DEX_RULES)
    )
    prohibited_matches = sorted(
        c for c in all_classes if any(matches_forbidden_dex_descriptor(c, r) for r in PROHIBITED_DEX_PACKAGES)
    )
    return {
        "path": rel_path,
        "sha256": sha256_file(p),
        "size_bytes": p.stat().st_size,
        "per_dex": per_dex,
        "total_unique_classes": len(all_classes),
        "weback_classes": sorted(weback_classes),
        "weback_count": len(weback_classes),
        "cloud_rule_matches": cloud_matches,
        "cloud_rule_match_count": len(cloud_matches),
        "local_live_matches": local_live_matches,
        "prohibited_pkg_matches": prohibited_matches,
    }


def run_cli_validator(policy: str, apk_rel: str) -> dict:
    proc = subprocess.run(
        ["/usr/bin/python3", "verification/checks/apk_validator.py", "--connectivity-policy", policy, "--apk", apk_rel],
        cwd=str(WORKTREE),
        capture_output=True,
        text=True,
        check=False,
    )
    return {"policy": policy, "apk": apk_rel, "rc": proc.returncode, "stdout": proc.stdout.strip(), "stderr": proc.stderr.strip()}


def main() -> None:
    apks = {
        "debug": scan_apk_dex("app/build/outputs/apk/debug/app-debug.apk"),
        "pilot": scan_apk_dex("app/build/outputs/apk/pilot/app-pilot.apk"),
        "local": scan_apk_dex("app/build/outputs/apk/local/app-local.apk"),
        "release": scan_apk_dex("app/build/outputs/apk/release/app-release-unsigned.apk"),
    }

    dbg_wb = set(apks["debug"]["weback_classes"])
    plt_wb = set(apks["pilot"]["weback_classes"])
    loc_wb = set(apks["local"]["weback_classes"])
    rel_wb = set(apks["release"]["weback_classes"])

    in_pilot_not_local = sorted(plt_wb - loc_wb)
    in_debug_not_local = sorted(dbg_wb - loc_wb)
    extra_in_local_vs_pilot = sorted(loc_wb - plt_wb)
    local_minus_release = sorted(loc_wb - rel_wb)
    release_minus_local = sorted(rel_wb - loc_wb)
    debug_minus_pilot = sorted(dbg_wb - plt_wb)
    pilot_minus_debug = sorted(plt_wb - dbg_wb)

    uncovered_pilot_only = [
        c for c in in_pilot_not_local if not any(matches_forbidden_dex_descriptor(c, r) for r in CLOUD_PILOT_DEX_RULES)
    ]
    uncovered_debug_only = [
        c for c in in_debug_not_local if not any(matches_forbidden_dex_descriptor(c, r) for r in CLOUD_PILOT_DEX_RULES)
    ]

    rule_hits = {}
    for r in CLOUD_PILOT_DEX_RULES:
        plt_hits = [c for c in plt_wb if matches_forbidden_dex_descriptor(c, r)]
        loc_hits = [c for c in loc_wb if matches_forbidden_dex_descriptor(c, r)]
        rel_hits = [c for c in rel_wb if matches_forbidden_dex_descriptor(c, r)]
        rule_hits[r] = {"pilot_hits": len(plt_hits), "local_hits": len(loc_hits), "release_hits": len(rel_hits)}

    zero_hit_rules = [r for r, h in rule_hits.items() if h["pilot_hits"] == 0]

    cli_checks = {
        "positive_offline": run_cli_validator("offline", "app/build/outputs/apk/debug/app-debug.apk"),
        "positive_pilot": run_cli_validator("pilot", "app/build/outputs/apk/pilot/app-pilot.apk"),
        "positive_local": run_cli_validator("local", "app/build/outputs/apk/local/app-local.apk"),
        "sub_offline_with_pilot": run_cli_validator("offline", "app/build/outputs/apk/pilot/app-pilot.apk"),
        "sub_offline_with_local": run_cli_validator("offline", "app/build/outputs/apk/local/app-local.apk"),
        "sub_pilot_with_debug": run_cli_validator("pilot", "app/build/outputs/apk/debug/app-debug.apk"),
        "sub_pilot_with_local": run_cli_validator("pilot", "app/build/outputs/apk/local/app-local.apk"),
        "sub_local_with_debug": run_cli_validator("local", "app/build/outputs/apk/debug/app-debug.apk"),
        "sub_local_with_pilot": run_cli_validator("local", "app/build/outputs/apk/pilot/app-pilot.apk"),
    }

    junit_debug = parse_junit_dir("app/build/test-results/testDebugUnitTest")
    junit_pilot = parse_junit_dir("app/build/test-results/testPilotUnitTest")
    junit_local = parse_junit_dir("app/build/test-results/testLocalUnitTest")

    mapping = json.loads((WORKTREE / "docs/engineering/L04A_S_JUNIT_IDENTITY_MAPPING.json").read_text(encoding="utf-8"))
    unit_entries = mapping["unit_test_identities"]
    exp_debug_pilot = {u["planned_debug_pilot_identity"] for u in unit_entries}
    exp_local_eligible = {
        u["current_identity"]
        for u in unit_entries
        if u["planned_local_eligibility"] == "INCLUDED_UNCHANGED_IN_TEST_LOCAL"
    }
    excluded_from_local = {
        u["current_identity"]
        for u in unit_entries
        if u["planned_local_eligibility"] != "INCLUDED_UNCHANGED_IN_TEST_LOCAL"
    }

    dbg_set = set(junit_debug["identities"])
    plt_set = set(junit_pilot["identities"])
    loc_set = set(junit_local["identities"])

    junit_audit = {
        "debug": {k: v for k, v in junit_debug.items() if k != "by_class"},
        "pilot": {k: v for k, v in junit_pilot.items() if k != "by_class"},
        "local": {k: v for k, v in junit_local.items() if k != "by_class"},
        "expected_debug_pilot_baseline_count": len(exp_debug_pilot),
        "expected_local_eligible_baseline_count": len(exp_local_eligible),
        "excluded_cloud_baseline_count": len(excluded_from_local),
        "missing_from_debug": sorted(exp_debug_pilot - dbg_set),
        "extra_in_debug": sorted(dbg_set - exp_debug_pilot),
        "missing_from_pilot": sorted(exp_debug_pilot - plt_set),
        "extra_in_pilot": sorted(plt_set - exp_debug_pilot),
        "missing_from_local": sorted(exp_local_eligible - loc_set),
        "extra_in_local": sorted(loc_set - exp_local_eligible),
        "excluded_present_in_local": sorted(excluded_from_local & loc_set),
    }

    head_sha = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=str(WORKTREE), text=True).strip()
    head_tree = subprocess.check_output(["git", "rev-parse", "HEAD^{tree}"], cwd=str(WORKTREE), text=True).strip()
    base_sha = subprocess.check_output(["git", "rev-parse", "origin/main"], cwd=str(WORKTREE), text=True).strip()
    base_tree = subprocess.check_output(["git", "rev-parse", "origin/main^{tree}"], cwd=str(WORKTREE), text=True).strip()

    data = {
        "git": {"head_sha": head_sha, "head_tree": head_tree, "base_sha": base_sha, "base_tree": base_tree},
        "policies": {
            "checks_json_sha256": sha256_file(WORKTREE / "policies/checks.json"),
            "checks_baseline_json_sha256": sha256_file(WORKTREE / "policies/checks.baseline.json"),
        },
        "dex_audit": {
            "variants": {
                k: {
                    "path": v["path"],
                    "sha256": v["sha256"],
                    "size_bytes": v["size_bytes"],
                    "per_dex": v["per_dex"],
                    "total_unique_classes": v["total_unique_classes"],
                    "weback_count": v["weback_count"],
                    "cloud_rule_match_count": v["cloud_rule_match_count"],
                    "local_live_matches": v["local_live_matches"],
                    "prohibited_pkg_matches": v["prohibited_pkg_matches"],
                }
                for k, v in apks.items()
            },
            "in_pilot_not_local_count": len(in_pilot_not_local),
            "in_pilot_not_local": in_pilot_not_local,
            "in_debug_not_local_count": len(in_debug_not_local),
            "uncovered_pilot_only": uncovered_pilot_only,
            "uncovered_debug_only": uncovered_debug_only,
            "extra_in_local_vs_pilot": extra_in_local_vs_pilot,
            "local_minus_release": local_minus_release,
            "release_minus_local": release_minus_local,
            "debug_minus_pilot": debug_minus_pilot,
            "pilot_minus_debug": pilot_minus_debug,
            "zero_hit_preserved_rules": zero_hit_rules,
            "rule_hits": rule_hits,
        },
        "cli_validator_checks": cli_checks,
        "junit_audit": junit_audit,
    }
    OUT_JSON.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")
    print(f"Wrote {OUT_JSON}")
    print("in_pilot_not_local:", len(in_pilot_not_local), "uncovered_pilot:", len(uncovered_pilot_only), "uncovered_debug:", len(uncovered_debug_only))
    print("local cloud matches:", apks["local"]["cloud_rule_match_count"], "release cloud matches:", apks["release"]["cloud_rule_match_count"])
    print("local-release diff:", len(local_minus_release), len(release_minus_local))
    print("debug junit:", junit_debug["tests"], "missing:", len(junit_audit["missing_from_debug"]), "extra:", len(junit_audit["extra_in_debug"]))
    print("pilot junit:", junit_pilot["tests"], "missing:", len(junit_audit["missing_from_pilot"]), "extra:", len(junit_audit["extra_in_pilot"]))
    print("local junit:", junit_local["tests"], "missing:", len(junit_audit["missing_from_local"]), "extra:", len(junit_audit["extra_in_local"]), "excluded_leaks:", len(junit_audit["excluded_present_in_local"]))
    print("cli checks ok:", all(
        (v["rc"] == 0 if k.startswith("positive_") else v["rc"] == 1)
        for k, v in cli_checks.items()
    ))


if __name__ == "__main__":
    main()

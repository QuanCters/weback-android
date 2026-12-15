#!/usr/bin/env python3
import argparse
import hashlib
import json
import re
import sys
import xml.etree.ElementTree as ET
from collections import Counter, defaultdict
from pathlib import Path


def sha256(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def load_json(path):
    return json.loads(path.read_text(encoding="utf-8"))


def junit_state(testcase):
    children = {node.tag for node in testcase}
    if "failure" in children:
        return "FAIL"
    if "error" in children:
        return "ERROR"
    if "skipped" in children:
        return "SKIP"
    return "PASS"


def parse_junit(directory):
    variants = {
        "Debug": "testDebugUnitTest",
        "Pilot": "testPilotUnitTest",
        "Local": "testLocalUnitTest",
    }
    results = defaultdict(list)
    totals = {}
    junit_files = {}
    for variant, folder in variants.items():
        xml_root = directory / folder
        if not xml_root.is_dir():
            raise ValueError(f"Missing G4 XML directory for {variant}")
        files = sorted(xml_root.glob("TEST-*.xml"))
        if not files:
            raise ValueError(f"No G4 XML files for {variant}")
        count = Counter()
        manifest_hash = hashlib.sha256()
        for file in files:
            relative_path = file.relative_to(directory.parent).as_posix()
            file_hash = sha256(file)
            junit_files[relative_path] = file_hash
            manifest_hash.update(f"{file.name}\t{file_hash}\n".encode("utf-8"))
            suite = ET.parse(file).getroot()
            for case in suite.iter("testcase"):
                full_class = case.attrib.get("classname", "")
                name = case.attrib.get("name", "")
                state = junit_state(case)
                count[state] += 1
                results[(full_class, name)].append((variant, state))
        totals[variant] = {
            "test_cases": sum(count.values()),
            "xml_files": len(files),
            "pass": count["PASS"],
            "fail": count["FAIL"],
            "error": count["ERROR"],
            "skip": count["SKIP"],
            "xml_manifest_sha256": manifest_hash.hexdigest(),
        }
    return results, totals, junit_files


def test_case_identity(case):
    classes = set(re.findall(r"\b([A-Z][A-Za-z0-9_]*Test)\b", case))
    methods = []
    for match in re.finditer(r"\b([A-Z][A-Za-z0-9_]*Test)\.([A-Za-z_][A-Za-z0-9_]*)", case):
        methods.append((match.group(1), match.group(2)))
    return sorted(classes), methods


def junit_coverage(case, junit):
    classes, methods = test_case_identity(case)
    if not classes:
        return {"status": "NO_JUNIT_CLASS_IN_CASE", "matched_variants": []}
    matched = []
    method_hits = []
    for (full_class, name), occurrences in junit.items():
        simple_class = full_class.rsplit(".", 1)[-1]
        if simple_class not in classes:
            continue
        matched.extend(occurrences)
        for expected_class, expected_method in methods:
            if expected_class == simple_class and (
                name == expected_method or name.startswith(expected_method + "[")
            ):
                method_hits.extend(occurrences)
    coverage_occurrences = method_hits if method_hits else matched
    variants = sorted({variant for variant, _ in coverage_occurrences})
    states = {state for _, state in matched}
    method_states = {state for _, state in method_hits}
    if method_hits and method_states == {"PASS"}:
        status = "EXACT_METHOD_PASS"
    elif methods and matched and states == {"PASS"}:
        status = "CLASS_PASS_METHOD_NOT_MATCHED"
    elif matched and states == {"PASS"}:
        status = "CLASS_SUITE_PASS"
    elif matched:
        status = "CLASS_SUITE_HAS_NONPASS"
    else:
        status = "NO_MATCH_IN_G4_XML"
    return {"status": status, "matched_variants": variants}


def requirement_references(raw, feature_id):
    refs = set(re.findall(r"\bWB-[0-9]{3}-REQ-[0-9]{2}\b", raw))
    composite = []
    pattern = rf"{re.escape(feature_id)}-REQ-([0-9]{{2}})((?:/[0-9]{{2}})+)"
    match = re.fullmatch(pattern, raw.strip())
    if match:
        values = [match.group(1)] + re.findall(r"/([0-9]{2})", match.group(2))
        composite = [f"{feature_id}-REQ-{value}" for value in values]
    return refs, composite


def safe_test_record(test, junit):
    allowed = (
        "requirement",
        "validation_id",
        "case",
        "oracle",
        "result",
        "scope",
        "variants",
        "variant",
        "candidate_sha",
        "candidate",
    )
    record = {key: test[key] for key in allowed if key in test}
    if "case" in record:
        record["g4_xml_coverage"] = junit_coverage(str(record["case"]), junit)
    else:
        record["g4_xml_coverage"] = {
            "status": "NO_TEST_CASE_RECORDED",
            "matched_variants": [],
        }
    return record


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--root", type=Path, default=Path.cwd())
    parser.add_argument("--g4-junit-dir", type=Path, required=True)
    parser.add_argument("--g4-report", type=Path, required=True)
    parser.add_argument("--g4-manifest", type=Path, required=True)
    parser.add_argument("--post-merge-ci-report", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    root = args.root.resolve()
    index_path = root / "specs/product/feature-index.json"
    progress_path = root / "specs/product/progress.json"
    index = load_json(index_path)
    progress = load_json(progress_path)
    features = {item["id"]: item for item in progress["features"]}
    report = load_json(args.g4_report)
    g4_manifest = load_json(args.g4_manifest)
    post_merge = load_json(args.post_merge_ci_report)
    junit, junit_totals, junit_files = parse_junit(args.g4_junit_dir)

    expected_g4 = progress["features"]
    wb035 = next(item for item in expected_g4 if item["id"] == "WB-035")
    g4_record = wb035["validation"]["pstack_c1872cabe_g4_002"]
    g5_record = g4_record["independent_review"]
    post_merge_record = wb035["validation"]["post_merge_confirmation"]
    if (
        report.get("tested_sha") != g4_record.get("candidate")
        or report.get("base_sha") != g4_record.get("base")
    ):
        raise ValueError("G4 report does not match the ledger-bound candidate")
    if sha256(args.g4_report) != g4_record["report"]["sha256"]:
        raise ValueError("G4 report digest does not match the ledger-bound receipt")
    candidate_record = load_json(root / "docs/engineering/pstack-offline-candidate.json")
    required_policy_sha256 = candidate_record["qualification"]["policy_sha256"]
    policy_path = root / "policies/checks.json"
    policy = load_json(policy_path)
    required_check_ids = {item["id"] for item in policy["checks"] if item.get("required") is True}
    reported_check_ids = [item.get("id") for item in report.get("checks", [])]
    if (
        sha256(policy_path) != required_policy_sha256
        or report.get("policy_sha256") != required_policy_sha256
        or len(reported_check_ids) != len(required_check_ids)
        or set(reported_check_ids) != required_check_ids
        or len(set(reported_check_ids)) != len(reported_check_ids)
    ):
        raise ValueError("The G4 report does not contain exactly the required check set under the recorded policy")
    if (
        sha256(args.g4_manifest) != g4_record["manifest"]["sha256"]
        or len(g4_manifest.get("artifacts", [])) != 2384
    ):
        raise ValueError("The G4 manifest digest or entry count does not match the ledger")
    manifest_files = {
        item["path"]: item["sha256"]
        for item in g4_manifest["artifacts"]
        if item.get("path") and item.get("sha256")
    }
    absent_junit = sorted(set(junit_files) - set(manifest_files))
    changed_junit = sorted(path for path, digest in junit_files.items() if manifest_files.get(path) != digest)
    if absent_junit or changed_junit:
        raise ValueError("The supplied G4 JUnit XML does not match its sealed manifest")
    if (
        g4_record.get("tree") != "3dfc1b102ba024766777fecc01972fefa2e4bf42"
        or g5_record.get("disposition") != "ACCEPT_G5_FOR_EXACT_OFFLINE_CANDIDATE"
        or g5_record.get("g5") != "PASS_FOR_EXACT_REVIEWED_RANGE"
    ):
        raise ValueError("G4/G5 record does not match the audited source candidate")
    reported_trees = [
        report[key]
        for key in ("tree_sha", "tested_tree")
        if report.get(key) is not None
    ]
    if any(tree != g4_record.get("tree") for tree in reported_trees):
        raise ValueError("G4 report tree does not match the ledger-bound candidate")
    checks = report.get("checks", [])
    if report.get("verdict") != "PASS" or len(checks) != 15 or any(c.get("status") != "PASS" for c in checks):
        raise ValueError("G4 report is not a complete PASS")
    for variant, expected in (("Debug", 1052), ("Pilot", 762), ("Local", 537)):
        if junit_totals[variant]["test_cases"] != expected:
            raise ValueError(f"Unexpected {variant} XML count")
        if any(junit_totals[variant][key] for key in ("fail", "error", "skip")):
            raise ValueError(f"Non-pass test evidence in {variant} XML")
    if (
        post_merge.get("status") != "PASS"
        or post_merge.get("all_required_pass") is not True
        or post_merge.get("required_check_count") != 15
        or post_merge.get("run_id") != 48997912742
        or post_merge.get("merge_commit") != "6fe44e1bc4a5832dbf26e6ce39fed8bfcca194c3"
        or post_merge.get("tree") != "9ba1ecc54ed3d497420063e35692e2cd38484a6b"
        or post_merge.get("source_g4_g5_credit") is not False
        or sha256(args.post_merge_ci_report) != post_merge_record.get("evidence_audit_sha256")
        or post_merge.get("report_sha256") != post_merge_record.get("report_sha256")
        or post_merge.get("artifact_manifest_sha256") != post_merge_record.get("artifact_manifest_sha256")
    ):
        raise ValueError("Post-merge CI evidence does not match the recorded merge subject")

    rows = []
    direct_ids = set()
    composite_only = set()
    unrecorded_rows = 0
    result_rows = Counter()
    traceability_statuses = Counter()
    traceability_results = Counter()
    traceability_missing_cases = 0
    for feature in index["features"]:
        feature_id = feature["id"]
        requirement_doc = root / "specs/product" / feature["path"] / "requirements.md"
        validation_doc = root / "specs/product" / feature["path"] / "validation.md"
        traceability_doc = root / "specs/product" / feature["path"] / "traceability.json"
        requirement_ids = re.findall(
            rf"^### ({re.escape(feature_id)}-REQ-[0-9]{{2}})",
            requirement_doc.read_text(encoding="utf-8"),
            re.M,
        )
        if len(requirement_ids) != feature["requirement_count"]:
            raise ValueError(f"Requirement count mismatch for {feature_id}")
        validation_ids = set(re.findall(
            rf"^### ({re.escape(feature_id)}-VAL-[0-9]{{2}})",
            validation_doc.read_text(encoding="utf-8"),
            re.M,
        ))
        trace = load_json(traceability_doc)
        traceability_statuses[str(trace.get("status"))] += 1
        trace_by_id = {item["id"]: item for item in trace.get("requirements", [])}
        for item in trace_by_id.values():
            traceability_results[str(item.get("result"))] += 1
            if item.get("test_case") is None:
                traceability_missing_cases += 1
        ledger_feature = features[feature_id]
        tests_by_id = defaultdict(list)
        composite_by_id = defaultdict(list)
        for progress_row_index, test in enumerate(ledger_feature.get("tests", [])):
            raw = str(test.get("requirement", ""))
            refs, composites = requirement_references(raw, feature_id)
            exact = raw.strip() in requirement_ids
            if not test.get("result"):
                unrecorded_rows += 1
                result_rows["MISSING"] += 1
            else:
                result_rows[str(test["result"])] += 1
            target = safe_test_record(test, junit)
            target["progress_row_index"] = progress_row_index
            if exact:
                tests_by_id[raw].append(target)
            elif refs or composites:
                for rid in refs.union(composites):
                    composite_by_id[rid].append(target)
        for req in requirement_ids:
            direct = tests_by_id[req]
            composite = composite_by_id[req]
            direct_ids.add(req) if direct else None
            composite_only.add(req) if composite and not direct else None
            trace_item = trace_by_id.get(req, {})
            if feature_id == "WB-035":
                criteria = g4_record.get("criteria", {}).get(req)
                if not criteria:
                    criteria = g4_record.get("WB035_criteria_correspondence", {}).get(req)
                disposition = "WB035_CRITERION_RECORDED"
            elif feature_id == "WB-034":
                criteria = "Research-only documentary evidence. No product implementation or compatibility claim."
                disposition = "RESEARCH_ONLY"
            elif feature_id == "WB-032" and req == "WB-032-REQ-03":
                criteria = "PLAN_REVIEWED_PHYSICAL_NOT_RUN"
                disposition = "PHYSICAL_VALIDATION_NOT_RUN"
            elif not direct and composite:
                criteria = "Composite progress.json requirement label lacks a standalone row for this requirement."
                disposition = "COMPOSITE_MAPPING_NEEDS_PER_REQUIREMENT_RECORD"
            elif not direct:
                criteria = None
                disposition = "NO_PER_REQUIREMENT_TEST_ROW"
            else:
                states = {item.get("result") for item in direct}
                xml_states = {item["g4_xml_coverage"]["status"] for item in direct}
                has_pass = "PASS" in states or bool(xml_states & {"EXACT_METHOD_PASS", "CLASS_SUITE_PASS"})
                has_missing = None in states
                if ledger_feature.get("implementation") == "BLOCKED":
                    disposition = "BLOCKED_FEATURE_SCOPED_EVIDENCE_ONLY" if has_pass else "BLOCKED"
                elif has_pass and has_missing:
                    disposition = "PASS_EVIDENCE_WITH_UNRECORDED_SIBLING_ROW"
                elif has_pass:
                    disposition = "SCOPED_OFFLINE_PASS"
                elif has_missing:
                    disposition = "EVIDENCE_ROW_HAS_NO_RESULT"
                else:
                    disposition = "NOT_RUN_OR_NOT_PASS"
                criteria = None
            current_status_note = None
            if feature_id == "WB-035" and req == "WB-035-REQ-04":
                current_status_note = (
                    "The G4-002 criterion above is historical. PR #45 has since merged; "
                    "hardware, live activation, and release remain unapproved."
                )
            validation_id = req.replace("-REQ-", "-VAL-")
            if validation_id not in validation_ids:
                raise ValueError(f"Missing validation ID {validation_id}")
            rows.append({
                "feature_id": feature_id,
                "requirement_id": req,
                "validation_id": validation_id,
                "requirement_file": f"specs/product/{feature['path']}/requirements.md#{req}",
                "ledger_mapping": "EXACT_ID" if direct else ("COMPOSITE_ONLY" if composite else "NO_ROW"),
                "progress_records": direct,
                "composite_progress_records": composite,
                "traceability_snapshot": {
                    "feature_status": trace.get("status"),
                    "result": trace_item.get("result"),
                    "test_case_present": trace_item.get("test_case") is not None,
                },
                "feature_ledger_snapshot": {
                    "implementation": ledger_feature.get("implementation"),
                    "assurance": ledger_feature.get("assurance"),
                    "activation": ledger_feature.get("activation"),
                    "blockers": ledger_feature.get("blockers", []),
                    "candidate_sha": ledger_feature.get("candidate_sha"),
                },
                "evidence_disposition": disposition,
                "criterion_note": criteria,
                "current_status_note": current_status_note,
                "full_requirement_acceptance": "NOT_CLAIMED",
            })

    if len(rows) != 123 or len({row["requirement_id"] for row in rows}) != 123:
        raise ValueError("The matrix must contain the 123 unique indexed requirements")
    if len(index["features"]) != 35 or len(progress["features"]) != 35:
        raise ValueError("Expected 35 feature records in both ledgers")
    unique_test_records = {}
    for row in rows:
        for test_record in row["progress_records"] + row["composite_progress_records"]:
            key = (row["feature_id"], test_record["progress_row_index"])
            unique_test_records[key] = test_record
    unique_junit_coverage_counts = Counter(
        test_record["g4_xml_coverage"]["status"]
        for test_record in unique_test_records.values()
    )
    wb035_validation = wb035["validation"]
    correspondence = g4_record.get("criteria", {})
    stage2_record = wb035_validation["stage2-pr44-postmerge-e05e0d8"]
    output = {
        "schema_version": 1,
        "document_kind": "POST_MERGE_REQUIREMENT_EVIDENCE_AUDIT",
        "merge_subject": {
            "commit": post_merge["merge_commit"],
            "tree": post_merge["tree"],
            "post_merge_ci_run": post_merge["run_id"],
            "post_merge_ci_status": post_merge["status"],
            "required_checks": post_merge["required_check_count"],
            "all_required_pass": post_merge["all_required_pass"],
            "report_sha256": post_merge["report_sha256"],
            "artifact_manifest_sha256": post_merge["artifact_manifest_sha256"],
            "source_g4_g5_credit": False,
        },
        "qualification_subject": {
            "g4_commit": g4_record["candidate"],
            "g4_tree": g4_record["tree"],
            "g4_status": g4_record["result"],
            "g4_report_sha256": sha256(args.g4_report),
            "g4_required_check_count": len(checks),
            "g4_junit": junit_totals,
            "g4_manifest_sha256": g4_record["manifest"]["sha256"],
            "g4_manifest_entries": len(g4_manifest["artifacts"]),
            "g4_junit_manifest_matches": len(junit_files),
            "required_policy_sha256": required_policy_sha256,
            "g5_status": g5_record["disposition"],
            "g5_receipt_sha256": g5_record["sha256"],
            "scope_limit": "G4 and G5 bind only the source commit and reviewed range above. Post-merge CI on the merge subject is recorded separately.",
        },
        "audit_method": {
            "definition_of_done": "Every indexed requirement has one row, its validation ID, current progress mapping quality, mapped test evidence outcomes, traceability snapshot state, and an explicit non-acceptance limitation where needed.",
            "g4_xml_method": "Compare progress ledger case/class names with retained G4 JUnit XML. Exact method and class-level matches are distinguished. No build or test command is run by this script.",
            "mapping_rule": "Only a standalone canonical WB-REQ ID is an exact ledger mapping. Combined abbreviated labels are retained as composite references and do not count as complete per-requirement mapping.",
            "acceptance_rule": "A test PASS records only the named scoped offline oracle. No aggregate G4/G5, fixture, simulator, or research result is treated as full robot/product requirement acceptance.",
            "historical_scope_rule": "WB-035 criterion notes preserve the recorded G4-002 dispositions. Current post-merge status is stated separately where needed.",
            "privacy_rule": "The output omits local filesystem paths to private session evidence and raw session identifiers.",
        },
        "audit_summary": {
            "indexed_features": 35,
            "indexed_requirements": len(rows),
            "requirements_with_exact_progress_id_mapping": len(direct_ids),
            "requirements_with_composite_only_progress_mapping": len(composite_only),
            "requirements_without_progress_test_rows": sum(1 for row in rows if row["ledger_mapping"] == "NO_ROW"),
            "progress_test_rows": sum(result_rows.values()),
            "progress_test_row_results": dict(sorted(result_rows.items())),
            "progress_test_rows_in_g4_xml": dict(sorted(unique_junit_coverage_counts.items())),
            "traceability_feature_status_counts": dict(sorted(traceability_statuses.items())),
            "traceability_requirement_result_counts": dict(sorted(traceability_results.items())),
            "traceability_requirement_rows_without_test_case": traceability_missing_cases,
            "progress_rows_with_missing_result": unrecorded_rows,
            "fully_accepted_requirements_claimed": 0,
            "wb035_criteria": correspondence,
            "wb035_terminal_assurance": stage2_record["WB035_terminal_assurance"],
        },
        "input_fingerprints": {
            "feature_index_sha256": sha256(index_path),
            "progress_sha256": sha256(progress_path),
            "candidate_g4_report_sha256": sha256(args.g4_report),
            "candidate_g4_manifest_sha256": sha256(args.g4_manifest),
            "post_merge_ci_report_sha256": sha256(args.post_merge_ci_report),
            "required_policy_sha256": sha256(policy_path),
            "requirement_files": {
                f"{feature['id']}": sha256(root / "specs/product" / feature["path"] / "requirements.md")
                for feature in index["features"]
            },
            "validation_files": {
                f"{feature['id']}": sha256(root / "specs/product" / feature["path"] / "validation.md")
                for feature in index["features"]
            },
            "traceability_files": {
                f"{feature['id']}": sha256(root / "specs/product" / feature["path"] / "traceability.json")
                for feature in index["features"]
            },
        },
        "requirements": rows,
    }
    encoded = json.dumps(output, ensure_ascii=False, indent=2, sort_keys=True) + "\n"
    if args.check:
        existing = args.output.read_text(encoding="utf-8")
        if existing != encoded:
            raise ValueError("Generated matrix differs from the saved report")
        print("PASS: 123 requirement rows, recorded source hashes and G4 XML readback match")
    else:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(encoded, encoding="utf-8")
        print(f"Wrote {args.output} with {len(rows)} requirement rows")
        print(json.dumps(output["audit_summary"], ensure_ascii=False, sort_keys=True))
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except (KeyError, OSError, ValueError, json.JSONDecodeError, ET.ParseError) as error:
        print(f"ERROR: {error}", file=sys.stderr)
        raise SystemExit(2)

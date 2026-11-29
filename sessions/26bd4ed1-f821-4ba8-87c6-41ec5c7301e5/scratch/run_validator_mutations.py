#!/usr/bin/env python3
"""
Isolated single-fault mutation verification runner for verification/checks/apk_validator.py.
Copies verification/ into a fresh TemporaryDirectory per mutant (plus passing control),
applies an exact single-fault patch to the temporary copy only, sets PYTHONPATH strictly
to the temporary copy so the worktree is never imported or modified, executes
`python3 -m unittest verification.selftests.test_apk_validator -v`, and records
diffs, exit codes, failed test names, and raw stderr/stdout.
"""
import difflib
import json
import os
import shutil
import subprocess
import tempfile
from pathlib import Path

WORKTREE = Path("/home/quan/workspace/project/weback-android/.worktrees/loc-001-l04a")
VERIF_SRC = WORKTREE / "verification"
OUT_JSON = Path("/home/quan/.gemini/antigravity-cli/brain/26bd4ed1-f821-4ba8-87c6-41ec5c7301e5/L04A_VALIDATOR_NEGATIVE_ORACLE_EVIDENCE.json")


def mutate_replace_exact(text: str, old: str, new: str) -> str:
    count = text.count(old)
    if count != 1:
        raise RuntimeError(f"Expected 1 occurrence of target block, found {count}: {old!r}")
    return text.replace(old, new, 1)


MUTANTS = [
    {
        "id": "CONTROL_UNMUTATED",
        "description": "Unmutated isolated copy of verification/selftests/test_apk_validator.py + apk_validator.py",
        "expect_killed": False,
        "patch": lambda s: s,
    },
    {
        "id": "M1_SEMICOLON_NO_DOLLAR",
        "description": "Drop '$'-prefixed nested/companion/coroutine matching in matches_forbidden_dex_descriptor",
        "expect_killed": True,
        "patch": lambda s: mutate_replace_exact(
            s,
            'return cls_desc == f"{rule};" or cls_desc.startswith(f"{rule}$")',
            'return cls_desc == f"{rule};"',
        ),
    },
    {
        "id": "M2_ONLY_CLASSES1_DEX",
        "description": "Scan only primary classes.dex instead of all classes*.dex files",
        "expect_killed": True,
        "patch": lambda s: mutate_replace_exact(
            s,
            'dex_names = sorted([n for n in zf.namelist() if n.endswith(".dex")])',
            'dex_names = ["classes.dex"] if "classes.dex" in zf.namelist() else []',
        ),
    },
    {
        "id": "M3_DROP_APP_LOCAL_FROM_FILENAME_GUARD",
        "description": "Original Mutant 3: remove 'app-local.apk' from filename guard in validate_apk_path_for_policy",
        "expect_killed": True,
        "patch": lambda s: mutate_replace_exact(
            s,
            'if name_lower in ("app-debug.apk", "app-pilot.apk", "app-local.apk") and name_lower != expected_path.name:',
            'if name_lower in ("app-debug.apk", "app-pilot.apk") and name_lower != expected_path.name:',
        ),
    },
    {
        "id": "M3B_DROP_APP_PILOT_FROM_FILENAME_GUARD",
        "description": "Remove 'app-pilot.apk' from filename guard in validate_apk_path_for_policy",
        "expect_killed": True,
        "patch": lambda s: mutate_replace_exact(
            s,
            'if name_lower in ("app-debug.apk", "app-pilot.apk", "app-local.apk") and name_lower != expected_path.name:',
            'if name_lower in ("app-debug.apk", "app-local.apk") and name_lower != expected_path.name:',
        ),
    },
    {
        "id": "M3C_DROP_APP_DEBUG_FROM_FILENAME_GUARD",
        "description": "Remove 'app-debug.apk' from filename guard in validate_apk_path_for_policy",
        "expect_killed": True,
        "patch": lambda s: mutate_replace_exact(
            s,
            'if name_lower in ("app-debug.apk", "app-pilot.apk", "app-local.apk") and name_lower != expected_path.name:',
            'if name_lower in ("app-pilot.apk", "app-local.apk") and name_lower != expected_path.name:',
        ),
    },
    {
        "id": "M4_DROP_PROTOCOL_AUTH_PREFIX",
        "description": "Remove 'Lcom/weback/robot/protocol/auth/' package prefix rule from CLOUD_PILOT_DEX_RULES",
        "expect_killed": True,
        "patch": lambda s: mutate_replace_exact(
            s,
            '    "Lcom/weback/robot/protocol/auth/",\n',
            "",
        ),
    },
    {
        "id": "M5_DROP_TOKEN_STORE_RULES",
        "description": "Remove TokenStore, KeystoreAeadTokenStore, and InMemoryMockTokenStore rules from CLOUD_PILOT_DEX_RULES",
        "expect_killed": True,
        "patch": lambda s: mutate_replace_exact(
            mutate_replace_exact(
                mutate_replace_exact(
                    s,
                    '    "Lcom/weback/robot/core/InMemoryMockTokenStore",\n',
                    "",
                ),
                '    "Lcom/weback/robot/security/KeystoreAeadTokenStore",\n',
                "",
            ),
            '    "Lcom/weback/robot/security/TokenStore",\n',
            "",
        ),
    },
    {
        "id": "M6_DROP_LOCAL_LIVE_RULES_IN_OFFLINE",
        "description": "Remove LOCAL_LIVE_DEX_RULES from POLICY_FORBIDDEN_DEX_RULES['offline']",
        "expect_killed": True,
        "patch": lambda s: mutate_replace_exact(
            s,
            '    "offline": PROHIBITED_DEX_PACKAGES + LOCAL_LIVE_DEX_RULES,\n',
            '    "offline": PROHIBITED_DEX_PACKAGES,\n',
        ),
    },
    {
        "id": "M7_DROP_LOCAL_LIVE_RULES_IN_PILOT",
        "description": "Remove LOCAL_LIVE_DEX_RULES from POLICY_FORBIDDEN_DEX_RULES['pilot']",
        "expect_killed": True,
        "patch": lambda s: mutate_replace_exact(
            s,
            '    "pilot": PROHIBITED_DEX_PACKAGES + LOCAL_LIVE_DEX_RULES,\n',
            '    "pilot": PROHIBITED_DEX_PACKAGES,\n',
        ),
    },
]


def main() -> None:
    results = []
    all_ok = True

    for m in MUTANTS:
        with tempfile.TemporaryDirectory(prefix=f"mut_{m['id']}_") as tmpdir:
            tmp_root = Path(tmpdir)
            tmp_verif = tmp_root / "verification"
            shutil.copytree(VERIF_SRC, tmp_verif, ignore=shutil.ignore_patterns("__pycache__", "*.pyc"))

            target = tmp_verif / "checks" / "apk_validator.py"
            orig_src = target.read_text(encoding="utf-8")
            mut_src = m["patch"](orig_src)
            target.write_text(mut_src, encoding="utf-8")

            diff_text = "".join(
                difflib.unified_diff(
                    orig_src.splitlines(keepends=True),
                    mut_src.splitlines(keepends=True),
                    fromfile="a/verification/checks/apk_validator.py",
                    tofile="b/verification/checks/apk_validator.py",
                )
            )

            env = {
                "PATH": "/usr/bin:/bin",
                "PYTHONPATH": str(tmp_root),
            }
            proc = subprocess.run(
                ["/usr/bin/python3", "-m", "unittest", "verification.selftests.test_apk_validator", "-v"],
                cwd=str(tmp_root),
                env=env,
                capture_output=True,
                text=True,
                check=False,
            )

            combined = (proc.stdout + "\n" + proc.stderr).strip()
            fail_lines = [line for line in combined.splitlines() if line.startswith("FAIL:") or line.startswith("ERROR:") or line.startswith("FAILED ") or line.startswith("AssertionError:") or line == "OK" or line.startswith("Ran ")]

            killed = proc.returncode != 0
            passed_expectation = (killed == m["expect_killed"])
            if not passed_expectation:
                all_ok = False

            entry = {
                "id": m["id"],
                "description": m["description"],
                "expect_killed": m["expect_killed"],
                "killed": killed,
                "exit_code": proc.returncode,
                "passed_expectation": passed_expectation,
                "patch_diff": diff_text,
                "summary_lines": fail_lines,
                "raw_output": combined,
            }
            results.append(entry)
            print(f"[{m['id']}] exit_code={proc.returncode} killed={killed} expect_killed={m['expect_killed']} match={passed_expectation}")
            for fl in fail_lines:
                print(f"    {fl}")

    OUT_JSON.write_text(
        json.dumps(
            {
                "worktree": str(WORKTREE),
                "target": "verification/checks/apk_validator.py",
                "oracle_suite": "verification.selftests.test_apk_validator",
                "all_expectations_met": all_ok,
                "mutants_run": len([r for r in results if r["expect_killed"]]),
                "mutants_killed": len([r for r in results if r["expect_killed"] and r["killed"]]),
                "results": results,
            },
            indent=2,
        ) + "\n",
        encoding="utf-8",
    )
    print(f"Wrote evidence to {OUT_JSON}; all_expectations_met={all_ok}")
    if not all_ok:
        raise SystemExit(1)


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""
Bounded Phase A2 benchmark runner.
Measures wall-clock, CPU/max-RSS (via /usr/bin/time -v), system memory/swap,
Gradle task outcomes (EXECUTED/UP-TO-DATE/FROM-CACHE/SKIPPED/FAILED),
and optional JUnit XML per-class/per-method timings.
"""
import argparse
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET


def read_meminfo() -> dict:
    info = {}
    with open("/proc/meminfo", "r", encoding="utf-8") as f:
        for line in f:
            k, v = line.split(":", 1)
            parts = v.strip().split()
            if parts:
                info[k] = int(parts[0])  # KiB
    mem_total = info.get("MemTotal", 0) // 1024
    mem_avail = info.get("MemAvailable", 0) // 1024
    swap_total = info.get("SwapTotal", 0) // 1024
    swap_free = info.get("SwapFree", 0) // 1024
    return {
        "mem_total_mib": mem_total,
        "mem_avail_mib": mem_avail,
        "mem_used_mib": mem_total - mem_avail,
        "swap_total_mib": swap_total,
        "swap_used_mib": swap_total - swap_free,
    }


def read_loadavg() -> str:
    return Path("/proc/loadavg").read_text(encoding="utf-8").strip()


def parse_gradle_tasks(output: str) -> dict:
    counts = {"EXECUTED": 0, "UP-TO-DATE": 0, "FROM-CACHE": 0, "SKIPPED": 0, "NO-SOURCE": 0, "FAILED": 0}
    tasks = {}
    for line in output.splitlines():
        m = re.match(r"^> Task (:\S+)(?:\s+(UP-TO-DATE|FROM-CACHE|SKIPPED|NO-SOURCE|FAILED))?\s*$", line.strip())
        if m:
            task_name = m.group(1)
            status = m.group(2) or "EXECUTED"
            counts[status] = counts.get(status, 0) + 1
            tasks[task_name] = status
    return {"counts": counts, "total_tasks": sum(counts.values()), "tasks": tasks}


def parse_time_v(stderr_text: str) -> dict:
    res = {}
    patterns = {
        "user_sec": r"User time \(seconds\):\s*([0-9.]+)",
        "sys_sec": r"System time \(seconds\):\s*([0-9.]+)",
        "cpu_pct": r"Percent of CPU this job got:\s*([0-9.]+)%",
        "max_rss_kib": r"Maximum resident set size \(kbytes\):\s*([0-9]+)",
        "wall_str": r"Elapsed \(wall clock\) time.*:\s*(\S+)",
    }
    for k, pat in patterns.items():
        m = re.search(pat, stderr_text)
        if m:
            val = m.group(1)
            if k in ("user_sec", "sys_sec", "cpu_pct"):
                res[k] = float(val)
            elif k == "max_rss_kib":
                res["max_rss_mib"] = round(int(val) / 1024.0, 1)
            else:
                res[k] = val
    return res


def parse_junit_dir(results_dir: Path) -> dict:
    if not results_dir.is_dir():
        return {"error": f"missing {results_dir}"}
    xmls = sorted(results_dir.glob("TEST-*.xml"))
    classes = []
    methods = []
    total_tests = 0
    total_fail = 0
    total_err = 0
    total_skip = 0
    sum_time = 0.0
    mtimes = []
    for xf in xmls:
        mtimes.append(xf.stat().st_mtime)
        root = ET.fromstring(xf.read_text(encoding="utf-8"))
        suites = [root] if root.tag == "testsuite" else root.findall("testsuite")
        for s in suites:
            cname = s.attrib.get("name", xf.stem)
            tests = int(s.attrib.get("tests", 0))
            fails = int(s.attrib.get("failures", 0))
            errs = int(s.attrib.get("errors", 0))
            skips = int(s.attrib.get("skipped", 0))
            t = float(s.attrib.get("time", 0.0))
            total_tests += tests
            total_fail += fails
            total_err += errs
            total_skip += skips
            sum_time += t
            classes.append({"class": cname, "tests": tests, "failures": fails, "errors": errs, "skipped": skips, "time_s": round(t, 4)})
            for tc in s.findall("testcase"):
                mname = tc.attrib.get("name", "")
                mt = float(tc.attrib.get("time", 0.0))
                methods.append({"class": cname, "method": mname, "time_s": round(mt, 4)})
    classes.sort(key=lambda x: x["time_s"], reverse=True)
    methods.sort(key=lambda x: x["time_s"], reverse=True)
    return {
        "xml_count": len(xmls),
        "total_tests": total_tests,
        "failures": total_fail,
        "errors": total_err,
        "skipped": total_skip,
        "sum_class_time_s": round(sum_time, 4),
        "min_mtime": min(mtimes) if mtimes else None,
        "max_mtime": max(mtimes) if mtimes else None,
        "top_classes": classes[:25],
        "top_methods": methods[:30],
        "all_classes": classes,
    }


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--cwd", required=True)
    p.add_argument("--gradle-home", default="/tmp/perf001_gradle_home")
    p.add_argument("--m2-home", default=None)
    p.add_argument("--junit-dir", default=None)
    p.add_argument("--out-json", default=None)
    p.add_argument("--log-file", default=None)
    p.add_argument("--parse-gradle", action="store_true")
    p.add_argument("cmd", nargs=argparse.REMAINDER)
    args = p.parse_args()

    cmd = args.cmd
    if cmd and cmd[0] == "--":
        cmd = cmd[1:]
    if not cmd:
        sys.exit("No command specified")

    env = os.environ.copy()
    env["GRADLE_USER_HOME"] = args.gradle_home
    if "ANDROID_HOME" not in env:
        sdk = Path.home() / ".android" / "sdk"
        if sdk.is_dir():
            env["ANDROID_HOME"] = str(sdk)
    if args.m2_home:
        env["HOME"] = args.m2_home  # only if isolating ~/.m2; preserves ANDROID_HOME via env

    mem_before = read_meminfo()
    load_before = read_loadavg()
    t0 = time.time()
    m0 = time.monotonic()

    time_bin = "/usr/bin/time"
    wrapped = [time_bin, "-v"] + cmd if Path(time_bin).exists() else cmd
    proc = subprocess.run(wrapped, cwd=args.cwd, env=env, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
    wall_s = round(time.monotonic() - m0, 3)
    mem_after = read_meminfo()
    load_after = read_loadavg()

    if args.log_file:
        Path(args.log_file).parent.mkdir(parents=True, exist_ok=True)
        Path(args.log_file).write_text(proc.stdout + "\n--- STDERR ---\n" + proc.stderr, encoding="utf-8")

    result = {
        "cmd": cmd,
        "exit_code": proc.returncode,
        "start_epoch": round(t0, 3),
        "wall_s": wall_s,
        "load_before": load_before,
        "load_after": load_after,
        "mem_before": mem_before,
        "mem_after": mem_after,
        "time_v": parse_time_v(proc.stderr),
    }
    if args.parse_gradle:
        result["gradle"] = parse_gradle_tasks(proc.stdout)
    if args.junit_dir:
        result["junit"] = parse_junit_dir(Path(args.cwd) / args.junit_dir)

    if args.out_json:
        Path(args.out_json).parent.mkdir(parents=True, exist_ok=True)
        Path(args.out_json).write_text(json.dumps(result, indent=2), encoding="utf-8")

    # Compact stdout summary
    summary = {k: v for k, v in result.items() if k != "junit"}
    if "gradle" in summary:
        summary["gradle"] = {"counts": summary["gradle"]["counts"], "total_tasks": summary["gradle"]["total_tasks"]}
    if "junit" in result:
        summary["junit_summary"] = {k: v for k, v in result["junit"].items() if k not in ("all_classes", "top_classes", "top_methods")}
    print(json.dumps(summary, indent=2))
    sys.exit(proc.returncode)


if __name__ == "__main__":
    main()

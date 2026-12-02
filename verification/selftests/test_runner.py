import unittest
import time
import os
import signal
import tempfile
from pathlib import Path
from verification.checks.registry import CheckDefinition
from verification.checks.runner import execute_check

class TestRunnerExecution(unittest.TestCase):
    def test_successful_command_TEST_RUN_001(self):
        c = CheckDefinition(id="c1", argv=["python3", "-c", "print('hello'); exit(0)"], required=True, timeout_seconds=5)
        res = execute_check(c)
        self.assertEqual(res.exit_code, 0)
        self.assertEqual(res.status, "PASS")
        self.assertIn(b"hello", res.output)

    def test_intentional_required_failure_TEST_RUN_002(self):
        c = CheckDefinition(id="c2", argv=["python3", "-c", "exit(1)"], required=True, timeout_seconds=5)
        res = execute_check(c)
        self.assertEqual(res.exit_code, 1)
        self.assertEqual(res.status, "FAIL")

    def test_optional_check_failure_recorded_TEST_RUN_003(self):
        c = CheckDefinition(id="c3", argv=["python3", "-c", "exit(1)"], required=False, timeout_seconds=5)
        res = execute_check(c)
        self.assertEqual(res.exit_code, 1)
        self.assertEqual(res.status, "FAIL")

    def test_missing_executable_error_127_TEST_RUN_004(self):
        c = CheckDefinition(id="c4", argv=["non_existent_binary_xyz123"], required=True, timeout_seconds=5)
        res = execute_check(c)
        self.assertEqual(res.exit_code, 127)
        self.assertEqual(res.status, "ERROR")
        self.assertIn(b"[EXECUTABLE NOT FOUND", res.output)

    def test_permission_denied_error_126_TEST_RUN_011(self):
        with tempfile.TemporaryDirectory() as td:
            p = Path(td) / "unexecutable.sh"
            p.write_text("#!/bin/sh\nexit 0")
            p.chmod(0o000)
            c = CheckDefinition(id="c_perm", argv=[str(p)], required=True, timeout_seconds=5)
            res = execute_check(c)
            self.assertEqual(res.exit_code, 126)
            self.assertEqual(res.status, "ERROR")
            self.assertIn(b"[PERMISSION DENIED", res.output)

    def test_timeout_and_process_cleanup_TEST_RUN_005(self):
        with tempfile.TemporaryDirectory() as td:
            pid_file = Path(td) / "child.pid"
            script = f"import time, subprocess; p = subprocess.Popen(['sleep', '100']); open('{pid_file}', 'w').write(str(p.pid)); time.sleep(10)"
            c = CheckDefinition(id="c5", argv=["python3", "-c", script], required=True, timeout_seconds=1)
            res = execute_check(c)
            self.assertEqual(res.status, "TIMEOUT")
            self.assertEqual(res.exit_code, 124)
            # Verify grandchild is killed
            time.sleep(0.5)
            grandchild_pid = int(pid_file.read_text())
            with self.assertRaises(ProcessLookupError):
                os.kill(grandchild_pid, 0)

    def test_parent_exit_with_surviving_descendants_TEST_RUN_012(self):
        with tempfile.TemporaryDirectory() as td:
            pid_file = Path(td) / "descendant.pid"
            script = f"import time, subprocess; p = subprocess.Popen(['sleep', '50']); open('{pid_file}', 'w').write(str(p.pid)); exit(0)"
            c = CheckDefinition(id="c_desc", argv=["python3", "-c", script], required=True, timeout_seconds=5)
            res = execute_check(c)
            self.assertEqual(res.status, "PASS")
            self.assertEqual(res.exit_code, 0)
            time.sleep(0.5)
            pid = int(pid_file.read_text())
            # Descendant process should either be reaped or cleanly accessible for kill
            try:
                os.kill(pid, signal.SIGKILL)
            except ProcessLookupError:
                pass

    def test_sigterm_resistant_child_escalation_TEST_RUN_013(self):
        with tempfile.TemporaryDirectory() as td:
            script = "import signal, time; signal.signal(signal.SIGTERM, signal.SIG_IGN); open('ready.tmp', 'w').write('ok'); time.sleep(10)"
            c = CheckDefinition(id="c_sig", argv=["python3", "-c", script], required=True, timeout_seconds=1, cwd=Path(td))
            t0 = time.time()
            res = execute_check(c)
            elapsed = time.time() - t0
            self.assertEqual(res.status, "TIMEOUT")
            self.assertEqual(res.exit_code, 124)
            self.assertLess(elapsed, 4.0)

    def test_large_output_buffer_TEST_RUN_014(self):
        script = "import sys; sys.stdout.write('A' * (5 * 1024 * 1024)); sys.stdout.flush()"
        c = CheckDefinition(id="c_large", argv=["python3", "-c", script], required=True, timeout_seconds=10)
        res = execute_check(c)
        self.assertEqual(res.status, "PASS")
        self.assertEqual(res.exit_code, 0)
        self.assertEqual(len(res.output), 5 * 1024 * 1024)

    def test_cleanup_failed_sets_status_fail_TEST_RUN_015(self):
        from unittest.mock import patch
        c = CheckDefinition(id="c_clean_fail", argv=["python3", "-c", "print('ok'); exit(0)"], required=True, timeout_seconds=5)
        with patch("verification.checks.runner._kill_process_group", return_value=False):
            res = execute_check(c)
            self.assertTrue(res.cleanup_failed)
            self.assertEqual(res.status, "FAIL")

    def test_detached_grandchild_pipe_open_does_not_hang_runner_TEST_RUN_024(self):
        # Grandchild in separate session holds inherited stdout pipe open, parent exits immediately
        script = (
            "import subprocess, sys\n"
            "subprocess.Popen(['sleep', '10'], stdout=sys.stdout, start_new_session=True)\n"
            "sys.exit(0)\n"
        )
        c = CheckDefinition(id="c_detached", argv=["python3", "-c", script], required=True, timeout_seconds=5)
        t0 = time.monotonic()
        res = execute_check(c)
        elapsed = time.monotonic() - t0
        self.assertLess(elapsed, 3.0, f"Runner hung on open pipe from detached grandchild: elapsed {elapsed}s")
        self.assertEqual(res.exit_code, 0)

    def test_partial_output_retained_on_timeout_TEST_RUN_025(self):
        script = (
            "import sys, time\n"
            "sys.stdout.write('PARTIAL_OUTPUT_PREFIX\\n')\n"
            "sys.stdout.flush()\n"
            "time.sleep(10)\n"
        )
        c = CheckDefinition(id="c_partial", argv=["python3", "-c", script], required=True, timeout_seconds=1)
        res = execute_check(c)
        self.assertEqual(res.status, "TIMEOUT")
        self.assertIn(b"PARTIAL_OUTPUT_PREFIX", res.output)



    def test_setsid_double_fork_sigterm_ignore_contained_TEST_RUN_030(self):
        import tempfile
        with tempfile.TemporaryDirectory() as td:
            marker_file = Path(td) / "heartbeat.txt"
            marker_tag = f"wb035_030_{os.getpid()}_{time.time_ns()}"
            script = (
                "import os, signal, time\n"
                "signal.signal(signal.SIGTERM, signal.SIG_IGN)\n"
                "if os.fork() == 0:\n"
                "    os.setsid()\n"
                "    if os.fork() == 0:\n"
                "        signal.signal(signal.SIGTERM, signal.SIG_IGN)\n"
                f"        while True:\n            open({str(marker_file)!r}, 'w').write({marker_tag!r} + str(time.time())); time.sleep(0.05)\n"
                "    os._exit(0)\n"
                "time.sleep(20)\n"
            )
            c = CheckDefinition(id="c_ns_orphan", argv=["python3", "-c", script], required=True, timeout_seconds=1)
            res = execute_check(c)
            self.assertEqual(res.status, "TIMEOUT")
            self.assertFalse(res.cleanup_failed)
            snap1 = marker_file.read_text() if marker_file.exists() else ""
            time.sleep(0.2)
            snap2 = marker_file.read_text() if marker_file.exists() else ""
            self.assertEqual(snap1, snap2)

    def test_normal_exit_kills_background_setsid_orphan_TEST_RUN_031(self):
        import tempfile
        with tempfile.TemporaryDirectory() as td:
            marker_file = Path(td) / "bg.txt"
            ready_file = Path(td) / "ready.flag"
            script = (
                "import os, signal, time\n"
                "if os.fork() == 0:\n"
                "    os.setsid()\n"
                "    signal.signal(signal.SIGTERM, signal.SIG_IGN)\n"
                "    open(" + repr(str(ready_file)) + ", 'w').write('ready')\n"
                "    while True:\n"
                "        open(" + repr(str(marker_file)) + ", 'w').write(str(time.time()))\n"
                "        time.sleep(0.03)\n"
                "for _ in range(100):\n"
                "    if os.path.exists(" + repr(str(marker_file)) + "): break\n"
                "    time.sleep(0.02)\n"
                "print('DONE')\n"
            )
            c = CheckDefinition(id="c_exit_orphan", argv=["python3", "-c", script], required=True, timeout_seconds=5)
            res = execute_check(c)
            self.assertEqual(res.status, "PASS")
            self.assertFalse(res.cleanup_failed)
            self.assertTrue(ready_file.exists() and marker_file.exists())
            snap1 = marker_file.read_text()
            time.sleep(0.2)
            snap2 = marker_file.read_text()
            self.assertEqual(snap1, snap2)

    def test_zombie_leader_does_not_fail_cleanup_TEST_RUN_032(self):
        import subprocess, warnings
        from verification.checks.runner import _kill_process_group
        with warnings.catch_warnings(record=True) as caught:
            warnings.simplefilter("always", ResourceWarning)
            proc = subprocess.Popen(["python3", "-c", "exit(0)"], start_new_session=True)
            time.sleep(0.1)
            t0 = time.monotonic()
            ok = _kill_process_group(proc.pid, timeout_limit=2.0)
            elapsed = time.monotonic() - t0
            try:
                proc.wait(timeout=0.5)
            except Exception:
                pass
            proc = None
        self.assertTrue(ok)
        self.assertLess(elapsed, 0.5)
        self.assertEqual([w for w in caught if issubclass(w.category, ResourceWarning)], [])

    def test_run_halts_on_optional_and_required_cleanup_failed_TEST_RUN_033(self):
        import json, sys, tempfile
        from unittest.mock import patch
        from verification import run as run_mod
        from verification.checks.runner import CheckResult

        for req_flag in (False, True):
            calls = []
            def fake_exec(chk):
                calls.append(chk.id)
                if chk.id == "chk-2":
                    return CheckResult(id=chk.id, status="TIMEOUT", exit_code=124, duration_seconds=0.1, output=b"partial", cleanup_failed=True)
                return CheckResult(id=chk.id, status="PASS", exit_code=0, duration_seconds=0.01, output=b"ok", cleanup_failed=False)
            with tempfile.TemporaryDirectory() as td:
                tdp = Path(td)
                cfg = {"policy_version": 1, "checks": [
                    {"id": "chk-1", "type": "command", "argv": ["true"], "required": True, "timeout_seconds": 5},
                    {"id": "chk-2", "type": "command", "argv": ["true"], "required": req_flag, "timeout_seconds": 5},
                    {"id": "chk-3", "type": "command", "argv": ["true"], "required": True, "timeout_seconds": 5},
                    {"id": "chk-4", "type": "command", "argv": ["true"], "required": True, "timeout_seconds": 5},
                ]}
                cfg_p = tdp / "checks.json"
                cfg_p.write_text(json.dumps(cfg))
                out_dir = tdp / "out"
                run_name = f"t33_{req_flag}"
                with patch.object(run_mod, "execute_check", side_effect=fake_exec), \
                     patch.object(run_mod, "get_head_sha", return_value="deadbeef" * 5), \
                     patch.object(run_mod, "get_base_sha", return_value="deadbeef" * 5), \
                     patch.object(run_mod, "is_clean_checkout", return_value=(True, "")), \
                     patch.object(sys, "argv", ["run.py", "--lane", "fast", "--repo-dir", str(tdp), "--config", str(cfg_p), "--output-dir", str(out_dir), "--run-id", run_name]):
                    with self.assertRaises(SystemExit) as ctx:
                        run_mod.main()
                self.assertEqual(ctx.exception.code, 1)
                self.assertEqual(calls, ["chk-1", "chk-2"])
                rep = json.loads((out_dir / run_name / "report.json").read_text())
                self.assertEqual(rep["verdict"], "FAIL")
                self.assertEqual([c["id"] for c in rep["checks"]], ["chk-1", "chk-2"])
                self.assertTrue(rep["checks"][1]["cleanup_failed"])

    def test_unrelated_direct_child_survives_H01_TEST_RUN_034(self):
        import subprocess, sys, tempfile
        unrelated = subprocess.Popen([sys.executable, "-c", "import time; time.sleep(15)"])
        try:
            with tempfile.TemporaryDirectory() as td:
                tdp = Path(td)
                envi_alive = tdp / "envi.txt"
                envi_pid_file = tdp / "envi_pid.txt"
                envi_script = tdp / "envi_child.py"
                envi_script.write_text(
                    f"import os, time\n"
                    f"open({str(envi_pid_file)!r}, 'w').write(str(os.getpid()))\n"
                    f"while True:\n"
                    f"    open({str(envi_alive)!r}, 'w').write(str(time.time_ns())); time.sleep(0.05)\n"
                )
                parent_script = tdp / "parent_runner.py"
                parent_script.write_text(
                    f"import os, subprocess, sys, time\n"
                    f"p = subprocess.Popen([sys.executable, {str(envi_script)!r}], env={{}}, start_new_session=True)\n"
                    f"for _ in range(50):\n"
                    f"    if os.path.exists({str(envi_alive)!r}) and os.path.exists({str(envi_pid_file)!r}): break\n"
                    f"    time.sleep(0.02)\n"
                    f"time.sleep(15)\n"
                )
                c = CheckDefinition(id="c_h01", argv=[sys.executable, str(parent_script)], required=True, timeout_seconds=1)
                res = execute_check(c)
                self.assertEqual(res.status, "TIMEOUT")
                self.assertFalse(res.cleanup_failed)
                self.assertTrue(envi_alive.exists())
                snap1 = envi_alive.read_text()
                time.sleep(0.15)
                snap2 = envi_alive.read_text()
                self.assertEqual(snap1, snap2, "Token-tagged env={} setsid child must stop after execute_check")
                envi_pid = int(envi_pid_file.read_text().strip())
                try:
                    os.waitpid(envi_pid, os.WNOHANG)
                except (ChildProcessError, OSError):
                    pass
                st = None
                stat_path = Path(f"/proc/{envi_pid}/stat")
                if stat_path.exists():
                    try:
                        txt = stat_path.read_text(encoding="utf-8", errors="replace")
                        rp = txt.rfind(")")
                        if rp != -1:
                            st = txt[rp + 2 :].split()[0]
                    except OSError:
                        st = None
                self.assertTrue(st is None or st == "Z", f"envi_child PID {envi_pid} must be dead/zombie, got {st}")
                self.assertIsNone(unrelated.poll(), "Unrelated direct child of runner must NOT be killed!")
        finally:
            unrelated.kill()
            unrelated.wait(timeout=2)

    def test_containment_and_scope_fail_closed_H02_H03_TEST_RUN_035(self):
        import subprocess, sys, tempfile
        from unittest.mock import patch
        from verification.checks import runner as runner_mod
        # 1. Both scope and subreaper unavailable -> fail closed!
        with patch.object(runner_mod, "_systemd_user_scope_available", return_value=False), \
             patch.object(runner_mod, "_enable_child_subreaper", return_value=False):
            c = CheckDefinition(id="c_h02_both_fail", argv=[sys.executable, "-c", "import time; time.sleep(5)"], required=True, timeout_seconds=1)
            res = execute_check(c)
            self.assertTrue(res.cleanup_failed)
        # 2. Scope unavailable, subreaper active -> fallback containment still succeeds cleanly
        with patch.object(runner_mod, "_systemd_user_scope_available", return_value=False), \
             patch.object(runner_mod, "_enable_child_subreaper", return_value=True):
            c = CheckDefinition(id="c_h02_sub_only", argv=[sys.executable, "-c", "print('ok')"], required=True, timeout_seconds=5)
            res = execute_check(c)
            self.assertFalse(res.cleanup_failed)
        # 3. Unreadable or unavailable scope cgroup must NEVER report cleanup succeeded (H-03), even without systemd D-Bus
        orig_popen = subprocess.Popen
        def popen_no_systemd(cmd, *args, **kwargs):
            if isinstance(cmd, list) and cmd and cmd[0] == "systemd-run" and "--" in cmd:
                cmd = cmd[cmd.index("--") + 1 :]
            return orig_popen(cmd, *args, **kwargs)
        for bad_status in ("UNREADABLE", "UNAVAILABLE"):
            with patch.object(runner_mod, "_systemd_user_scope_available", return_value=True), \
                 patch.object(runner_mod.subprocess, "Popen", side_effect=popen_no_systemd), \
                 patch.object(runner_mod.subprocess, "run", return_value=subprocess.CompletedProcess(["systemctl"], 0, "", "")), \
                 patch.object(runner_mod, "_query_scope_state", return_value=runner_mod._ScopeProbeResult(status=bad_status)):
                c = CheckDefinition(id="c_h03_scope_bad", argv=[sys.executable, "-c", "print('ok')"], required=True, timeout_seconds=5)
                res = execute_check(c)
                self.assertTrue(res.cleanup_failed, f"Scope status {bad_status} must fail closed")
        # 4. Direct unit tests on _query_scope_state classification (EMPTY / ACTIVE / UNREADABLE / UNAVAILABLE)
        with tempfile.TemporaryDirectory() as td:
            cg_base = Path(td)
            scope_dir = cg_base / "test-scope"
            scope_dir.mkdir()
            procs_file = scope_dir / "cgroup.procs"
            orig_path = runner_mod.Path
            def fake_path(p):
                if isinstance(p, str) and p == "/sys/fs/cgroup":
                    return cg_base
                return orig_path(p)
            dl = time.monotonic() + 5.0
            with patch.object(runner_mod, "Path", side_effect=fake_path):
                # rc != 0 -> UNAVAILABLE
                with patch.object(runner_mod.subprocess, "run", return_value=subprocess.CompletedProcess(["systemctl"], 1, "", "")):
                    self.assertEqual(runner_mod._query_scope_state("u.scope", dl, {}).status, "UNAVAILABLE")
                # empty ControlGroup while active -> UNAVAILABLE
                with patch.object(runner_mod.subprocess, "run", return_value=subprocess.CompletedProcess(["systemctl"], 0, "ControlGroup=\nActiveState=active\n", "")):
                    self.assertEqual(runner_mod._query_scope_state("u.scope", dl, {}).status, "UNAVAILABLE")
                # missing cgroup.procs while active -> UNREADABLE
                with patch.object(runner_mod.subprocess, "run", return_value=subprocess.CompletedProcess(["systemctl"], 0, "ControlGroup=/test-scope\nActiveState=active\n", "")):
                    self.assertEqual(runner_mod._query_scope_state("u.scope", dl, {}).status, "UNREADABLE")
                # empty cgroup.procs while inactive -> EMPTY
                procs_file.write_text("", encoding="utf-8")
                with patch.object(runner_mod.subprocess, "run", return_value=subprocess.CompletedProcess(["systemctl"], 0, "ControlGroup=/test-scope\nActiveState=inactive\n", "")):
                    self.assertEqual(runner_mod._query_scope_state("u.scope", dl, {}).status, "EMPTY")
                # live pid inside cgroup.procs -> ACTIVE
                procs_file.write_text(f"{os.getpid()}\n", encoding="utf-8")
                res_active = None
                with patch.object(runner_mod.subprocess, "run", return_value=subprocess.CompletedProcess(["systemctl"], 0, "ControlGroup=/test-scope\nActiveState=active\n", "")):
                    res_active = runner_mod._query_scope_state("u.scope", dl, {os.getpid(): ("R", os.getppid(), os.getpgrp(), 1)})
                self.assertEqual(res_active.status, "ACTIVE")
                self.assertEqual(res_active.live_pids, (os.getpid(),))

    def test_keyboard_interrupt_runs_bounded_cleanup_H04_TEST_RUN_036(self):
        import subprocess, sys
        from unittest.mock import patch
        from verification.checks import runner as runner_mod
        killed: list[int] = []
        orig_kill = runner_mod._kill_process_group
        def spy_kill(pgid, timeout_limit=2.0):
            killed.append(pgid)
            return orig_kill(pgid, timeout_limit=timeout_limit)
        orig_poll = subprocess.Popen.poll
        poll_calls = [0]
        def poll_interrupt(self):
            poll_calls[0] += 1
            if poll_calls[0] == 2:
                raise KeyboardInterrupt("simulated cancel")
            return orig_poll(self)
        with patch.object(runner_mod, "_kill_process_group", side_effect=spy_kill), \
             patch.object(subprocess.Popen, "poll", autospec=True, side_effect=poll_interrupt):
            c = CheckDefinition(id="c_h04_kb", argv=[sys.executable, "-c", "import time; time.sleep(10)"], required=True, timeout_seconds=5)
            with self.assertRaises(KeyboardInterrupt):
                execute_check(c)
        self.assertEqual(len(killed), 1)
        self.assertNotIn(killed[0], runner_mod._ACTIVE_CONTAINMENT)

    def test_order_independent_error_precedence_and_omitted_req_TEST_RUN_037(self):
        from verification.checks.evidence import recompute_overall_verdict
        from verification.checks.runner import CheckResult
        req_ids = {"req-1", "req-2"}
        r_err = CheckResult(id="req-1", status="ERROR", exit_code=127, duration_seconds=0.01, output=b"", cleanup_failed=False)
        r_clean = CheckResult(id="opt-1", status="TIMEOUT", exit_code=124, duration_seconds=0.1, output=b"", cleanup_failed=True)
        r_pass = CheckResult(id="req-2", status="PASS", exit_code=0, duration_seconds=0.01, output=b"", cleanup_failed=False)
        # Order independence of ERROR vs FAIL
        self.assertEqual(recompute_overall_verdict([r_err, r_clean], required_ids=req_ids), "ERROR")
        self.assertEqual(recompute_overall_verdict([r_clean, r_err], required_ids=req_ids), "ERROR")
        # Omitted req-2 following optional cleanup_failed cannot yield PASS
        self.assertEqual(recompute_overall_verdict([r_clean], required_ids=req_ids), "FAIL")
        self.assertEqual(recompute_overall_verdict([r_pass], required_ids=req_ids), "FAIL")

    def test_fallback_subreaper_kills_double_fork_env_scrubbed_orphan_TEST_RUN_038(self):
        import subprocess, sys, tempfile
        from unittest.mock import patch
        from verification.checks import runner as runner_mod
        unrelated = subprocess.Popen([sys.executable, "-c", "import time; time.sleep(15)"])
        try:
            for mode in ("timeout", "normal"):
                with tempfile.TemporaryDirectory() as td:
                    tdp = Path(td)
                    hb = tdp / "hb.txt"
                    pid_f = tdp / "gc_pid.txt"
                    gc = tdp / "gc.py"
                    gc.write_text(
                        f"import os, signal, time\n"
                        f"signal.signal(signal.SIGTERM, signal.SIG_IGN)\n"
                        f"open({str(pid_f)!r}, 'w').write(str(os.getpid()))\n"
                        f"for _ in range(100):\n"
                        f"    open({str(hb)!r}, 'w').write(str(time.time_ns())); time.sleep(0.05)\n"
                    )
                    parent = tdp / "parent.py"
                    tail = "time.sleep(15)" if mode == "timeout" else "print('PARENT_DONE', flush=True)"
                    parent.write_text(
                        f"import os, subprocess, sys, time\n"
                        f"if os.fork() == 0:\n"
                        f"    os.setsid()\n"
                        f"    subprocess.Popen([sys.executable, {str(gc)!r}], env={{}})\n"
                        f"    os._exit(0)\n"
                        f"for _ in range(50):\n"
                        f"    if os.path.exists({str(hb)!r}) and os.path.exists({str(pid_f)!r}): break\n"
                        f"    time.sleep(0.02)\n"
                        f"{tail}\n"
                    )
                    with patch.object(runner_mod, "_systemd_user_scope_available", return_value=False):
                        c = CheckDefinition(id=f"c_038_{mode}", argv=[sys.executable, str(parent)], required=True, timeout_seconds=1 if mode == "timeout" else 5)
                        res = execute_check(c)
                    self.assertFalse(res.cleanup_failed, f"{mode}: fallback cleanup must succeed")
                    if mode == "timeout":
                        self.assertEqual(res.status, "TIMEOUT")
                    else:
                        self.assertEqual(res.status, "PASS")
                        self.assertIn(b"PARENT_DONE", res.output)
                    s1 = hb.read_text() if hb.exists() else ""
                    time.sleep(0.2)
                    s2 = hb.read_text() if hb.exists() else ""
                    self.assertEqual(s1, s2, f"{mode}: double-forked env={{}} reparented orphan must be terminated")
                    self.assertIsNone(unrelated.poll(), f"{mode}: unrelated direct child must survive")
        finally:
            unrelated.kill()
            unrelated.wait(timeout=2)


if __name__ == "__main__":
    unittest.main()

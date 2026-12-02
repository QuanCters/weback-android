"""
Subprocess Execution Engine with POSIX Process-Group Timeout Management.
Standard-library only, shell=False, start_new_session=True.
"""
from dataclasses import dataclass
import ctypes
import errno
import os
import select
import shutil
import sys
import uuid
import select
import signal
import subprocess
import threading
import time
from pathlib import Path
from typing import Optional
from verification.checks.registry import CheckDefinition
from verification.checks.test_adapter import (
    extract_test_summary_from_output,
    validate_test_summary_integrity,
    parse_test_summary
)

@dataclass
class CheckResult:
    id: str
    status: str  # "PASS", "FAIL", "ERROR", "TIMEOUT"
    exit_code: int
    duration_seconds: float
    output: bytes
    test_summary: Optional[dict[str, int]] = None
    cleanup_failed: bool = False

PR_SET_CHILD_SUBREAPER = 36
_ACTIVE_CONTAINMENT: dict[int, dict[str, object]] = {}


@dataclass(frozen=True)
class _ScopeProbeResult:
    status: str  # "EMPTY", "ACTIVE", "UNAVAILABLE", "UNREADABLE"
    live_pids: tuple[int, ...] = ()
    zombie_pids: tuple[int, ...] = ()


def _enable_child_subreaper() -> bool:
    try:
        libc = ctypes.CDLL("libc.so.6", use_errno=True)
        return libc.prctl(PR_SET_CHILD_SUBREAPER, 1, 0, 0, 0) == 0
    except OSError:
        return False


def _systemd_user_scope_available() -> bool:
    if not (shutil.which("systemd-run") and shutil.which("systemctl")):
        return False
    try:
        probe = subprocess.run(
            ["systemd-run", "--user", "--scope", "--quiet", "true"],
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
            timeout=2,
        )
        return probe.returncode == 0
    except (OSError, subprocess.TimeoutExpired):
        return False


def _reap_specific_pids(pids: set[int]) -> None:
    for pid in list(pids):
        try:
            os.waitpid(pid, os.WNOHANG)
        except (ChildProcessError, OSError):
            pass


def _read_proc_stat(pid_str: str) -> tuple[str, int, int, int] | None:
    try:
        content = Path(f"/proc/{pid_str}/stat").read_text(encoding="utf-8", errors="replace")
        rparen = content.rfind(")")
        if rparen == -1:
            return None
        rest = content[rparen + 2 :].split()
        if len(rest) < 20:
            return None
        # state, ppid, pgrp, starttime (index 19 after comm)
        return rest[0], int(rest[1]), int(rest[2]), int(rest[19])
    except (OSError, ValueError):
        return None


def _proc_snapshot() -> dict[int, tuple[str, int, int, int]]:
    snap: dict[int, tuple[str, int, int, int]] = {}
    proc_root = Path("/proc")
    if not proc_root.is_dir():
        return snap
    for entry in proc_root.iterdir():
        if not entry.name.isdigit():
            continue
        parsed = _read_proc_stat(entry.name)
        if parsed:
            snap[int(entry.name)] = parsed
    return snap


def _pgid_members(pgid: int, snap: dict[int, tuple[str, int, int, int]] | None = None) -> tuple[list[int], list[int]]:
    live: list[int] = []
    zombies: list[int] = []
    if not Path("/proc").is_dir():
        try:
            os.killpg(pgid, 0)
            return [pgid], []
        except ProcessLookupError:
            return [], []
        except PermissionError:
            return [pgid], []
    proc_map = snap if snap is not None else _proc_snapshot()
    for pid, (state, _ppid, pgrp, _start) in proc_map.items():
        if pgrp == pgid:
            (zombies if state == "Z" else live).append(pid)
    return live, zombies


def _query_scope_state(unit_name: str, deadline: float, snap: dict[int, tuple[str, int, int, int]]) -> _ScopeProbeResult:
    """Authoritatively inspect transient systemd scope control group & state (H-03)."""
    rem = deadline - time.monotonic()
    if rem <= 0.02:
        return _ScopeProbeResult(status="UNAVAILABLE")
    try:
        res = subprocess.run(
            ["systemctl", "--user", "show", unit_name, "--property=ControlGroup,ActiveState,SubState"],
            stdout=subprocess.PIPE,
            stderr=subprocess.DEVNULL,
            text=True,
            timeout=min(0.4, rem),
        )
    except (OSError, subprocess.TimeoutExpired):
        return _ScopeProbeResult(status="UNAVAILABLE")
    if res.returncode != 0:
        return _ScopeProbeResult(status="UNAVAILABLE")

    props: dict[str, str] = {}
    for line in res.stdout.splitlines():
        if "=" in line:
            k, v = line.split("=", 1)
            props[k.strip()] = v.strip()
    cg_rel = props.get("ControlGroup", "")
    active_state = props.get("ActiveState", "")
    if not cg_rel:
        if active_state in ("inactive", "failed"):
            return _ScopeProbeResult(status="EMPTY")
        return _ScopeProbeResult(status="UNAVAILABLE")

    cg_procs = Path("/sys/fs/cgroup") / cg_rel.lstrip("/") / "cgroup.procs"
    if not cg_procs.exists():
        if active_state in ("inactive", "failed"):
            return _ScopeProbeResult(status="EMPTY")
        return _ScopeProbeResult(status="UNREADABLE")
    try:
        raw_lines = cg_procs.read_text(encoding="utf-8", errors="replace").splitlines()
    except OSError:
        return _ScopeProbeResult(status="UNREADABLE")

    live: list[int] = []
    zombies: list[int] = []
    for line in raw_lines:
        tok = line.strip()
        if tok.isdigit():
            pid = int(tok)
            parsed = snap.get(pid) or _read_proc_stat(tok)
            if parsed and parsed[0] == "Z":
                zombies.append(pid)
            elif parsed:
                live.append(pid)
    if live or active_state in ("active", "activating", "deactivating", "reloading"):
        return _ScopeProbeResult(status="ACTIVE", live_pids=tuple(live), zombie_pids=tuple(zombies))
    return _ScopeProbeResult(status="EMPTY", zombie_pids=tuple(zombies))


def _verified_owned_pids(
    pgid: int,
    token: str,
    leader_start: int | None,
    snap: dict[int, tuple[str, int, int, int]],
    shim_pid: int | None = None,
    shim_start: int | None = None,
) -> tuple[list[int], list[int]]:
    """Find only processes proven owned by this check (descendant tree + shim reparent tree + token, H-01)."""
    live: list[int] = []
    zombies: list[int] = []
    self_pid = os.getpid()
    active_other_pgids = {k for k in _ACTIVE_CONTAINMENT if k != pgid}
    active_other_shims = {
        int(v["shim_pid"])
        for k, v in _ACTIVE_CONTAINMENT.items()
        if k != pgid and isinstance(v, dict) and v.get("shim_pid")
    }
    excluded = {self_pid} | active_other_pgids | active_other_shims | ({shim_pid} if shim_pid else set())

    # 1. Build verified descendant tree from leader pgid and per-check subreaper shim (excluding self_pid & shim)
    owned_pids: set[int] = set()
    bfs_seeds: set[int] = set()
    if pgid in snap:
        _st, _pp, _pg, p_start = snap[pgid]
        if leader_start is None or p_start == leader_start:
            owned_pids.add(pgid)
            bfs_seeds.add(pgid)
    # Include current pgrp members whose starttime >= leader_start
    for pid, (_st, _pp, pgrp, stime) in snap.items():
        if pid not in excluded and pgrp == pgid and (leader_start is None or stime >= leader_start):
            owned_pids.add(pid)
            bfs_seeds.add(pid)
    if shim_pid and shim_pid in snap:
        if shim_start is None or snap[shim_pid][3] == shim_start:
            bfs_seeds.add(shim_pid)

    # BFS across ppid edges respecting parent starttime <= child starttime
    children_by_ppid: dict[int, list[int]] = {}
    for pid, (_st, ppid, _pg, _stime) in snap.items():
        children_by_ppid.setdefault(ppid, []).append(pid)
    queue = list(bfs_seeds)
    visited = set(bfs_seeds)
    while queue:
        cur = queue.pop()
        cur_start = snap[cur][3] if cur in snap else 0
        for ch in children_by_ppid.get(cur, ()):
            if ch in visited or ch in excluded:
                continue
            _ch_state, _ch_ppid, ch_pgrp, ch_start = snap[ch]
            if ch_pgrp in active_other_pgids:
                continue
            if ch_start >= cur_start:
                visited.add(ch)
                owned_pids.add(ch)
                queue.append(ch)

    # 2. Scan token-bearing processes with starttime >= leader_start (never raw ppid==self_pid!)
    if token:
        needle = f"_WEBACK_HARNESS_TOKEN={token}".encode("utf-8")
        for pid, (_st, _pp, pgrp, stime) in snap.items():
            if pid in excluded or pid in owned_pids or pgrp in active_other_pgids:
                continue
            if leader_start is not None and stime < leader_start:
                continue
            try:
                if needle in Path(f"/proc/{pid}/environ").read_bytes():
                    owned_pids.add(pid)
            except OSError:
                pass

    for pid in owned_pids:
        if pid in snap:
            (zombies if snap[pid][0] == "Z" else live).append(pid)
    return live, zombies


def _kill_process_group(pgid: int, timeout_limit: float = 2.0) -> bool:
    """
    Terminates a process group AND any verified owned descendants / transient scope
    using SIGTERM followed by SIGKILL, failing closed on unverified scope or zero containment.
    Preserves the 2-argument signature `(pgid, timeout_limit)` for TEST_RUN_015.
    """
    meta = _ACTIVE_CONTAINMENT.get(pgid, {})
    unit_name = meta.get("unit_name") if isinstance(meta, dict) else None
    token = str(meta.get("token", "")) if isinstance(meta, dict) else ""
    leader_start = meta.get("leader_start") if isinstance(meta, dict) else None
    shim_pid = meta.get("shim_pid") if isinstance(meta, dict) else None
    shim_start = meta.get("shim_start") if isinstance(meta, dict) else None
    scope_active = bool(meta.get("scope_active")) if isinstance(meta, dict) else False
    subreaper_active = bool(meta.get("subreaper_active")) if isinstance(meta, dict) else True
    containment_established = (not meta) or scope_active or subreaper_active

    start = time.monotonic()
    deadline = start + timeout_limit
    scope_unverified = False

    def _collect_and_reap() -> list[int]:
        nonlocal scope_unverified
        snap = _proc_snapshot()
        o_live, o_z = _verified_owned_pids(pgid, token, leader_start, snap, shim_pid=shim_pid, shim_start=shim_start)
        s_live: list[int] = []
        s_z: list[int] = []
        if unit_name:
            s_res = _query_scope_state(str(unit_name), deadline, snap)
            if s_res.status in ("UNREADABLE", "UNAVAILABLE"):
                scope_unverified = True
            else:
                scope_unverified = False
                s_live = list(s_res.live_pids)
                s_z = list(s_res.zombie_pids)
        zombies_to_reap = set(o_z + s_z)
        if leader_start is None or (pgid in snap and snap[pgid][3] == leader_start):
            zombies_to_reap.add(pgid)
        _reap_specific_pids(zombies_to_reap)
        snap2 = _proc_snapshot()
        o_live2, _ = _verified_owned_pids(pgid, token, leader_start, snap2, shim_pid=shim_pid, shim_start=shim_start)
        s_live2: list[int] = []
        if unit_name:
            s_res2 = _query_scope_state(str(unit_name), deadline, snap2)
            if s_res2.status in ("UNREADABLE", "UNAVAILABLE"):
                scope_unverified = True
            elif s_res2.status == "ACTIVE" and not s_res2.live_pids:
                scope_unverified = True
            else:
                scope_unverified = False
                s_live2 = list(s_res2.live_pids)
        return sorted(set(o_live2 + s_live2))

    def _verified_clean(remaining: list[int]) -> bool:
        return (not remaining) and (not scope_unverified) and containment_established

    remaining = _collect_and_reap()
    if _verified_clean(remaining):
        return True

    try:
        os.killpg(pgid, signal.SIGTERM)
    except (ProcessLookupError, OSError):
        pass
    if unit_name:
        rem = deadline - time.monotonic()
        if rem > 0.02:
            try:
                subprocess.run(["systemctl", "--user", "kill", "-s", "SIGTERM", str(unit_name)],
                               stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=min(0.4, rem))
            except (OSError, subprocess.TimeoutExpired):
                pass
    for apid in remaining:
        try:
            os.kill(apid, signal.SIGTERM)
        except (ProcessLookupError, PermissionError, OSError):
            pass

    grace_end = min(deadline, time.monotonic() + min(0.5, timeout_limit * 0.4))
    while time.monotonic() < grace_end:
        remaining = _collect_and_reap()
        if _verified_clean(remaining):
            return True
        time.sleep(0.02)

    try:
        os.killpg(pgid, signal.SIGKILL)
    except (ProcessLookupError, OSError):
        pass
    if unit_name:
        rem = deadline - time.monotonic()
        if rem > 0.02:
            try:
                subprocess.run(["systemctl", "--user", "kill", "-s", "SIGKILL", str(unit_name)],
                               stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=min(0.4, rem))
            except (OSError, subprocess.TimeoutExpired):
                pass
    for spid in _collect_and_reap():
        try:
            os.kill(spid, signal.SIGKILL)
        except (ProcessLookupError, PermissionError, OSError):
            pass

    while time.monotonic() < deadline:
        remaining = _collect_and_reap()
        if _verified_clean(remaining):
            return True
        time.sleep(0.03)

    remaining = _collect_and_reap()
    return _verified_clean(remaining)

def execute_check(check: CheckDefinition) -> CheckResult:
    """
    Executes a check definition in a new POSIX process group.
    Captures stdout and stderr without buffer deadlocks using a concurrent reader thread.
    Enforces timeout, exit code preservation, and test summary extraction.
    """
    _SUBREAPER_SHIM_CODE = (
        "import ctypes, json, os, select, subprocess, sys\n"
        "sw, rr = int(sys.argv[1]), int(sys.argv[2])\n"
        "cmd = json.loads(sys.argv[3])\n"
        "try:\n"
        "    sub_ok = (ctypes.CDLL('libc.so.6', use_errno=True).prctl(36, 1, 0, 0, 0) == 0)\n"
        "except Exception:\n"
        "    sub_ok = False\n"
        "child = subprocess.Popen(cmd, start_new_session=True)\n"
        "try:\n"
        "    dn = os.open(os.devnull, os.O_RDWR)\n"
        "    os.dup2(dn, 0); os.dup2(dn, 1); os.dup2(dn, 2)\n"
        "    if dn > 2: os.close(dn)\n"
        "except Exception:\n"
        "    pass\n"
        "os.write(sw, f'START {child.pid} {1 if sub_ok else 0}\\n'.encode())\n"
        "rc = child.wait()\n"
        "try:\n"
        "    os.write(sw, f'EXIT {rc}\\n'.encode())\n"
        "except OSError:\n"
        "    pass\n"
        "try:\n"
        "    os.close(sw)\n"
        "except OSError:\n"
        "    pass\n"
        "while True:\n"
        "    try:\n"
        "        while os.waitpid(-1, os.WNOHANG)[0] > 0:\n"
        "            pass\n"
        "    except ChildProcessError:\n"
        "        pass\n"
        "    rl, _, _ = select.select([rr], [], [], 0.05)\n"
        "    if rl:\n"
        "        if not os.read(rr, 64):\n"
        "            break\n"
        "try:\n"
        "    while os.waitpid(-1, os.WNOHANG)[0] > 0:\n"
        "        pass\n"
        "except ChildProcessError:\n"
        "    pass\n"
        "os._exit(0)\n"
    )

    subreaper_ok = _enable_child_subreaper()
    t0 = time.monotonic()
    work_dir = str(check.cwd) if check.cwd else os.getcwd()
    token = uuid.uuid4().hex
    child_env = os.environ.copy()
    child_env["_WEBACK_HARNESS_TOKEN"] = token
    unit_name: str | None = None
    launch_argv = list(check.argv)
    shim_mode = False
    status_r: int | None = None
    status_w: int | None = None
    release_r: int | None = None
    release_w: int | None = None

    def _close_fd(fd: int | None) -> None:
        if fd is not None:
            try:
                os.close(fd)
            except OSError:
                pass

    def _preflight_executable(exe: str) -> None:
        if os.sep in exe or (os.altsep and os.altsep in exe):
            cand = Path(exe) if Path(exe).is_absolute() else Path(work_dir) / exe
            if not cand.exists():
                raise FileNotFoundError(errno.ENOENT, os.strerror(errno.ENOENT), exe)
        else:
            resolved = shutil.which(exe)
            if resolved is None:
                raise FileNotFoundError(errno.ENOENT, os.strerror(errno.ENOENT), exe)
            cand = Path(resolved)
        if not os.access(cand, os.X_OK) or cand.is_dir():
            raise PermissionError(errno.EACCES, os.strerror(errno.EACCES), exe)
        try:
            with open(cand, "rb") as fp:
                head = fp.read(128)
        except PermissionError:
            return
        if head.startswith(b"#!"):
            first_line = head.splitlines()[0][2:].decode("utf-8", errors="replace").strip()
            if not first_line:
                raise OSError(errno.ENOEXEC, os.strerror(errno.ENOEXEC), exe)
            interp = first_line.split()[0]
            if not Path(interp).exists():
                raise FileNotFoundError(errno.ENOENT, "bad shebang interpreter", interp)
        elif not head.startswith(b"\x7fELF"):
            raise OSError(errno.ENOEXEC, os.strerror(errno.ENOEXEC), exe)

    try:
        import json as _json
        if check.argv:
            _preflight_executable(check.argv[0])
        if _systemd_user_scope_available():
            unit_name = f"weback-chk-{os.getpid()}-{uuid.uuid4().hex[:10]}.scope"
            launch_argv = ["systemd-run", "--user", "--scope", "--quiet", f"--unit={unit_name}", "--", *check.argv]
            proc = subprocess.Popen(
                launch_argv,
                cwd=work_dir,
                env=child_env,
                stdout=subprocess.PIPE,
                stderr=subprocess.STDOUT,
                shell=False,
                start_new_session=True
            )
        elif subreaper_ok:
            shim_mode = True
            status_r, status_w = os.pipe()
            release_r, release_w = os.pipe()
            launch_argv = [sys.executable, "-B", "-c", _SUBREAPER_SHIM_CODE, str(status_w), str(release_r), _json.dumps(list(check.argv))]
            proc = subprocess.Popen(
                launch_argv,
                cwd=work_dir,
                env=child_env,
                stdout=subprocess.PIPE,
                stderr=subprocess.STDOUT,
                shell=False,
                pass_fds=(status_w, release_r),
                start_new_session=True
            )
            _close_fd(status_w); status_w = None
            _close_fd(release_r); release_r = None
        else:
            proc = subprocess.Popen(
                launch_argv,
                cwd=work_dir,
                env=child_env,
                stdout=subprocess.PIPE,
                stderr=subprocess.STDOUT,
                shell=False,
                start_new_session=True
            )
    except FileNotFoundError as e:
        elapsed = time.monotonic() - t0
        err_msg = f"[EXECUTABLE NOT FOUND: {check.argv[0]}] {e}\n".encode("utf-8")
        return CheckResult(
            id=check.id,
            status="ERROR",
            exit_code=127,
            duration_seconds=elapsed,
            output=err_msg
        )
    except PermissionError as e:
        elapsed = time.monotonic() - t0
        err_msg = f"[PERMISSION DENIED: {check.argv[0]}] {e}\n".encode("utf-8")
        return CheckResult(
            id=check.id,
            status="ERROR",
            exit_code=126,
            duration_seconds=elapsed,
            output=err_msg
        )
    except OSError as e:
        elapsed = time.monotonic() - t0
        code = 126 if "Exec format error" in str(e) else 127
        err_msg = f"[OS ERROR: {check.argv[0]}] {e}\n".encode("utf-8")
        return CheckResult(
            id=check.id,
            status="ERROR",
            exit_code=code,
            duration_seconds=elapsed,
            output=err_msg
        )

    _close_fd(status_w)
    _close_fd(release_r)
    shim_pid: int | None = proc.pid if shim_mode else None
    shim_stat = _read_proc_stat(str(shim_pid)) if shim_pid else None
    shim_start = shim_stat[3] if shim_stat else None
    pgid = proc.pid
    target_exit_code: int | None = None
    status_buf = b""
    shim_sub_ok = subreaper_ok
    if shim_mode and status_r is not None:
        start_dl = time.monotonic() + 2.0
        while time.monotonic() < start_dl:
            if b"\n" in status_buf:
                break
            rl, _, _ = select.select([status_r], [], [], 0.05)
            if not rl:
                if proc.poll() is not None:
                    break
                continue
            chunk = os.read(status_r, 4096)
            if not chunk:
                break
            status_buf += chunk
        while b"\n" in status_buf:
            line_b, status_buf = status_buf.split(b"\n", 1)
            parts = line_b.decode("utf-8", errors="replace").split()
            if len(parts) >= 3 and parts[0] == "START":
                pgid = int(parts[1])
                shim_sub_ok = shim_sub_ok and (parts[2] == "1")
            elif len(parts) >= 2 and parts[0] == "EXIT":
                target_exit_code = int(parts[1])
    leader_stat = _read_proc_stat(str(pgid))
    _ACTIVE_CONTAINMENT[pgid] = {
        "unit_name": unit_name,
        "token": token,
        "leader_start": leader_stat[3] if leader_stat else None,
        "shim_pid": shim_pid,
        "shim_start": shim_start,
        "scope_active": bool(unit_name),
        "subreaper_active": shim_sub_ok,
    }
    output_chunks: list[bytes] = []
    stop_event = threading.Event()

    def reader():
        try:
            fd = proc.stdout.fileno()
            poller = select.poll()
            poller.register(fd, select.POLLIN | select.POLLHUP | select.POLLERR)
            while not stop_event.is_set():
                events = poller.poll(100)
                if not events:
                    continue
                for _, ev in events:
                    if ev & select.POLLIN:
                        try:
                            chunk = os.read(fd, 65536)
                            if not chunk:
                                return
                            output_chunks.append(chunk)
                        except OSError:
                            return
                    if ev & (select.POLLHUP | select.POLLERR):
                        try:
                            while True:
                                chunk = os.read(fd, 65536)
                                if not chunk:
                                    break
                                output_chunks.append(chunk)
                        except OSError:
                            pass
                        return
        except Exception:
            pass

    reader_thread = threading.Thread(target=reader, daemon=True)
    reader_thread.start()

    cleanup_failed = False
    timed_out = False
    parent_finished = False
    cleaned_up = False
    deadline = time.monotonic() + check.timeout_seconds

    try:
        while time.monotonic() < deadline:
            if shim_mode:
                if target_exit_code is not None:
                    parent_finished = True
                    break
                if proc.poll() is not None:
                    parent_finished = True
                    break
                if status_r is not None:
                    rl, _, _ = select.select([status_r], [], [], 0.02)
                    if rl:
                        chunk = os.read(status_r, 4096)
                        if not chunk:
                            if target_exit_code is None:
                                cleanup_failed = True
                            parent_finished = True
                            break
                        status_buf += chunk
                        while b"\n" in status_buf:
                            line_b, status_buf = status_buf.split(b"\n", 1)
                            parts = line_b.decode("utf-8", errors="replace").split()
                            if len(parts) >= 2 and parts[0] == "EXIT":
                                target_exit_code = int(parts[1])
                        if target_exit_code is not None:
                            parent_finished = True
                            break
            else:
                if proc.poll() is not None:
                    parent_finished = True
                    break
                time.sleep(0.02)

        if not parent_finished:
            timed_out = True
            clean = _kill_process_group(pgid, timeout_limit=2.0)
            if not clean:
                cleanup_failed = True
        else:
            clean = _kill_process_group(pgid, timeout_limit=1.0)
            if not clean:
                cleanup_failed = True
        cleaned_up = True
    finally:
        try:
            if not cleaned_up:
                try:
                    _kill_process_group(pgid, timeout_limit=1.0)
                except Exception:
                    pass
        finally:
            _ACTIVE_CONTAINMENT.pop(pgid, None)
            _close_fd(release_w)
            _close_fd(status_r)
            if not cleaned_up:
                stop_event.set()
                reader_thread.join(timeout=0.5)
            else:
                reader_thread.join(timeout=1.0)
                if reader_thread.is_alive():
                    stop_event.set()
                    reader_thread.join(timeout=0.5)
            if proc.stdout:
                try:
                    proc.stdout.close()
                except Exception:
                    pass
            try:
                proc.wait(timeout=0.5)
            except Exception:
                if shim_mode:
                    try:
                        proc.kill()
                        proc.wait(timeout=0.5)
                    except Exception:
                        pass

    output = b"".join(output_chunks)
    elapsed = time.monotonic() - t0

    if timed_out:
        return CheckResult(
            id=check.id,
            status="TIMEOUT",
            exit_code=124,
            duration_seconds=elapsed,
            output=output,
            cleanup_failed=cleanup_failed
        )

    exit_code = target_exit_code if target_exit_code is not None else (proc.returncode if proc.returncode is not None else 1)
    status = "PASS" if (exit_code == 0 and not cleanup_failed) else "FAIL"

    # Extract test summary if check is a test_suite or contains summary marker
    test_summary = extract_test_summary_from_output(output)
    if test_summary:
        ok, diag = validate_test_summary_integrity(test_summary, exit_code)
        if not ok:
            status = "FAIL"
        else:
            ts_status, ts_diag = parse_test_summary(test_summary)
            if ts_status != "PASS":
                status = "FAIL"
    elif check.type == "test_suite":
        # Required test suite check without test summary must fail closed
        status = "FAIL"

    return CheckResult(
        id=check.id,
        status=status,
        exit_code=exit_code,
        duration_seconds=elapsed,
        output=output,
        test_summary=test_summary,
        cleanup_failed=cleanup_failed
    )

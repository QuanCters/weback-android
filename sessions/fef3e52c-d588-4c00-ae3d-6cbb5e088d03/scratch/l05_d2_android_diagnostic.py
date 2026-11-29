#!/usr/bin/env python3
"""L05-D2 Bounded Single-Session Android Receive-Only Diagnostic Runner.

Strictly non-retried, single-session observation against owner-authorized
endpoint 192.168.1.252:9999 on device RFCX90EZP3X (com.weback.robot.local).
Preserves any natural terminal state on screen and performs zero retries.
"""

from __future__ import annotations

import datetime
import hashlib
import importlib.util
import json
import re
import subprocess
import sys
import threading
import time
import xml.etree.ElementTree as ET
from pathlib import Path
from typing import Any

BRAIN_DIR = Path("/home/quan/.gemini/antigravity-cli/brain/fef3e52c-d588-4c00-ae3d-6cbb5e088d03")
PRIOR_BRAIN_DIR = Path("/home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a")
R2_RUNNER_PATH = PRIOR_BRAIN_DIR / "L05_R2_AUTOMATION_RUNNER.py"
BASE_RUNNER_PATH = PRIOR_BRAIN_DIR / "L05_AUTOMATION_RUNNER.py"

EVIDENCE_DIR = BRAIN_DIR / "l05_evidence"
RAW_PRIVATE_DIR = EVIDENCE_DIR / "raw_private"
LOGS_DIR = EVIDENCE_DIR / "logs"

SERIAL = "RFCX90EZP3X"
PACKAGE = "com.weback.robot.local"
TARGET_IP = "192.168.1.252"
EXPECTED_APK_SHA256 = "f490a36451650d1f1cd2812cfb0336d7619eb60b6b274f6e940785c84096e0c9"
POWERSHELL_EXE = "/mnt/c/Windows/System32/WindowsPowerShell/v1.0/powershell.exe"

STATE_MAP = {
    "01": "ESTABLISHED",
    "02": "SYN_SENT",
    "03": "SYN_RECV",
    "04": "FIN_WAIT1",
    "05": "FIN_WAIT2",
    "06": "TIME_WAIT",
    "07": "CLOSE",
    "08": "CLOSE_WAIT",
    "09": "LAST_ACK",
    "0A": "LISTEN",
    "0B": "CLOSING",
}


def load_mod(name: str, path: Path):
    spec = importlib.util.spec_from_file_location(name, str(path))
    mod = importlib.util.module_from_spec(spec)
    assert spec and spec.loader
    spec.loader.exec_module(mod)
    return mod


def adb_shell(cmd: str, timeout: float = 10.0) -> tuple[int, str, str]:
    proc = subprocess.run(
        ["adb", "-s", SERIAL, "shell", cmd],
        capture_output=True,
        text=True,
        stdin=subprocess.DEVNULL,
        timeout=timeout,
    )
    return proc.returncode, proc.stdout, proc.stderr


def fast_dump_ui(remote_path: str = "/data/local/tmp/l05_d2_poll.xml") -> tuple[ET.Element | None, str]:
    rc, out, err = adb_shell(f"uiautomator dump {remote_path} >/dev/null 2>&1 && cat {remote_path}", timeout=12.0)
    if rc == 0 and "<hierarchy" in out and "</hierarchy>" in out:
        idx = out.find("<?xml")
        if idx == -1:
            idx = out.find("<hierarchy")
        xml_str = out[idx:]
        try:
            return ET.fromstring(xml_str), xml_str
        except ET.ParseError:
            return None, out
    return None, out + err


def take_screenshot(filename: str) -> Path:
    RAW_PRIVATE_DIR.mkdir(parents=True, exist_ok=True)
    remote_path = f"/data/local/tmp/{filename}"
    local_path = RAW_PRIVATE_DIR / filename
    subprocess.run(["adb", "-s", SERIAL, "shell", "screencap", "-p", remote_path], check=True, stdin=subprocess.DEVNULL)
    subprocess.run(["adb", "-s", SERIAL, "pull", remote_path, str(local_path)], check=True, stdin=subprocess.DEVNULL)
    subprocess.run(["adb", "-s", SERIAL, "shell", "rm", "-f", remote_path], check=False, stdin=subprocess.DEVNULL)
    return local_path


def check_windows_port9999_clear(target_ip: str) -> list[dict[str, Any]]:
    cmd = (
        f"$c = @(Get-NetTCPConnection -RemoteAddress '{target_ip}' -RemotePort 9999 "
        "-ErrorAction SilentlyContinue | Select-Object LocalPort, RemotePort, @{N='StateName';E={$_.State.ToString()}}, OwningProcess); "
        "ConvertTo-Json @($c)"
    )
    proc = subprocess.run(
        [POWERSHELL_EXE, "-NoProfile", "-Command", cmd],
        capture_output=True,
        text=True,
        stdin=subprocess.DEVNULL,
        timeout=15,
    )
    out = proc.stdout.strip()
    if not out:
        return []
    parsed = json.loads(out)
    return [parsed] if isinstance(parsed, dict) else list(parsed)


def parse_proc_net_lines(raw_lines: list[str]) -> list[dict[str, Any]]:
    entries = []
    for line in raw_lines:
        line = line.strip()
        if not line or ":" not in line:
            continue
        proto = "tcp"
        if line.startswith("/proc/net/tcp6:"):
            proto = "tcp6"
            line = line.split(":", 1)[1].strip()
        elif line.startswith("/proc/net/tcp:"):
            line = line.split(":", 1)[1].strip()
        parts = line.split()
        if len(parts) >= 8:
            st_hex = parts[3].upper()
            tx_rx = parts[4].split(":") if ":" in parts[4] else [parts[4], "00000000"]
            local_port = int(parts[1].split(":")[1], 16)
            remote_port = int(parts[2].split(":")[1], 16)
            entries.append({
                "proto": proto,
                "local_port": local_port,
                "remote_port": remote_port,
                "state_hex": st_hex,
                "state_name": STATE_MAP.get(st_hex, "UNKNOWN"),
                "tx_queue_bytes": int(tx_rx[0], 16),
                "rx_queue_bytes": int(tx_rx[1], 16),
                "uid": parts[7],
            })
    return entries


def sanitize_text(text: str, phone_ip: str | None) -> str:
    out = text.replace(TARGET_IP, "<OWNER_CONFIRMED_ROBOT_IP>")
    if phone_ip:
        out = out.replace(phone_ip, "<PHONE_LAN_IP>")
    out = re.sub(r"\b192\.168\.\d+\.\d+\b", "<LAN_IP_REDACTED>", out)
    out = re.sub(r"([0-9a-fA-F]{2}:){5}[0-9a-fA-F]{2}", "<MAC_REDACTED>", out)
    return out


class SocketWatcher:
    """Runs a continuous low-overhead adb shell /proc/net/tcp* poller (~60ms cadence)."""

    def __init__(self) -> None:
        self.stop_event = threading.Event()
        self.events: list[dict[str, Any]] = []
        self._proc: subprocess.Popen[str] | None = None
        self._thread: threading.Thread | None = None
        self._t0_mono: float = 0.0

    def start(self, t0_mono: float) -> None:
        self._t0_mono = t0_mono
        subprocess.run(
            ["adb", "-s", SERIAL, "shell", "touch /data/local/tmp/l05_d2_watch.run"],
            check=True,
            stdin=subprocess.DEVNULL,
        )
        shell_loop = (
            "i=0; "
            "while [ -f /data/local/tmp/l05_d2_watch.run ] && [ $i -lt 3200 ]; do "
            "i=$((i+1)); "
            "ts=$(date +%s%3N); "
            "s=$(grep -i ':270F' /proc/net/tcp /proc/net/tcp6 2>/dev/null || true); "
            "if [ -n \"$s\" ]; then "
            "  printf 'SNAP %s\\n%s\\nEND\\n' \"$ts\" \"$s\"; "
            "else "
            "  printf 'EMPTY %s\\n' \"$ts\"; "
            "fi; "
            "sleep 0.05; "
            "done"
        )
        self._proc = subprocess.Popen(
            ["adb", "-s", SERIAL, "shell", shell_loop],
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
            stdin=subprocess.DEVNULL,
            bufsize=1,
        )
        self._thread = threading.Thread(target=self._reader_loop, daemon=True)
        self._thread.start()

    def _reader_loop(self) -> None:
        assert self._proc and self._proc.stdout
        last_sig: str | None = None
        cur_ts: int | None = None
        buf: list[str] = []
        in_snap = False
        for line in self._proc.stdout:
            if self.stop_event.is_set():
                break
            line = line.rstrip("\r\n")
            host_ms = int((time.monotonic() - self._t0_mono) * 1000)
            if line.startswith("EMPTY "):
                phone_ts = int(line.split()[1])
                sig = "EMPTY"
                if sig != last_sig:
                    self.events.append({
                        "host_elapsed_ms": host_ms,
                        "phone_epoch_ms": phone_ts,
                        "sockets": [],
                    })
                    last_sig = sig
            elif line.startswith("SNAP "):
                cur_ts = int(line.split()[1])
                buf = []
                in_snap = True
            elif line == "END" and in_snap:
                in_snap = False
                entries = parse_proc_net_lines(buf)
                sig = json.dumps(
                    [(e["proto"], e["local_port"], e["state_hex"], e["tx_queue_bytes"], e["rx_queue_bytes"], e["uid"]) for e in entries],
                    sort_keys=True,
                )
                if sig != last_sig:
                    self.events.append({
                        "host_elapsed_ms": host_ms,
                        "phone_epoch_ms": cur_ts,
                        "sockets": entries,
                    })
                    last_sig = sig
            elif in_snap:
                buf.append(line)

    def stop(self) -> None:
        self.stop_event.set()
        subprocess.run(
            ["adb", "-s", SERIAL, "shell", "rm -f /data/local/tmp/l05_d2_watch.run"],
            check=False,
            stdin=subprocess.DEVNULL,
        )
        if self._proc is not None:
            try:
                self._proc.wait(timeout=2.0)
            except Exception:
                try:
                    self._proc.terminate()
                    self._proc.wait(timeout=1.0)
                except Exception:
                    try:
                        self._proc.kill()
                    except Exception:
                        pass
        if self._thread is not None:
            self._thread.join(timeout=2.0)


def main() -> int:
    RAW_PRIVATE_DIR.mkdir(parents=True, exist_ok=True)
    LOGS_DIR.mkdir(parents=True, exist_ok=True)

    base = load_mod("l05_base", BASE_RUNNER_PATH)
    r2 = load_mod("l05_r2", R2_RUNNER_PATH)

    # 1. Preflight checks
    apk_path = base.run_adb(["shell", f"pm path {PACKAGE}"]).strip().replace("package:", "")
    apk_sha = base.run_adb(["shell", f"sha256sum {apk_path}"]).strip().split()[0]
    if apk_sha != EXPECTED_APK_SHA256:
        raise RuntimeError(f"APK SHA mismatch: {apk_sha}")

    win_socks = check_windows_port9999_clear(TARGET_IP)
    if win_socks:
        raise RuntimeError(f"Windows port 9999 active: {win_socks}")

    android_socks = r2.read_tcp_port9999_entries(base)
    if android_socks:
        raise RuntimeError(f"Android port 9999 active before test: {android_socks}")

    ip_out = base.run_adb(["shell", "ip -4 -o addr show dev wlan0"], check=False)
    m_ip = re.search(r"inet\s+(\d+\.\d+\.\d+\.\d+)/", ip_out)
    phone_ip = m_ip.group(1) if m_ip else None
    neigh_before = base.run_adb(["shell", f"ip neigh show {TARGET_IP}"], check=False)
    model = base.run_adb(["shell", "getprop ro.product.model"]).strip()
    pid_before = base.run_adb(["shell", f"pidof {PACKAGE}"], check=False).strip()

    # 2. Navigate & enter consented target IP using existing UI consent workflow
    base.run_adb(["shell", "input", "keyevent", "KEYCODE_WAKEUP"], check=False)
    base.run_adb(["shell", "cmd", "statusbar", "collapse"], check=False)
    r2.ensure_on_map_viewer(base)
    st_ready, consent_ev = r2.prepare_consented_target_safe(base, TARGET_IP)

    # Confirm both StatusTruthfulnessCard and Connect Live / Stop Live are visible without scrolling
    root_ready = base.dump_ui()
    st_check = base.parse_map_status(root_ready)
    conn_btn, conn_en = r2.find_target_node(root_ready, button_label="Connect Live")
    if conn_btn is None or not conn_en:
        raise RuntimeError(f"Connect Live not visible & enabled: {st_check}")
    if st_check["connection_state_label"] == "UNKNOWN":
        raise RuntimeError("StatusTruthfulnessCard not visible simultaneously with Connect Live")

    pre_png = take_screenshot("d2_pre_connect.png").name
    phone_log_since = base.run_adb(["shell", "date '+%m-%d %H:%M:%S.000'"]).strip()
    start_utc = datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")

    # 3. Start socket watcher & tap Connect Live ONCE (no retries!)
    t0_mono = time.monotonic()
    watcher = SocketWatcher()
    watcher.start(t0_mono)
    time.sleep(0.1)

    cx, cy = base.get_node_center(conn_btn)
    t_tap_before_ms = int((time.monotonic() - t0_mono) * 1000)
    subprocess.run(["adb", "-s", SERIAL, "shell", f"input tap {cx} {cy}"], check=True, stdin=subprocess.DEVNULL)
    t_tap_after_ms = int((time.monotonic() - t0_mono) * 1000)

    ui_samples: list[dict[str, Any]] = []
    last_sig = None
    first_map_sample: dict[str, Any] | None = None
    last_streaming_sample: dict[str, Any] | None = None
    first_terminal_sample: dict[str, Any] | None = None
    stopped_by_cap = False

    max_session_sec = 140.0  # safely within 180s cap
    while (time.monotonic() - t0_mono) < max_session_sec:
        s_start = int((time.monotonic() - t0_mono) * 1000)
        root, _ = fast_dump_ui()
        s_end = int((time.monotonic() - t0_mono) * 1000)
        if root is None:
            ui_samples.append({
                "poll_start_ms": s_start,
                "poll_end_ms": s_end,
                "parse_ok": False,
            })
            continue
        st = base.parse_map_status(root)
        sample = {
            "poll_start_ms": s_start,
            "poll_end_ms": s_end,
            "parse_ok": True,
            "source_badge": st["source_badge"],
            "connection_state_label": st["connection_state_label"],
            "acceptance_label": st["acceptance_label"],
            "age_label": st["age_label"],
            "map_age_ms": st["map_age_ms"],
            "counters_label": st["counters_label"],
            "map_count": st["map_count"],
            "aux_count": st["aux_count"],
            "traj_count": st["traj_count"],
            "map_width": st["map_width"],
            "map_height": st["map_height"],
            "frame_generation": st["frame_generation"],
            "checkbox_checked": st["checkbox_checked"],
            "connect_enabled": st["connect_enabled"],
            "reconnect_enabled": st["reconnect_enabled"],
            "stop_enabled": st["stop_enabled"],
            "a11y_summary": st["a11y_summary"],
        }
        ui_samples.append(sample)

        lbl = st["connection_state_label"]
        sig = (lbl, st["map_count"], st["aux_count"], st["traj_count"], st["map_width"], st["map_height"], st["frame_generation"], st["stop_enabled"])
        if sig != last_sig:
            print(f"[{s_start}..{s_end} ms] state={lbl} maps={st['map_count']} aux={st['aux_count']} traj={st['traj_count']} dim={st['map_width']}x{st['map_height']} gen={st['frame_generation']} age={st['map_age_ms']}ms stop={st['stop_enabled']}", flush=True)
            last_sig = sig

        if lbl == "STREAMING (LIVE)":
            if first_map_sample is None and (st["map_count"] or 0) >= 1:
                first_map_sample = sample
            last_streaming_sample = sample

        # Check terminal state AFTER tap
        is_terminal = (
            lbl.startswith("DISCONNECTED")
            or lbl.startswith("ERROR")
            or (lbl == "IDLE" and len(ui_samples) > 1)
        )
        if is_terminal:
            first_terminal_sample = sample
            break

    # If still running at cap, stop safely
    if first_terminal_sample is None:
        stopped_by_cap = True
        root_cap, _ = fast_dump_ui()
        if root_cap is not None:
            stop_btn, stop_en = r2.find_target_node(root_cap, button_label="Stop Live")
            if stop_btn is not None and stop_en:
                base.tap_node(stop_btn)
                time.sleep(1.0)

    # Observe 2.5s post-terminal to record socket teardown & confirm no auto-reconnect
    time.sleep(2.5)
    watcher.stop()
    end_utc = datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")

    term_top_png = take_screenshot("d2_terminal_top.png").name
    root_term, term_xml = fast_dump_ui()
    term_status = base.parse_map_status(root_term) if root_term is not None else None
    (RAW_PRIVATE_DIR / "d2_terminal_top.xml").write_text(term_xml, encoding="utf-8")

    # Scroll safely outside MapCanvas down to check retained raster on MapCanvas without modifying session state
    canvas_desc = ""
    viewport_label = ""
    term_canvas_png = None
    if root_term is not None:
        try:
            _, canvas_node, _, _ = r2.ensure_element_visible(base, canvas=True, prefer_direction="down")
            canvas_desc = canvas_node.attrib.get("content-desc", "")
            st_canvas = base.parse_map_status(base.dump_ui())
            viewport_label = st_canvas["viewport_label"]
            term_canvas_png = take_screenshot("d2_terminal_canvas.png").name
            # Scroll back cleanly to StatusTruthfulnessCard so terminal banner remains visible on screen
            r2.ensure_element_visible(base, text="LOCAL READ-ONLY", prefer_direction="up")
        except Exception as e:
            canvas_desc = f"SCROLL_CHECK_ERROR: {e}"

    post_sockets = r2.read_tcp_port9999_entries(base)
    neigh_after = base.run_adb(["shell", f"ip neigh show {TARGET_IP}"], check=False)
    pid_after = base.run_adb(["shell", f"pidof {PACKAGE}"], check=False).strip()

    # Capture scoped logcat since session start
    rc_log, log_out, _ = adb_shell(f"logcat -d -v threadtime -T '{phone_log_since}'", timeout=15.0)
    (LOGS_DIR / "d2_android_session_logcat.txt").write_text(log_out, encoding="utf-8")

    # Extract concise diagnostic summary
    term_lbl = term_status["connection_state_label"] if term_status else (first_terminal_sample or {}).get("connection_state_label", "UNKNOWN")
    summary = {
        "stage": "L05-D2",
        "started_utc": start_utc,
        "finished_utc": end_utc,
        "stopped_by_safety_cap": stopped_by_cap,
        "preflight": {
            "device_serial": SERIAL,
            "device_model": model,
            "package": PACKAGE,
            "apk_sha256": apk_sha,
            "apk_sha256_matches_accepted": apk_sha == EXPECTED_APK_SHA256,
            "windows_port_9999_sockets_before": win_socks,
            "android_port_9999_sockets_before": android_socks,
            "pid_before": pid_before,
            "pid_after": pid_after,
            "neighbor_before_sanitized": sanitize_text(neigh_before, phone_ip),
            "neighbor_after_sanitized": sanitize_text(neigh_after, phone_ip),
            "consent_evidence": consent_ev,
        },
        "connect_live_action": {
            "button_tapped": "Connect Live",
            "tap_start_elapsed_ms": t_tap_before_ms,
            "tap_end_elapsed_ms": t_tap_after_ms,
            "automatic_retry_performed": False,
        },
        "timing_precision_disclaimer": (
            "UI transitions come from uiautomator dumps (~300-800 ms each) polled back-to-back over ADB; "
            "socket transitions come from a single persistent adb shell loop sampling /proc/net/tcp* at ~50-80 ms cadence. "
            "Neither provides wire-level microsecond or guaranteed millisecond precision."
        ),
        "first_map_sample": first_map_sample,
        "last_streaming_sample": last_streaming_sample,
        "first_terminal_sample": first_terminal_sample,
        "final_preserved_terminal_status": term_status,
        "retained_map_canvas_check": {
            "canvas_desc": canvas_desc,
            "retained_map_visible": canvas_desc.startswith("Local HOSLAM map raster"),
            "viewport_label": viewport_label,
        },
        "post_session_port_9999_sockets": post_sockets,
        "socket_transitions": watcher.events,
        "ui_samples": ui_samples,
        "screenshots_private": {
            "pre_connect": pre_png,
            "terminal_top": term_top_png,
            "terminal_canvas": term_canvas_png,
        },
        "terminal_state_preserved_on_device": True,
    }

    out_path = BRAIN_DIR / "L05_D2_ANDROID_DIAGNOSTIC_SESSION.json"
    out_path.write_text(json.dumps(summary, indent=2) + "\n", encoding="utf-8")
    print("\n=== DIAGNOSTIC COMPLETE ===")
    print(f"First MAP: {first_map_sample}")
    print(f"Last STREAMING: {last_streaming_sample}")
    print(f"First TERMINAL: {first_terminal_sample}")
    print(f"Final preserved UI: {term_lbl}, stop_enabled={term_status['stop_enabled'] if term_status else None}, retained_canvas={canvas_desc}")
    print(f"Socket transitions count: {len(watcher.events)}")
    for ev in watcher.events:
        print("  SOCK:", ev)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

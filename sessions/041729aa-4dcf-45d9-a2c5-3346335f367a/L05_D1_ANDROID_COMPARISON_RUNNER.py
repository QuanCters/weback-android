#!/usr/bin/env python3
"""Matched Android physical comparison runner for L05-D1 Phase E.

Executes ONE consented, non-retried, receive-only live session using the
accepted local APK (`com.weback.robot.local`) after Outcome A on Windows,
preserving all R1 artifacts untouched.
"""

from __future__ import annotations

import argparse
import hashlib
import importlib.util
import json
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path
from typing import Any

ARTIFACT_ROOT = Path("/home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a")
RUNNER_PATH = ARTIFACT_ROOT / "L05_AUTOMATION_RUNNER.py"
EXPECTED_APK_SHA256 = "f490a36451650d1f1cd2812cfb0336d7619eb60b6b274f6e940785c84096e0c9"
EXPECTED_R1_MANIFEST_SHA256 = "0fffcbf523b8309969ce7ac5e014c6824b2c74478dcfd49392da6ad1c2d4e13d"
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


def load_base_runner():
    spec = importlib.util.spec_from_file_location("l05_base_runner", str(RUNNER_PATH))
    mod = importlib.util.module_from_spec(spec)
    assert spec and spec.loader
    spec.loader.exec_module(mod)
    return mod


def sanitize_text(text: str, raw_target_ip: str, raw_phone_ip: str | None) -> str:
    out = text.replace(raw_target_ip, "<OWNER_CONFIRMED_ROBOT_IP>")
    if raw_phone_ip:
        out = out.replace(raw_phone_ip, "<PHONE_LAN_IP>")
    out = re.sub(r"\b192\.168\.\d+\.\d+\b", "<LAN_IP_REDACTED>", out)
    out = re.sub(r"([0-9a-fA-F]{2}:){5}[0-9a-fA-F]{2}", "<MAC_REDACTED>", out)
    return out


def read_detailed_port9999_sockets(base_runner) -> list[dict[str, Any]]:
    out = base_runner.run_adb(
        ["shell", "grep -i ':270F' /proc/net/tcp /proc/net/tcp6 2>/dev/null || true"],
        check=False,
    )
    entries = []
    for line in out.splitlines():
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
                "tx_queue_hex": tx_rx[0],
                "rx_queue_hex": tx_rx[1],
                "tx_queue_bytes": int(tx_rx[0], 16),
                "rx_queue_bytes": int(tx_rx[1], 16),
                "uid": parts[7],
            })
    return entries


def verify_windows_sockets_clear(target_ip: str) -> list[dict[str, Any]]:
    cmd = (
        f"Get-NetTCPConnection -RemoteAddress '{target_ip}' -RemotePort 9999 "
        "-ErrorAction SilentlyContinue | Select-Object LocalPort, RemotePort, @{N='StateName';E={$_.State.ToString()}}, OwningProcess | ConvertTo-Json -Depth 3"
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


def check_device_apk_and_ip(base_runner) -> tuple[str, str | None]:
    apk_path = base_runner.run_adb(["shell", "pm path com.weback.robot.local"]).strip().replace("package:", "")
    sha_out = base_runner.run_adb(["shell", f"sha256sum {apk_path}"]).strip().split()[0]
    ip_out = base_runner.run_adb(["shell", "ip -4 -o addr show dev wlan0"], check=False)
    m = re.search(r"inet\s+(\d+\.\d+\.\d+\.\d+)/", ip_out)
    phone_ip = m.group(1) if m else None
    return sha_out, phone_ip


def find_clickable_by_text(root: ET.Element, label: str) -> ET.Element | None:
    for node in root.iter():
        if node.attrib.get("text") == label and node.attrib.get("clickable") == "true":
            return node
        for child in node:
            if child.attrib.get("text") == label:
                return node
    return None


def main() -> int:
    parser = argparse.ArgumentParser(description="L05-D1 Phase E Android comparison runner.")
    parser.add_argument("--target", required=True, help="Owner-confirmed canonical RFC1918 IPv4")
    parser.add_argument("--poll-max-sec", type=float, default=42.0)
    args = parser.parse_args()

    base = load_base_runner()

    # 1. Preconditions: R1 manifest preserved, APK hash exact, Windows sockets empty, phone sockets empty
    r1_manifest_sha = hashlib.sha256((ARTIFACT_ROOT / "L05_R1_EVIDENCE_MANIFEST.json").read_bytes()).hexdigest()
    if r1_manifest_sha != EXPECTED_R1_MANIFEST_SHA256:
        raise RuntimeError(f"R1 manifest integrity mismatch: {r1_manifest_sha}")

    win_sockets = verify_windows_sockets_clear(args.target)
    if win_sockets:
        raise RuntimeError(f"Windows TCP :9999 sockets not cleared yet: {win_sockets}")

    device_apk_sha, phone_ip = check_device_apk_and_ip(base)
    if device_apk_sha != EXPECTED_APK_SHA256:
        raise RuntimeError(f"Installed APK SHA-256 mismatch: {device_apk_sha}")

    pre_sockets = read_detailed_port9999_sockets(base)
    if pre_sockets:
        raise RuntimeError(f"Pre-existing phone TCP :9999 sockets: {pre_sockets}")

    # 2. Wake & prepare UI cleanly on Local Read-Only Map Viewer
    base.run_adb(["shell", "input", "keyevent", "KEYCODE_WAKEUP"], check=False)
    base.run_adb(["shell", "cmd", "statusbar", "collapse"], check=False)
    base.ensure_on_map_screen()
    base.scroll_to_top()

    # If currently sitting on DISCONNECTED or ERROR, check if going Back to Simulator resets to clean IDLE
    ui_before = base.parse_map_status(base.dump_ui())
    reset_via_simulator = False
    if ui_before["connection_state_label"] != "IDLE":
        back_btn = find_clickable_by_text(base.dump_ui(), "Back to Simulator")
        if back_btn is not None:
            base.tap_node(back_btn)
            time.sleep(0.8)
            base.ensure_on_map_screen()
            base.scroll_to_top()
            ui_after_reset = base.parse_map_status(base.dump_ui())
            if ui_after_reset["connection_state_label"] == "IDLE":
                reset_via_simulator = True
            ui_before = ui_after_reset

    st_ready = base.prepare_consented_live_target(args.target)
    s_pre = base.take_screenshot("d1_android_pre_connect.png")

    root_ready = base.dump_ui()
    conn_btn, conn_enabled = base.find_button_info(root_ready, "Connect Live")
    reconn_btn, reconn_enabled = base.find_button_info(root_ready, "Reconnect")
    if conn_btn is not None and conn_enabled:
        action_btn = conn_btn
        button_tapped = "Connect Live"
    elif reconn_btn is not None and reconn_enabled:
        action_btn = reconn_btn
        button_tapped = "Reconnect"
    else:
        raise RuntimeError(f"Neither Connect Live nor Reconnect enabled: {st_ready}")

    # Clear logcat right before the single non-retried live connect tap
    base.run_adb(["shell", "logcat", "-c"], check=False)
    started_utc = time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())
    t_start = time.monotonic()
    base.tap_node(action_btn)

    transitions: list[dict[str, Any]] = []
    socket_snapshots: list[dict[str, Any]] = []
    seen_labels: set[str] = set()
    terminal_hit = False
    streaming_snapshot: dict[str, Any] | None = None
    first_map_elapsed_ms: int | None = None
    last_sock_poll = 0.0

    while (time.monotonic() - t_start) < args.poll_max_sec:
        now_ms = int((time.monotonic() - t_start) * 1000)
        sock_now = read_detailed_port9999_sockets(base)
        if sock_now and (not socket_snapshots or socket_snapshots[-1]["sockets"] != sock_now or (time.monotonic() - last_sock_poll) >= 2.0):
            socket_snapshots.append({"elapsed_ms": now_ms, "sockets": sock_now})
            last_sock_poll = time.monotonic()

        st = base.parse_map_status(base.dump_ui())
        label = st["connection_state_label"]
        if (
            label not in seen_labels
            or not transitions
            or st["map_count"] != transitions[-1].get("map_count")
            or st["aux_count"] != transitions[-1].get("aux_count")
            or st["traj_count"] != transitions[-1].get("traj_count")
        ):
            seen_labels.add(label)
            transitions.append({
                "elapsed_ms": int((time.monotonic() - t_start) * 1000),
                "source_badge": st["source_badge"],
                "connection_state_label": label,
                "acceptance_label": st["acceptance_label"],
                "map_count": st["map_count"],
                "aux_count": st["aux_count"],
                "traj_count": st["traj_count"],
                "map_width": st["map_width"],
                "map_height": st["map_height"],
                "frame_generation": st["frame_generation"],
                "map_age_ms": st["map_age_ms"],
                "checkbox_checked": st["checkbox_checked"],
            })

        if label == "STREAMING (LIVE)" and (st["map_count"] or 0) >= 1:
            first_map_elapsed_ms = int((time.monotonic() - t_start) * 1000)
            streaming_snapshot = st
            break

        if label.startswith("ERROR") or label.startswith("DISCONNECTED"):
            terminal_hit = True
            streaming_snapshot = st
            break

        time.sleep(0.25)

    screenshots: dict[str, str] = {"pre_connect": str(Path(s_pre).name)}
    post_stream_snapshots: list[dict[str, Any]] = []
    canvas_info: dict[str, Any] | None = None
    stopped_status: dict[str, Any] | None = None

    if streaming_snapshot is not None and (streaming_snapshot.get("map_count") or 0) >= 1 and not terminal_hit:
        s_top = base.take_screenshot("d1_android_streaming_top.png")
        screenshots["streaming_top"] = str(Path(s_top).name)
        observe_end = time.monotonic() + 8.0
        while time.monotonic() < observe_end:
            time.sleep(1.5)
            now_ms = int((time.monotonic() - t_start) * 1000)
            st_u = base.parse_map_status(base.dump_ui())
            sock_u = read_detailed_port9999_sockets(base)
            socket_snapshots.append({"elapsed_ms": now_ms, "sockets": sock_u})
            post_stream_snapshots.append({
                "elapsed_ms": now_ms,
                "connection_state_label": st_u["connection_state_label"],
                "map_count": st_u["map_count"],
                "aux_count": st_u["aux_count"],
                "traj_count": st_u["traj_count"],
                "map_age_ms": st_u["map_age_ms"],
            })
            if st_u["connection_state_label"].startswith("ERROR") or st_u["connection_state_label"].startswith("DISCONNECTED"):
                break

        base.scroll_map_screen("down", swipes=2)
        canvas_st = base.parse_map_status(base.dump_ui())
        s_canvas = base.take_screenshot("d1_android_raster_canvas.png")
        screenshots["raster_canvas"] = str(Path(s_canvas).name)
        canvas_info = {
            "canvas_desc": canvas_st["canvas_desc"],
            "viewport_label": canvas_st["viewport_label"],
        }

        base.scroll_to_top()
        pre_stop_st = base.parse_map_status(base.dump_ui())
        if pre_stop_st["stop_enabled"]:
            base.tap_button_by_text("Stop Live", max_scroll_down=0)
            time.sleep(0.8)
        stopped_status = base.parse_map_status(base.dump_ui())
        s_stopped = base.take_screenshot("d1_android_stopped_idle.png")
        screenshots["stopped_idle"] = str(Path(s_stopped).name)
        outcome = "PASS"
    else:
        final_st = base.parse_map_status(base.dump_ui())
        streaming_snapshot = final_st
        s_term = base.take_screenshot("d1_android_terminal_failure.png")
        screenshots["terminal_failure"] = str(Path(s_term).name)
        outcome = "FAIL"

    total_elapsed_ms = int((time.monotonic() - t_start) * 1000)
    post_sockets = read_detailed_port9999_sockets(base)
    neigh_after = base.run_adb(["shell", f"ip neigh show {args.target}"], check=False).strip()

    # Collect private logcat + app sandbox listing
    pid = base.run_adb(["shell", "pidof com.weback.robot.local"], check=False).strip()
    raw_logcat = base.run_adb(["shell", "logcat -d -v threadtime"], check=False)
    log_file = ARTIFACT_ROOT / "l05_evidence/logs/d1_android_logcat.txt"
    log_file.parent.mkdir(parents=True, exist_ok=True)
    log_file.write_text(raw_logcat, encoding="utf-8")

    app_lines = []
    for line in raw_logcat.splitlines():
        if any(k in line for k in ("ReceiveOnlyTcp", "MapViewModel", "LocalMap", "LocalDiag", "TcpSource", pid or "__NO_PID__")):
            app_lines.append(sanitize_text(line, args.target, phone_ip))

    sandbox_ls = base.run_adb(
        ["shell", "run-as com.weback.robot.local ls -la files shared_prefs cache 2>&1 || true"],
        check=False,
    )

    result = {
        "stage": "L05-D1",
        "phase": "E",
        "started_utc": started_utc,
        "finished_utc": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
        "preconditions": {
            "r1_manifest_sha256_preserved": r1_manifest_sha,
            "installed_apk_sha256": device_apk_sha,
            "windows_port_9999_sockets_before": len(win_sockets),
            "android_port_9999_sockets_before": len(pre_sockets),
            "initial_state_before_prepare": ui_before["connection_state_label"],
            "reset_to_idle_via_back_to_simulator": reset_via_simulator,
        },
        "session_action": {
            "target_sanitized": "<OWNER_CONFIRMED_ROBOT_IP>",
            "manual_consent_executed": True,
            "button_tapped": button_tapped,
            "automatic_retry_performed": False,
        },
        "comparison_verdict": outcome,
        "first_map_elapsed_ms": first_map_elapsed_ms,
        "total_duration_ms": total_elapsed_ms,
        "transitions": transitions,
        "post_stream_snapshots": post_stream_snapshots,
        "socket_snapshots": socket_snapshots,
        "final_or_terminal_status": streaming_snapshot,
        "canvas_observed_during_live": canvas_info,
        "post_stop_status": stopped_status,
        "post_sockets_port9999": post_sockets,
        "android_neighbor_after_sanitized": sanitize_text(neigh_after, args.target, phone_ip),
        "sanitized_log_excerpt": app_lines[:80],
        "sandbox_ls_excerpt": [line for line in sandbox_ls.splitlines()[:40]],
        "private_screenshots": screenshots,
    }

    (ARTIFACT_ROOT / "l05_evidence/test_results/d1_android_comparison.json").write_text(
        json.dumps(result, indent=2) + "\n", encoding="utf-8"
    )
    (ARTIFACT_ROOT / "L05_D1_ANDROID_COMPARISON.json").write_text(
        json.dumps(result, indent=2) + "\n", encoding="utf-8"
    )
    print(json.dumps(result, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

#!/usr/bin/env python3
"""Stage L05-R2 Hardware-in-the-Loop Automation Runner.

Executes remaining L05-R2 obligations on the accepted `com.weback.robot.local`
APK (SHA-256 verified):
- Bounds-aware ScrollView navigation avoiding interactive MapCanvas gestures
- Focused per-session preflight (APK hash, Windows/Android port 9999 empty)
- HIL-04.1 Stop Live
- HIL-05 Second-Session Recovery (chained sequentially after HIL-04.1 Stop Live)
- HIL-04.2 Android Home / Background
- HIL-04.3 Rotation / Configuration Change (landscape check + portrait restore)
- HIL-04.4 System Back
- HIL-04.5 Back to Simulator button
- HIL-04.6 Force-Stop & Relaunch of com.weback.robot.local only
- Post-live Synthetic Replay regression
- Scoped post-actual-MAP sandbox & logcat privacy audit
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
BASE_RUNNER_PATH = ARTIFACT_ROOT / "L05_AUTOMATION_RUNNER.py"
EVIDENCE_DIR = ARTIFACT_ROOT / "l05_evidence"
RAW_PRIVATE_DIR = EVIDENCE_DIR / "raw_private"
TEST_RESULTS_DIR = EVIDENCE_DIR / "test_results"
LOGS_DIR = EVIDENCE_DIR / "logs"

SERIAL = "RFCX90EZP3X"
PACKAGE = "com.weback.robot.local"
MAIN_ACTIVITY = f"{PACKAGE}/com.weback.robot.MainActivity"
EXPECTED_APK_SHA256 = "f490a36451650d1f1cd2812cfb0336d7619eb60b6b274f6e940785c84096e0c9"
EXPECTED_R1_MANIFEST_SHA256 = "0fffcbf523b8309969ce7ac5e014c6824b2c74478dcfd49392da6ad1c2d4e13d"
EXPECTED_D1_MANIFEST_SHA256 = "a99ddcc9ac5e4c039072d42a032ecfd6f09d365e289f08ac10ec4137a4108cbc"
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


def load_base():
    spec = importlib.util.spec_from_file_location("l05_base", str(BASE_RUNNER_PATH))
    mod = importlib.util.module_from_spec(spec)
    assert spec and spec.loader
    spec.loader.exec_module(mod)
    return mod


def parse_bounds(bounds_str: str) -> tuple[int, int, int, int] | None:
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", bounds_str or "")
    if not m:
        return None
    return tuple(map(int, m.groups()))  # type: ignore[return-value]


def sanitize_text(text: str, raw_target_ip: str, raw_phone_ip: str | None) -> str:
    out = text.replace(raw_target_ip, "<OWNER_CONFIRMED_ROBOT_IP>")
    if raw_phone_ip:
        out = out.replace(raw_phone_ip, "<PHONE_LAN_IP>")
    out = re.sub(r"\b192\.168\.\d+\.\d+\b", "<LAN_IP_REDACTED>", out)
    out = re.sub(r"\b172\.(?:1[6-9]|2\d|3[01])\.\d+\.\d+\b", "<PRIV172_REDACTED>", out)
    out = re.sub(r"\b10\.\d+\.\d+\.\d+\b", "<PRIV10_REDACTED>", out)
    out = re.sub(r"([0-9a-fA-F]{2}:){5}[0-9a-fA-F]{2}", "<MAC_REDACTED>", out)
    return out


def read_tcp_port9999_entries(base) -> list[dict[str, Any]]:
    out = base.run_adb(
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
                "tx_queue_bytes": int(tx_rx[0], 16),
                "rx_queue_bytes": int(tx_rx[1], 16),
                "uid": parts[7],
            })
    return entries


def check_windows_port9999_clear(target_ip: str) -> list[dict[str, Any]]:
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


def get_display_dimensions(base) -> tuple[int, int]:
    out = base.run_adb(["shell", "wm size"], check=False)
    m = re.search(r"(\d+)x(\d+)", out)
    if m:
        return int(m.group(1)), int(m.group(2))
    return 1080, 2340


def inspect_scroll_geometry(base, root: ET.Element) -> dict[str, Any]:
    """Derive outer ScrollView & interactive MapCanvas bounds from live UI XML."""
    disp_w, disp_h = get_display_dimensions(base)
    root_bounds = parse_bounds(root.attrib.get("bounds", "")) or (0, 0, disp_w, disp_h)
    view_w = root_bounds[2] - root_bounds[0]
    view_h = root_bounds[3] - root_bounds[1]

    sv = base.find_node(root, class_name="android.widget.ScrollView")
    sv_bounds = parse_bounds(sv.attrib.get("bounds", "")) if sv is not None else (
        0,
        max(100, int(view_h * 0.14)),
        view_w,
        max(300, int(view_h * 0.94)),
    )
    assert sv_bounds is not None
    sx1, sy1, sx2, sy2 = sv_bounds

    canvas_node = None
    for n in root.iter():
        cd = n.attrib.get("content-desc", "")
        if cd == "No valid map raster received" or cd.startswith("Local HOSLAM map raster"):
            canvas_node = n
            break
    canvas_bounds = parse_bounds(canvas_node.attrib.get("bounds", "")) if canvas_node is not None else None

    # Compute drag X strictly inside ScrollView margins outside MapCanvas when margins >= 24px
    method = "scrollview_center"
    safe_x = (sx1 + sx2) // 2
    sv_h = max(1, sy2 - sy1)
    y_top = sy1 + max(40, int(sv_h * 0.25))
    y_bot = sy2 - max(40, int(sv_h * 0.25))

    if canvas_bounds is not None:
        mx1, my1, mx2, my2 = canvas_bounds
        left_margin = mx1 - sx1
        right_margin = sx2 - mx2
        if left_margin >= 24:
            safe_x = sx1 + left_margin // 2
            method = "left_scrollview_margin_outside_canvas"
        elif right_margin >= 24:
            safe_x = mx2 + right_margin // 2
            method = "right_scrollview_margin_outside_canvas"
        else:
            # No horizontal margin; use vertical band inside ScrollView completely outside [my1, my2]
            above_h = my1 - sy1
            below_h = sy2 - my2
            if above_h >= below_h and above_h >= 120:
                y_top = sy1 + 24
                y_bot = my1 - 24
                method = "vertical_band_above_canvas"
            elif below_h >= 120:
                y_top = my2 + 24
                y_bot = sy2 - 24
                method = "vertical_band_below_canvas"

    if y_bot <= y_top + 40:
        y_top = sy1 + max(24, sv_h // 5)
        y_bot = sy2 - max(24, sv_h // 5)

    return {
        "display_physical_size": f"{disp_w}x{disp_h}",
        "ui_root_bounds": list(root_bounds),
        "scrollview_bounds": list(sv_bounds),
        "canvas_bounds": list(canvas_bounds) if canvas_bounds else None,
        "safe_drag_x": safe_x,
        "safe_drag_y_top": y_top,
        "safe_drag_y_bot": y_bot,
        "strategy": method,
    }


def safe_scroll_step(base, direction: str) -> dict[str, Any]:
    root = base.dump_ui()
    geom = inspect_scroll_geometry(base, root)
    x = geom["safe_drag_x"]
    y1, y2 = (geom["safe_drag_y_bot"], geom["safe_drag_y_top"]) if direction == "down" else (geom["safe_drag_y_top"], geom["safe_drag_y_bot"])
    base.run_adb(["shell", "input", "swipe", str(x), str(y1), str(x), str(y2), "280"])
    time.sleep(0.35)
    return geom


def is_node_visible_in_scrollview(node: ET.Element, sv_bounds: tuple[int, int, int, int], *, require_full: bool = True) -> bool:
    b = parse_bounds(node.attrib.get("bounds", ""))
    if b is None:
        return False
    _, y1, _, y2 = b
    _, sy1, _, sy2 = sv_bounds
    overlap = min(y2, sy2) - max(y1, sy1)
    height = max(1, y2 - y1)
    if not require_full:
        return overlap >= 32
    center_y = (y1 + y2) // 2
    return overlap >= int(height * 0.8) and (sy1 + 4 <= center_y <= sy2 - 4)


def find_target_node(
    root: ET.Element,
    *,
    text: str | None = None,
    button_label: str | None = None,
    canvas: bool = False,
    status_card: bool = False,
    edit_text: bool = False,
) -> tuple[ET.Element | None, bool]:
    if button_label is not None:
        # Handle both top-bar buttons (outside ScrollView) and card buttons
        for n in root.iter():
            for c in n:
                if c.attrib.get("text") == button_label:
                    return n, (n.attrib.get("enabled") == "true")
        return None, False
    if canvas:
        for n in root.iter():
            cd = n.attrib.get("content-desc", "")
            if cd == "No valid map raster received" or cd.startswith("Local HOSLAM map raster"):
                return n, True
        return None, False
    if status_card:
        for n in root.iter():
            if n.attrib.get("text") in ("LOCAL READ-ONLY", "SYNTHETIC REPLAY"):
                return n, True
        return None, False
    if edit_text:
        node = None
        for n in root.iter():
            if n.attrib.get("class") == "android.widget.EditText":
                node = n
                break
        return node, (node.attrib.get("enabled") == "true") if node is not None else False
    if text is not None:
        for n in root.iter():
            if n.attrib.get("text") == text:
                return n, (n.attrib.get("enabled") == "true")
    return None, False


def ensure_element_visible(
    base,
    *,
    text: str | None = None,
    button_label: str | None = None,
    canvas: bool = False,
    status_card: bool = False,
    edit_text: bool = False,
    prefer_direction: str = "up",
    max_swipes: int = 7,
    ignore_scroll_bounds: bool = False,
) -> tuple[ET.Element, ET.Element, bool, list[dict[str, Any]]]:
    """Scroll safely using UI bounds until element is visible, trying alternate direction if needed."""
    traces: list[dict[str, Any]] = []
    directions = [prefer_direction, "down" if prefer_direction == "up" else "up"]
    require_full = not canvas

    for d_idx, direction in enumerate(directions):
        steps = max_swipes if d_idx == 0 else max_swipes + 3
        for step in range(steps + 1):
            root = base.dump_ui()
            geom = inspect_scroll_geometry(base, root)
            sv_bounds = tuple(geom["scrollview_bounds"])  # type: ignore[arg-type]
            node, enabled = find_target_node(root, text=text, button_label=button_label, canvas=canvas, status_card=status_card, edit_text=edit_text)
            if node is not None:
                if ignore_scroll_bounds or is_node_visible_in_scrollview(node, sv_bounds, require_full=require_full):  # type: ignore[arg-type]
                    return root, node, enabled, traces
            if step < steps:
                geom_used = safe_scroll_step(base, direction)
                traces.append({"step": step, "direction": direction, "strategy": geom_used["strategy"], "x": geom_used["safe_drag_x"]})
    raise RuntimeError(f"Element not reachable via bounds-safe scroll: text={text} button={button_label} canvas={canvas} status_card={status_card} edit_text={edit_text}")


def ensure_on_map_viewer(base) -> None:
    base.run_adb(["shell", "cmd", "statusbar", "collapse"], check=False)
    root = base.dump_ui()
    if base.find_node(root, text="Local Read-Only Map Viewer") is not None:
        return
    # On DashboardScreen, scroll safely down center if needed (no MapCanvas on DashboardScreen)
    for _ in range(4):
        root = base.dump_ui()
        btn, enabled = find_target_node(root, button_label="Local Map Replay Viewer (Offline)")
        if btn is not None and enabled:
            base.tap_node(btn)
            time.sleep(0.6)
            return
        w, h = get_display_dimensions(base)
        base.run_adb(["shell", "input", "swipe", str(w // 2), str(int(h * 0.78)), str(w // 2), str(int(h * 0.35)), "280"])
        time.sleep(0.35)
    raise RuntimeError("Could not locate 'Local Map Replay Viewer (Offline)' button on DashboardScreen")


def prepare_consented_target_safe(base, target_ip: str) -> tuple[dict[str, Any], dict[str, Any]]:
    """Scroll to top controls safely, enter target IP, verify consent required, check box."""
    base.run_adb(["shell", "input", "keyevent", "KEYCODE_WAKEUP"], check=False)
    base.run_adb(["shell", "cmd", "statusbar", "collapse"], check=False)
    ensure_on_map_viewer(base)

    # First bring StatusTruthfulnessCard + LiveLanControlsCard into view from top
    ensure_element_visible(base, status_card=True, prefer_direction="up")
    ensure_element_visible(base, button_label="Connect Live", prefer_direction="down")
    root0 = base.dump_ui()
    st0 = base.parse_map_status(root0)
    consent_uncommitted_disabled = (not st0["checkbox_checked"]) and (not st0["connect_enabled"]) and (not st0["reconnect_enabled"])

    ensure_element_visible(base, edit_text=True, prefer_direction="up")
    base.clear_and_type_text(target_ip)
    ensure_element_visible(base, button_label="Connect Live", prefer_direction="down")
    root_typed = base.dump_ui()
    st_typed = base.parse_map_status(root_typed)
    if st_typed["checkbox_checked"] or st_typed["connect_enabled"] or st_typed["reconnect_enabled"]:
        raise RuntimeError(f"Expected consent required after entering target IP, got: {st_typed}")

    # Check consent box and verify appropriate button enables without starting automatically
    base.toggle_consent_checkbox(True)
    time.sleep(0.3)
    # Keep StatusTruthfulnessCard visible whenever viewport allows (true on 1080x2340 portrait)
    ensure_element_visible(base, status_card=True, prefer_direction="up")
    root_ready = base.dump_ui()
    st_ready = base.parse_map_status(root_ready)
    if not (st_ready["connect_enabled"] or st_ready["reconnect_enabled"]):
        ensure_element_visible(base, button_label="Connect Live", prefer_direction="down")
        root_ready = base.dump_ui()
        st_ready = base.parse_map_status(root_ready)
    if not (st_ready["checkbox_checked"] and (st_ready["connect_enabled"] or st_ready["reconnect_enabled"])):
        raise RuntimeError(f"Expected enabled Connect Live / Reconnect after manual consent, got: {st_ready}")

    preflight_consent_evidence = {
        "initial_unconsented_disabled": consent_uncommitted_disabled,
        "after_target_input_checkbox": st_typed["checkbox_checked"],
        "after_target_input_connect_enabled": st_typed["connect_enabled"],
        "after_target_input_reconnect_enabled": st_typed["reconnect_enabled"],
        "after_manual_consent_checkbox": st_ready["checkbox_checked"],
        "after_manual_consent_connect_enabled": st_ready["connect_enabled"],
        "after_manual_consent_reconnect_enabled": st_ready["reconnect_enabled"],
    }
    return st_ready, preflight_consent_evidence


def run_focused_preflight(base, target_ip: str) -> dict[str, Any]:
    apk_path = base.run_adb(["shell", "pm path com.weback.robot.local"]).strip().replace("package:", "")
    apk_sha = base.run_adb(["shell", f"sha256sum {apk_path}"]).strip().split()[0]
    if apk_sha != EXPECTED_APK_SHA256:
        raise RuntimeError(f"Installed APK SHA mismatch: {apk_sha}")

    r1_sha = hashlib.sha256((ARTIFACT_ROOT / "L05_R1_EVIDENCE_MANIFEST.json").read_bytes()).hexdigest()
    d1_sha = hashlib.sha256((ARTIFACT_ROOT / "L05_D1_EVIDENCE_MANIFEST.json").read_bytes()).hexdigest()
    if r1_sha != EXPECTED_R1_MANIFEST_SHA256 or d1_sha != EXPECTED_D1_MANIFEST_SHA256:
        raise RuntimeError("Prior R1 or D1 manifest modified!")

    win_socks = check_windows_port9999_clear(target_ip)
    if win_socks:
        raise RuntimeError(f"BLOCKER: Existing Windows TCP :9999 socket active: {win_socks}")

    android_socks = read_tcp_port9999_entries(base)
    if android_socks:
        raise RuntimeError(f"BLOCKER: Existing Android TCP :9999 socket active: {android_socks}")

    ip_out = base.run_adb(["shell", "ip -4 -o addr show dev wlan0"], check=False)
    m = re.search(r"inet\s+(\d+\.\d+\.\d+\.\d+)/", ip_out)
    phone_ip = m.group(1) if m else None
    neigh_raw = base.run_adb(["shell", f"ip neigh show {target_ip}"], check=False)
    model = base.run_adb(["shell", "getprop ro.product.model"]).strip()
    pid = base.run_adb(["shell", f"pidof {PACKAGE}"], check=False).strip()

    ensure_on_map_viewer(base)
    ensure_element_visible(base, status_card=True, prefer_direction="up")
    ui_state = base.parse_map_status(base.dump_ui())

    return {
        "timestamp_utc": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
        "device_serial": SERIAL,
        "device_model": model,
        "installed_apk_sha256": apk_sha,
        "apk_hash_verified": True,
        "windows_port_9999_sockets": win_socks,
        "android_port_9999_sockets": android_socks,
        "raw_phone_ip_internal": phone_ip,
        "phone_wlan_sanitized": "<PHONE_LAN_IP>/24" if phone_ip else None,
        "neighbor_sanitized": sanitize_text(neigh_raw, target_ip, phone_ip),
        "app_pid": pid,
        "initial_ui_state": ui_state["connection_state_label"],
        "initial_checkbox_checked": ui_state["checkbox_checked"],
    }


def start_consented_live_and_wait_for_map(base, target_ip: str, label_prefix: str, timeout_sec: float = 36.0) -> dict[str, Any]:
    preflight = run_focused_preflight(base, target_ip)
    st_ready, consent_evidence = prepare_consented_target_safe(base, target_ip)

    root_ready = base.dump_ui()
    conn_btn, conn_en = find_target_node(root_ready, button_label="Connect Live")
    reconn_btn, reconn_en = find_target_node(root_ready, button_label="Reconnect")
    if conn_btn is not None and conn_en:
        btn_node = conn_btn
        btn_name = "Connect Live"
    elif reconn_btn is not None and reconn_en:
        btn_node = reconn_btn
        btn_name = "Reconnect"
    else:
        raise RuntimeError(f"Neither Connect Live nor Reconnect enabled after consent: {st_ready}")

    pre_png = Path(base.take_screenshot(f"{label_prefix}_pre_connect.png")).name
    t_tap = time.monotonic()
    base.tap_node(btn_node)
    # Ensure top StatusTruthfulnessCard is visible for live state polling
    ensure_element_visible(base, text="LOCAL READ-ONLY", prefer_direction="up")

    first_map_ms: int | None = None
    stream_st: dict[str, Any] | None = None
    live_sockets: list[dict[str, Any]] = []
    terminal_error: str | None = None

    while (time.monotonic() - t_tap) < timeout_sec:
        socks = read_tcp_port9999_entries(base)
        if socks and not live_sockets:
            live_sockets = socks
        st = base.parse_map_status(base.dump_ui())
        lbl = st["connection_state_label"]
        if lbl == "UNKNOWN":
            ensure_element_visible(base, text="LOCAL READ-ONLY", prefer_direction="up")
            st = base.parse_map_status(base.dump_ui())
            lbl = st["connection_state_label"]
        if lbl == "STREAMING (LIVE)" and (st["map_count"] or 0) >= 1:
            first_map_ms = int((time.monotonic() - t_tap) * 1000)
            stream_st = st
            live_sockets = read_tcp_port9999_entries(base) or live_sockets
            break
        if lbl.startswith("ERROR") or lbl.startswith("DISCONNECTED"):
            terminal_error = lbl
            stream_st = st
            break
        time.sleep(0.25)

    if stream_st is None or terminal_error is not None or (stream_st.get("map_count") or 0) < 1:
        fail_png = Path(base.take_screenshot(f"{label_prefix}_no_map_fail.png")).name
        post_fail_socks = read_tcp_port9999_entries(base)
        return {
            "map_acquired": False,
            "preflight": {k: v for k, v in preflight.items() if k != "raw_phone_ip_internal"},
            "raw_phone_ip_internal": preflight["raw_phone_ip_internal"],
            "consent_evidence": consent_evidence,
            "button_tapped": btn_name,
            "terminal_error": terminal_error or "POLL_TIMEOUT",
            "status": stream_st,
            "post_fail_sockets": post_fail_socks,
            "screenshots": {"pre_connect": pre_png, "failure": fail_png},
        }

    stream_png = Path(base.take_screenshot(f"{label_prefix}_streaming.png")).name
    return {
        "map_acquired": True,
        "session_start_monotonic": t_tap,
        "preflight": {k: v for k, v in preflight.items() if k != "raw_phone_ip_internal"},
        "raw_phone_ip_internal": preflight["raw_phone_ip_internal"],
        "consent_evidence": consent_evidence,
        "button_tapped": btn_name,
        "first_map_ms": first_map_ms,
        "streaming_status": stream_st,
        "established_sockets": live_sockets,
        "screenshots": {"pre_connect": pre_png, "streaming": stream_png},
    }


def sample_socket_cleanup(base, action_start_mono: float, max_wait_sec: float = 5.0) -> dict[str, Any]:
    """Sample kernel TCP table briefly after teardown without delaying action completion claims."""
    samples: list[dict[str, Any]] = []
    first_non_est_ms: int | None = None
    first_absent_ms: int | None = None
    deadline = time.monotonic() + max_wait_sec
    while time.monotonic() < deadline:
        ms = int((time.monotonic() - action_start_mono) * 1000)
        socks = read_tcp_port9999_entries(base)
        samples.append({"elapsed_ms": ms, "sockets": socks})
        if first_non_est_ms is None and all(s["state_name"] != "ESTABLISHED" for s in socks):
            first_non_est_ms = ms
        if not socks:
            first_absent_ms = ms
            break
        time.sleep(0.15)
    return {
        "first_non_established_sample_ms": first_non_est_ms,
        "first_socket_absent_sample_ms": first_absent_ms,
        "sample_count": len(samples),
        "final_sockets": read_tcp_port9999_entries(base),
        "timing_note": "ADB polling latency limits kernel observation precision; app socket.close() <=1000ms wire SLA remains INCONCLUSIVE without bidirectional wire capture.",
    }


def verify_raster_cleared_and_consent_required(
    base,
    *,
    expected_state: str,
    expect_button: str,
    observe_no_auto_sec: float = 3.0,
    reenter_target_ip: str | None = None,
) -> dict[str, Any]:
    """Verify terminal UI state, cleared raster canvas, cleared consent, 3s stability, and fresh consent gate."""
    # Check StatusTruthfulnessCard first (works in both portrait and landscape)
    ensure_element_visible(base, text="LOCAL READ-ONLY", prefer_direction="up")
    root_top = base.dump_ui()
    st_top = base.parse_map_status(root_top)

    # Wait 3s confirming zero auto-reconnect and 0 :270F sockets
    time.sleep(observe_no_auto_sec)
    socks_after_wait = read_tcp_port9999_entries(base)
    st_after_wait = base.parse_map_status(base.dump_ui())

    # Scroll safely to MapCanvas and verify household raster is cleared
    _, canvas_node, _, scroll_trace = ensure_element_visible(base, canvas=True, prefer_direction="down")
    canvas_desc_after = canvas_node.attrib.get("content-desc", "")

    # Scroll safely to controls card and verify consent cleared + button disabled until fresh consent checked
    ensure_element_visible(base, button_label=expect_button, prefer_direction="up")
    root_ctrl = base.dump_ui()
    st_ctrl = base.parse_map_status(root_ctrl)
    _, action_enabled_unchecked = find_target_node(root_ctrl, button_label=expect_button)

    empty_target_kept_disabled = None
    if not st_ctrl["has_target_input"] and reenter_target_ip is not None:
        # After force-stop, EditText is empty (no IP persistence). Verify consent alone keeps button disabled,
        # then enter authorized target and verify fresh consent is still required before enabling.
        ensure_element_visible(base, text="Confirm manual RFC1918 read-only observation on port 9999", prefer_direction="up")
        base.toggle_consent_checkbox(True)
        time.sleep(0.25)
        ensure_element_visible(base, button_label=expect_button, prefer_direction="down")
        _, empty_checked_enabled = find_target_node(base.dump_ui(), button_label=expect_button)
        empty_target_kept_disabled = not empty_checked_enabled
        ensure_element_visible(base, text="Confirm manual RFC1918 read-only observation on port 9999", prefer_direction="up")
        base.toggle_consent_checkbox(False)
        ensure_element_visible(base, edit_text=True, prefer_direction="up")
        base.clear_and_type_text(reenter_target_ip)
        ensure_element_visible(base, button_label=expect_button, prefer_direction="down")
        root_after_type = base.dump_ui()
        _, typed_unchecked_enabled = find_target_node(root_after_type, button_label=expect_button)
        action_enabled_unchecked = typed_unchecked_enabled

    # Ensure consent checkbox row itself is inside ScrollView before tapping
    ensure_element_visible(base, text="Confirm manual RFC1918 read-only observation on port 9999", prefer_direction="up")
    base.toggle_consent_checkbox(True)
    time.sleep(0.3)
    ensure_element_visible(base, button_label=expect_button, prefer_direction="down")
    root_rechecked = base.dump_ui()
    st_rechecked = base.parse_map_status(root_rechecked)
    _, action_enabled_checked = find_target_node(root_rechecked, button_label=expect_button)
    # Uncheck consent back cleanly so rest state remains unconsented and zero session is launched
    ensure_element_visible(base, text="Confirm manual RFC1918 read-only observation on port 9999", prefer_direction="up")
    base.toggle_consent_checkbox(False)
    time.sleep(0.2)
    # Scroll back to top card cleanly
    ensure_element_visible(base, text="LOCAL READ-ONLY", prefer_direction="up")

    passed = (
        st_top["connection_state_label"] == expected_state
        and st_after_wait["connection_state_label"] == expected_state
        and not st_ctrl["checkbox_checked"]
        and not action_enabled_unchecked
        and (empty_target_kept_disabled is None or empty_target_kept_disabled)
        and canvas_desc_after == "No valid map raster received"
        and len(socks_after_wait) == 0
        and st_rechecked["checkbox_checked"]
        and action_enabled_checked
    )
    return {
        "expected_state": expected_state,
        "observed_state_initial": st_top["connection_state_label"],
        "observed_state_after_wait": st_after_wait["connection_state_label"],
        "canvas_desc_after": canvas_desc_after,
        "raster_cleared": (canvas_desc_after == "No valid map raster received"),
        "consent_cleared_initially": (not st_ctrl["checkbox_checked"]),
        "target_cleared_on_relaunch": (not st_ctrl["has_target_input"]),
        "empty_target_consent_kept_disabled": empty_target_kept_disabled,
        "action_disabled_without_consent": (not action_enabled_unchecked),
        "no_auto_reconnect_wait_sec": observe_no_auto_sec,
        "sockets_after_wait": socks_after_wait,
        "checkbox_checked_after_toggle": st_rechecked["checkbox_checked"],
        "fresh_consent_re_enables_button": action_enabled_checked,
        "scroll_trace": scroll_trace,
        "passed": passed,
    }


def case_hil04_1_stop_live(base, target_ip: str) -> dict[str, Any]:
    live = start_consented_live_and_wait_for_map(base, target_ip, "r2_hil04_1")
    if not live["map_acquired"]:
        return {"case_id": "HIL-04.1-STOP-LIVE", "status": "BLOCKED_NO_MAP", "live_attempt": live}

    ensure_element_visible(base, button_label="Stop Live", prefer_direction="up")
    root_before_stop = base.dump_ui()
    stop_btn, stop_en = find_target_node(root_before_stop, button_label="Stop Live")
    if stop_btn is None or not stop_en:
        raise RuntimeError("Stop Live button not visible & enabled while streaming")

    t_stop = time.monotonic()
    base.tap_node(stop_btn)
    sock_cleanup = sample_socket_cleanup(base, t_stop)
    ui_ms = int((time.monotonic() - t_stop) * 1000)

    checks = verify_raster_cleared_and_consent_required(
        base,
        expected_state="IDLE",
        expect_button="Connect Live",
    )
    term_png = Path(base.take_screenshot("r2_hil04_1_stopped_idle.png")).name
    live["screenshots"]["terminal"] = term_png

    return {
        "case_id": "HIL-04.1-STOP-LIVE",
        "status": "PASS" if checks["passed"] else "FAIL",
        "prior_streaming_snapshot": live["streaming_status"],
        "first_map_ms": live["first_map_ms"],
        "established_sockets": live["established_sockets"],
        "ui_terminal_check_elapsed_ms": ui_ms,
        "socket_cleanup": sock_cleanup,
        "app_socket_close_sla_1000ms": "INCONCLUSIVE",
        "post_action_verification": checks,
        "screenshots": live["screenshots"],
    }


def case_hil05_second_session_recovery(base, target_ip: str, prior_case: dict[str, Any]) -> dict[str, Any]:
    if prior_case.get("status") != "PASS":
        return {"case_id": "HIL-05-SECOND-SESSION-RECOVERY", "status": "BLOCKED_BY_PRIOR_STOP_LIVE"}

    prior_snap = prior_case["prior_streaming_snapshot"]
    prior_gen = prior_snap.get("frame_generation") or 0
    prior_ports = [s["local_port"] for s in prior_case.get("established_sockets", [])]

    # Preflight explicitly confirms IDLE, no auto-reconnect, fresh consent required, 0 sockets
    live2 = start_consented_live_and_wait_for_map(base, target_ip, "r2_hil05_session2")
    if not live2["map_acquired"]:
        return {"case_id": "HIL-05-SECOND-SESSION-RECOVERY", "status": "FAIL_OR_BLOCKED_NO_MAP", "live_attempt": live2}

    s2_snap = live2["streaming_status"]
    s2_gen = s2_snap.get("frame_generation") or 0
    s2_ports = [s["local_port"] for s in live2.get("established_sockets", [])]

    # Observe ~2s to see live updates increment cleanly, then tap Stop Live
    time.sleep(2.0)
    st_mid = base.parse_map_status(base.dump_ui())

    ensure_element_visible(base, button_label="Stop Live", prefer_direction="up")
    root_stop = base.dump_ui()
    stop_btn, stop_en = find_target_node(root_stop, button_label="Stop Live")
    assert stop_btn is not None and stop_en

    t_stop = time.monotonic()
    base.tap_node(stop_btn)
    sock_cleanup = sample_socket_cleanup(base, t_stop)
    stop_checks = verify_raster_cleared_and_consent_required(
        base,
        expected_state="IDLE",
        expect_button="Connect Live",
    )
    term_png = Path(base.take_screenshot("r2_hil05_stopped_idle.png")).name
    live2["screenshots"]["terminal"] = term_png

    # Verify reset per-session map counter (started at 1 at first detection or small fresh count) and strictly newer generation > prior_gen
    counters_reset_cleanly = (s2_snap.get("map_count") or 0) >= 1 and (s2_snap.get("acceptance_label", "").startswith("Accepted ("))
    newer_generation_only = s2_gen > prior_gen
    no_error_state = s2_snap.get("connection_state_label") == "STREAMING (LIVE)"

    overall_pass = (
        counters_reset_cleanly
        and newer_generation_only
        and no_error_state
        and stop_checks["passed"]
    )
    return {
        "case_id": "HIL-05-SECOND-SESSION-RECOVERY",
        "status": "PASS" if overall_pass else "FAIL",
        "prior_session_ref": "HIL-04.1-STOP-LIVE",
        "prior_frame_generation": prior_gen,
        "prior_local_ports": prior_ports,
        "session2_first_map_ms": live2["first_map_ms"],
        "session2_initial_streaming_snapshot": s2_snap,
        "session2_mid_streaming_snapshot": st_mid,
        "session2_local_ports": s2_ports,
        "generation_strictly_advanced": newer_generation_only,
        "counters_reset_and_accepted": counters_reset_cleanly,
        "note_on_source_port": "Distinct OS ephemeral port is recorded as supporting socket metadata only, not sole proof of generation separation.",
        "socket_cleanup": sock_cleanup,
        "post_stop_verification": stop_checks,
        "screenshots": live2["screenshots"],
    }


def case_hil04_2_background_home(base, target_ip: str) -> dict[str, Any]:
    live = start_consented_live_and_wait_for_map(base, target_ip, "r2_hil04_2")
    if not live["map_acquired"]:
        return {"case_id": "HIL-04.2-ANDROID-HOME-BACKGROUND", "status": "BLOCKED_NO_MAP", "live_attempt": live}

    t_home = time.monotonic()
    base.run_adb(["shell", "input", "keyevent", "KEYCODE_HOME"])
    time.sleep(1.2)
    socks_in_background = read_tcp_port9999_entries(base)
    bg_cleanup = sample_socket_cleanup(base, t_home, max_wait_sec=2.5)

    # Foreground app cleanly
    base.run_adb(["shell", "am", "start", "-n", MAIN_ACTIVITY])
    time.sleep(0.8)
    ensure_on_map_viewer(base)

    checks = verify_raster_cleared_and_consent_required(
        base,
        expected_state="DISCONNECTED (Backgrounded — Manual Reconnect Required)",
        expect_button="Reconnect",
    )
    term_png = Path(base.take_screenshot("r2_hil04_2_background_disconnected.png")).name
    live["screenshots"]["terminal"] = term_png

    no_established_in_bg = all(s["state_name"] != "ESTABLISHED" for s in socks_in_background)
    return {
        "case_id": "HIL-04.2-ANDROID-HOME-BACKGROUND",
        "status": "PASS" if (checks["passed"] and no_established_in_bg) else "FAIL",
        "first_map_ms": live["first_map_ms"],
        "sockets_observed_while_backgrounded": socks_in_background,
        "no_established_socket_while_backgrounded": no_established_in_bg,
        "socket_cleanup": bg_cleanup,
        "app_socket_close_sla_1000ms": "INCONCLUSIVE",
        "post_action_verification": checks,
        "screenshots": live["screenshots"],
    }


def case_hil04_3_rotation(base, target_ip: str) -> dict[str, Any]:
    orig_accel = base.run_adb(["shell", "settings get system accelerometer_rotation"]).strip()
    orig_user_rot = base.run_adb(["shell", "settings get system user_rotation"]).strip()

    live = start_consented_live_and_wait_for_map(base, target_ip, "r2_hil04_3")
    if not live["map_acquired"]:
        return {"case_id": "HIL-04.3-ROTATION-CONFIG-CHANGE", "status": "BLOCKED_NO_MAP", "live_attempt": live}

    try:
        base.run_adb(["shell", "settings put system accelerometer_rotation 0"])
        t_rot = time.monotonic()
        base.run_adb(["shell", "settings put system user_rotation 1"])
        time.sleep(1.5)
        rot_cleanup = sample_socket_cleanup(base, t_rot, max_wait_sec=2.5)
        rot_root_bounds = parse_bounds(base.dump_ui().attrib.get("bounds", "")) or (0, 0, *get_display_dimensions(base))
        disp_landscape = (rot_root_bounds[2] - rot_root_bounds[0], rot_root_bounds[3] - rot_root_bounds[1])

        checks = verify_raster_cleared_and_consent_required(
            base,
            expected_state="DISCONNECTED (Configuration Changed — Manual Reconnect Required)",
            expect_button="Reconnect",
        )
        term_png = Path(base.take_screenshot("r2_hil04_3_rotated_disconnected.png")).name
        live["screenshots"]["terminal"] = term_png
    finally:
        base.run_adb(["shell", f"settings put system user_rotation {orig_user_rot}"], check=False)
        base.run_adb(["shell", f"settings put system accelerometer_rotation {orig_accel}"], check=False)
        time.sleep(1.0)

    restored_accel = base.run_adb(["shell", "settings get system accelerometer_rotation"]).strip()
    restored_user_rot = base.run_adb(["shell", "settings get system user_rotation"]).strip()
    disp_restored = get_display_dimensions(base)

    passed = (
        checks["passed"]
        and restored_accel == orig_accel
        and restored_user_rot == orig_user_rot
    )
    return {
        "case_id": "HIL-04.3-ROTATION-CONFIG-CHANGE",
        "status": "PASS" if passed else "FAIL",
        "first_map_ms": live["first_map_ms"],
        "display_size_during_rotation": f"{disp_landscape[0]}x{disp_landscape[1]}",
        "settings_restored": {
            "accelerometer_rotation": f"{orig_accel} -> {restored_accel}",
            "user_rotation": f"{orig_user_rot} -> {restored_user_rot}",
            "display_after_restore": f"{disp_restored[0]}x{disp_restored[1]}",
        },
        "socket_cleanup": rot_cleanup,
        "app_socket_close_sla_1000ms": "INCONCLUSIVE",
        "post_action_verification": checks,
        "screenshots": live["screenshots"],
    }


def case_hil04_4_system_back(base, target_ip: str) -> dict[str, Any]:
    live = start_consented_live_and_wait_for_map(base, target_ip, "r2_hil04_4")
    if not live["map_acquired"]:
        return {"case_id": "HIL-04.4-SYSTEM-BACK", "status": "BLOCKED_NO_MAP", "live_attempt": live}

    t_back = time.monotonic()
    base.run_adb(["shell", "input", "keyevent", "KEYCODE_BACK"])
    back_cleanup = sample_socket_cleanup(base, t_back, max_wait_sec=3.0)

    root_dash = base.dump_ui()
    dash_badge = base.find_node(root_dash, text="Simulator Mode (Offline)") is not None
    dash_png = Path(base.take_screenshot("r2_hil04_4_back_dashboard.png")).name

    time.sleep(2.5)
    socks_after_dash_wait = read_tcp_port9999_entries(base)

    # Re-enter Map Viewer and verify IDLE, raster cleared, consent cleared, fresh consent required
    ensure_on_map_viewer(base)
    checks = verify_raster_cleared_and_consent_required(
        base,
        expected_state="IDLE",
        expect_button="Connect Live",
        observe_no_auto_sec=1.0,
    )
    viewer_png = Path(base.take_screenshot("r2_hil04_4_reentered_idle.png")).name
    live["screenshots"]["dashboard"] = dash_png
    live["screenshots"]["terminal"] = viewer_png

    passed = dash_badge and len(socks_after_dash_wait) == 0 and checks["passed"]
    return {
        "case_id": "HIL-04.4-SYSTEM-BACK",
        "status": "PASS" if passed else "FAIL",
        "first_map_ms": live["first_map_ms"],
        "navigated_to_dashboard": dash_badge,
        "sockets_after_dashboard_wait": socks_after_dash_wait,
        "socket_cleanup": back_cleanup,
        "app_socket_close_sla_1000ms": "INCONCLUSIVE",
        "post_action_verification": checks,
        "screenshots": live["screenshots"],
    }


def case_hil04_5_back_to_simulator(base, target_ip: str) -> dict[str, Any]:
    live = start_consented_live_and_wait_for_map(base, target_ip, "r2_hil04_5")
    if not live["map_acquired"]:
        return {"case_id": "HIL-04.5-BACK-TO-SIMULATOR", "status": "BLOCKED_NO_MAP", "live_attempt": live}

    root_top = base.dump_ui()
    back_btn, back_en = find_target_node(root_top, button_label="Back to Simulator")
    if back_btn is None or not back_en:
        raise RuntimeError("Back to Simulator button not found or disabled")

    t_btn = time.monotonic()
    base.tap_node(back_btn)
    btn_cleanup = sample_socket_cleanup(base, t_btn, max_wait_sec=3.0)

    root_dash = base.dump_ui()
    dash_badge = base.find_node(root_dash, text="Simulator Mode (Offline)") is not None
    dash_png = Path(base.take_screenshot("r2_hil04_5_dashboard.png")).name

    time.sleep(2.5)
    socks_after_dash_wait = read_tcp_port9999_entries(base)

    ensure_on_map_viewer(base)
    checks = verify_raster_cleared_and_consent_required(
        base,
        expected_state="IDLE",
        expect_button="Connect Live",
        observe_no_auto_sec=1.0,
    )
    viewer_png = Path(base.take_screenshot("r2_hil04_5_reentered_idle.png")).name
    live["screenshots"]["dashboard"] = dash_png
    live["screenshots"]["terminal"] = viewer_png

    passed = dash_badge and len(socks_after_dash_wait) == 0 and checks["passed"]
    return {
        "case_id": "HIL-04.5-BACK-TO-SIMULATOR",
        "status": "PASS" if passed else "FAIL",
        "first_map_ms": live["first_map_ms"],
        "navigated_to_dashboard": dash_badge,
        "sockets_after_dashboard_wait": socks_after_dash_wait,
        "socket_cleanup": btn_cleanup,
        "app_socket_close_sla_1000ms": "INCONCLUSIVE",
        "post_action_verification": checks,
        "screenshots": live["screenshots"],
    }


def case_hil04_6_force_stop_relaunch(base, target_ip: str) -> dict[str, Any]:
    live = start_consented_live_and_wait_for_map(base, target_ip, "r2_hil04_6")
    if not live["map_acquired"]:
        return {"case_id": "HIL-04.6-FORCE-STOP-RELAUNCH", "status": "BLOCKED_NO_MAP", "live_attempt": live}

    old_pid = base.run_adb(["shell", f"pidof {PACKAGE}"], check=False).strip()
    t_force = time.monotonic()
    base.run_adb(["shell", f"am force-stop {PACKAGE}"])
    force_cleanup = sample_socket_cleanup(base, t_force, max_wait_sec=3.0)
    pid_after_force = base.run_adb(["shell", f"pidof {PACKAGE}"], check=False).strip()

    time.sleep(2.5)
    socks_before_relaunch = read_tcp_port9999_entries(base)

    # Relaunch accepted app
    base.run_adb(["shell", f"am start -n {MAIN_ACTIVITY}"])
    time.sleep(1.0)
    new_pid = base.run_adb(["shell", f"pidof {PACKAGE}"], check=False).strip()

    ensure_on_map_viewer(base)
    checks = verify_raster_cleared_and_consent_required(
        base,
        expected_state="IDLE",
        expect_button="Connect Live",
        observe_no_auto_sec=2.0,
        reenter_target_ip=target_ip,
    )
    term_png = Path(base.take_screenshot("r2_hil04_6_relaunched_idle.png")).name
    live["screenshots"]["terminal"] = term_png

    no_est_before_relaunch = all(s["state_name"] != "ESTABLISHED" for s in socks_before_relaunch)
    passed = (
        pid_after_force == ""
        and new_pid != ""
        and new_pid != old_pid
        and no_est_before_relaunch
        and checks["passed"]
    )
    return {
        "case_id": "HIL-04.6-FORCE-STOP-RELAUNCH",
        "status": "PASS" if passed else "FAIL",
        "first_map_ms": live["first_map_ms"],
        "old_pid": old_pid,
        "pid_after_force_stop": pid_after_force or "NONE",
        "new_pid_after_relaunch": new_pid,
        "sockets_before_relaunch": socks_before_relaunch,
        "no_established_socket_before_relaunch": no_est_before_relaunch,
        "socket_cleanup": force_cleanup,
        "post_relaunch_verification": checks,
        "screenshots": live["screenshots"],
    }


def run_synthetic_replay_regression(base, target_ip: str) -> dict[str, Any]:
    pre_socks = read_tcp_port9999_entries(base)
    win_socks = check_windows_port9999_clear(target_ip)
    if pre_socks or win_socks:
        raise RuntimeError(f"Live socket still open before synthetic replay: win={win_socks} android={pre_socks}")

    ensure_on_map_viewer(base)
    ensure_element_visible(base, button_label="Play Replay", prefer_direction="up")
    root0 = base.dump_ui()
    play_btn, play_en = find_target_node(root0, button_label="Play Replay")
    pause_btn0, _ = find_target_node(root0, button_label="Pause Replay")
    if play_btn is None or not play_en or pause_btn0 is None:
        raise RuntimeError("Play Replay / Pause Replay controls not found")

    # Play Replay -> capture PLAYING mid-flight inside single shell if 160ms window caught, then verify top card
    px, py = base.get_node_center(play_btn)
    base.tap_node(play_btn)
    socks_during_play = read_tcp_port9999_entries(base)
    time.sleep(1.5)
    ensure_element_visible(base, text="SYNTHETIC REPLAY", prefer_direction="up")
    st_end_play = base.parse_map_status(base.dump_ui())
    s_top_png = Path(base.take_screenshot("r2_replay_top.png")).name

    # Test mid-stream Pause Replay & Resume Replay within ~0.9s (strictly < 10s staleAfterMs deadline)
    ensure_element_visible(base, button_label="Restart Replay", prefer_direction="down")
    root_rst = base.dump_ui()
    geom_rst = inspect_scroll_geometry(base, root_rst)
    restart_btn, restart_en = find_target_node(root_rst, button_label="Restart Replay")
    pause_btn, _ = find_target_node(root_rst, button_label="Pause Replay")
    assert restart_btn is not None and restart_en and pause_btn is not None
    rx, ry = base.get_node_center(restart_btn)
    pax, pay = base.get_node_center(pause_btn)
    sx, sy_top, sy_bot = geom_rst["safe_drag_x"], geom_rst["safe_drag_y_top"], geom_rst["safe_drag_y_bot"]

    # Try capturing PLAYING (SYNTHETIC REPLAY — NOT LIVE) by scrolling just enough so badge+Restart are visible or quick dump
    play_xml = base.run_adb(
        ["shell", f"input tap {rx} {ry} && sleep 0.04 && uiautomator dump /data/local/tmp/replay_mid.xml >/dev/null && cat /data/local/tmp/replay_mid.xml && rm -f /data/local/tmp/replay_mid.xml"],
        check=False,
    )
    st_mid_play_dump = base.parse_map_status(ET.fromstring(play_xml)) if "<hierarchy" in play_xml else None
    time.sleep(0.5)

    # Single-shell Restart -> Pause -> ScrollUp -> Dump (< 1.2s total, avoiding 10s STALE transition)
    paused_xml = base.run_adb(
        [
            "shell",
            f"input tap {rx} {ry} && input tap {pax} {pay} && sleep 0.25 && "
            f"input swipe {sx} {sy_top} {sx} {sy_bot} 220 && sleep 0.35 && "
            f"uiautomator dump /data/local/tmp/replay_paused.xml >/dev/null && cat /data/local/tmp/replay_paused.xml && rm -f /data/local/tmp/replay_paused.xml",
        ],
        check=False,
    )
    st_paused = base.parse_map_status(ET.fromstring(paused_xml)) if "<hierarchy" in paused_xml else base.parse_map_status(base.dump_ui())
    if st_paused["source_badge"] != "SYNTHETIC REPLAY":
        ensure_element_visible(base, status_card=True, prefer_direction="up")
        st_paused = base.parse_map_status(base.dump_ui())
    paused_observed = st_paused["connection_state_label"] == "PAUSED (SYNTHETIC REPLAY)"
    s_paused_png = Path(base.take_screenshot("r2_replay_paused_top.png")).name

    resumed_observed = False
    st_resumed_end = st_end_play
    ensure_element_visible(base, button_label="Resume Replay", prefer_direction="down")
    resume_btn, resume_en = find_target_node(base.dump_ui(), button_label="Resume Replay")
    if resume_btn is not None and resume_en:
        base.tap_node(resume_btn)
        time.sleep(1.0)
        ensure_element_visible(base, status_card=True, prefer_direction="up")
        st_resumed_end = base.parse_map_status(base.dump_ui())
        resumed_observed = st_resumed_end["source_badge"] == "SYNTHETIC REPLAY" and (st_resumed_end["map_count"] or 0) == 4

    # Scroll safely to MapCanvas and verify Zoom+, Pan+, Reset View
    ensure_element_visible(base, canvas=True, prefer_direction="down")
    _, c_node, _, scroll_trace = ensure_element_visible(base, button_label="Reset View", prefer_direction="down")
    st_canvas0 = base.parse_map_status(base.dump_ui())

    z_btn, z_en = find_target_node(base.dump_ui(), button_label="Zoom +")
    assert z_btn is not None and z_en
    base.tap_node(z_btn)
    time.sleep(0.25)
    st_zoomed = base.parse_map_status(base.dump_ui())

    p_btn, p_en = find_target_node(base.dump_ui(), button_label="Pan +")
    assert p_btn is not None and p_en
    base.tap_node(p_btn)
    time.sleep(0.25)
    st_panned = base.parse_map_status(base.dump_ui())

    r_btn, r_en = find_target_node(base.dump_ui(), button_label="Reset View")
    assert r_btn is not None and r_en
    base.tap_node(r_btn)
    time.sleep(0.25)
    st_reset = base.parse_map_status(base.dump_ui())
    s_canvas_png = Path(base.take_screenshot("r2_replay_canvas.png")).name

    # Scroll safely up to Restart Replay, tap it, then scroll to top StatusTruthfulnessCard to check 4 maps
    ensure_element_visible(base, button_label="Restart Replay", prefer_direction="up")
    restart_btn2, restart_en2 = find_target_node(base.dump_ui(), button_label="Restart Replay")
    assert restart_btn2 is not None and restart_en2
    base.tap_node(restart_btn2)
    time.sleep(1.5)
    ensure_element_visible(base, text="SYNTHETIC REPLAY", prefer_direction="up")
    st_restart_final = base.parse_map_status(base.dump_ui())
    socks_after_replay = read_tcp_port9999_entries(base)

    # Check unsupported robot controls disabled while scrolling down once if needed
    ensure_element_visible(base, button_label="Clean — UNSUPPORTED", prefer_direction="down", max_swipes=7, ignore_scroll_bounds=True)
    unsup_root = base.dump_ui()
    unsup_states = {}
    for b_lbl in (
        "Clean — UNSUPPORTED",
        "Robot Pause — UNSUPPORTED",
        "Robot Resume — UNSUPPORTED",
        "Dock — UNSUPPORTED",
        "Locate — UNSUPPORTED",
    ):
        bn, ben = find_target_node(unsup_root, button_label=b_lbl)
        unsup_states[b_lbl] = {"present": bn is not None, "enabled": ben}

    # Return scroll cleanly to top StatusTruthfulnessCard
    ensure_element_visible(base, text="SYNTHETIC REPLAY", prefer_direction="up")

    passed = (
        st_end_play["source_badge"] == "SYNTHETIC REPLAY"
        and paused_observed
        and resumed_observed
        and (st_end_play["map_count"] or 0) == 4
        and "Local HOSLAM map raster" in st_canvas0["canvas_desc"]
        and st_zoomed["viewport_label"] == "Zoom: 1.5x | Pan: (0, 0)"
        and st_panned["viewport_label"] == "Zoom: 1.5x | Pan: (24, 0)"
        and st_reset["viewport_label"] == "Zoom: 1.0x | Pan: (0, 0)"
        and st_restart_final["source_badge"] == "SYNTHETIC REPLAY"
        and (st_restart_final["map_count"] or 0) == 4
        and len(socks_during_play) == 0
        and len(socks_after_replay) == 0
        and all(v["present"] and not v["enabled"] for v in unsup_states.values())
    )
    return {
        "gate": "L05_R2_SYNTHETIC_REPLAY_REGRESSION",
        "status": "PASS" if passed else "FAIL",
        "pre_sockets_port9999": pre_socks,
        "mid_play_dump_state": st_mid_play_dump["connection_state_label"] if st_mid_play_dump else None,
        "pause_observed": paused_observed,
        "paused_state": st_paused,
        "resumed_observed": resumed_observed,
        "resumed_end_state": st_resumed_end,
        "end_play_state": st_end_play,
        "viewport_checks": {
            "initial": st_canvas0["viewport_label"],
            "after_zoom_in": st_zoomed["viewport_label"],
            "after_pan_right": st_panned["viewport_label"],
            "after_reset": st_reset["viewport_label"],
        },
        "canvas_desc": st_canvas0["canvas_desc"],
        "restart_final_state": st_restart_final["connection_state_label"],
        "restart_final_maps": st_restart_final["map_count"],
        "unsupported_buttons": unsup_states,
        "sockets_during_play": socks_during_play,
        "sockets_after_replay": socks_after_replay,
        "scroll_trace": scroll_trace,
        "screenshots": {"top": s_top_png, "paused": s_paused_png, "canvas": s_canvas_png},
    }


def collect_privacy_audit(base, target_ip: str, label: str, log_filename: str) -> dict[str, Any]:
    ip_out = base.run_adb(["shell", "ip -4 -o addr show dev wlan0"], check=False)
    m = re.search(r"inet\s+(\d+\.\d+\.\d+\.\d+)/", ip_out)
    phone_ip = m.group(1) if m else None
    pid = base.run_adb(["shell", f"pidof {PACKAGE}"], check=False).strip()

    sandbox_ls = base.run_adb(["shell", f"run-as {PACKAGE} ls -la files shared_prefs cache databases no_backup 2>&1 || true"], check=False)
    prefs_proc = subprocess.run(
        ["adb", "-s", SERIAL, "shell", f"run-as {PACKAGE} sh -c 'for f in shared_prefs/*.xml files/*; do [ -f \"$f\" ] && echo ===$f=== && cat \"$f\" 2>/dev/null || true; done'"],
        capture_output=True,
        check=False,
    )
    prefs_raw_bytes = prefs_proc.stdout
    prefs_dump = prefs_raw_bytes.decode("utf-8", errors="replace")
    log_proc = subprocess.run(
        ["adb", "-s", SERIAL, "shell", "logcat -d -v threadtime"],
        capture_output=True,
        check=False,
    )
    raw_logcat = log_proc.stdout.decode("utf-8", errors="replace")

    log_path = LOGS_DIR / log_filename
    log_path.parent.mkdir(parents=True, exist_ok=True)
    log_path.write_text(raw_logcat, encoding="utf-8")

    # Scan ONLY com.weback.robot.local PID + app-specific tags (avoid scanning unrelated system/Samsung/WhatsApp apps)
    app_lines = []
    for line in raw_logcat.splitlines():
        if (pid and f" {pid} " in line) or any(
            t in line for t in ("com.weback.robot.local", "ReceiveOnlyTcp", "MapViewModel", "LocalMap", "LocalDiag", "TcpSource")
        ):
            app_lines.append(line)

    joined_app_logs = "\n".join(app_lines)
    joined_sandbox = sandbox_ls + "\n" + prefs_dump

    def count_hits(pattern: str, text: str) -> int:
        return len(re.findall(pattern, text, flags=re.IGNORECASE))

    leak_counts = {
        "confirmed_robot_ip_in_app_logs": count_hits(re.escape(target_ip), joined_app_logs),
        "phone_lan_ip_in_app_logs": count_hits(re.escape(phone_ip), joined_app_logs) if phone_ip else 0,
        "port_9999_in_app_logs": count_hits(r":9999\b", joined_app_logs),
        "hoslam_magic_in_app_logs": count_hits(r"hoslmap|hoslcac|hosltraj", joined_app_logs),
        "socket_exception_urls_in_app_logs": count_hits(r"ConnectException|SocketException|UnknownHost", joined_app_logs),
        "credentials_tokens_or_ssid_in_app_logs": count_hits(r"Bearer\s+|Authorization:|wifi_ssid|bssid", joined_app_logs),
        "confirmed_robot_ip_in_sandbox": count_hits(re.escape(target_ip), joined_sandbox) + (1 if target_ip.encode() in prefs_raw_bytes else 0),
        "phone_lan_ip_in_sandbox": (count_hits(re.escape(phone_ip), joined_sandbox) + (1 if phone_ip.encode() in prefs_raw_bytes else 0)) if phone_ip else 0,
        "hoslam_magic_in_sandbox": count_hits(r"hoslmap|hoslcac|hosltraj", joined_sandbox),
    }
    passed = all(v == 0 for v in leak_counts.values())
    return {
        "audit_label": label,
        "timestamp_utc": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
        "audited_pid": pid,
        "app_log_line_count": len(app_lines),
        "total_logcat_line_count": len(raw_logcat.splitlines()),
        "sandbox_ls_excerpt": [sanitize_text(line, target_ip, phone_ip) for line in sandbox_ls.splitlines()[:40]],
        "leak_scan_counts": leak_counts,
        "in_memory_logger_limitation": "In-memory LocalDiagnosticLogger cannot be read externally via IPC; verified structurally via unit/redaction tests and zero external leakage.",
        "verdict": "PASS" if passed else "FAIL",
    }


def save_json(path: Path, payload: Any) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(payload, indent=2) + "\n", encoding="utf-8")


def main() -> int:
    parser = argparse.ArgumentParser(description="Stage L05-R2 Hardware Acceptance Runner")
    parser.add_argument("--target", required=True, help="Owner-confirmed RFC1918 IPv4")
    parser.add_argument(
        "--step",
        required=True,
        choices=[
            "check_scroll_only",
            "batch1_stop_and_recovery",
            "batch2_lifecycle",
            "privacy_only",
            "hil04_2_only",
            "hil04_6_only",
            "replay_and_post_privacy",
            "batch3_force_replay_privacy",
        ],
    )
    args = parser.parse_args()
    base = load_base()

    RAW_PRIVATE_DIR.mkdir(parents=True, exist_ok=True)
    TEST_RESULTS_DIR.mkdir(parents=True, exist_ok=True)
    LOGS_DIR.mkdir(parents=True, exist_ok=True)

    if args.step == "check_scroll_only":
        ensure_on_map_viewer(base)
        geom = inspect_scroll_geometry(base, base.dump_ui())
        print(json.dumps({"scroll_geometry": geom}, indent=2))
        return 0

    if args.step == "privacy_only":
        p_pre_force = collect_privacy_audit(base, args.target, "post_actual_map_before_force_stop", "r2_post_map_pre_force_logcat.txt")
        save_json(TEST_RESULTS_DIR / "r2_privacy_pre_force.json", p_pre_force)
        print(json.dumps(p_pre_force, indent=2))
        return 0

    if args.step == "hil04_2_only":
        c2 = case_hil04_2_background_home(base, args.target)
        save_json(TEST_RESULTS_DIR / "r2_hil04_2_background_verified.json", c2)
        print(json.dumps({"hil04_2_verified": c2["status"]}, indent=2))
        return 0

    if args.step == "hil04_6_only":
        c6 = case_hil04_6_force_stop_relaunch(base, args.target)
        save_json(TEST_RESULTS_DIR / "r2_hil04_6_force_stop_verified.json", c6)
        print(json.dumps({"hil04_6_verified": c6["status"]}, indent=2))
        return 0

    if args.step == "replay_and_post_privacy":
        rep = run_synthetic_replay_regression(base, args.target)
        save_json(TEST_RESULTS_DIR / "r2_synthetic_replay_verified.json", rep)
        p_post = collect_privacy_audit(base, args.target, "post_force_stop_and_replay_verified", "r2_post_relaunch_verified_logcat.txt")
        save_json(TEST_RESULTS_DIR / "r2_privacy_post_relaunch_verified.json", p_post)
        print(json.dumps({"replay_verified": rep["status"], "privacy_post": p_post["verdict"]}, indent=2))
        return 0

    if args.step == "batch1_stop_and_recovery":
        base.run_adb(["shell", "logcat", "-c"], check=False)
        c1 = case_hil04_1_stop_live(base, args.target)
        save_json(TEST_RESULTS_DIR / "r2_hil04_1_stop_live.json", c1)
        c2 = case_hil05_second_session_recovery(base, args.target, c1)
        save_json(TEST_RESULTS_DIR / "r2_hil05_recovery.json", c2)
        print(json.dumps({"hil04_1": c1["status"], "hil05": c2["status"]}, indent=2))
        return 0

    if args.step == "batch2_lifecycle":
        c2 = case_hil04_2_background_home(base, args.target)
        save_json(TEST_RESULTS_DIR / "r2_hil04_2_background.json", c2)
        c3 = case_hil04_3_rotation(base, args.target)
        save_json(TEST_RESULTS_DIR / "r2_hil04_3_rotation.json", c3)
        c4 = case_hil04_4_system_back(base, args.target)
        save_json(TEST_RESULTS_DIR / "r2_hil04_4_system_back.json", c4)
        c5 = case_hil04_5_back_to_simulator(base, args.target)
        save_json(TEST_RESULTS_DIR / "r2_hil04_5_back_to_sim.json", c5)
        p_pre_force = collect_privacy_audit(base, args.target, "post_actual_map_before_force_stop", "r2_post_map_pre_force_logcat.txt")
        save_json(TEST_RESULTS_DIR / "r2_privacy_pre_force.json", p_pre_force)
        print(json.dumps({
            "hil04_2": c2["status"],
            "hil04_3": c3["status"],
            "hil04_4": c4["status"],
            "hil04_5": c5["status"],
            "privacy_pre_force": p_pre_force["verdict"],
        }, indent=2))
        return 0

    if args.step == "batch3_force_replay_privacy":
        c6 = case_hil04_6_force_stop_relaunch(base, args.target)
        save_json(TEST_RESULTS_DIR / "r2_hil04_6_force_stop.json", c6)
        rep = run_synthetic_replay_regression(base, args.target)
        save_json(TEST_RESULTS_DIR / "r2_synthetic_replay.json", rep)
        p_post = collect_privacy_audit(base, args.target, "post_force_stop_and_replay", "r2_post_relaunch_logcat.txt")
        save_json(TEST_RESULTS_DIR / "r2_privacy_post_relaunch.json", p_post)
        print(json.dumps({
            "hil04_6": c6["status"],
            "replay": rep["status"],
            "privacy_post": p_post["verdict"],
        }, indent=2))
        return 0

    return 1


if __name__ == "__main__":
    raise SystemExit(main())

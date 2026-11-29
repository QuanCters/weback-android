#!/usr/bin/env python3
"""
Stage L05 Automation Runner
Automates ADB interactions, UI hierarchy inspection, screenshot capture,
and validation assertions for Stage L05 Hardware-in-the-Loop tests (HIL-01..HIL-05).
"""

import argparse
import json
import os
import re
import subprocess
import time
import xml.etree.ElementTree as ET
from dataclasses import dataclass, asdict
from typing import Any, Dict, List, Optional, Tuple

SERIAL = os.environ.get("ADB_SERIAL", "RFCX90EZP3X")
PACKAGE = "com.weback.robot.local"
MAIN_ACTIVITY = f"{PACKAGE}/com.weback.robot.MainActivity"
EVIDENCE_DIR = "/home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a/l05_evidence"

CHAR_TO_KEY = {
    "0": "7", "1": "8", "2": "9", "3": "10", "4": "11",
    "5": "12", "6": "13", "7": "14", "8": "15", "9": "16",
    ".": "56", "/": "76", " ": "62",
    "a": "29", "b": "30", "c": "31", "d": "32", "e": "33",
    "f": "34", "g": "35", "h": "36", "i": "37", "j": "38",
    "k": "39", "l": "40", "m": "41", "n": "42", "o": "43",
    "p": "44", "q": "45", "r": "46", "s": "47", "t": "48",
    "u": "49", "v": "50", "w": "51", "x": "52", "y": "53", "z": "54"
}

def run_adb(cmd: List[str], check: bool = True, retries: int = 3) -> str:
    full_cmd = ["adb", "-s", SERIAL] + cmd
    for attempt in range(retries + 1):
        res = subprocess.run(full_cmd, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
        if res.returncode == 0:
            return res.stdout.strip()
        err_lower = res.stderr.lower()
        if "device" in err_lower and ("not found" in err_lower or "offline" in err_lower):
            time.sleep(1.0)
            subprocess.run(["adb", "start-server"], stdout=subprocess.PIPE, stderr=subprocess.PIPE)
            time.sleep(1.0)
            continue
        if attempt < retries:
            time.sleep(0.5)
            continue
        if check:
            raise RuntimeError(f"ADB command failed: {' '.join(full_cmd)}\nStderr: {res.stderr}")
    return res.stdout.strip()

def dump_ui(retries: int = 5) -> ET.Element:
    remote_dump = "/data/local/tmp/l05_ui_dump.xml"
    for attempt in range(retries):
        try:
            time.sleep(0.3)
            run_adb(["shell", "rm", "-f", remote_dump], check=False)
            run_adb(["shell", "uiautomator", "dump", remote_dump], check=False)
            xml_str = run_adb(["shell", "cat", remote_dump], check=False)
            if "<hierarchy" in xml_str and "</hierarchy>" in xml_str:
                if "com.android.systemui" in xml_str and "com.weback.robot.local" not in xml_str:
                    run_adb(["shell", "cmd", "statusbar", "collapse"], check=False)
                    run_adb(["shell", "am", "start", "-n", MAIN_ACTIVITY], check=False)
                    time.sleep(0.5)
                    continue
                return ET.fromstring(xml_str)
        except Exception:
            time.sleep(0.5)
    time.sleep(1.0)
    run_adb(["shell", "cmd", "statusbar", "collapse"], check=False)
    run_adb(["shell", "am", "start", "-n", MAIN_ACTIVITY], check=False)
    time.sleep(0.5)
    run_adb(["shell", "uiautomator", "dump", remote_dump])
    xml_str = run_adb(["shell", "cat", remote_dump])
    return ET.fromstring(xml_str)

def ensure_on_map_screen():
    run_adb(["shell", "cmd", "statusbar", "collapse"], check=False)
    root = dump_ui()
    if find_node(root, text="Local Read-Only Map Viewer") is not None:
        return
    btn = find_node(root, text="Local Map Replay Viewer (Offline)")
    if btn is None:
        run_adb(["shell", "input", "swipe", "540", "1800", "540", "1000", "300"])
        time.sleep(0.5)
        root = dump_ui()
        btn = find_node(root, text="Local Map Replay Viewer (Offline)")
    if btn is not None:
        tap_node(btn)
        time.sleep(0.5)

def take_screenshot(filename: str) -> str:
    remote_path = f"/data/local/tmp/{filename}"
    local_path = os.path.join(EVIDENCE_DIR, "raw_private", filename)
    run_adb(["shell", "screencap", "-p", remote_path])
    run_adb(["pull", remote_path, local_path])
    run_adb(["shell", "rm", "-f", remote_path], check=False)
    return local_path

def find_node(root: ET.Element, **kwargs) -> Optional[ET.Element]:
    for node in root.iter():
        match = True
        for k, v in kwargs.items():
            if k == "text_contains":
                if v not in node.attrib.get("text", ""):
                    match = False
                    break
            elif k == "class_name":
                if node.attrib.get("class") != v:
                    match = False
                    break
            elif node.attrib.get(k) != v:
                match = False
                break
        if match:
            return node
    return None

def get_node_center(node: ET.Element) -> Tuple[int, int]:
    bounds = node.attrib.get("bounds", "")
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", bounds)
    if not m:
        raise ValueError(f"Invalid bounds: {bounds}")
    x1, y1, x2, y2 = map(int, m.groups())
    return ((x1 + x2) // 2, (y1 + y2) // 2)

def tap_node(node: ET.Element):
    cx, cy = get_node_center(node)
    run_adb(["shell", "input", "tap", str(cx), str(cy)])
    time.sleep(0.4)

def hide_keyboard():
    out = run_adb(["shell", "dumpsys", "input_method"], check=False)
    if "mInputShown=true" in out:
        run_adb(["shell", "input", "keyevent", "KEYCODE_BACK"])
        time.sleep(0.4)

def clear_and_type_text(text: str, max_retries: int = 3):
    for attempt in range(max_retries):
        ensure_on_map_screen()
        hide_keyboard()
        root = dump_ui()
        edit_text = find_node(root, class_name="android.widget.EditText")
        if edit_text is None:
            raise RuntimeError("EditText not found on screen")
        
        current_text = edit_text.attrib.get("text", "")
        if current_text == text:
            hide_keyboard()
            return
            
        cx, cy = get_node_center(edit_text)
        
        if text:
            run_adb(["shell", f"CLASSPATH=/data/local/tmp/clip.dex app_process /data/local/tmp Clip \"{text}\""])
            time.sleep(0.15)
            run_adb(["shell", f"input tap {cx} {cy}"])
            time.sleep(0.15)
            run_adb(["shell", "input keycombination 113 29"]) # Ctrl+A
            time.sleep(0.1)
            run_adb(["shell", "input keycombination 113 50"]) # Ctrl+V
        else:
            run_adb(["shell", f"input tap {cx} {cy}"])
            time.sleep(0.15)
            run_adb(["shell", "input keycombination 113 29"]) # Ctrl+A
            time.sleep(0.1)
            run_adb(["shell", "input keyevent 67"]) # DEL
            
        time.sleep(0.2)
        hide_keyboard()
        time.sleep(0.2)
        
        check_root = dump_ui()
        chk = find_node(check_root, class_name="android.widget.EditText")
        if chk is not None and chk.attrib.get("text", "") == text:
            return
    raise RuntimeError(f"Failed to enter exact text '{text}' after {max_retries} attempts")

def get_state_text(root: ET.Element) -> str:
    for val in ["IDLE", "CONNECTING", "WAITING FOR FIRST MAP", "STREAMING (LIVE)", "DISCONNECTED", "ERROR"]:
        n = find_node(root, text=val)
        if n is not None:
            return val
        n_part = find_node(root, text_contains=val)
        if n_part is not None:
            return n_part.attrib.get("text", val)
    return "UNKNOWN"

def get_connect_live_state(root: Optional[ET.Element] = None) -> Dict[str, any]:
    if root is None:
        root = dump_ui()
    
    cb = find_node(root, class_name="android.widget.CheckBox")
    checkbox_checked = (cb.attrib.get("checked") == "true") if cb is not None else False
    
    btn_parent = None
    for n in root.iter():
        for c in n:
            if c.attrib.get("text") == "Connect Live":
                btn_parent = n
                break
        if btn_parent is not None:
            break
            
    connect_enabled = (btn_parent.attrib.get("enabled") == "true") if btn_parent is not None else False
    current_state = get_state_text(root)
    
    return {
        "checkbox_checked": checkbox_checked,
        "connect_live_enabled": connect_enabled,
        "current_state": current_state
    }

def toggle_consent_checkbox(target_checked: bool):
    hide_keyboard()
    root = dump_ui()
    cb = find_node(root, class_name="android.widget.CheckBox")
    if cb is None:
        raise RuntimeError("Consent CheckBox not found on screen")
    current = (cb.attrib.get("checked") == "true")
    if current != target_checked:
        tap_node(cb)
        time.sleep(0.4)

@dataclass
class TestResult:
    test_id: str
    criterion: str
    description: str
    status: str
    expected: str
    observed: str
    evidence: str

def run_hil_01() -> List[TestResult]:
    results = []
    print("=== Starting HIL-01 Test Execution ===")
    run_adb(["push", "/tmp/clip/classes.dex", "/data/local/tmp/clip.dex"], check=False)
    run_adb(["shell", "settings", "put", "secure", "selected_input_method_subtype", "65537"], check=False)
    run_adb(["shell", "ime", "set", "com.samsung.android.honeyboard/.service.HoneyBoardService", "65537"], check=False)
    ensure_on_map_screen()
    
    s_initial = take_screenshot("hil_01_initial_state.png")
    root = dump_ui()
    
    # 1. Initial State verification
    init_state = get_connect_live_state(root)
    badge = find_node(root, text="LOCAL READ-ONLY")
    warning = find_node(root, text_contains="unauthenticated and unencrypted")
    trust_notice = find_node(root, text_contains="Android INTERNET permission")
    
    p1_pass = (
        badge is not None and
        init_state["current_state"] == "IDLE" and
        not init_state["connect_live_enabled"] and
        not init_state["checkbox_checked"] and
        warning is not None and
        trust_notice is not None
    )
    results.append(TestResult(
        test_id="HIL-01.1-INITIAL-STATE",
        criterion="AC-510.2 / REQ-LOCAL-507",
        description="Verify initial IDLE, LOCAL READ-ONLY, unauthenticated LAN warning, and Connect Live disabled",
        status="PASS" if p1_pass else "FAIL",
        expected="IDLE, LOCAL READ-ONLY badge, Connect Live disabled, warning visible",
        observed=f"state={init_state['current_state']}, badge={badge is not None}, connect_enabled={init_state['connect_live_enabled']}, warning={warning is not None}",
        evidence=s_initial
    ))
    
    # 2. Negative Endpoint Validation Cases
    invalid_inputs = [
        ("EMPTY", ""),
        ("PUBLIC_DNS", "8.8.8.8"),
        ("LOOPBACK", "127.0.0.1"),
        ("LINK_LOCAL", "169.254.1.1"),
        ("CGNAT", "100.64.0.1"),
        ("NETWORK_ADDR", "192.168.1.0"),
        ("BROADCAST_ADDR", "192.168.1.255"),
        ("HOSTNAME", "example.com"),
        ("IPV6", "2001:db8::1"),
        ("IPV4_MAPPED_IPV6", "::ffff:192.168.1.252"),
        ("LEADING_ZERO", "192.168.01.252"),
        ("WHITESPACE", " 192.168.1.252 "),
        ("WITH_PORT", "192.168.1.252:9999"),
        ("URL_FORMAT", "http://192.168.1.252:9999")
    ]
    
    for case_name, inp in invalid_inputs:
        print(f"Testing invalid input {case_name}: {inp}")
        clear_and_type_text(inp)
        st = get_connect_live_state()
        toggle_consent_checkbox(True)
        st_after_cb = get_connect_live_state()
        
        passed = (not st["connect_live_enabled"]) and (not st_after_cb["connect_live_enabled"])
        results.append(TestResult(
            test_id=f"HIL-01.2-INVALID-{case_name}",
            criterion="AC-507.2 / REQ-LOCAL-507",
            description=f"Verify invalid input '{inp}' keeps Connect Live disabled regardless of consent",
            status="PASS" if passed else "FAIL",
            expected="Connect Live disabled (enabled=false)",
            observed=f"connect_live_enabled={st_after_cb['connect_live_enabled']}",
            evidence="ui_dump_validation"
        ))
        toggle_consent_checkbox(False)
        
    # 3. Consent State Invalidation and Reset Workflow
    print("Testing consent workflow...")
    target_ip = "192.168.1.252"
    clear_and_type_text(target_ip)
    
    # Step A: Target set, consent unchecked -> disabled
    st_a = get_connect_live_state()
    pass_a = (not st_a["connect_live_enabled"]) and (not st_a["checkbox_checked"])
    results.append(TestResult(
        test_id="HIL-01.3-CONSENT-REQUIRED",
        criterion="AC-507.1 / REQ-LOCAL-507",
        description="Verify valid target requires explicit consent checkbox before enabling Connect Live",
        status="PASS" if pass_a else "FAIL",
        expected="checkbox=false, connect_live=false",
        observed=f"checkbox={st_a['checkbox_checked']}, connect_live={st_a['connect_live_enabled']}",
        evidence="ui_state_check"
    ))
    
    # Step B: Check consent -> enabled
    toggle_consent_checkbox(True)
    st_b = get_connect_live_state()
    s_consent = take_screenshot("hil_01_consent_enabled.png")
    pass_b = st_b["connect_live_enabled"] and st_b["checkbox_checked"]
    results.append(TestResult(
        test_id="HIL-01.4-CONSENT-ENABLED",
        criterion="AC-507.1 / REQ-LOCAL-507",
        description="Verify checking consent checkbox enables Connect Live button for valid target",
        status="PASS" if pass_b else "FAIL",
        expected="checkbox=true, connect_live=true",
        observed=f"checkbox={st_b['checkbox_checked']}, connect_live={st_b['connect_live_enabled']}",
        evidence=s_consent
    ))
    
    # Step C: Change target -> consent invalidated
    clear_and_type_text("192.168.1.251")
    st_c = get_connect_live_state()
    pass_c = not st_c["connect_live_enabled"]
    results.append(TestResult(
        test_id="HIL-01.5-TARGET-CHANGE-INVALIDATION",
        criterion="AC-507.1 / REQ-LOCAL-507",
        description="Verify modifying target IP immediately invalidates prior consent and disables Connect Live",
        status="PASS" if pass_c else "FAIL",
        expected="connect_live=false, consent invalidated",
        observed=f"connect_live={st_c['connect_live_enabled']}, checkbox={st_c['checkbox_checked']}",
        evidence="ui_state_check"
    ))
    
    # Step D: Restore target -> fresh consent required
    clear_and_type_text(target_ip)
    st_d = get_connect_live_state()
    pass_d = (not st_d["connect_live_enabled"]) and (not st_d["checkbox_checked"])
    results.append(TestResult(
        test_id="HIL-01.6-FRESH-CONSENT-REQUIRED",
        criterion="AC-507.1 / REQ-LOCAL-507",
        description="Verify restoring authorized target requires fresh consent before re-enabling Connect Live",
        status="PASS" if pass_d else "FAIL",
        expected="checkbox=false, connect_live=false",
        observed=f"checkbox={st_d['checkbox_checked']}, connect_live={st_d['connect_live_enabled']}",
        evidence="ui_state_check"
    ))
    
    # Step E: Background/Foreground consent reset
    toggle_consent_checkbox(True)
    st_e_before = get_connect_live_state()
    # Send app to background
    run_adb(["shell", "input", "keyevent", "KEYCODE_HOME"])
    time.sleep(1.0)
    # Bring app back to foreground
    run_adb(["shell", "am", "start", "-n", MAIN_ACTIVITY])
    time.sleep(1.0)
    ensure_on_map_screen()
    st_e_after = get_connect_live_state()
    s_bg_reset = take_screenshot("hil_01_bg_consent_reset.png")
    pass_e = (not st_e_after["connect_live_enabled"]) and (not st_e_after["checkbox_checked"])
    results.append(TestResult(
        test_id="HIL-01.7-BACKGROUND-CONSENT-RESET",
        criterion="AC-508.1 / REQ-LOCAL-508",
        description="Verify backgrounding app clears uncommitted consent and resets checkbox",
        status="PASS" if pass_e else "FAIL",
        expected="After foregrounding: checkbox=false, connect_live=false",
        observed=f"before={st_e_before['checkbox_checked']}, after_chk={st_e_after['checkbox_checked']}, after_conn={st_e_after['connect_live_enabled']}",
        evidence=s_bg_reset
    ))
    
    # 4. Inspect unsupported robot control buttons on MapScreen
    # Scroll down to reveal unsupported capabilities card and all 5 buttons
    run_adb(["shell", "input", "swipe", "540", "1600", "540", "400", "300"])
    time.sleep(0.4)
    run_adb(["shell", "input", "swipe", "540", "1600", "540", "400", "300"])
    time.sleep(0.5)
    unsupported_root = dump_ui()
    s_unsupported = take_screenshot("hil_01_unsupported_controls.png")
    
    btn_names = [
        "Clean — UNSUPPORTED",
        "Robot Pause — UNSUPPORTED",
        "Robot Resume — UNSUPPORTED",
        "Dock — UNSUPPORTED",
        "Locate — UNSUPPORTED"
    ]
    
    all_disabled = True
    observed_buttons = []
    for b_name in btn_names:
        btn_txt_node = find_node(unsupported_root, text=b_name)
        if btn_txt_node is not None:
            parent_enabled = None
            for p in unsupported_root.iter():
                for c in p:
                    if c.attrib.get("text") == b_name:
                        parent_enabled = (p.attrib.get("enabled") == "true")
                        break
                if parent_enabled is not None:
                    break
            is_dis = (parent_enabled is False)
            observed_buttons.append(f"{b_name}(disabled={is_dis})")
            if not is_dis:
                all_disabled = False
        else:
            observed_buttons.append(f"{b_name}(not_found)")
            all_disabled = False
            
    results.append(TestResult(
        test_id="HIL-01.8-UNSUPPORTED-CONTROLS-DISABLED",
        criterion="AC-510.1 / REQ-LOCAL-510",
        description="Verify physical robot control buttons on MapScreen remain disabled and labeled UNSUPPORTED",
        status="PASS" if all_disabled else "FAIL",
        expected="All 5 robot control buttons disabled (enabled=false) and labeled UNSUPPORTED",
        observed="; ".join(observed_buttons),
        evidence=s_unsupported
    ))
    
    # Clean up: scroll back up to initial view and clear text
    run_adb(["shell", "input", "swipe", "540", "400", "540", "1600", "300"])
    time.sleep(0.3)
    run_adb(["shell", "input", "swipe", "540", "400", "540", "1600", "300"])
    time.sleep(0.5)
    clear_and_type_text("")
    
    print("=== HIL-01 Completed ===")
    return results


def scroll_map_screen(direction: str = "down", swipes: int = 1):
    root = dump_ui()
    sv = find_node(root, class_name="android.widget.ScrollView")
    if sv is not None:
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", sv.attrib.get("bounds", ""))
        if m:
            x1, y1, x2, y2 = map(int, m.groups())
            cx = (x1 + x2) // 2
            top_y = y1 + max(120, (y2 - y1) // 6)
            bot_y = y2 - max(120, (y2 - y1) // 6)
        else:
            cx, top_y, bot_y = 540, 450, 1600
    else:
        cx, top_y, bot_y = 540, 450, 1600

    for _ in range(swipes):
        if direction == "down":
            run_adb(["shell", "input", "swipe", str(cx), str(bot_y), str(cx), str(top_y), "300"])
        else:
            run_adb(["shell", "input", "swipe", str(cx), str(top_y), str(cx), str(bot_y), "300"])
        time.sleep(0.35)


def scroll_to_top():
    # Repeatedly swipe up safely to ensure resting top position
    scroll_map_screen("up", swipes=3)


def find_button_info(root: ET.Element, label: str) -> Tuple[Optional[ET.Element], bool]:
    for n in root.iter():
        for c in n:
            if c.attrib.get("text") == label:
                return (n, n.attrib.get("enabled") == "true")
    return (None, False)


def tap_button_by_text(label: str, max_scroll_down: int = 2) -> bool:
    for _ in range(max_scroll_down + 1):
        root = dump_ui()
        parent, enabled = find_button_info(root, label)
        if parent is not None and enabled:
            tap_node(parent)
            return True
        if parent is not None and not enabled:
            return False
        scroll_map_screen("down", swipes=1)
    return False


def parse_map_status(root: ET.Element) -> Dict[str, Any]:
    texts = [n.attrib.get("text", "") for n in root.iter() if n.attrib.get("text")]
    descs = [n.attrib.get("content-desc", "") for n in root.iter() if n.attrib.get("content-desc")]

    a11y_summary = ""
    for t in texts:
        if ("LOCAL READ-ONLY," in t or "SYNTHETIC REPLAY," in t) and "Maps:" in t:
            a11y_summary = t
            break

    source_badge = "UNKNOWN"
    for t in texts:
        if t in ("LOCAL READ-ONLY", "SYNTHETIC REPLAY"):
            source_badge = t
            break

    state_prefixes = (
        "IDLE",
        "CONNECTING",
        "WAITING FOR FIRST MAP",
        "STREAMING (LIVE)",
        "STALE",
        "DISCONNECTED",
        "ERROR",
        "PLAYING (SYNTHETIC REPLAY",
        "PAUSED (SYNTHETIC REPLAY",
    )
    connection_state_label = "UNKNOWN"
    for t in texts:
        if t == a11y_summary:
            continue
        if t in ("LOCAL READ-ONLY", "SYNTHETIC REPLAY"):
            continue
        if any(t == p or t.startswith(p) for p in state_prefixes):
            connection_state_label = t
            break

    acceptance_label = ""
    for t in texts:
        if t == a11y_summary:
            continue
        if (
            t.startswith("Accepted (")
            or t.startswith("Map View Failed")
            or t.startswith("Map View Not Accepted")
            or t == "Awaiting first valid map"
        ):
            acceptance_label = t
            break

    age_label = ""
    age_ms = None
    for t in texts:
        if t.startswith("Map Age: "):
            age_label = t
            m_age = re.search(r"Map Age:\s*(\d+)\s*ms", t)
            if m_age:
                age_ms = int(m_age.group(1))
            break

    counters_label = ""
    map_count = aux_count = traj_count = None
    for t in texts:
        if t.startswith("Maps: "):
            counters_label = t
            m_cnt = re.search(r"Maps:\s*(\d+)\s*\|\s*Aux:\s*(\d+)\s*\|\s*Trajectory.*?:\s*(\d+)", t)
            if m_cnt:
                map_count = int(m_cnt.group(1))
                aux_count = int(m_cnt.group(2))
                traj_count = int(m_cnt.group(3))
            break

    map_width = map_height = frame_generation = None
    m_gen = re.search(r"Map\s+(\d+)x(\d+),\s*generation\s+(\d+)", a11y_summary)
    if m_gen:
        map_width = int(m_gen.group(1))
        map_height = int(m_gen.group(2))
        frame_generation = int(m_gen.group(3))

    viewport_label = ""
    for t in texts:
        if t.startswith("Zoom: "):
            viewport_label = t
            break

    canvas_desc = ""
    for d in descs:
        if d.startswith("Local HOSLAM map raster") or d == "No valid map raster received":
            canvas_desc = d
            break

    cb = find_node(root, class_name="android.widget.CheckBox")
    checkbox_checked = (cb.attrib.get("checked") == "true") if cb is not None else False
    edit = find_node(root, class_name="android.widget.EditText")
    edit_text = edit.attrib.get("text", "") if edit is not None else ""

    _, connect_enabled = find_button_info(root, "Connect Live")
    _, reconnect_enabled = find_button_info(root, "Reconnect")
    _, stop_enabled = find_button_info(root, "Stop Live")
    _, play_enabled = find_button_info(root, "Play Replay")
    _, resume_enabled = find_button_info(root, "Resume Replay")
    _, pause_enabled = find_button_info(root, "Pause Replay")
    _, restart_enabled = find_button_info(root, "Restart Replay")

    return {
        "source_badge": source_badge,
        "connection_state_label": connection_state_label,
        "acceptance_label": acceptance_label,
        "age_label": age_label,
        "map_age_ms": age_ms,
        "counters_label": counters_label,
        "map_count": map_count,
        "aux_count": aux_count,
        "traj_count": traj_count,
        "map_width": map_width,
        "map_height": map_height,
        "frame_generation": frame_generation,
        "a11y_summary": a11y_summary,
        "viewport_label": viewport_label,
        "canvas_desc": canvas_desc,
        "checkbox_checked": checkbox_checked,
        "has_target_input": bool(edit_text),
        "connect_enabled": connect_enabled,
        "reconnect_enabled": reconnect_enabled,
        "stop_enabled": stop_enabled,
        "play_enabled": play_enabled,
        "resume_enabled": resume_enabled,
        "pause_enabled": pause_enabled,
        "restart_enabled": restart_enabled,
    }


def read_proc_net_tcp_port9999() -> List[Dict[str, str]]:
    out = run_adb(["shell", "grep -i ':270F' /proc/net/tcp /proc/net/tcp6 2>/dev/null || true"], check=False)
    entries = []
    state_map = {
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
    for line in out.splitlines():
        line = line.strip()
        if not line or ":" not in line:
            continue
        # Remove /proc/net/tcp: prefix if grep matched multiple files
        if line.startswith("/proc/net/"):
            line = line.split(":", 1)[1].strip()
        parts = line.split()
        if len(parts) >= 8:
            st_hex = parts[3].upper()
            entries.append({
                "local_addr_hex": parts[1],
                "rem_addr_hex": parts[2],
                "state_hex": st_hex,
                "state_name": state_map.get(st_hex, "UNKNOWN"),
                "uid": parts[7],
            })
    return entries


def prepare_consented_live_target(target_ip: str):
    run_adb(["shell", "input", "keyevent", "KEYCODE_WAKEUP"], check=False)
    run_adb(["shell", "cmd", "statusbar", "collapse"], check=False)
    run_adb(["push", "/tmp/clip/classes.dex", "/data/local/tmp/clip.dex"], check=False)
    ensure_on_map_screen()
    scroll_to_top()
    clear_and_type_text(target_ip)
    toggle_consent_checkbox(True)
    root = dump_ui()
    st = parse_map_status(root)
    if not (st["checkbox_checked"] and (st["connect_enabled"] or st["reconnect_enabled"])):
        raise RuntimeError(f"Expected consented target ready before live tap, got: {st}")
    return st


def run_hil_02(target_ip: str = "192.168.1.252") -> Dict[str, Any]:
    print("=== Starting HIL-02 Physical Map Reception (Single Non-Retried Session) ===")
    run_adb(["shell", "logcat", "-c"], check=False)
    run_adb(["shell", "input", "keyevent", "KEYCODE_WAKEUP"], check=False)
    ensure_on_map_screen()
    scroll_to_top()

    initial_status = parse_map_status(dump_ui())
    if initial_status["connection_state_label"] != "IDLE":
        # Cleanly stop if leftover replay/state, or fail if active live existed
        if initial_status["stop_enabled"]:
            tap_button_by_text("Stop Live", max_scroll_down=0)
            time.sleep(0.5)
            initial_status = parse_map_status(dump_ui())

    pre_sockets = read_proc_net_tcp_port9999()
    prepare_consented_live_target(target_ip)
    s_pre = take_screenshot("hil_02_pre_connect.png")

    root_before = dump_ui()
    connect_btn, connect_enabled = find_button_info(root_before, "Connect Live")
    if connect_btn is None or not connect_enabled:
        raise RuntimeError("Connect Live button not enabled after manual consent")

    t_start = time.monotonic()
    start_iso = time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())
    tap_node(connect_btn)

    transitions: List[Dict[str, Any]] = []
    seen_states = set()
    first_map_elapsed_ms: Optional[int] = None
    first_streaming_snapshot: Optional[Dict[str, Any]] = None
    live_sockets_observed: List[Dict[str, str]] = []
    terminal_hit = False

    # Poll inside normative 30s first-map deadline (plus 5s connect buffer -> max 38s poll)
    while (time.monotonic() - t_start) < 38.0:
        now_ms = int((time.monotonic() - t_start) * 1000)
        root = dump_ui()
        st = parse_map_status(root)
        label = st["connection_state_label"]
        if label not in seen_states or (
            st["map_count"] is not None
            and transitions
            and st["map_count"] != transitions[-1].get("map_count")
        ):
            seen_states.add(label)
            transitions.append({
                "elapsed_ms": now_ms,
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
            print(f"[{now_ms} ms] state={label} maps={st['map_count']} aux={st['aux_count']} traj={st['traj_count']}")

        if not live_sockets_observed:
            sock = read_proc_net_tcp_port9999()
            if sock:
                live_sockets_observed = sock

        if label == "STREAMING (LIVE)" and (st["map_count"] or 0) >= 1:
            if first_map_elapsed_ms is None:
                first_map_elapsed_ms = now_ms
                first_streaming_snapshot = st
                break

        if label.startswith("DISCONNECTED") or label.startswith("ERROR"):
            terminal_hit = True
            first_streaming_snapshot = st
            break

        time.sleep(0.25)

    result: Dict[str, Any] = {
        "gate": "L05_R1_HIL_02_MAP_RECEPTION",
        "timestamp_start": start_iso,
        "pre_sockets_port9999": pre_sockets,
        "transitions": transitions,
        "live_sockets_observed": live_sockets_observed,
        "first_map_elapsed_ms": first_map_elapsed_ms,
        "terminal_hit_before_map": terminal_hit,
        "automatic_retry_performed": False,
        "screenshots": {
            "pre_connect": s_pre,
        },
    }

    if terminal_hit or first_streaming_snapshot is None or (first_streaming_snapshot.get("map_count") or 0) < 1:
        # Preserve exact terminal state without retry!
        end_elapsed_ms = int((time.monotonic() - t_start) * 1000)
        final_root = dump_ui()
        final_st = parse_map_status(final_root)
        s_term = take_screenshot("hil_02_terminal_failure_state.png")
        result["screenshots"]["terminal_state"] = s_term
        result["final_observed_status"] = final_st
        result["session_duration_ms"] = end_elapsed_ms
        result["post_sockets_port9999"] = read_proc_net_tcp_port9999()
        result["functional_verdict"] = "FAIL"
        return result

    # Streaming active with >= 1 valid MAP! Capture streaming top screenshot
    s_stream_top = take_screenshot("hil_02_streaming_top.png")
    result["screenshots"]["streaming_top"] = s_stream_top

    # Wait briefly (~6s) to observe live frame updates / counters while inside 180s cap
    update_deadline = time.monotonic() + 6.0
    latest_top_st = first_streaming_snapshot
    while time.monotonic() < update_deadline:
        time.sleep(1.5)
        st_u = parse_map_status(dump_ui())
        latest_top_st = st_u
        now_ms = int((time.monotonic() - t_start) * 1000)
        transitions.append({
            "elapsed_ms": now_ms,
            "source_badge": st_u["source_badge"],
            "connection_state_label": st_u["connection_state_label"],
            "acceptance_label": st_u["acceptance_label"],
            "map_count": st_u["map_count"],
            "aux_count": st_u["aux_count"],
            "traj_count": st_u["traj_count"],
            "map_width": st_u["map_width"],
            "map_height": st_u["map_height"],
            "frame_generation": st_u["frame_generation"],
            "map_age_ms": st_u["map_age_ms"],
            "checkbox_checked": st_u["checkbox_checked"],
        })
        if st_u["connection_state_label"].startswith("DISCONNECTED") or st_u["connection_state_label"].startswith("ERROR"):
            break

    # Capture latest socket observation while active
    sock_mid = read_proc_net_tcp_port9999()
    if sock_mid:
        result["mid_session_sockets_port9999"] = sock_mid

    # Scroll down to capture rendered MapCanvas raster and content-desc
    scroll_map_screen("down", swipes=2)
    canvas_root = dump_ui()
    canvas_st = parse_map_status(canvas_root)
    s_canvas = take_screenshot("hil_02_raster_canvas.png")
    result["screenshots"]["raster_canvas"] = s_canvas
    result["canvas_observed_during_live"] = {
        "canvas_desc": canvas_st["canvas_desc"],
        "viewport_label": canvas_st["viewport_label"],
    }

    # Test purely visual Zoom + and Reset View on live raster (optional sanity during HIL-02)
    if tap_button_by_text("Zoom +", max_scroll_down=1):
        time.sleep(0.25)
        zoom_st = parse_map_status(dump_ui())
        result["live_visual_zoom_test"] = zoom_st["viewport_label"]
        tap_button_by_text("Reset View", max_scroll_down=1)
        time.sleep(0.2)

    # Scroll back to top, record latest counters right before stopping
    scroll_to_top()
    pre_stop_st = parse_map_status(dump_ui())
    result["pre_stop_status"] = pre_stop_st

    # Safely tap Stop Live
    if pre_stop_st["stop_enabled"]:
        tap_button_by_text("Stop Live", max_scroll_down=0)
    stop_elapsed_ms = int((time.monotonic() - t_start) * 1000)
    time.sleep(0.8)

    stopped_root = dump_ui()
    stopped_st = parse_map_status(stopped_root)
    s_stopped = take_screenshot("hil_02_stopped_idle.png")
    post_sockets = read_proc_net_tcp_port9999()

    result["screenshots"]["stopped_idle"] = s_stopped
    result["post_stop_status"] = stopped_st
    result["post_sockets_port9999"] = post_sockets
    result["session_duration_ms"] = stop_elapsed_ms
    result["functional_verdict"] = (
        "PASS"
        if (first_streaming_snapshot["map_count"] or 0) >= 1
        and "Local HOSLAM map raster" in canvas_st["canvas_desc"]
        and stopped_st["connection_state_label"] == "IDLE"
        and stop_elapsed_ms <= 180000
        else "FAIL"
    )
    print(f"=== HIL-02 Completed: {result['functional_verdict']} (duration={stop_elapsed_ms} ms) ===")
    return result


def main():
    parser = argparse.ArgumentParser(description="Stage L05 Hardware Acceptance Runner")
    parser.add_argument(
        "--phase",
        choices=["hil01", "hil02"],
        default="hil01",
        help="Phase to execute",
    )
    parser.add_argument("--target", default="192.168.1.252", help="Owner-confirmed robot RFC1918 IPv4")
    args = parser.parse_args()

    if args.phase == "hil01":
        results = run_hil_01()
        out_path = os.path.join(EVIDENCE_DIR, "test_results", "hil_01_results.json")
        with open(out_path, "w") as f:
            json.dump([asdict(r) for r in results], f, indent=2)
        print(f"Results written to: {out_path}")
    elif args.phase == "hil02":
        res = run_hil_02(target_ip=args.target)
        out_path = os.path.join(EVIDENCE_DIR, "test_results", "hil_02_results.json")
        with open(out_path, "w") as f:
            json.dump(res, f, indent=2)
        print(f"Results written to: {out_path}")


if __name__ == "__main__":
    main()

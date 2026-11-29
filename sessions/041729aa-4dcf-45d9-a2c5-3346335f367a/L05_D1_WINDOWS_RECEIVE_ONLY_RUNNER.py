#!/usr/bin/env python3
"""Native Windows receive-only TCP :9999 positive-control runner for Stage L05-D1.

Invoked from WSL2; delegates ALL network socket operations to native Windows
PowerShell (.NET System.Net.Sockets.TcpClient) so the test executes inside the
Windows host Wi-Fi stack rather than the WSL2 Hyper-V NAT interface.

Strict safety guarantees:
1. Canonical IPv4 literal validation only (no DNS lookup).
2. Zero outbound application payload writes (never calls Stream.Write / Socket.Send).
3. IPv4 AddressFamily.InterNetwork only, connect timeout <= 5000 ms, bounded total duration.
4. No automatic retry loops; guaranteed close/dispose in PowerShell finally block.
5. Offline HOSLAM framing & checksum inspection via docs/rapido_spec_pack/tools/verify_capture.py.
"""

from __future__ import annotations

import argparse
import datetime
import hashlib
import ipaddress
import json
import os
import re
import struct
import subprocess
import tempfile
import time
from pathlib import Path
from typing import Any

ARTIFACT_ROOT = Path("/home/quan/.gemini/antigravity-cli/brain/041729aa-4dcf-45d9-a2c5-3346335f367a")
VERIFY_CAPTURE_PATH = Path("/home/quan/workspace/project/weback-android/docs/rapido_spec_pack/tools/verify_capture.py")
POWERSHELL_EXE = "/mnt/c/Windows/System32/WindowsPowerShell/v1.0/powershell.exe"

MAGICS = {
    b"hoslmap\0": "map",
    b"hoslcac\0": "aux",
    b"hosltraj": "trajectory",
}
HEADER_SIZE = 12
MAX_FRAME_BYTES = 2 * 1024 * 1024

POWERSHELL_TEMPLATE = r"""
param(
    [Parameter(Mandatory=$true)][string]$TargetIp,
    [Parameter(Mandatory=$true)][int]$Port,
    [Parameter(Mandatory=$true)][int]$ConnectTimeoutMs,
    [Parameter(Mandatory=$true)][int]$SoftWindowMs,
    [Parameter(Mandatory=$true)][int]$MaxDurationMs,
    [Parameter(Mandatory=$true)][string]$CaptureWinPath
)

$ErrorActionPreference = "Stop"

# Strict canonical IPv4 validation in .NET (zero DNS lookup)
[System.Net.IPAddress]$parsedIp = $null
if (-not [System.Net.IPAddress]::TryParse($TargetIp, [ref]$parsedIp)) {
    throw "Invalid IP literal"
}
if ($parsedIp.AddressFamily -ne [System.Net.Sockets.AddressFamily]::InterNetwork) {
    throw "Non-IPv4 address rejected"
}
if ($parsedIp.ToString() -ne $TargetIp) {
    throw "Non-canonical IPv4 rejected"
}

$client = $null
$stream = $null
$fileStream = $null

$connectSuccess = $false
$connectMs = $null
$ttfbMs = $null
$localIp = $null
$localPort = $null
$terminalReason = "UNKNOWN"
$errorMessage = $null
$totalBytes = 0
$bytesAtSoftWindow = 0
$eofObserved = $false
$chunkLog = New-Object System.Collections.Generic.List[object]

$sessionWatch = [System.Diagnostics.Stopwatch]::StartNew()
$postConnectWatch = [System.Diagnostics.Stopwatch]::new()

try {
    $client = New-Object System.Net.Sockets.TcpClient([System.Net.Sockets.AddressFamily]::InterNetwork)
    $client.NoDelay = $true

    $connectStartMs = $sessionWatch.ElapsedMilliseconds
    $ar = $client.BeginConnect($parsedIp, $Port, $null, $null)
    $signaled = $ar.AsyncWaitHandle.WaitOne($ConnectTimeoutMs, $false)
    if (-not $signaled) {
        $connectMs = $sessionWatch.ElapsedMilliseconds - $connectStartMs
        $terminalReason = "CONNECT_TIMEOUT"
        throw "Connect timed out after $ConnectTimeoutMs ms"
    }
    $client.EndConnect($ar)
    $connectMs = $sessionWatch.ElapsedMilliseconds - $connectStartMs
    $connectSuccess = $true

    $localEp = [System.Net.IPEndPoint]$client.Client.LocalEndPoint
    $localIp = $localEp.Address.ToString()
    $localPort = $localEp.Port

    $stream = $client.GetStream()
    $stream.ReadTimeout = 1000

    $dir = [System.IO.Path]::GetDirectoryName($CaptureWinPath)
    if (-not [string]::IsNullOrEmpty($dir)) {
        [System.IO.Directory]::CreateDirectory($dir) | Out-Null
    }
    $fileStream = [System.IO.File]::Open($CaptureWinPath, [System.IO.FileMode]::Create, [System.IO.FileAccess]::Write, [System.IO.FileShare]::None)

    $postConnectWatch.Start()
    $buffer = New-Object byte[] 65536

    while ($true) {
        $elapsed = $postConnectWatch.ElapsedMilliseconds
        if ($elapsed -ge $MaxDurationMs) {
            $terminalReason = "BOUNDED_WINDOW_COMPLETE"
            break
        }
        $remaining = [int]([Math]::Min(1000, $MaxDurationMs - $elapsed))
        if ($remaining -lt 50) { $remaining = 50 }
        $stream.ReadTimeout = $remaining

        try {
            $n = $stream.Read($buffer, 0, $buffer.Length)
            $nowMs = $postConnectWatch.ElapsedMilliseconds
            if ($n -eq 0) {
                $eofObserved = $true
                $terminalReason = "REMOTE_EOF"
                break
            }
            if ($null -eq $ttfbMs) {
                $ttfbMs = $nowMs
            }
            $fileStream.Write($buffer, 0, $n)
            $totalBytes += $n
            if ($nowMs -le $SoftWindowMs) {
                $bytesAtSoftWindow += $n
            }
            $chunkLog.Add([PSCustomObject]@{
                elapsed_ms = $nowMs
                offset_end = $totalBytes
                bytes = $n
            })
        } catch [System.IO.IOException] {
            $inner = $_.Exception.InnerException
            if ($inner -is [System.Net.Sockets.SocketException] -and $inner.SocketErrorCode -eq [System.Net.Sockets.SocketError]::TimedOut) {
                continue
            }
            $terminalReason = "IO_ERROR"
            $errorMessage = $_.Exception.Message
            break
        }
    }
} catch {
    if ($terminalReason -eq "UNKNOWN") {
        $terminalReason = "CONNECT_OR_SOCKET_ERROR"
    }
    if ($null -eq $errorMessage) {
        $errorMessage = $_.Exception.Message
    }
} finally {
    if ($null -ne $fileStream) { try { $fileStream.Flush(); $fileStream.Close(); $fileStream.Dispose() } catch {} }
    if ($null -ne $stream) { try { $stream.Close(); $stream.Dispose() } catch {} }
    if ($null -ne $client) { try { $client.Close(); $client.Dispose() } catch {} }
}

$neigh = Get-NetNeighbor -AddressFamily IPv4 -IPAddress $TargetIp -ErrorAction SilentlyContinue |
    Select-Object -First 1 InterfaceAlias, LinkLayerAddress, State

$result = [PSCustomObject]@{
    windows_pid = [System.Diagnostics.Process]::GetCurrentProcess().Id
    os_version = [System.Environment]::OSVersion.VersionString
    powershell_version = $PSVersionTable.PSVersion.ToString()
    target_port = $Port
    connect_success = $connectSuccess
    connect_ms = $connectMs
    ttfb_ms = $ttfbMs
    local_ip = $localIp
    local_port = $localPort
    observed_duration_ms = $postConnectWatch.ElapsedMilliseconds
    total_wall_ms = $sessionWatch.ElapsedMilliseconds
    total_bytes = $totalBytes
    bytes_at_soft_window = $bytesAtSoftWindow
    eof_observed = $eofObserved
    terminal_reason = $terminalReason
    error_message = $errorMessage
    chunk_count = $chunkLog.Count
    chunks = $chunkLog
    neighbor_after = $neigh
    write_calls_issued = 0
}

$result | ConvertTo-Json -Depth 5
"""


def validate_rfc1918_ipv4_literal(raw: str) -> str:
    """Validate strictly canonical RFC1918 IPv4 literal."""
    addr = ipaddress.IPv4Address(raw)
    if str(addr) != raw:
        raise ValueError(f"Non-canonical IPv4 address rejected: {raw}")
    if not addr.is_private or addr.is_loopback or addr.is_link_local or addr.is_multicast:
        raise ValueError(f"Non-RFC1918 IPv4 address rejected: {raw}")
    return str(addr)


def to_windows_path(linux_path: Path) -> str:
    """Convert WSL path to native Windows path using wslpath -w."""
    proc = subprocess.run(
        ["wslpath", "-w", str(linux_path)],
        check=True,
        capture_output=True,
        text=True,
        stdin=subprocess.DEVNULL,
    )
    return proc.stdout.strip()


def sanitize_text(text: str | None, raw_target_ip: str, raw_local_ip: str | None, raw_mac: str | None) -> str | None:
    if text is None:
        return None
    out = text.replace(raw_target_ip, "<OWNER_CONFIRMED_ROBOT_IP>")
    if raw_local_ip:
        out = out.replace(raw_local_ip, "<WINDOWS_WIFI_IP>")
    if raw_mac:
        out = out.replace(raw_mac, "<ROBOT_MAC_REDACTED>")
    out = re.sub(r"\b192\.168\.\d+\.\d+\b", "<LAN_IP_REDACTED>", out)
    return out


def analyze_hoslam_stream(raw_bytes: bytes, chunks: list[dict[str, Any]]) -> dict[str, Any]:
    """Scan capture incrementally for valid HOSLAM frames and first MAP completion timestamp."""
    if not raw_bytes:
        return {
            "total_bytes": 0,
            "verify_capture_passed": False,
            "verify_capture_summary": None,
            "verify_capture_error": "0 bytes received",
            "frame_count": 0,
            "counts": {"map": 0, "aux": 0, "trajectory": 0},
            "first_map_end_offset": None,
            "first_map_ms": None,
            "bad_magic_offset": None,
            "checksum_failures": 0,
            "trailing_incomplete_bytes": 0,
        }

    counts = {"map": 0, "aux": 0, "trajectory": 0}
    frame_count = 0
    first_map_end_offset = None
    bad_magic_offset = None
    checksum_failures = 0
    pos = 0
    n = len(raw_bytes)

    while pos + HEADER_SIZE <= n:
        magic = raw_bytes[pos : pos + 8]
        kind = MAGICS.get(magic)
        if kind is None:
            bad_magic_offset = pos
            break
        size = struct.unpack_from("<I", raw_bytes, pos + 8)[0]
        if size < 16 or size > MAX_FRAME_BYTES:
            bad_magic_offset = pos
            break
        if pos + size > n:
            break
        frame = raw_bytes[pos : pos + size]
        expected_csum = struct.unpack_from("<I", frame, size - 4)[0]
        actual_csum = sum(frame[:-4]) & 0xFFFFFFFF
        if actual_csum != expected_csum:
            checksum_failures += 1
        counts[kind] += 1
        frame_count += 1
        pos += size
        if kind == "map" and first_map_end_offset is None and actual_csum == expected_csum:
            first_map_end_offset = pos

    first_map_ms = None
    if first_map_end_offset is not None:
        for ch in chunks:
            if ch["offset_end"] >= first_map_end_offset:
                first_map_ms = ch["elapsed_ms"]
                break

    return {
        "total_bytes": n,
        "frame_count": frame_count,
        "counts": counts,
        "first_map_end_offset": first_map_end_offset,
        "first_map_ms": first_map_ms,
        "bad_magic_offset": bad_magic_offset,
        "checksum_failures": checksum_failures,
        "trailing_incomplete_bytes": n - pos,
    }


def run_verify_capture_tool(capture_path: Path) -> tuple[bool, dict[str, Any] | None, str | None]:
    if not capture_path.exists() or capture_path.stat().st_size == 0:
        return False, None, "Empty 0-byte capture"
    proc = subprocess.run(
        ["python3", str(VERIFY_CAPTURE_PATH), str(capture_path)],
        capture_output=True,
        text=True,
        stdin=subprocess.DEVNULL,
    )
    stdout = proc.stdout.strip()
    if proc.returncode != 0:
        return False, None, stdout or proc.stderr.strip() or f"exit {proc.returncode}"
    # Parse leading JSON object before PASS line
    lines = stdout.splitlines()
    json_lines = []
    for line in lines:
        json_lines.append(line)
        if line.strip() == "}":
            break
    try:
        parsed = json.loads("\n".join(json_lines))
    except json.JSONDecodeError:
        parsed = {"raw_stdout": stdout}
    return True, parsed, None


def verify_no_active_win_sockets(target_ip: str, port: int) -> list[dict[str, Any]]:
    cmd = (
        f"Get-NetTCPConnection -RemoteAddress '{target_ip}' -RemotePort {port} "
        "-ErrorAction SilentlyContinue | Select-Object LocalPort, RemotePort, State, OwningProcess | ConvertTo-Json -Depth 3"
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
    if isinstance(parsed, dict):
        return [parsed]
    return list(parsed)


def run_powershell_self_test() -> dict[str, Any]:
    """Run offline loopback receive-only verification on Windows host (0 writes, non-LAN)."""
    self_test_ps = r"""
$ErrorActionPreference = "Stop"
$listener = [System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Loopback, 0)
$listener.Start()
$port = ([System.Net.IPEndPoint]$listener.LocalEndpoint).Port
$serverTask = $listener.AcceptTcpClientAsync()

$client = New-Object System.Net.Sockets.TcpClient([System.Net.Sockets.AddressFamily]::InterNetwork)
$ar = $client.BeginConnect([System.Net.IPAddress]::Loopback, $port, $null, $null)
if (-not $ar.AsyncWaitHandle.WaitOne(2000, $false)) { throw "Loopback connect timeout" }
$client.EndConnect($ar)

$srv = $serverTask.GetAwaiter().GetResult()
$srvStream = $srv.GetStream()
# Minimal 40-byte zero-payload synthetic aux+pad? No, just verify raw receive-only byte parity + timeout loop.
$payload = [System.Text.Encoding]::ASCII.GetBytes("RECEIVE_ONLY_SELFTEST")
$srvStream.Write($payload, 0, $payload.Length)
$srvStream.Flush()
$srv.Close()
$listener.Stop()

$cliStream = $client.GetStream()
$cliStream.ReadTimeout = 500
$buf = New-Object byte[] 256
$got = 0
while ($true) {
    $n = $cliStream.Read($buf, $got, $buf.Length - $got)
    if ($n -eq 0) { break }
    $got += $n
}
$cliStream.Close()
$client.Close()
$text = [System.Text.Encoding]::ASCII.GetString($buf, 0, $got)
[PSCustomObject]@{ ok = ($text -eq "RECEIVE_ONLY_SELFTEST"); bytes = $got; win_pid = [System.Diagnostics.Process]::GetCurrentProcess().Id } | ConvertTo-Json
"""
    # Place temp ps1 on Windows-visible workspace/temp dir
    with tempfile.NamedTemporaryFile("w", suffix=".ps1", dir="/mnt/c/Windows/Temp", delete=False, encoding="utf-8") as tf:
        tf.write(self_test_ps)
        ps_linux_path = Path(tf.name)
    try:
        ps_win_path = to_windows_path(ps_linux_path)
        proc = subprocess.run(
            [POWERSHELL_EXE, "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", ps_win_path],
            capture_output=True,
            text=True,
            stdin=subprocess.DEVNULL,
            timeout=20,
        )
        if proc.returncode != 0:
            raise RuntimeError(f"Windows self-test failed: {proc.stderr.strip()}")
        return json.loads(proc.stdout.strip())
    finally:
        ps_linux_path.unlink(missing_ok=True)


def main() -> int:
    parser = argparse.ArgumentParser(description="Native Windows receive-only TCP :9999 runner for L05-D1.")
    parser.add_argument("--self-test-only", action="store_true", help="Run loopback self-test only without touching LAN")
    parser.add_argument("--target", help="Owner-confirmed canonical RFC1918 IPv4 address")
    parser.add_argument("--port", type=int, default=9999)
    parser.add_argument("--connect-timeout-ms", type=int, default=5000)
    parser.add_argument("--soft-window-sec", type=int, default=30)
    parser.add_argument("--max-duration-sec", type=int, default=75)
    parser.add_argument(
        "--capture-out",
        default=str(ARTIFACT_ROOT / "l05_evidence/raw_private/d1_windows_capture.bin"),
    )
    parser.add_argument(
        "--report-out",
        default=str(ARTIFACT_ROOT / "L05_D1_WINDOWS_POSITIVE_CONTROL.json"),
    )
    args = parser.parse_args()

    if args.self_test_only:
        res = run_powershell_self_test()
        print(json.dumps({"self_test": res}, indent=2))
        return 0 if res.get("ok") else 1

    if not args.target:
        parser.error("--target is required unless --self-test-only is set")

    target_ip = validate_rfc1918_ipv4_literal(args.target)
    if args.port != 9999:
        raise ValueError("Authorized TCP port is strictly 9999")
    if not (1000 <= args.connect_timeout_ms <= 5000):
        raise ValueError("Connect timeout must be in [1000, 5000] ms")
    if not (1 <= args.soft_window_sec <= args.max_duration_sec <= 180):
        raise ValueError("Observation window bounds must satisfy 1 <= soft <= max <= 180 seconds")

    # Safety check on PowerShell template: assert zero Socket/Stream Write/Send calls
    for forbidden in (".Write(", "WriteAsync(", ".Send(", "BeginSend(", "SendAsync("):
        # Note: $fileStream.Write(...) writes ONLY to local capture file, never network $stream!
        stripped = "\n".join(line for line in POWERSHELL_TEMPLATE.splitlines() if "$fileStream" not in line)
        if forbidden in stripped:
            raise AssertionError(f"Forbidden network write primitive detected: {forbidden}")

    pre_sockets = verify_no_active_win_sockets(target_ip, args.port)
    if pre_sockets:
        raise RuntimeError(f"Pre-existing Windows TCP :9999 socket active: {len(pre_sockets)}")

    capture_path = Path(args.capture_out)
    capture_path.parent.mkdir(parents=True, exist_ok=True)
    capture_win_path = to_windows_path(capture_path)

    with tempfile.NamedTemporaryFile("w", suffix=".ps1", dir="/mnt/c/Windows/Temp", delete=False, encoding="utf-8") as tf:
        tf.write(POWERSHELL_TEMPLATE)
        ps_linux_path = Path(tf.name)

    try:
        ps_win_path = to_windows_path(ps_linux_path)
        started_utc = datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
        proc = subprocess.run(
            [
                POWERSHELL_EXE,
                "-NoProfile",
                "-ExecutionPolicy",
                "Bypass",
                "-File",
                ps_win_path,
                "-TargetIp",
                target_ip,
                "-Port",
                str(args.port),
                "-ConnectTimeoutMs",
                str(args.connect_timeout_ms),
                "-SoftWindowMs",
                str(args.soft_window_sec * 1000),
                "-MaxDurationMs",
                str(args.max_duration_sec * 1000),
                "-CaptureWinPath",
                capture_win_path,
            ],
            capture_output=True,
            text=True,
            stdin=subprocess.DEVNULL,
            timeout=args.max_duration_sec + 25,
        )
    finally:
        ps_linux_path.unlink(missing_ok=True)

    finished_utc = datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
    if proc.returncode != 0:
        raise RuntimeError(f"PowerShell runner exited {proc.returncode}: {proc.stderr.strip()}")

    ps_result = json.loads(proc.stdout.strip())
    time.sleep(0.25)
    post_sockets = verify_no_active_win_sockets(target_ip, args.port)

    raw_bytes = capture_path.read_bytes() if capture_path.exists() else b""
    capture_sha256 = hashlib.sha256(raw_bytes).hexdigest()
    chunks = ps_result.get("chunks") or []
    frame_scan = analyze_hoslam_stream(raw_bytes, chunks)
    verify_ok, verify_summary, verify_error = run_verify_capture_tool(capture_path)

    raw_local_ip = ps_result.get("local_ip")
    neigh_after = ps_result.get("neighbor_after") or {}
    raw_mac = neigh_after.get("LinkLayerAddress") if isinstance(neigh_after, dict) else None
    oui_prefix = ":".join(raw_mac.split("-")[:3]).lower() + ":<REDACTED>" if raw_mac else None

    if not ps_result.get("connect_success"):
        gate_outcome = "OUTCOME_D_CONNECT_FAILED"
    elif ps_result.get("total_bytes", 0) == 0:
        gate_outcome = "OUTCOME_B_ZERO_BYTES"
    elif verify_ok and (verify_summary or {}).get("counts", {}).get("map", 0) >= 1:
        gate_outcome = "OUTCOME_A_VALID_MAP"
    elif frame_scan["counts"]["map"] >= 1 and frame_scan["checksum_failures"] == 0:
        # e.g., partial trailing frame interrupted at bounded window end
        gate_outcome = "OUTCOME_A_VALID_MAP_WITH_TRAILING_TRUNCATION"
    else:
        gate_outcome = "OUTCOME_C_BYTES_WITHOUT_VALID_MAP"

    sanitized_report = {
        "stage": "L05-D1",
        "phase": "C",
        "started_utc": started_utc,
        "finished_utc": finished_utc,
        "execution_host": {
            "native_windows_network_stack": True,
            "not_wsl_network_stack": True,
            "windows_pid": ps_result.get("windows_pid"),
            "os_version": ps_result.get("os_version"),
            "powershell_version": ps_result.get("powershell_version"),
            "client_interface": "Wi-Fi",
            "local_ip_sanitized": "<WINDOWS_WIFI_IP>" if raw_local_ip else None,
            "local_ephemeral_port": ps_result.get("local_port"),
        },
        "target_policy": {
            "target_sanitized": "<OWNER_CONFIRMED_ROBOT_IP>",
            "port": args.port,
            "address_family": "IPv4 (InterNetwork)",
            "dns_lookup_performed": False,
            "outbound_application_bytes_sent": 0,
            "write_calls_issued": ps_result.get("write_calls_issued"),
            "automatic_retries": 0,
        },
        "connection_metrics": {
            "connect_success": ps_result.get("connect_success"),
            "connect_ms": ps_result.get("connect_ms"),
            "ttfb_ms": ps_result.get("ttfb_ms"),
            "soft_window_sec": args.soft_window_sec,
            "max_duration_sec": args.max_duration_sec,
            "observed_duration_ms": ps_result.get("observed_duration_ms"),
            "total_wall_ms": ps_result.get("total_wall_ms"),
            "bytes_at_soft_window_30s": ps_result.get("bytes_at_soft_window"),
            "total_bytes_received": len(raw_bytes),
            "eof_observed": ps_result.get("eof_observed"),
            "terminal_reason": ps_result.get("terminal_reason"),
            "error_message_sanitized": sanitize_text(
                ps_result.get("error_message"), target_ip, raw_local_ip, raw_mac
            ),
            "chunk_count": ps_result.get("chunk_count"),
        },
        "capture_verification": {
            "capture_sha256": capture_sha256,
            "capture_stored_privately": True,
            "verify_capture_tool_passed": verify_ok,
            "verify_capture_summary": verify_summary,
            "verify_capture_error": sanitize_text(verify_error, target_ip, raw_local_ip, raw_mac),
            "incremental_frame_scan": frame_scan,
        },
        "network_state_verification": {
            "pre_session_port_9999_sockets": len(pre_sockets),
            "post_session_port_9999_sockets": len(post_sockets),
            "post_session_sockets_details": post_sockets,
            "windows_neighbor_after": {
                "interface": neigh_after.get("InterfaceAlias") if isinstance(neigh_after, dict) else None,
                "mac_oui_prefix_sanitized": oui_prefix,
                "state": neigh_after.get("State") if isinstance(neigh_after, dict) else None,
            },
        },
        "phase_d_gate_outcome": gate_outcome,
    }

    report_path = Path(args.report_out)
    report_path.write_text(json.dumps(sanitized_report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(sanitized_report, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

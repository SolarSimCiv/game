#!/usr/bin/env python3
"""Outbound-only management agent for installer-managed Linux SolarSim servers.

The agent survives game restarts. It supports only allowlisted systemd/updater
operations, never commands or paths supplied by the website.
"""
from __future__ import annotations

import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import threading
import time
import urllib.error
import urllib.request
import uuid

ROOT = Path("/opt/solarsim-java")
SETTINGS = ROOT / "settings.yml"
UNIT = "solarsim-relay.service"
CLI = Path("/usr/local/bin/solarsim")
BASE = "https://solarsim.fun/api/server-panel/agent/heartbeat"
RESULT_FILE = ROOT / ".panel-agent-result.json"
PROGRESS = Path("/run/solarsim-updater")
LINE_RE = re.compile(r"\[\d\d:\d\d:\d\d\] \[Updater/(?:INFO|WARN|ERROR)\]: [^\x00-\x1f\x7f]{1,300}")
TIMEOUT = 600
ALLOWED = frozenset({"update", "restart"})
TOKEN_RE = re.compile(r"^[A-Za-z0-9_-]{43}$")


def configuration() -> tuple[str, Path]:
    """Read only the name and data_dir from the trusted local settings file."""
    name = "SolarSim Galaxy"
    data_dir = ROOT / "data"
    section = ""
    try:
        for raw in SETTINGS.read_text(encoding="utf-8").splitlines():
            stripped = raw.strip()
            if not raw.startswith(" ") and stripped.endswith(":"):
                section = stripped[:-1]
            elif section == "server" and raw.startswith("  ") and ":" in stripped:
                key, value = stripped.split(":", 1)
                value = value.split(" #", 1)[0].strip().strip("'\"")
                if key == "name" and value and len(value) <= 80:
                    name = value
                if key == "data_dir" and value:
                    data_dir = Path(value) if Path(value).is_absolute() else ROOT / value
    except OSError:
        pass
    return name, data_dir


def token() -> str | None:
    _, folder = configuration()
    path = folder / ".server-panel.properties"
    try:
        for line in path.read_text(encoding="utf-8").splitlines():
            if line.startswith("token="):
                value = line.partition("=")[2].strip()
                return value if TOKEN_RE.fullmatch(value) else None
    except OSError:
        pass
    return None


class Progress:
    """The update scripts' progress lines, for the console on the website.

    Lines are numbered so one that is sent again after a lost reply isn't shown twice.
    """

    def __init__(self) -> None:
        self.boot = str(uuid.uuid4())
        self.number = 1
        self.lines: list[str] = []
        try:
            self.offset = int((PROGRESS / "sent").read_text())
        except (OSError, ValueError):
            self.offset = 0
        self.after = self.offset

    def read(self) -> dict | None:
        if not self.lines:
            try:
                with open(PROGRESS / "progress.log", "rb") as file:
                    if file.seek(0, os.SEEK_END) < self.offset:
                        self.offset = 0
                    file.seek(self.offset)
                    data = file.read(65536)
            except OSError:
                return None
            whole = data[:data.rfind(b"\n") + 1].splitlines(keepends=True)[:50]
            self.after = self.offset + sum(map(len, whole))
            texts = (raw.decode("utf-8", "replace").rstrip("\r\n") for raw in whole)
            self.lines = [text for text in texts if LINE_RE.fullmatch(text)]
            if not self.lines:
                self.offset = self.after
                return None
        return {"boot": self.boot, "from": self.number, "lines": self.lines}

    def sent(self) -> None:
        if not self.lines:
            return
        self.number += len(self.lines)
        self.lines = []
        self.offset = self.after
        try:
            (PROGRESS / "sent").write_text(str(self.offset))
        except OSError:
            pass


def note(level: str, text: str) -> None:
    """Adds a line of the agent's own to the console."""
    try:
        PROGRESS.mkdir(mode=0o700, exist_ok=True)
        with open(PROGRESS / "progress.log", "a", encoding="utf-8") as file:
            file.write(f"[{time.strftime('%H:%M:%S')}] [Updater/{level}]: {text}\n")
    except OSError:
        pass


def updating() -> bool:
    try:
        return time.time() - (PROGRESS / "active").stat().st_mtime < 900
    except OSError:
        return False


def status() -> dict:
    check = subprocess.run(["/usr/bin/systemctl", "is-active", "--quiet", UNIT],
                           timeout=12, check=False)
    result = {"serviceRunning": check.returncode == 0,
              "controlAvailable": True,
              "updateAvailable": True,
              "updateProgress": True,
              "updating": updating()}
    try:
        version = (ROOT / ".server-auto-update" / "installed-version").read_text().strip()
        if re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+c[0-9]+(?:\.[0-9]+)?(?:-[0-9]+)?", version):
            result["installedVersion"] = version
    except OSError:
        pass
    return result


def run_fixed_command(action: str, runner=subprocess.run) -> tuple[bool, str]:
    """No arbitrary arguments or commands from the remote API are executed."""
    if action not in ALLOWED:
        return False, "Unsupported service action."
    if action == "update":
        argv = ["/usr/bin/bash", str(CLI), "update", "--yes"]
    else:
        argv = ["/usr/bin/systemctl", "restart", UNIT]
    name_before, data_dir_before = configuration()
    try:
        settings_before = hashlib.sha256(SETTINGS.read_bytes()).digest()
        had_world = data_dir_before.is_dir()
        completed = runner(argv, timeout=TIMEOUT, stdin=subprocess.DEVNULL,
                           stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                           text=True, check=False)
        if completed.returncode:
            return False, f"The {action} failed (exit code {completed.returncode}). See the log on the server's machine for details."
        if hashlib.sha256(SETTINGS.read_bytes()).digest() != settings_before:
            return False, "Settings changed during maintenance. Restore from the updater backup."
        if had_world and not data_dir_before.is_dir():
            return False, "World directory missing following maintenance. Restore backup."
        if configuration()[0] != name_before:
            return False, "Server name unexpectedly changed following maintenance."
        if not status()["serviceRunning"]:
            return False, "The server program didn't start again. See the log on the server's machine for details."
        return True, "Update completed; settings, name and world directory preserved." if action == "update" else "Game service restarted; settings and world preserved."
    except (OSError, subprocess.SubprocessError) as e:
        return False, f"The {action} failed ({type(e).__name__}). See the log on the server's machine for details."


def carry_out(command: dict) -> None:
    """Runs one command from the website while the main loop keeps reporting."""
    command_id = command.get("id")
    action = command.get("action")
    if not isinstance(command_id, str) or not re.fullmatch(r"[a-f0-9-]{36}", command_id):
        print("[server-panel] Ignoring invalid service command identifier.", flush=True)
        return
    ok, outcome = False, "Unsupported service action."
    if action in ALLOWED:
        print("[server-panel] Executing approved service action: " + action, flush=True)
        # A restart someone asked for isn't the new version failing, so it mustn't roll an update back.
        (ROOT / ".server-auto-update" / "pending").unlink(missing_ok=True)
        if action == "restart":
            note("INFO", "Saving the galaxy and restarting the server program…")
        ok, outcome = run_fixed_command(action)
        if not ok:
            note("ERROR", outcome)
        print("[server-panel] " + action + ": " + outcome, flush=True)
    persist_result({"id": command_id, "ok": ok})


def post(payload: dict, bearer: str) -> dict:
    request = urllib.request.Request(BASE, method="POST",
                                     data=json.dumps(payload, separators=(",", ":")).encode("utf-8"),
                                     headers={"Content-Type": "application/json",
                                              "Accept": "application/json",
                                              "Authorization": "Bearer " + bearer,
                                              "User-Agent": "SolarSimServerAgent/0.8.8c6.3"})
    with urllib.request.urlopen(request, timeout=15) as response:
        if response.status != 200:
            raise OSError("Service management API returned unexpected status.")
        return json.loads(response.read(32768).decode("utf-8"))


def persist_result(result: dict | None) -> None:
    if result is None:
        RESULT_FILE.unlink(missing_ok=True)
        return
    tmp = RESULT_FILE.with_suffix(".tmp")
    fd = os.open(tmp, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    try:
        with os.fdopen(fd, "w", encoding="utf-8") as file:
            json.dump(result, file)
        os.replace(tmp, RESULT_FILE)
    finally:
        tmp.unlink(missing_ok=True)


def main() -> None:
    if os.geteuid() != 0:
        raise SystemExit("SolarSim service manager must run as root via systemd.")
    next_report = 0
    progress = Progress()
    waiting: list[dict] = []
    worker = None
    code = Path(__file__)
    loaded = code.read_bytes()
    while True:
        bearer = token()
        if not bearer:
            if time.monotonic() > next_report:
                print("[server-panel] Unlinked; no website service commands will run.", flush=True)
                next_report = time.monotonic() + 300
            time.sleep(15)
            continue
        try:
            pending = json.loads(RESULT_FILE.read_text()) if RESULT_FILE.exists() else None
            name, _ = configuration()
            payload = {"name": name, "status": status()}
            if pending:
                payload["result"] = pending
            console = progress.read()
            if console:
                payload["console"] = console
            response = post(payload, bearer)
            if pending:
                persist_result(None)
            progress.sent()
            command = response.get("command")
            if command:
                waiting.append(command)
            busy = worker is not None and worker.is_alive()
            if waiting and not busy and not RESULT_FILE.exists():
                worker = threading.Thread(target=carry_out, args=(waiting.pop(0),), daemon=True)
                worker.start()
            elif not waiting and not busy and not console and not RESULT_FILE.exists():
                # An update may have replaced this file: carry on as the new version.
                latest = code.read_bytes()
                if latest != loaded:
                    loaded = latest
                    compile(latest, str(code), "exec")
                    os.execv(sys.executable, [sys.executable, str(code)])
        except (OSError, ValueError, SyntaxError, subprocess.SubprocessError) as e:
            if time.monotonic() > next_report:
                print("[server-panel] Service management connection unavailable: " +
                      type(e).__name__, flush=True)
                next_report = time.monotonic() + 120
        # Local command checks use a one-second cadence; network latency is not the bottleneck.
        time.sleep(1)


if __name__ == "__main__":
    main()

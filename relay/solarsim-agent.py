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
import shutil
import subprocess
import sys
import tempfile
import threading
import time
import urllib.error
import urllib.request
import uuid
import zipfile

ROOT = Path("/opt/solarsim-java")
SETTINGS = ROOT / "settings.yml"
UNIT = "solarsim-relay.service"
CLI = Path("/usr/local/bin/solarsim")
BASE = "https://solarsim.fun/api/server-panel/agent/heartbeat"
RESULT_FILE = ROOT / ".panel-agent-result.json"
PROGRESS = Path("/run/solarsim-updater")
LINE_RE = re.compile(r"\[\d\d:\d\d:\d\d\] \[Updater/(?:INFO|WARN|ERROR)\]: [^\x00-\x1f\x7f]{1,300}")
TIMEOUT = 600
ALLOWED = frozenset({"update", "restart", "switch", "auto-update"})
CDN = "https://solarsim.fun/cdn"
SERVICE_USER = "solarsim-java"
BACKUPS = Path("/var/backups")
MANAGED_BY = Path("/usr/share/solarsim-server/managed-by")
STARTUP_UPDATES = Path("/etc/systemd/system/solarsim-relay.service.d/auto-update.conf")
VERSION_RE = re.compile(r"([0-9]+)\.([0-9]+)\.([0-9]+)(?:c([0-9]+)(?:\.([0-9]+))?)?(?:-(snapshot)?([0-9]+))?")
# What a new galaxy replaces. Accounts, operators, mods, backups and the panel link are not part of the world.
WORLD = ("solarsim.properties", "solarsim.properties.tmp", "galaxy", "chat-history.jsonl", "private-conversations.json", "cache")
SET_ASIDE = "#newer# "  # a setting the installed version doesn't know, kept for when a newer one is installed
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
    version = installed_version()
    if version:
        result["installedVersion"] = version
    result["chooseVersion"] = can_choose()
    result["pinnedVersion"] = pinned_version() or ""
    result["autoUpdate"] = not result["pinnedVersion"] and STARTUP_UPDATES.exists()
    if MANAGED_BY.exists():
        result["packageManaged"] = True
    return result


# ---------------------------------------------------------------- choosing a version

class SwitchError(Exception):
    """Why a version can't be installed, in words for the server's owner."""


def plain(version: str) -> str:
    """The real name of a version: 0.9.0 is announced as 0.9.0c0, because servers up to 0.8.8c8.8 need a c part."""
    return re.sub(r"^([0-9]+\.[0-9]+\.[0-9]+)c0(?=-[0-9]+$|$)", r"\1", version)


def version_key(version: str) -> tuple:
    """Orders versions: 0.8.8c8.7-snapshot2, then 0.8.8c8.7, then its fix 0.8.8c8.7-1."""
    match = VERSION_RE.fullmatch(version)
    if not match:
        raise SwitchError("That isn't a SolarSim version.")
    base = tuple(int(part or 0) for part in match.group(1, 2, 3, 4, 5))
    number = int(match.group(7) or 0)
    return base + ((-1, number) if match.group(6) else (0, number))


def state_file(name: str) -> Path:
    return ROOT / ".server-auto-update" / name


def read_version(path: Path) -> str | None:
    try:
        text = path.read_text(encoding="utf-8").strip()
    except OSError:
        return None
    return plain(text) if VERSION_RE.fullmatch(text) else None


def pinned_version() -> str | None:
    """The version someone chose to stay on; None when the server follows the newest release."""
    return read_version(state_file("pinned-version"))


_jar_seen: tuple = (None, None)


def jar_version(jar: Path) -> str | None:
    """The version built into a server JAR."""
    try:
        with zipfile.ZipFile(jar) as archive:
            data = archive.read("net/notaglitch/SolarSim/BuildConfig.class")
    except (OSError, KeyError, zipfile.BadZipFile):
        return None
    for found in re.finditer(rb"\x01(..)([0-9]+\.[0-9]+\.[0-9]+)", data, re.DOTALL):
        length = int.from_bytes(found.group(1), "big")
        text = data[found.start(2):found.start(2) + length].decode("utf-8", "replace")
        if VERSION_RE.fullmatch(text):
            return text
    return None


def installed_version() -> str | None:
    global _jar_seen
    jar = ROOT / "SolarSimServer.jar"
    try:
        info = jar.stat()
    except OSError:
        return None
    stamp = (str(jar), info.st_mtime_ns, info.st_size, info.st_ino)
    if _jar_seen[0] != stamp:
        _jar_seen = (stamp, jar_version(jar))
    built = _jar_seen[1]
    noted = read_version(state_file("installed-version"))
    # A server fix such as 0.8.8c8.1-4 can still call itself 0.8.8c8.1, so the note is more exact when they agree.
    if noted and (not built or noted == built or re.fullmatch(re.escape(built) + r"-[0-9]+", noted)):
        return noted
    return built


def can_choose() -> bool:
    """Whether a chosen version would stay: a package manager, or an old start-up updater, would replace it."""
    if MANAGED_BY.exists():
        return False
    try:
        return "pinned-version" in (ROOT / "auto-update-on-start.sh").read_text(encoding="utf-8")
    except OSError:
        return not STARTUP_UPDATES.exists()


def download(url: str, target: Path | None = None, limit: int = 1 << 20) -> bytes:
    request = urllib.request.Request(url, headers={"User-Agent": "SolarSimServerAgent/2"})
    with urllib.request.urlopen(request, timeout=60) as response:
        if target is None:
            return response.read(limit)
        with open(target, "wb") as file:
            shutil.copyfileobj(response, file)
    return b""


def latest_version() -> str:
    version = download(CDN + "/server/latest/RELEASE", limit=64).decode("ascii", "replace").strip()
    version_key(version)
    return plain(version)


def fetch_server(version: str, target: Path) -> None:
    """Downloads a release's server and checks it against the release's own checksums."""
    snapshot = "-snapshot" in version
    folder = CDN + "/releases/" + ("alpha/" if version.startswith("0.") else "") + ("snapshots/" if snapshot else "") + version + "/"
    sums = download(folder + ("SHA256SUMS-GAME-SNAPSHOT" if snapshot else "SHA256SUMS")).decode("utf-8", "replace")
    expected = re.search(r"^([0-9a-f]{64}) [ *]SolarSimServer\.jar$", sums, re.MULTILINE)
    if not expected:
        raise SwitchError(f"There is no server download for {version}.")
    download(folder + "SolarSimServer.jar", target)
    note("INFO", "Checking the download…")
    if hashlib.sha256(target.read_bytes()).hexdigest() != expected.group(1):
        raise SwitchError("The download is damaged.")
    try:
        with zipfile.ZipFile(target) as archive:
            if b"Main-Class: SolarSimServer" not in archive.read("META-INF/MANIFEST.MF"):
                raise SwitchError("The download isn't a SolarSim server.")
    except (KeyError, zipfile.BadZipFile):
        raise SwitchError("The download isn't a SolarSim server.") from None


def set_aside(lines: list[str], problem: str) -> str | None:
    """Comments out what a version's message says it doesn't know. Returns its name, or None if that isn't the trouble."""
    section = re.search(r"Unknown YAML section at ([0-9]+): (\S+)", problem)
    if section and 0 < int(section.group(1)) <= len(lines):
        at = int(section.group(1)) - 1
        lines[at] = SET_ASIDE + lines[at]
        for i in range(at + 1, len(lines)):
            if lines[i].strip() and not lines[i].startswith((" ", "#")):
                break
            if lines[i].startswith(" "):
                lines[i] = SET_ASIDE + lines[i]
        return section.group(2)
    key = re.search(r"Unknown configuration key: ([a-z_]+)\.([a-z_0-9]+)", problem)
    if key:
        inside = ""
        for i, line in enumerate(lines):
            if line and not line.startswith((" ", "#")) and line.rstrip().endswith(":"):
                inside = line.rstrip()[:-1]
            elif inside == key.group(1) and re.match(r"  " + re.escape(key.group(2)) + r"\s*:", line):
                lines[i] = SET_ASIDE + line
                return key.group(1) + "." + key.group(2)
    return None


def settings_for(jar: Path, folder: Path, runner=subprocess.run) -> tuple[str, list[str]]:
    """The settings as this version can read them. Servers refuse to start over a setting they don't know."""
    lines = SETTINGS.read_text(encoding="utf-8").split("\n")
    lines = [line[len(SET_ASIDE):] if line.startswith(SET_ASIDE) else line for line in lines]
    trial = folder / "settings.yml"
    names: list[str] = []
    for _ in range(80):
        trial.write_text("\n".join(lines), encoding="utf-8")
        shutil.chown(trial, SERVICE_USER, SERVICE_USER)
        done = runner(["/usr/sbin/runuser", "-u", SERVICE_USER, "--", "/usr/bin/java", "-Djava.awt.headless=true",
                       "-jar", str(jar), "panel-status", "--config", str(trial)], timeout=60, stdin=subprocess.DEVNULL,
                      stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, check=False)
        problem = re.search(r"(?:Exception|Error)[^\n]*?: ([^\n]+)", done.stdout or "")
        if done.returncode == 0 and not problem:
            return "\n".join(lines), names
        name = set_aside(lines, done.stdout or "")
        if not name:
            raise SwitchError("That version can't read this server's settings"
                              + (": " + problem.group(1)[:120] if problem else "") + ".")
        names.append(name)
    raise SwitchError("That version can't read this server's settings.")


def service(*words: str) -> bool:
    return subprocess.run(["/usr/bin/systemctl", *words, UNIT], timeout=120, check=False,
                          stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL).returncode == 0


def service_pid() -> str:
    return subprocess.run(["/usr/bin/systemctl", "show", UNIT, "-p", "MainPID", "--value"], timeout=12, check=False,
                          stdout=subprocess.PIPE, text=True).stdout.strip()


def keeps_running(seconds: int = 15) -> bool:
    """Started, and still the same process a little later: a version that can't run stops within seconds."""
    if not service("start"):
        return False
    first = service_pid()
    for _ in range(seconds):
        time.sleep(1)
        if not service("is-active", "--quiet") or service_pid() != first:
            return False
    return first not in ("", "0")


def world_files(data: Path) -> list[Path]:
    return [data / name for name in WORLD if (data / name).is_symlink() or (data / name).exists()]


def remove(path: Path) -> None:
    if path.is_dir() and not path.is_symlink():
        shutil.rmtree(path)
    else:
        path.unlink(missing_ok=True)


def copy_exact(source: Path, target: Path) -> None:
    subprocess.run(["/usr/bin/cp", "-a", "--", str(source), str(target)], check=True, timeout=TIMEOUT)


def write_state(name: str, text: str | None) -> None:
    path = state_file(name)
    path.parent.mkdir(mode=0o755, exist_ok=True)
    if text is None:
        path.unlink(missing_ok=True)
        return
    temporary = path.with_name(path.name + ".new")
    temporary.write_text(text + "\n", encoding="utf-8")
    os.replace(temporary, path)


def switch_version(wanted: str, reset: bool) -> str:
    """Installs a chosen version. Backs everything up first; going to an older version also starts a new galaxy.

    Returns what happened. Raises SwitchError with the server as it was if it can't be done.
    """
    if not can_choose():
        raise SwitchError("This server was installed by a package manager, which decides its version." if MANAGED_BY.exists()
                          else "Update this server once before choosing a version.")
    wanted = plain(wanted)
    newest = latest_version()
    current = installed_version()
    if not current:
        raise SwitchError("The installed version can't be recognized.")
    if wanted == "latest":
        wanted = newest
        if version_key(newest) < version_key(current) and not reset:
            return f"This server runs {current}, which is newer than the last release."
    target = version_key(wanted)
    if target == version_key(current):
        write_state("pinned-version", None if wanted == newest else wanted)
        return f"This server already runs {wanted}."
    older = target < version_key(current)
    if older and not reset:
        raise SwitchError(f"{wanted} is older than {current}. Older versions can't open this galaxy, so it has to be reset.")
    _, data = configuration()
    data = data.resolve()
    jar, settings = ROOT / "SolarSimServer.jar", SETTINGS.resolve()
    if not data.is_dir() or data == Path("/"):
        raise SwitchError("The data folder is missing.")

    PROGRESS.mkdir(mode=0o700, exist_ok=True)
    (PROGRESS / "active").touch()
    # Beside the server: the game's account has to read the new version to check its settings.
    work = Path(tempfile.mkdtemp(prefix=".switch-", dir=ROOT))
    try:
        os.chmod(work, 0o755)
        note("INFO", f"Downloading {wanted}…")
        fresh = work / "SolarSimServer.jar"
        fetch_server(wanted, fresh)
        os.chmod(fresh, 0o644)
        text, dropped = settings_for(fresh, work)
        size = sum(f.stat().st_size for f in ROOT.rglob("*") if f.is_file() and not f.is_symlink())
        if ROOT not in data.parents:
            size += sum(f.stat().st_size for f in data.rglob("*") if f.is_file() and not f.is_symlink())
        BACKUPS.mkdir(mode=0o755, exist_ok=True)
        if shutil.disk_usage(BACKUPS).free < size * 1.2 + (64 << 20):
            raise SwitchError("There isn't enough free disk space for a backup.")

        # From here the game is off. Whatever goes wrong, it is put back the way it was.
        note("INFO", "Saving the galaxy and stopping the server…")
        backup = Path(tempfile.mkdtemp(prefix="solarsim-switch.", dir=BACKUPS))
        saved = backup / "data"
        was_pinned, was_noted = pinned_version(), read_version(state_file("installed-version"))
        changed = False
        try:
            service("stop")
            if service("is-active", "--quiet"):
                raise SwitchError("The server didn't stop.")
            note("INFO", "Backing up the server and its galaxy…")
            copy_exact(jar, backup / "SolarSimServer.jar")
            copy_exact(settings, backup / "settings.yml")
            copy_exact(data, saved)
            (backup / "VERSION").write_text(current + "\n", encoding="utf-8")
            for path in world_files(data):
                if not (saved / path.name).exists() and not path.is_symlink():
                    raise SwitchError("The backup isn't complete.")
            changed = True
            if older:
                note("INFO", "Resetting the galaxy…")
                for path in world_files(data):
                    remove(path)
            note("INFO", f"Installing {wanted}…")
            settings.write_text(text, encoding="utf-8")  # in place, which keeps its owner and permissions
            os.replace(fresh, jar)
            write_state("pending", None)
            write_state("rejected", None)
            write_state("pinned-version", None if wanted == newest else wanted)
            write_state("installed-version", wanted)
            note("INFO", "Starting the server…")
            if not keeps_running():
                raise SwitchError(f"{wanted} didn't start here.")
        except (OSError, subprocess.SubprocessError, SwitchError) as e:
            note("WARN", "That didn't work. Going back to the version you had…")
            service("stop")
            if changed:
                copy_exact(backup / "SolarSimServer.jar", work / "previous.jar")
                os.replace(work / "previous.jar", jar)
                settings.write_text((backup / "settings.yml").read_text(encoding="utf-8"), encoding="utf-8")
                for path in world_files(data):
                    remove(path)
                for path in world_files(saved):
                    copy_exact(path, data / path.name)
                write_state("pinned-version", was_pinned)
                write_state("installed-version", was_noted)
            back = keeps_running(5)
            reason = str(e) if isinstance(e, SwitchError) else f"The change failed ({type(e).__name__})."
            raise SwitchError(reason + (f" The server runs {current} again, with its galaxy." if back
                                        else f" The server isn't running. Everything is backed up in {backup}.")) from e
        if dropped:
            note("INFO", f"{wanted} doesn't have these settings, so they are set aside: " + ", ".join(dropped)[:200])
        note("INFO", f"The previous version and its galaxy are in {backup}")
        return (f"This server now runs {wanted}" + (" with a new galaxy." if older else ".")
                + (" It stays on this version until you change it." if wanted != newest else " It keeps itself up to date."))
    finally:
        shutil.rmtree(work, ignore_errors=True)
        (PROGRESS / "active").unlink(missing_ok=True)


def set_auto_update(on: bool) -> str:
    """Off stays on the installed version. On follows the newest release again, catching up first if it is behind."""
    if not can_choose():
        raise SwitchError("Automatic updates can't be changed on this server.")
    current = installed_version()
    if not current:
        raise SwitchError("The installed version can't be recognized.")
    if not on:
        write_state("pinned-version", current)
        return f"Automatic updates are off. This server stays on {current}."
    if not STARTUP_UPDATES.exists():
        raise SwitchError("This server was installed without automatic updates. Run the Linux installer again to add them.")
    if version_key(current) < version_key(latest_version()):
        return "Automatic updates are on. " + switch_version("latest", False)
    write_state("pinned-version", None)
    return "Automatic updates are on. This server already has the newest version."


def choose(wanted: str, reset: bool = False) -> tuple[bool, str]:
    """Installs a version, or turns automatic updates "on" or "off"."""
    try:
        text = set_auto_update(wanted == "on") if wanted in ("on", "off") else switch_version(wanted, reset)
    except SwitchError as e:
        return False, str(e)
    except urllib.error.HTTPError as e:
        return False, "Nothing was changed. " + (f"There is no server download for {wanted}." if e.code == 404 else "The download server had a problem. Try again later.")
    except (OSError, ValueError, subprocess.SubprocessError) as e:
        return False, f"Nothing was changed ({type(e).__name__}). Check the server's connection and try again."
    note("INFO", text)
    return True, text


def run_fixed_command(action: str, runner=subprocess.run) -> tuple[bool, str]:
    """No arbitrary arguments or commands from the remote API are executed."""
    if action not in ("update", "restart"):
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
    ok, outcome, told = False, "Unsupported service action.", False
    if action in ALLOWED:
        print("[server-panel] Executing approved service action: " + action, flush=True)
        # A restart someone asked for isn't the new version failing, so it mustn't roll an update back.
        (ROOT / ".server-auto-update" / "pending").unlink(missing_ok=True)
        if action == "restart":
            note("INFO", "Saving the galaxy and restarting the server program…")
        version = command.get("version")
        told = action in ("switch", "auto-update")  # the website shows the owner these words
        if action == "auto-update":
            ok, outcome = choose("on" if command.get("on") is True else "off")
        elif told:
            if isinstance(version, str) and VERSION_RE.fullmatch(version):
                ok, outcome = choose(version, command.get("reset") is True)
            else:
                outcome = "That isn't a SolarSim version."
        else:
            ok = True
            told = action == "update" and pinned_version() is not None
            if told:  # someone chose to stay on a version; now they want the newest
                ok, outcome = choose("latest", False)
            if ok:
                ok, outcome = run_fixed_command(action)
        if not ok:
            note("ERROR", outcome)
        print("[server-panel] " + action + ": " + outcome, flush=True)
    persist_result({"id": command_id, "ok": ok, **({"text": outcome[:300]} if told else {})})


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
    if len(sys.argv) > 1:  # sudo solarsim switch … or auto-update …
        words = sys.argv[1:]
        if words == ["auto-update", "status"]:
            pin = pinned_version()
            print(f"Automatic updates are off. This server stays on {pin}." if pin else "Automatic updates are on."
                  if STARTUP_UPDATES.exists() else "This server was installed without automatic updates.")
            raise SystemExit(0)
        if words in (["auto-update", "on"], ["auto-update", "off"]):
            ok, outcome = choose(words[1])
        elif words[0] == "switch" and len(words) in (2, 3) and words[2:] in ([], ["--reset-galaxy"]) and (
                words[1] == "latest" or VERSION_RE.fullmatch(words[1])):
            ok, outcome = choose(words[1], len(words) == 3)
        else:
            raise SystemExit("Usage: solarsim switch VERSION|latest [--reset-galaxy], or solarsim auto-update on|off|status")
        print(outcome)
        raise SystemExit(0 if ok else 1)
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

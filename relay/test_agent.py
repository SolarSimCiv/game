"""Offline regression tests for installer-managed Linux website maintenance."""
import importlib.util
import json
from pathlib import Path
import shutil
import tempfile
from types import SimpleNamespace
import unittest
from unittest import mock

MODULE = Path(__file__).with_name("solarsim-agent.py")
spec = importlib.util.spec_from_file_location("solarsim_agent", MODULE)
agent = importlib.util.module_from_spec(spec)
spec.loader.exec_module(agent)


class MaintenanceTest(unittest.TestCase):
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.root = Path(self.directory.name)
        self.settings = self.root / "settings.yml"
        self.settings.write_text('server:\n  name: "My Galaxy"\n  data_dir: "' +
                                 str(self.root / "data") + '"\n', encoding="utf-8")
        (self.root / "data").mkdir()
        self.patch_root = mock.patch.object(agent, "ROOT", self.root)
        self.patch_settings = mock.patch.object(agent, "SETTINGS", self.settings)
        self.patch_status = mock.patch.object(agent, "status", return_value={"serviceRunning": True})
        self.progress = self.root / "progress"
        self.patch_progress = mock.patch.object(agent, "PROGRESS", self.progress)
        self.patch_result = mock.patch.object(agent, "RESULT_FILE", self.root / "result.json")
        for patch in (self.patch_root, self.patch_settings, self.patch_status, self.patch_progress, self.patch_result):
            patch.start()
            self.addCleanup(patch.stop)

    def test_update_preserves_settings_name_and_data(self):
        captured = []
        def run(argv, **kwargs):
            captured.append((argv, kwargs))
            return SimpleNamespace(returncode=0)
        result = agent.run_fixed_command("update", runner=run)
        self.assertTrue(result[0], result)
        self.assertEqual(captured[0][0], ["/usr/bin/bash", str(agent.CLI), "update", "--yes"])
        self.assertTrue((self.root / "data").is_dir())
        self.assertIn("My Galaxy", self.settings.read_text())

    def test_restart_is_a_fixed_systemctl_action(self):
        captured = []
        def run(argv, **kwargs):
            captured.append(argv)
            return SimpleNamespace(returncode=0)
        self.assertTrue(agent.run_fixed_command("restart", runner=run)[0])
        self.assertEqual(captured, [["/usr/bin/systemctl", "restart", agent.UNIT]])

    def test_arbitrary_commands_are_never_executed(self):
        def forbidden(*args, **kwargs):
            raise AssertionError("unexpected subprocess")
        self.assertFalse(agent.run_fixed_command("reset; rm -rf /", runner=forbidden)[0])
        self.assertFalse(agent.run_fixed_command("stop", runner=forbidden)[0])
        self.assertFalse(agent.run_fixed_command("../update", runner=forbidden)[0])

    def test_refuses_changed_settings(self):
        def modified(argv, **kwargs):
            self.settings.write_text('server:\n  name: "Hijacked"\n', encoding="utf-8")
            return SimpleNamespace(returncode=0)
        result = agent.run_fixed_command("update", runner=modified)
        self.assertFalse(result[0])
        self.assertIn("Settings changed", result[1])

    def test_refuses_deleted_world_folder(self):
        def deleted(argv, **kwargs):
            (self.root / "data").rmdir()
            return SimpleNamespace(returncode=0)
        result = agent.run_fixed_command("update", runner=deleted)
        self.assertFalse(result[0])
        self.assertIn("World directory missing", result[1])

    def test_progress_is_sent_once_in_whole_lines(self):
        self.progress.mkdir()
        log = self.progress / "progress.log"
        one, two = "[10:00:00] [Updater/INFO]: Downloading…", "[10:00:01] [Updater/WARN]: Failed."
        log.write_bytes((one + "\nsome other text\n" + two[:20]).encode())
        feed = agent.Progress()
        self.assertEqual(feed.read(), {"boot": feed.boot, "from": 1, "lines": [one]})
        self.assertEqual(feed.read()["from"], 1)  # the reply was lost
        feed.sent()
        self.assertIsNone(feed.read())
        with open(log, "ab") as file:
            file.write((two[20:] + "\n").encode())
        self.assertEqual(feed.read(), {"boot": feed.boot, "from": 2, "lines": [two]})
        feed.sent()
        self.assertIsNone(agent.Progress().read())  # an agent that restarts carries on
        log.write_text(one + "\n", encoding="utf-8")  # the log started over
        self.assertEqual(feed.read()["lines"], [one])

    def test_failure_is_explained_in_the_console(self):
        (self.root / ".server-auto-update").mkdir()
        (self.root / ".server-auto-update" / "pending").write_text("x 1")
        command = {"id": "11111111-1111-4111-8111-111111111111", "action": "restart"}
        with mock.patch.object(agent, "run_fixed_command", return_value=(False, "It broke.")):
            agent.carry_out(command)
        self.assertEqual(json.loads(agent.RESULT_FILE.read_text()), {"id": command["id"], "ok": False})
        lines = agent.Progress().read()["lines"]
        self.assertFalse((self.root / ".server-auto-update" / "pending").exists())
        self.assertEqual(len(lines), 2)
        self.assertTrue(lines[1].endswith("[Updater/ERROR]: It broke."))


class VersionTest(unittest.TestCase):
    """Choosing a version, with the service, the download and the game replaced."""
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.base = Path(self.directory.name)
        self.root = self.base / "root"
        self.data = self.root / "data"
        (self.data / "galaxy").mkdir(parents=True)
        (self.data / "backups").mkdir()
        for name, text in {"solarsim.properties": "world", "galaxy/a": "map", "operators.txt": "op", "backups/old.zip": "zip"}.items():
            (self.data / name).write_text(text)
        self.settings = self.root / "settings.yml"
        self.text = f'server:\n  name: "G"\n  data_dir: "{self.data.as_posix()}"\nmods:\n  enabled: true\n'
        self.settings.write_text(self.text)
        (self.root / "SolarSimServer.jar").write_text("jar 0.8.8c8.6")
        (self.root / ".server-auto-update").mkdir()
        startup = self.base / "auto-update.conf"
        startup.touch()
        (self.root / "auto-update-on-start.sh").write_text("pinned-version")
        self.starts = [True]
        def settings_for(jar, folder):
            old = agent.version_key(self.fetched) < agent.version_key("0.8.8c8.6")
            return (self.text.replace("mods:\n  enabled", "#newer# mods:\n#newer#   enabled") if old else self.text), (["mods"] if old else [])
        def fetch(version, target):
            self.fetched = version
            target.write_text("jar " + version)
        def copy(source, target):
            (shutil.copytree if Path(source).is_dir() else shutil.copy2)(source, target)
        for name, value in {"ROOT": self.root, "SETTINGS": self.settings, "PROGRESS": self.base / "progress",
                            "RESULT_FILE": self.base / "result.json", "BACKUPS": self.base / "copies", "MANAGED_BY": self.base / "none",
                            "STARTUP_UPDATES": startup, "latest_version": lambda: "0.8.8c8.6", "fetch_server": fetch,
                            "settings_for": settings_for, "copy_exact": copy, "service": lambda *words: words[0] != "is-active",
                            "keeps_running": lambda seconds=15: self.starts.pop(0) if self.starts else True,
                            "jar_version": lambda jar: Path(jar).read_text().split()[1]}.items():
            patch = mock.patch.object(agent, name, value)
            patch.start()
            self.addCleanup(patch.stop)

    def files(self):
        return {str(p.relative_to(self.data)): p.read_text() for p in self.data.rglob("*") if p.is_file()}

    def test_versions_sort_with_snapshots_before_and_fixes_after(self):
        wanted = ["0.8.8c6.3", "0.8.8c6.3-4", "0.8.8c7", "0.8.8c8.6", "0.8.8c8.7-snapshot1", "0.8.8c8.7-snapshot2", "0.8.8c8.7", "0.8.8c8.7-1", "0.8.8c8.10", "0.9.0", "0.9.0-1", "0.9.1"]
        self.assertEqual(sorted(reversed(wanted), key=agent.version_key), wanted)
        for bad in ("", "latest", "0.8", "0.8.8c8.6;id", "../0.8.8c8.6", "0.8.8c8.6\n"):
            with self.assertRaises(agent.SwitchError):
                agent.version_key(bad)

    def test_a_version_announced_with_c0_is_the_plain_one(self):
        self.assertEqual([agent.plain(v) for v in ("0.9.0c0", "0.9.0c0-2", "0.9.0", "0.8.8c8.8", "0.9.0c0.1", "0.9.0c01")],
                         ["0.9.0", "0.9.0-2", "0.9.0", "0.8.8c8.8", "0.9.0c0.1", "0.9.0c01"])
        self.assertEqual(agent.version_key("0.9.0c0"), agent.version_key("0.9.0"))
        with mock.patch.object(agent, "latest_version", lambda: "0.9.0"):
            ok, text = agent.choose("0.9.0c0", False)  # how the website asks, which older agents understand as well
            self.assertTrue(ok, text)
            self.assertEqual(self.fetched, "0.9.0")
            self.assertEqual(agent.installed_version(), "0.9.0")
            self.assertIsNone(agent.pinned_version())
        # the note a start-up updater from before 0.9.0 leaves
        agent.write_state("installed-version", "0.9.0c0-1")
        self.assertEqual(agent.installed_version(), "0.9.0-1")

    def test_the_newest_version_is_read_without_c0(self):
        self.doCleanups()
        with mock.patch.object(agent, "download", lambda *a, **k: b"0.9.0c0\n"):
            self.assertEqual(agent.latest_version(), "0.9.0")
        self.setUp()

    def test_older_needs_a_reset_and_changes_nothing_without_one(self):
        before = self.files()
        ok, text = agent.choose("0.8.8c8.5", False)
        self.assertFalse(ok)
        self.assertIn("reset", text)
        self.assertEqual(self.files(), before)
        self.assertEqual(agent.installed_version(), "0.8.8c8.6")
        self.assertFalse((self.base / "copies").exists())

    def test_older_backs_up_resets_only_the_world_and_stays(self):
        before = self.files()
        ok, text = agent.choose("0.8.8c8.5", True)
        self.assertTrue(ok, text)
        self.assertEqual(self.files(), {k: v for k, v in before.items() if k.startswith(("operators", "backups"))})
        copy = next((self.base / "copies").iterdir())
        self.assertEqual((copy / "data" / "solarsim.properties").read_text(), "world")
        self.assertEqual((copy / "SolarSimServer.jar").read_text(), "jar 0.8.8c8.6")
        self.assertEqual((copy / "settings.yml").read_text(), self.text)
        self.assertEqual((agent.installed_version(), agent.pinned_version()), ("0.8.8c8.5", "0.8.8c8.5"))
        ok, text = agent.choose("on")
        self.assertTrue(ok, text)
        self.assertEqual((agent.installed_version(), agent.pinned_version()), ("0.8.8c8.6", None))
        self.assertEqual(self.settings.read_text(), self.text)

    def test_newer_keeps_the_galaxy(self):
        before = self.files()
        self.assertTrue(agent.choose("0.8.8c8.7-snapshot2", False)[0])
        self.assertEqual(self.files(), before)
        self.assertEqual(agent.pinned_version(), "0.8.8c8.7-snapshot2")
        ok, text = agent.choose("latest")  # the last release is older than this snapshot, so it stays
        self.assertTrue(ok)
        self.assertEqual(agent.installed_version(), "0.8.8c8.7-snapshot2")

    def test_a_version_that_does_not_start_puts_everything_back(self):
        before = self.files()
        self.starts = [False, True]
        ok, text = agent.choose("0.8.8c8.5", True)
        self.assertFalse(ok)
        self.assertIn("runs 0.8.8c8.6 again", text)
        self.assertEqual(self.files(), before)
        self.assertEqual(self.settings.read_text(), self.text)
        self.assertEqual((agent.installed_version(), agent.pinned_version()), ("0.8.8c8.6", None))
        self.assertEqual(list(self.root.glob(".switch-*")), [])

    def test_automatic_updates_off_stays_put(self):
        self.assertTrue(agent.choose("off")[0])
        self.assertEqual(agent.pinned_version(), "0.8.8c8.6")
        self.assertTrue(agent.choose("on")[0])
        self.assertIsNone(agent.pinned_version())

    def test_package_installs_are_refused(self):
        agent.MANAGED_BY.touch()
        ok, text = agent.choose("0.8.8c8.5", True)
        self.assertFalse(ok)
        self.assertIn("package manager", text)

    def test_the_website_cannot_send_anything_but_a_version(self):
        for version in ("latest", "0.8.8c8.5 --x", None, 5, "https://example.org/x"):
            agent.carry_out({"id": "55f9d14f-7a01-4400-8f83-b39c431023ca", "action": "switch", "version": version, "reset": True})
            self.assertFalse(json.loads(agent.RESULT_FILE.read_text())["ok"])
        self.assertEqual(agent.installed_version(), "0.8.8c8.6")

    def test_unknown_settings_are_set_aside(self):
        lines = ["server:", "  name: x", "  extra: 1", "mods:", "  enabled: true", "", "map:", "  enabled: true"]
        self.assertEqual(agent.set_aside(lines, "java.io.IOException: Unknown YAML section at 4: mods"), "mods")
        self.assertEqual(agent.set_aside(lines, "java.io.IOException: Unknown configuration key: server.extra"), "server.extra")
        self.assertEqual(lines, ["server:", "  name: x", "#newer#   extra: 1", "#newer# mods:", "#newer#   enabled: true", "", "map:", "  enabled: true"])
        self.assertIsNone(agent.set_aside(lines, "java.lang.RuntimeException: other"))


if __name__ == "__main__":
    unittest.main()

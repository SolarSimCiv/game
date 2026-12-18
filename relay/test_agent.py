"""Offline regression tests for installer-managed Linux website maintenance."""
import importlib.util
import json
from pathlib import Path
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


if __name__ == "__main__":
    unittest.main()

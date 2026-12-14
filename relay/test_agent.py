"""Offline regression tests for installer-managed Linux website maintenance."""
import importlib.util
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
        for patch in (self.patch_root, self.patch_settings, self.patch_status):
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


if __name__ == "__main__":
    unittest.main()

"""Host-only checks for jovi_setup.py. Never contact the Android debug server."""
import contextlib
import io
import subprocess
import sys
import unittest
import xml.etree.ElementTree as ET
from unittest.mock import Mock, patch

import jovi_setup as setup
from jovi_smoke import OFF


def screen(*labels):
    root = ET.Element("node", package=setup.PACKAGE, bounds="[0,0][1080,1920]")
    for text in labels:
        ET.SubElement(root, "node", text=text, package=setup.PACKAGE)
    return list(root.iter())


def policy(checked):
    root = screen(setup.POLICY)[0]
    toggle = ET.SubElement(root, "node", checkable="true", checked=str(checked).lower())
    ET.SubElement(toggle, "node", text=setup.AGREE)
    button = ET.SubElement(root, "node", clickable="true", enabled=str(checked).lower())
    ET.SubElement(button, "node", text="Xác nhận")
    return list(root.iter())


class SetupSafety(unittest.TestCase):
    def setUp(self):
        blocked = patch("subprocess.run", side_effect=AssertionError("Unexpected subprocess"))
        self.addCleanup(blocked.stop)
        self.process = blocked.start()

    def test_disposable_and_exact_target_required(self):
        for args in ([], ["--disposable", "--serial", "emulator-5594"],
                     ["--disposable", "--serial", "phone"], ["--disposable", "--avd", "other"]):
            with self.subTest(args=args), patch.object(sys, "argv", ["setup", *args]), \
                    contextlib.redirect_stderr(io.StringIO()), self.assertRaises(SystemExit) as error:
                setup.main()
            self.assertEqual(2, error.exception.code)
        self.process.assert_not_called()

    def test_serial_alone_does_not_authorize(self):
        def wrong_device(*args, **kwargs):
            output = b"another_avd\nOK\n" if "emu" in args[0] else b"1"
            return subprocess.CompletedProcess(args[0], 0, output)
        self.process.side_effect = wrong_device
        with patch.object(sys, "argv", ["setup", "--disposable", "--accept-test-policy", "--voice"]), \
                self.assertRaisesRegex(RuntimeError, "Wrong AVD"):
            setup.main()
        self.assertEqual([call.args[0][3:] for call in self.process.call_args_list],
                         [["shell", "getprop", "ro.kernel.qemu"], ["emu", "avd", "name"]])

    def test_external_dialog_aborts(self):
        device = Mock()
        device.shell.return_value = '<hierarchy><node package="other" /></hierarchy>'
        with self.assertRaisesRegex(RuntimeError, "foreground"):
            setup.snapshot(device)
        device.tap.assert_not_called()

    def test_no_automatic_policy_choice(self):
        device = Mock()
        with patch.object(setup, "snapshot", return_value=policy(False)), \
                self.assertRaisesRegex(RuntimeError, "Pending policy"):
            setup.onboard(device, False)
        device.tap.assert_not_called()

    def test_preselected_consent_aborts(self):
        device = Mock()
        with patch.object(setup, "snapshot", return_value=policy(True)), \
                self.assertRaisesRegex(RuntimeError, "Policy gate"):
            setup.onboard(device, True)
        device.tap.assert_not_called()

    def test_policy_and_first_name_only(self):
        device = Mock()
        device.screen.return_value = policy(True)
        device.home.return_value = screen("Jovi", setup.HOME, OFF)
        steps = [policy(False), screen(setup.INTRO, "Jovi", "Bắt đầu")]
        steps[1][-1].set("bounds", "[20,800][1000,900]")
        with patch.object(setup, "snapshot", side_effect=steps), patch.object(setup, "history_off") as history, \
                contextlib.redirect_stdout(io.StringIO()):
            setup.onboard(device, True)
        self.assertEqual(device.tap.call_count, 2)
        device.click.assert_called_once_with(steps[1], "Bắt đầu")
        history.assert_called_once_with(device)
        self.assertFalse(any("grant" in call.args for call in device.shell.call_args_list))

    def test_history_enabled_aborts(self):
        device = Mock()
        device.home.return_value = screen("Luna", setup.HOME, OFF)
        device.screen.side_effect = [screen("Lịch sử"), screen("Đóng", "Xóa tất cả")]
        with patch.object(setup, "snapshot", return_value=device.home.return_value), \
                contextlib.redirect_stdout(io.StringIO()), self.assertRaisesRegex(RuntimeError, "History"):
            setup.onboard(device, False)
        self.assertEqual([call.args[-1] for call in device.click.call_args_list], ["Hội thoại", "Lịch sử"])

    def test_never_replace_an_unexpected_name(self):
        device = Mock()
        device.home.return_value = screen("other", setup.HOME, OFF)
        with self.assertRaisesRegex(RuntimeError, "non-test profile"):
            setup.voice(device)
        device.click.assert_not_called()
        device.shell.assert_not_called()


if __name__ == "__main__":
    unittest.main()

"""Pure Python checks. No adb, emulator, or Gradle needed."""
from argparse import Namespace
import hashlib
import json
import os
from pathlib import Path
import struct
import tempfile
import unittest
from unittest.mock import patch

import run


def payload(profile):
    events = [{"event": "ready"}]
    if profile in run.ASR:
        events += [dict(event="command", id=n, exact=n not in (3, 7, 12), review=False, empty=False,
                        complete=True, abbreviated=n in (3, 7, 12)) for n in run.PLAN[profile]]
    else:
        if profile == "combo":
            events.append({"event": "opting_in"})
        events.extend([{"event": "home"}, {"event": "background"}])
        for n in run.PLAN[profile]:
            cmd, answer = run.SIX[n] if profile == "six" else (-1, run.COMBO.get(n, "retry"))
            events.append(dict(event="trial", id=n, panel=profile != "negative", wake_ms=740,
                               command=cmd, command_ms=600 if profile == "six" else 0,
                               reply=answer, reply_ms=1700))
        events.append({"event": "overlap", "count": 0})
        if profile == "combo":
            events.append({"event": "restored"})
    return events + [{"event": "ready"}, {"event": "done"}]


class Regression(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        run.OUT.mkdir(parents=True, exist_ok=True)

    def test_version4_guard(self):
        for code, version, flags, ok in (
                (54, "4.0.0-beta01", " DEBUGGABLE", True), (53, "3.0.0", "", False),
                (54, "4.0.0-beta01", "", False), (52, "3.0.0-beta.25", " DEBUGGABLE", False)):
            package = f"versionCode={code} versionName={version}{flags}"
            with self.subTest(code=code, flags=flags), patch.object(run, "adb", return_value="JoviQA29Dec\nOK"), \
                    patch.object(run, "shell", side_effect=["1", "1", "36", "0", "x86_64", package, ""]):
                if ok:
                    run.guard(beta4=True)
                else:
                    with self.assertRaises(RuntimeError):
                        run.guard(beta4=True)

    def test_guards(self):
        with patch.object(run, "adb", return_value="OtherAVD\nOK"), patch.object(run, "shell") as shell:
            with self.assertRaises(RuntimeError):
                run.guard()
            shell.assert_not_called()

    def test_wrong_apk(self):
        with patch.object(run, "adb", return_value="JoviQA29Dec\nOK"), patch.object(
                run, "shell", side_effect=["1", "1", "36", "0", "x86_64", "DEBUGGABLE versionCode=41 versionName=3.0.0-beta.14"]):
            with self.assertRaisesRegex(RuntimeError, "3.0.0-beta.25"):
                run.guard()

    def test_power(self):
        rows = payload("negative")
        self.assertTrue(run.summarize("negative", rows)["pass"])
        rows[3]["wake_ms"] = 0
        self.assertFalse(run.summarize("negative", rows)["pass"])
        rows[3]["wake_ms"] = 200
        rows[4]["panel"] = True
        self.assertEqual([38], run.summarize("negative", rows)["false_wakes"])

    def test_combined(self):
        rows = payload("combo")
        self.assertEqual(5, run.summarize("combo", rows)["matched"])
        rows[6]["panel"] = False  # Battery missed in Beta 14.
        result = run.summarize("combo", rows)
        self.assertEqual(4, result["matched"])
        self.assertEqual([27], result["missed"])
        self.assertFalse(result["pass"])
        rows[6]["panel"] = True
        rows[9]["reply"] = "device_action"
        self.assertFalse(run.summarize("combo", rows)["pass"])

    def test_command_baseline(self):
        rows = payload("commands")
        self.assertTrue(run.summarize("commands", rows)["pass"])
        rows[1]["exact"] = False
        self.assertFalse(run.summarize("commands", rows)["pass"])

    def test_answer_and_latency(self):
        rows = payload("six")
        self.assertTrue(run.summarize("six", rows)["pass"])
        rows[3]["reply_ms"] = 2100
        rows[4]["command_ms"] = 0
        rows[5]["reply"] = "date"
        result = run.summarize("six", rows)
        self.assertEqual(3, result["within_2s"])
        self.assertEqual([26, 28], result["missed"])
        self.assertFalse(result["pass"])

    def test_incomplete_trial(self):
        rows = payload("six")
        rows.pop(3)
        with self.assertRaisesRegex(RuntimeError, "Missing"):
            run.summarize("six", rows)

    def test_cleanup_on_interruption(self):
        events = [{"event": "opting_in"}, {"event": "home"}]
        with patch.object(run, "state", side_effect=["null", "0", run.SERVICE, "null", "0", "null", "0"]), \
                patch.object(run, "put") as restored, patch.object(run, "execute", side_effect=KeyboardInterrupt), \
                patch.object(run, "shell", return_value='VOICE25 {"event":"restored"}\nINSTRUMENTATION_CODE: -1'):
            with self.assertRaises(KeyboardInterrupt):
                run.run("combo", events)
            restored.assert_called_once_with(run.ACCESS, "null")

    def test_variants_and_preexisting_package(self):
        debug = "versionCode=52 versionName=3.0.0-beta.25 DEBUGGABLE"
        official = "versionCode=53 versionName=3.0.0"
        for release, package, existing, ok in [
            (False, debug, "", True), (True, official, "", True),
            (False, official, "", False), (True, debug, "", False),
            (True, official + " DEBUGGABLE", "", False),
            (True, official + "-beta.25", "", False),
            (False, debug.replace("52", "53"), "", False),
            (False, debug.replace(" DEBUGGABLE", ""), "", False),
            (True, official, "package:" + run.INS, False)
        ]:
            with self.subTest(release=release, package=package, existing=existing), \
                    patch.object(run, "adb", return_value="JoviQA29Dec\nOK"), \
                    patch.object(run, "shell", side_effect=["1", "1", "36", "0", "x86_64", package, existing]):
                if ok:
                    run.guard(release)
                else:
                    with self.assertRaises(RuntimeError):
                        run.guard(release)
        self.assertEqual(run.ADB[1:], ["-s", "emulator-5592"])

    def test_signer_and_bytes(self):
        path = Path(__file__)
        digest = hashlib.sha256(path.read_bytes()).hexdigest()
        with patch.object(run, "signer", return_value=run.RELEASE_CERT) as cert:
            with self.assertRaisesRegex(RuntimeError, "differs"):
                run.verify_target(path, "0" * 64, True)
            cert.assert_not_called()
            self.assertEqual(run.verify_target(path, digest, True), run.RELEASE_CERT)
            with self.assertRaisesRegex(RuntimeError, "certificate"):
                run.verify_target(path, digest, False)
            cert.return_value = "1" * 64
            with self.assertRaisesRegex(RuntimeError, "certificate"):
                run.verify_target(path, digest, True)

    def test_release_password_environment(self):
        with patch.dict(os.environ, {run.KEY_ENV: "fake-for-test"}):
            opts = list(map(str, run.signing_options(True)))
            self.assertNotIn("fake-for-test", " ".join(opts))
            self.assertEqual(opts.count("env:" + run.KEY_ENV), 2)
            self.assertNotIn(run.KEY_ENV, run.child_env())
            self.assertNotIn("env:" + run.KEY_ENV, run.signing_options(False))
            del os.environ[run.KEY_ENV]
            with self.assertRaisesRegex(RuntimeError, run.KEY_ENV):
                run.signing_options(True)

    def test_signer_output(self):
        line = f"Signer #1 certificate SHA-256 digest: {run.RELEASE_CERT}\r\n".encode()
        with patch.object(run.subprocess, "run") as proc:
            proc.return_value.stdout = b"Signer #1 certificate DN: test\n" + line
            self.assertEqual(run.signer("tests.apk"), run.RELEASE_CERT)
            proc.return_value.stdout += line.replace(b"#1", b"#2")
            with self.assertRaises(RuntimeError):
                run.signer("tests.apk")

    def test_signal_variants(self):
        samples = struct.pack("<5h", -32768, -28, 0, 120, 32767)
        self.assertEqual(samples, run.transform(samples, "clean", "test"))
        self.assertEqual((-8192, -7, 0, 30, 8192), struct.unpack("<5h", run.transform(samples, "low", "test")))
        noise = run.transform(bytes(3200), "noise", "commands/3")
        self.assertEqual(noise, run.transform(bytes(3200), "noise", "commands/3"))
        self.assertNotEqual(noise, run.transform(bytes(3200), "noise", "commands/7"))
        self.assertTrue(0 < max(map(abs, struct.unpack("<1600h", noise))) <= 90)
        self.assertEqual(len(samples), len(run.transform(samples, "noise", "limits")))
        with self.assertRaises(RuntimeError):
            run.transform(b"x", "noise", "test")

    def test_focus_and_verbatim(self):
        rows = payload("focus")
        result = run.summarize("focus", rows)
        self.assertFalse(result["pass"])
        self.assertEqual(result["missed"], [3, 7, 12])
        for row in rows[1:4]:
            row.update(exact=True, abbreviated=False)
        self.assertTrue(run.summarize("focus", rows)["verbatim_pass"])
        self.assertNotIn("focus", run.ALL)
        rows = payload("commands")
        result = run.summarize("commands", rows)
        self.assertEqual(result["exact"], 22)
        self.assertFalse(result["verbatim_pass"])
        rows[4].update(exact=True, abbreviated=False)
        rows[3].update(exact=False, abbreviated=True)
        self.assertFalse(run.summarize("commands", rows)["pass"])

    def test_latency_is_independent(self):
        rows = payload("six")
        rows[3]["reply_ms"] = 2001
        result = run.summarize("six", rows)
        self.assertTrue(result["pass"])
        self.assertFalse(result["within_2s_pass"])
        self.assertEqual(5, result["within_2s"])
        rows[-3]["count"] = 1
        self.assertFalse(run.summarize("six", rows)["pass"])

    def test_missing_restoration_and_background(self):
        rows = payload("combo")
        del rows[-3]
        with self.assertRaisesRegex(RuntimeError, "restored"):
            run.summarize("combo", rows)
        rows = payload("negative")
        del rows[1]
        with self.assertRaisesRegex(RuntimeError, "launcher"):
            run.summarize("negative", rows)

    def test_repetition_and_uninstall(self):
        args = Namespace(release=True, action="focus", audio="noise", repeat=2)
        with tempfile.TemporaryDirectory(dir=run.OUT) as directory, patch.object(run, "OUT", Path(directory)), \
                patch.object(run, "shell", side_effect=["", "package:" + run.INS, ""]), \
                patch.object(run, "adb", return_value="Success") as adb, \
                patch.object(run, "installed", return_value=("/base.apk", "digest")), \
                patch.object(run, "run", side_effect=[{"pass": False}, {"pass": True}]):
            self.assertEqual(2, run.trials(args, "tests.apk", "digest", run.RELEASE_CERT))
            record = json.loads(next(Path(directory).glob("*.json")).read_text())
            self.assertEqual(list(record["profiles"]), ["focus", "focus-2"])
            self.assertTrue(record["completed"] and record["uninstalled"])
            adb.assert_called_with("uninstall", run.INS)

    def test_uninstall_after_failure(self):
        args = Namespace(release=False, action="commands", audio="clean", repeat=1)
        with tempfile.TemporaryDirectory(dir=run.OUT) as directory, patch.object(run, "OUT", Path(directory)), \
                patch.object(run, "shell", side_effect=["", "package:" + run.INS, ""]), \
                patch.object(run, "adb", return_value="Success") as adb, \
                patch.object(run, "run", side_effect=KeyboardInterrupt):
            with self.assertRaises(KeyboardInterrupt):
                run.trials(args, "tests.apk", "digest", "other")
            record = json.loads(next(Path(directory).glob("*.json")).read_text())
            self.assertFalse(record["completed"])
            self.assertTrue(record["uninstalled"])
            adb.assert_called_with("uninstall", run.INS)


if __name__ == "__main__":
    unittest.main()

"""Pure Python checks. No adb, emulator, or Gradle needed."""
from argparse import Namespace
import hashlib
import json
import math
import os
from pathlib import Path
import struct
import tempfile
import unittest
from unittest.mock import call, patch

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

    def test_beta411_requires_its_own_debug_build(self):
        for code, version, flags, ok in (
                (56, "4.1.1-beta", " DEBUGGABLE", True), (56, "4.1.1-beta", "", False),
                (55, "4.1.1-beta", " DEBUGGABLE", False), (56, "4.1.1-beta01", " DEBUGGABLE", False)):
            package = f"versionCode={code} versionName={version}{flags}"
            with self.subTest(package=package), patch.object(run, "adb", return_value="JoviQA29Dec\nOK"), \
                    patch.object(run, "shell", side_effect=["1", "1", "36", "0", "x86_64", package, ""]):
                if ok:
                    run.guard(beta411=True)
                else:
                    with self.assertRaises(RuntimeError):
                        run.guard(beta411=True)
        for other in ("release", "beta4"):
            with self.assertRaises(RuntimeError):
                run.target_version(beta411=True, **{other: True})

    def test_beta42_requires_its_own_debug_build(self):
        for code, version, flag, ok in (
                (57, "4.2.0-beta", "DEBUGGABLE", True),
                (56, "4.1.1-beta", "DEBUGGABLE", False),
                (56, "4.2.0-beta", "DEBUGGABLE", False),
                (57, "4.2.0-beta01", "DEBUGGABLE", False),
                (57, "4.2.0-beta", "NOT_DEBUGGABLE", False),
                (57, "4.2.0-beta", "", False)):
            package = f"versionCode={code} versionName={version} flags=[ {flag} ]"
            with self.subTest(package=package), patch.object(run, "adb", return_value="JoviQA29Dec\nOK"), \
                    patch.object(run, "shell", side_effect=["1", "1", "36", "0", "x86_64", package, ""]):
                if ok:
                    run.guard(beta42=True)
                else:
                    with self.assertRaisesRegex(RuntimeError, r"debug 4\.2\.0-beta"):
                        run.guard(beta42=True)

    def test_version_switches(self):
        default = run.parse_args(["commands"])
        self.assertEqual(default.audio, "clean")
        self.assertEqual((52, "3.0.0-beta.25"),
                         run.target_version(default.release, default.beta4, default.beta411, default.beta42))
        self.assertEqual(run.target_version(beta42=True), (57, "4.2.0-beta"))
        for other in ("release", "beta4", "beta411"):
            with self.subTest(other=other), self.assertRaisesRegex(RuntimeError, "Conflicting"):
                run.target_version(beta42=True, **{other: True})
            with self.subTest(other=other), patch("sys.stderr"), self.assertRaises(SystemExit) as exc:
                run.parse_args(["commands", "--beta42", "--" + other])
            self.assertEqual(2, exc.exception.code)
        for mode in ("rapid", "tempo", "fast"):
            args = run.parse_args(["build", "--beta42", "--audio", mode])
            self.assertTrue(args.beta42)
            self.assertEqual(args.audio, mode)

    def test_beta42_preflight_and_report(self):
        argv = ["run.py", "commands", "--beta42", "--disposable", "--audio", "tempo", "--apk", "debug.apk"]
        with tempfile.TemporaryDirectory(dir=run.OUT) as tmp, patch.object(run, "OUT", Path(tmp)), \
                patch("sys.argv", argv), patch.dict(os.environ), patch.object(run, "guard") as guard, \
                patch.object(run, "installed", return_value=("/base.apk", "digest")), \
                patch.object(run, "verify_target", return_value="test-cert"), \
                patch.object(run, "build", return_value="test-cert") as build, \
                patch.object(run, "shell", side_effect=["", "package:" + run.INS, ""]), \
                patch.object(run, "adb", return_value="Success"), patch.object(run, "run", return_value={"pass": True}):
            self.assertEqual(run.main(), 0)
            self.assertEqual(guard.call_args_list, [call(False, False, False, True)] * 2)
            self.assertEqual(build.call_args.args[1:], (False, "tempo"))
            report = json.loads(next(Path(tmp).glob("*-57-tempo-commands.json")).read_text())
            self.assertEqual(report["version"], "4.2.0-beta")
            self.assertEqual(report["version_code"], 57)
            self.assertEqual(report["audio"], "tempo")
            self.assertTrue(report["completed"] and report["uninstalled"])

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
        report = run.summarize("commands", rows)
        self.assertTrue(report["pass"])
        self.assertEqual((25, 22), (report["complete"], report["exact"]))
        rows[1]["complete"] = False
        self.assertEqual(24, run.summarize("commands", rows)["complete"])
        self.assertFalse(run.summarize("commands", rows)["pass"])
        rows[1]["complete"] = True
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

    def test_changed_fixtures_stop_packaging(self):
        source = struct.pack("<2h", 20000, -5000)
        valid = hashlib.sha256(hashlib.sha256(source).digest()).hexdigest()
        for digest, error in (("0" * 64, "Unexpected commands audio"), (valid, "Unexpected command labels")):
            fixtures = {"commands": ("fixture", [0], digest)}
            with self.subTest(error=error), patch.object(run, "FIXTURES", fixtures), \
                    patch.object(Path, "read_bytes", return_value=source), \
                    patch.object(run.subprocess, "run") as proc, self.assertRaisesRegex(RuntimeError, error):
                run.build("tests.apk", mode="tempo")
            proc.assert_not_called()

    def test_weak_input_after_startup_and_faster_playback(self):
        data = struct.pack("<1001h", *([0] * 500 + [27500] * 501))
        # Digest measured with the original 4.1.1-beta transform.
        self.assertEqual(hashlib.sha256(run.transform(data, "fast", "commands/1")).hexdigest(),
                         "987ef548574590552fb039a098a8a0e67b2bbc05d72e144cf158ad07008fba9d")
        for mode, onset, prefix in (("padded", 500, 3200), ("fast", 400, 3200),
                                    ("rapid", 439, 3200), ("drop", 500, 6500)):
            result = run.transform(data, mode, "commands/1")
            self.assertEqual(result, run.transform(data, mode, "commands/1"))
            values = struct.unpack(f"<{prefix + 1001}h", result)
            self.assertEqual(next(i for i, s in enumerate(values[prefix:]) if s > 100), onset)
            self.assertTrue(237 <= values[prefix + onset] <= 263)
            if mode == "drop":
                self.assertTrue(350 < max(map(abs, values[:prefix])) <= 410)
            else:
                self.assertFalse(any(values[:prefix]))
            if mode == "fast":
                self.assertLessEqual(max(map(abs, values[-200:])), 13)

    def test_duration_pitch_and_noise_floor(self):
        # 173 Hz is deliberately not aligned to the tempo algorithm's 20 ms hop.
        tone = struct.pack("<16000h", *(round(27000 * math.sin(math.tau * 173 * i / 16000)) for i in range(16000)))
        for mode, duration, pitch in (("tempo", 12800, 173), ("fast", 12800, 216.25), ("rapid", 14036, 197.22)):
            with self.subTest(mode=mode):
                data = run.transform(tone, mode, "commands/4")
                self.assertEqual(data, run.transform(tone, mode, "commands/4"))
                samples = struct.unpack("<19200h", data)
                self.assertFalse(any(samples[:3200]))
                signal = samples[3200:3200 + duration]
                self.assertTrue(240 <= max(map(abs, signal)) <= 259)
                self.assertLessEqual(max(map(abs, samples[3200 + duration:])), 13)
                # Count complete excursions above and below the injected noise.
                high = False
                cycles = 0
                for sample in signal:
                    if sample > 100 and not high:
                        high = True
                        cycles += 1
                    elif sample < -100:
                        high = False
                self.assertAlmostEqual(cycles * 16000 / duration, pitch, delta=2)

    def test_small_and_partial_tempo_windows(self):
        for n in (1, 2, 599, 600, 601, 999, 1000, 1001, 1111, 1631):
            with self.subTest(n=n):
                samples = run.transform(struct.pack(f"<{n}h", *([32767] * n)), "tempo", "commands/2")
                values = struct.unpack(f"<{n + 3200}h", samples)[3200:]
                end = (n * 4 + 4) // 5
                self.assertTrue(all(285 <= val <= 311 for val in values[:end]))
                self.assertTrue(all(abs(val) <= 13 for val in values[end:]))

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

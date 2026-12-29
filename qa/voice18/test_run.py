"""Pure Python checks. No adb, emulator, or Gradle needed."""
import unittest
from unittest.mock import patch

import run


def payload(profile):
    events = [{"event": "ready"}]
    if profile == "commands":
        events += [dict(event="command", id=n, exact=n not in (3, 7, 12), review=False, empty=False,
                        complete=True, abbreviated=n in (3, 7, 12)) for n in range(25)]
    else:
        events.append({"event": "background"})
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
    def test_guards(self):
        with patch.object(run, "adb", return_value="OtherAVD\nOK"), patch.object(run, "shell") as shell:
            with self.assertRaises(RuntimeError):
                run.guard()
            shell.assert_not_called()

    def test_wrong_apk(self):
        with patch.object(run, "adb", return_value="JoviQA29Dec\nOK"), patch.object(
                run, "shell", side_effect=["1", "1", "36", "0", "DEBUGGABLE versionCode=41 versionName=3.0.0-beta.14"]):
            with self.assertRaisesRegex(RuntimeError, "Beta 18"):
                run.guard()

    def test_power(self):
        rows = payload("negative")
        self.assertTrue(run.summarize("negative", rows)["pass"])
        rows[2]["wake_ms"] = 0
        self.assertFalse(run.summarize("negative", rows)["pass"])
        rows[2]["wake_ms"] = 200
        rows[3]["panel"] = True
        self.assertEqual([38], run.summarize("negative", rows)["false_wakes"])

    def test_combined(self):
        rows = payload("combo")
        self.assertEqual(5, run.summarize("combo", rows)["matched"])
        rows[4]["panel"] = False  # Battery missed in Beta 14.
        result = run.summarize("combo", rows)
        self.assertEqual(4, result["matched"])
        self.assertEqual([27], result["missed"])
        self.assertTrue(result["pass"])
        rows[7]["reply"] = "device_action"
        self.assertFalse(run.summarize("combo", rows)["pass"])

    def test_command_baseline(self):
        rows = payload("commands")
        self.assertTrue(run.summarize("commands", rows)["pass"])
        rows[1]["exact"] = False
        self.assertFalse(run.summarize("commands", rows)["pass"])

    def test_answer_and_latency(self):
        rows = payload("six")
        self.assertTrue(run.summarize("six", rows)["pass"])
        rows[2]["reply_ms"] = 2100
        rows[3]["command_ms"] = 0
        rows[4]["reply"] = "date"
        result = run.summarize("six", rows)
        self.assertEqual(3, result["within_2s"])
        self.assertEqual([26, 28], result["missed"])
        self.assertFalse(result["pass"])

    def test_incomplete_trial(self):
        rows = payload("six")
        rows.pop(2)
        with self.assertRaisesRegex(RuntimeError, "Missing"):
            run.summarize("six", rows)

    def test_cleanup_on_interruption(self):
        events = [{"event": "opting_in"}, {"event": "home"}]
        with patch.object(run, "state", side_effect=["null", "0", run.SERVICE, "null", "0", "null", "0"]), \
                patch.object(run, "put") as restored, patch.object(run, "execute", side_effect=KeyboardInterrupt), \
                patch.object(run, "shell", return_value='VOICE18 {"event":"restored"}\nINSTRUMENTATION_CODE: -1'):
            with self.assertRaises(KeyboardInterrupt):
                run.run("combo", events)
            restored.assert_called_once_with(run.ACCESS, "null")


if __name__ == "__main__":
    unittest.main()

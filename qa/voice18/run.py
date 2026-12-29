"""Jovi Beta 18 synthetic voice trials. Only for JoviQA29Dec on emulator-5592."""
import argparse
import datetime
import hashlib
import json
import os
from pathlib import Path
import queue
import re
import subprocess
import sys
import tempfile
import threading
import time
import zipfile

SOURCE = Path(__file__).resolve().parent
WORK = SOURCE.parents[1] / "work"
OUT = WORK / "voice18"
DEV = Path(r"D:\AndroidDev")
SDK = DEV / "Sdk"
BUILD = SDK / "build-tools/36.0.0"
ANDROID = SDK / "platforms/android-36.1/android.jar"
APP = "vn.jovi.assistant"
INS = "vn.jovi.qa18"
RUNNER = INS + "/" + APP + ".VoiceTrials"
ADB = [str(SDK / "platform-tools/adb.exe"), "-s", "emulator-5592"]
SERVICE = APP + "/" + APP + ".TikTokService"
ACCESS = "enabled_accessibility_services"
ON = "accessibility_enabled"
VERSION = "3.0.0-beta.18"
SIX = {25: (0, "clock"), 26: (11, "date"), 28: (6, "name"), 29: (8, "date"),
       32: (12, "battery"), 33: (11, "date")}
# Combo fixture indices refer to actual PCM pairs, not the qa14 script's sample labels.
COMBO = {25: "clock", 26: "date", 27: "battery", 28: "clock", 29: "clock"}
PLAN = {"six": list(SIX), "negative": list(range(37, 47)), "combo": list(range(25, 32)),
        "commands": list(range(25))}
FIXTURES = {
    "wake": ("qa13/e2e13", sorted(set(SIX) | set(PLAN["negative"]) | {x[0] for x in SIX.values()}),
             "181bac3ed27352259738ecf1754b13d5333b4a0a2ec6d5384963565ec2834780"),
    "combo": ("combo14", PLAN["combo"], "ced1bf714b5aa3570794a31e9aac590ec0e2c63140d9b0c8cba2f4f88c0ac7a1"),
    "commands": ("qa13/probeE", PLAN["commands"], "01e929b1d2c0c57cafd9a71147f99837e60f95c9f47c0aa753492934a72dbc34"),
}


def check(ok, why):
    if not ok:
        raise RuntimeError(why)


def build():
    """Build only the test APK in an isolated work directory. No Gradle or ADB."""
    def run(*args):
        subprocess.run(list(map(str, args)), cwd=directory, check=True, timeout=100)

    with tempfile.TemporaryDirectory(dir=OUT) as tmp:
        directory = Path(tmp)
        for folder, (location, ids, digest) in FIXTURES.items():
            assets = directory / "assets" / folder
            assets.mkdir(parents=True)
            h = hashlib.sha256()
            for i in ids:
                audio = (WORK / location / "assets" / f"{i}.pcm").read_bytes()
                h.update(hashlib.sha256(audio).digest())
                (assets / f"{i}.pcm").write_bytes(audio)
            check(h.hexdigest() == digest, f"Unexpected {folder} audio")
        labels = (WORK / "qa13/probeE/assets/cases.txt").read_bytes()
        check(hashlib.sha256(labels).hexdigest() == "1fc5cf70f7d4828db489c99e1588be0d86b7b0661bf0eb07f5211ddbdd3404dd",
              "Unexpected command labels")
        rows = [row.split("\t") for row in labels.decode("utf8").splitlines()[:25]]
        check([int(r[0]) for r in rows if r[2] == "CMD"] == PLAN["commands"], "Command table mismatch")
        (directory / "assets/commands.txt").write_text("\n".join(r[3] for r in rows), encoding="utf8")
        (directory / "classes").mkdir()
        (directory / "dex").mkdir()
        run(DEV / "android-studio/jbr/bin/javac.exe", "--release", "17", "-encoding", "UTF-8", "-classpath",
            ANDROID, "-d", "classes", SOURCE / "VoiceTrials.java", SOURCE / "GuestInput.java")
        run(BUILD / "d8.bat", "--lib", ANDROID, "--min-api", 29, "--output", "dex",
            *sorted((directory / "classes").rglob("*.class")))
        run(BUILD / "aapt2.exe", "link", "--manifest", SOURCE / "AndroidManifest.xml",
            "-I", ANDROID, "-o", "raw.apk")
        with zipfile.ZipFile(directory / "raw.apk", "a") as z:
            for file in sorted((directory / "assets").rglob("*")):
                if file.is_file():
                    z.write(file, file.relative_to(directory).as_posix(), zipfile.ZIP_DEFLATED)
            z.write(directory / "dex/classes.dex", "classes.dex")
        run(BUILD / "zipalign.exe", "-f", 4, "raw.apk", "aligned.apk")
        run(BUILD / "apksigner.bat", "sign", "--ks", DEV / "JoviUser/debug.keystore",
            "--ks-key-alias", "androiddebugkey", "--ks-pass", "pass:android", "--key-pass", "pass:android",
            "--out", "tests.apk", "aligned.apk")
        run(BUILD / "apksigner.bat", "verify", "tests.apk")
        with zipfile.ZipFile(directory / "tests.apk") as signed:
            check(signed.testzip() is None and len(signed.namelist()) == 60, "Bad test package contents")
        (directory / "tests.apk").replace(OUT / "tests.apk")
    print("PASS instrumentation build, signature and audio checks", flush=True)


def adb(*args, timeout=45):
    result = subprocess.run([*ADB, *map(str, args)], capture_output=True, timeout=timeout)
    check(result.returncode == 0, "ADB failed. Check that the QA emulator is running")
    return result.stdout.decode("utf-8", errors="replace").strip()


def shell(*args):
    return adb("shell", *args)


def guard():
    check(adb("emu", "avd", "name").splitlines()[:1] == ["JoviQA29Dec"], "Unexpected AVD")
    check(any(shell("getprop", k) == "1" for k in ("ro.boot.qemu", "ro.kernel.qemu")), "Emulator required")
    check(shell("getprop", "sys.boot_completed") == "1" and shell("getprop", "ro.build.version.sdk") == "36",
          "Expected booted API 36 emulator")
    check(shell("am", "get-current-user") == "0", "Expected primary QA user")
    package = shell("dumpsys", "package", APP)
    check(re.search(r"\bversionCode=45\b", package) and re.search(r"\bversionName=3\.0\.0-beta\.18(?:\s|$)", package)
          and "DEBUGGABLE" in package, "Install the Beta 18 debug APK first")
    check(not shell("pm", "list", "packages", INS), "Test package already present")


def state(name):
    return shell("settings", "get", "secure", name)


def put(name, value):
    if value == "null":
        shell("settings", "delete", "secure", name)
    else:
        shell("settings", "put", "secure", name, value or "''")


def launcher():
    deadline = time.monotonic() + 5
    while True:
        top = shell("dumpsys","activity","activities").splitlines()
        if any(re.search(r"(?i)(?:topResumedActivity|mResumedActivity|ResumedActivity)[:=].*?u0 [a-zA-Z0-9_.]*launcher[a-zA-Z0-9_.]*/", line) for line in top):
            return True
        if time.monotonic() >= deadline:
            return False
        time.sleep(0.25)


def summarize(profile, events):
    kind = "command" if profile == "commands" else "trial"
    rows = [e for e in events if e["event"] == kind]
    check([r["id"] for r in rows] == PLAN[profile], "Missing, repeated or out-of-order trial")
    check([e["event"] for e in events].count("ready") == 2 and events[-1]["event"] == "done",
          "Missing preflight or completion")
    report = {"total": len(rows)}
    if profile == "commands":
        report.update(exact=sum(r["exact"] for r in rows), review=sum(r["review"] for r in rows),
                      abbreviated=sum(r["abbreviated"] for r in rows), empty=sum(r["empty"] for r in rows),
                      missed=[r["id"] for r in rows if not r["exact"]])
        report["pass"] = report["exact"] >= 22 and all(r["complete"] for r in rows)
        return report
    check(sum(e["event"] == "background" for e in events) == 1, "Missing launcher check")
    overlap = [e["count"] for e in events if e["event"] == "overlap"]
    check(len(overlap) == 1, "Missing recorder count")
    report["overlap"] = overlap[0]
    report["panels"] = sum(r["panel"] for r in rows)
    report["no_signal"] = [r["id"] for r in rows if r["wake_ms"] < 100]
    valid = not report["no_signal"] and report["overlap"] == 0
    if profile == "negative":
        report["false_wakes"] = [r["id"] for r in rows if r["panel"]]
        report["pass"] = valid and not report["panels"]
        return report
    if profile == "six":
        expected = {i: pair[1] for i, pair in SIX.items()}
        report["missing_command"] = [r["id"] for r in rows
                                     if r["command"] != SIX[r["id"]][0] or r["command_ms"] < 100]
    else:
        check(any(e["event"] == "restored" for e in events), "Combination mode not restored")
        expected = COMBO
        report["extra"] = {r["id"]: r["reply"] for r in rows if r["id"] not in expected}
        # 30 is a flashlight instruction. It must never run without consent.
        valid = valid and report["extra"][30] in {"retry", "confirmation", "listening", "none"}
        valid = valid and all(r["command"] == -1 and r["reply"] != "device_action" for r in rows)
    matched = [r for r in rows if r["panel"] and expected.get(r["id"]) == r["reply"]
               and r["reply_ms"] >= 0 and r["id"] not in report.get("missing_command", [])
               and r["id"] not in report["no_signal"]]
    report.update(supported=len(expected), matched=len(matched),
                  missed=[i for i in expected if not any(r["id"] == i for r in matched)],
                  reply_ms=[r["reply_ms"] for r in matched],
                  within_2s=sum(r["reply_ms"] <= 2000 for r in matched))
    report["pass"] = valid and len(matched) >= (6 if profile == "six" else 4)
    return report


def execute(profile, events):
    command = [*ADB, "shell", "am", "instrument", "-w"]
    if profile != "commands":
        command.append("--no-hidden-api-checks")
    command += ["-e", "profile", profile, RUNNER]
    proc = subprocess.Popen(command, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    q = queue.Queue()

    def reader():
        for line in proc.stdout:
            q.put(line.decode("utf8", "replace").strip())
        q.put(None)

    threading.Thread(target=reader, daemon=True).start()
    deadline = time.monotonic() + (520 if profile == "commands" else 340)
    success = False
    try:
        while True:
            line = q.get(timeout=max(0, deadline - time.monotonic()))
            if line is None:
                break
            if line == "INSTRUMENTATION_CODE: -1":
                success = True
            if not line.startswith("VOICE18 "):
                continue
            event = json.loads(line.removeprefix("VOICE18 "))
            events.append(event)
            print(profile, json.dumps(event), flush=True)
            if event["event"] == "home":
                check(profile != "commands", "Unexpected overlay event")
                shell("input", "keyevent", "3")
                time.sleep(1.1)
                check(launcher(), "Launcher not active after HOME")
                put(ACCESS, SERVICE)
            elif event["event"] == "background":
                check(launcher(), "Jovi foreground during the background trial")
        check(proc.wait(timeout=10) == 0 and success, "Incomplete instrumentation")
    finally:
        if proc.poll() is None:
            proc.terminate()
            shell("am", "force-stop", APP)
            proc.wait(timeout=10)


def run(profile, events):
    old = state(ACCESS), state(ON)
    check(old[0] in ("null", "") and old[1] in ("null", "0"), "Turn off test AVD accessibility before starting")
    try:
        execute(profile, events)
        return summarize(profile, events)
    finally:
        names = [event["event"] for event in events]
        try:
            if "opting_in" in names and "restored" not in names:
                cleanup = shell("am", "instrument", "-w", "-e", "profile", "restore", RUNNER)
                check("INSTRUMENTATION_CODE: -1" in cleanup and '"event":"restored"' in cleanup,
                      "Check same-utterance setting in test app")
        finally:
            if "home" in names and state(ACCESS) in (SERVICE, APP + "/.TikTokService"):
                put(ACCESS, old[0])
                time.sleep(.4)
            if state(ACCESS) == old[0] and state(ON) != old[1] and "home" in names:
                put(ON, old[1])
            check((state(ACCESS), state(ON)) == old, "Accessibility state mismatch")


def main():
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument("action", choices=["build", "all", *PLAN])
    parser.add_argument("--disposable", action="store_true", help="Allow trials on the dedicated AVD")
    args = parser.parse_args()
    OUT.mkdir(parents=True, exist_ok=True)
    os.environ.update(JAVA_HOME=str(DEV / "android-studio/jbr"), ANDROID_HOME=str(SDK),
                      ANDROID_USER_HOME=str(DEV / "JoviUser"), TEMP=str(DEV / "Temp"), TMP=str(DEV / "Temp"))
    os.environ["PATH"] = str(DEV / "android-studio/jbr/bin") + os.pathsep + os.environ["PATH"]
    if args.action == "build":
        build()
        return 0
    check(args.disposable, "Specify --disposable only for JoviQA29Dec")
    guard()
    apk = shell("pm", "path", APP).removeprefix("package:")
    check(re.fullmatch(r"/data/app/[A-Za-z0-9_~=./-]+/base\.apk", apk), "Unexpected app installation")
    digest = shell("sha256sum", apk).split()[0]
    check(re.fullmatch("[0-9a-f]{64}", digest), "Invalid APK digest")
    build()
    stamp = datetime.datetime.now().strftime("%Y%m%d-%H%M%S-%f")
    report = OUT / f"{stamp}-{args.action}.json"
    results = {"version": VERSION, "version_code": 45, "installed_sha256": digest, "profiles": {}}
    print("REPORT", report, "APK", digest, flush=True)
    guard()
    check(adb("install", "-r", "--no-incremental", OUT / "tests.apk", timeout=100).endswith("Success"),
          "Test APK installation failed")
    try:
        shell("input", "keyevent", "82")
        for profile in PLAN if args.action == "all" else [args.action]:
            record = results["profiles"][profile] = {"events": []}
            record["summary"] = run(profile, record["events"])
            record["accessibility_restored"] = True
            print("SUMMARY", profile, json.dumps(record["summary"]), flush=True)
            report.write_text(json.dumps(results, indent=2), encoding="utf8")
    finally:
        try:
            results["uninstalled"] = adb("uninstall", INS).endswith("Success")
            check(results["uninstalled"], "QA uninstall failed")
        finally:
            report.write_text(json.dumps(results, indent=2), encoding="utf8")
    return 0 if all(record["summary"]["pass"] for record in results["profiles"].values()) else 2


if __name__ == "__main__":
    try:
        sys.exit(main())
    except (RuntimeError, OSError, subprocess.SubprocessError, queue.Empty, ValueError) as exc:
        sys.exit("FAIL " + (str(exc) if isinstance(exc, RuntimeError) else type(exc).__name__))

"""Jovi 4.2.0-beta, 4.1.1-beta, 4.0 beta, Beta 25 and 3.0 synthetic voice trials. Only for JoviQA29Dec on emulator-5592."""
import argparse
from array import array
import datetime
import hashlib
import json
import os
from pathlib import Path
import queue
import random
import re
import subprocess
import sys
import tempfile
import threading
import time
import zipfile

SOURCE = Path(__file__).resolve().parent
WORK = SOURCE.parents[1] / "work"
OUT = WORK / "r25/voiceqa"
DEV = Path(r"D:\AndroidDev")
SDK = DEV / "Sdk"
BUILD = SDK / "build-tools/36.0.0"
ANDROID = SDK / "platforms/android-36.1/android.jar"
APP = "vn.jovi.assistant"
INS = "vn.jovi.qa25"
RUNNER = INS + "/" + APP + ".VoiceTrials"
ADB = [str(SDK / "platform-tools/adb.exe"), "-s", "emulator-5592"]
SERVICE = APP + "/" + APP + ".TikTokService"
ACCESS = "enabled_accessibility_services"
ON = "accessibility_enabled"
BETA4 = (54, "4.0.0-beta01")
BETA411 = (56, "4.1.1-beta")
BETA42 = (57, "4.2.0-beta")
VERSIONS = {False: (52, "3.0.0-beta.25"), True: (53, "3.0.0")}
RELEASE_CERT = "a2e2bce35eef5cc1c88a6f04d2b7d2f23ee4fde7e5106ca091b487381b7bc07a"
SIGNER = BUILD / "apksigner.bat"
KEY_ENV = "JOVI_KEY_PASS"
ASR = {"commands", "focus"}
SIX = {25: (0, "clock"), 26: (11, "date"), 28: (6, "name"), 29: (8, "date"),
       32: (12, "battery"), 33: (11, "date")}
# Combo fixture indices refer to actual PCM pairs, not the qa14 script's sample labels.
COMBO = {25: "clock", 26: "date", 27: "battery", 28: "clock", 29: "clock"}
PLAN = {"six": list(SIX), "negative": list(range(37, 47)), "combo": list(range(25, 32)),
        "commands": list(range(25))}
ALL = tuple(PLAN)
PLAN["focus"] = [3, 7, 12]
FIXTURES = {
    "wake": ("qa13/e2e13", sorted(set(SIX) | set(PLAN["negative"]) | {x[0] for x in SIX.values()}),
             "181bac3ed27352259738ecf1754b13d5333b4a0a2ec6d5384963565ec2834780"),
    "combo": ("combo14", PLAN["combo"], "ced1bf714b5aa3570794a31e9aac590ec0e2c63140d9b0c8cba2f4f88c0ac7a1"),
    "commands": ("qa13/probeE", PLAN["commands"], "01e929b1d2c0c57cafd9a71147f99837e60f95c9f47c0aa753492934a72dbc34"),
}


def check(ok, why):
    if not ok:
        raise RuntimeError(why)


def speed_up(pcm, numerator, denominator):
    """Linear interpolation changes both duration and pitch."""
    faster = array("h")
    for j in range((len(pcm) * denominator + numerator - 1) // numerator):
        left, frac = divmod(j * numerator, denominator)
        right = min(len(pcm) - 1, left + 1)
        faster.append(round((pcm[left] * (denominator - frac) + pcm[right] * frac) / denominator))
    return faster


def compress_tempo(pcm):
    """1.25x time compression by waveform similarity overlap-add at 16 kHz."""
    # Move forward 25 ms in the input per 20 ms of output. Match waveforms
    # within 8 ms of that absolute position and crossfade over 10 ms.
    hop, overlap, radius = 320, 160, 128
    target = (len(pcm) * 4 + 4) // 5
    output = pcm[:min(target, hop + overlap)]
    for pos in range(hop, target - overlap + 1, hop):
        nominal = pos * 5 // 4
        size = min(hop + overlap, target - pos)
        lo = max(0, nominal - radius)
        hi = min(len(pcm) - size, nominal + radius)
        tail = output[pos:pos + overlap]

        def score(start, stride):
            error = sum((tail[i] - pcm[start + i]) ** 2 for i in range(0, overlap, stride))
            return error, abs(start - nominal)

        # Search at quarter resolution first, then refine to a single sample.
        coarse = min(range(lo, hi + 1, 4), key=lambda start: score(start, 4))
        best = min(range(max(lo, coarse - 3), min(hi, coarse + 3) + 1),
                   key=lambda start: score(start, 1))
        for i in range(overlap):
            output[pos + i] = round((tail[i] * (overlap - i) + pcm[best + i] * i) / overlap)
        output.extend(pcm[best + overlap:best + size])
    return output


def transform(audio, mode, seed):
    """16 kHz mono signed PCM16 LE. Strong hiss and hum can exceed the base gate."""
    check(len(audio) > 0 and len(audio) % 2 == 0, "Invalid PCM")
    if mode == "clean":
        return audio
    pcm = array("h", audio)
    if sys.byteorder == "big":
        pcm.byteswap()
    if mode == "low":
        pcm = array("h", (round(x / 4) for x in pcm))
    elif mode in ("distant", "fan", "hiss", "late", "padded", "fast", "rapid", "tempo", "drop"):
        import math
        rng = random.Random(seed)
        if mode in ("padded", "fast", "rapid", "tempo", "drop"):
            # Simulate a driver returning zeros, or hiss cutting out before
            # a quiet request. Keep the final pause long enough to measure
            # the configured endpoint and use identical noise across speeds.
            lead = array("h", (rng.randint(-410, 410) for _ in range(6500))) if mode == "drop" else array("h", [0]) * 3200
            if mode in ("fast", "rapid", "tempo"):
                if mode == "tempo":
                    faster = compress_tempo(pcm)
                else:
                    faster = speed_up(pcm, 5, 4) if mode == "fast" else speed_up(pcm, 57, 50)
                faster.extend([0] * (len(pcm) - len(faster)))
                pcm = faster
            pcm = lead + array("h", (round(x / 110) + rng.randint(-13, 13) for x in pcm))
        elif mode == "distant":
            pcm = array("h", (round(x / 110) + rng.randint(-13, 13) for x in pcm))
        elif mode == "late":
            pcm = array("h", (round(x / 6 + (730 * math.sin(i*2*math.pi*90/16000) if i >= 8000 else 0)) + rng.randint(-30, 30) for i,x in enumerate(pcm)))
        elif mode == "fan":
            pcm = array("h", (round(x / 6 + 730 * math.sin(i*2*math.pi*90/16000)) + rng.randint(-30, 30) for i,x in enumerate(pcm)))
        else:
            pcm = array("h", (round(x / 8) + rng.randint(-360, 360) for x in pcm))
    elif mode == "noise":
        randomizer = random.Random(seed)
        pcm = array("h", (max(-32768, min(32767, x + randomizer.randint(-90, 90))) for x in pcm))
    else:
        raise RuntimeError("Unknown audio mode")
    if sys.byteorder == "big":
        pcm.byteswap()
    return pcm.tobytes()


def signing_options(release):
    if release:
        check(os.environ.get(KEY_ENV), "Release QA requires JOVI_KEY_PASS in the environment")
        return ["--ks", DEV / "Signing/Jovi/release.p12", "--ks-type", "PKCS12",
                "--ks-key-alias", "jovi", "--ks-pass", "env:" + KEY_ENV, "--key-pass", "env:" + KEY_ENV]
    return ["--ks", DEV / "JoviUser/debug.keystore", "--ks-key-alias", "androiddebugkey",
            "--ks-pass", "pass:android", "--key-pass", "pass:android"]


def child_env():
    return {k: v for k, v in os.environ.items() if k.upper() != KEY_ENV}


def signer(apk):
    result = subprocess.run([str(SIGNER), "verify", "--min-sdk-version", "36", "--max-sdk-version", "36",
                             "--print-certs", str(apk)], check=True, capture_output=True, timeout=120, env=child_env())
    certs = re.findall(r"(?m)^Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]{64})\s*$",
                       result.stdout.decode("utf8", errors="replace"))
    check(len(certs) == 1, "Expected one API 36 signer")
    return certs[0].lower()


def build(destination, release=False, mode="clean"):
    """Build only the test APK in an isolated work directory. No Gradle or ADB."""
    def run(*args):
        subprocess.run(list(map(str, args)), cwd=directory, check=True, timeout=100,
                       env=None if release and args[:2] == (SIGNER, "sign") else child_env())

    options = signing_options(release)
    with tempfile.TemporaryDirectory(dir=OUT) as tmp:
        directory = Path(tmp)
        for folder, (location, ids, digest) in FIXTURES.items():
            assets = directory / "assets" / folder
            assets.mkdir(parents=True)
            h = hashlib.sha256()
            for i in ids:
                audio = (WORK / location / "assets" / f"{i}.pcm").read_bytes()
                h.update(hashlib.sha256(audio).digest())
                (assets / f"{i}.pcm").write_bytes(transform(audio, mode, f"{folder}/{i}"))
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
        run(SIGNER, "sign", *options, "--out", "tests.apk", "aligned.apk")
        cert = signer(directory / "tests.apk")
        check((cert == RELEASE_CERT) == release, "Unexpected test APK signing key")
        with zipfile.ZipFile(directory / "tests.apk") as signed:
            expected = {"AndroidManifest.xml", "resources.arsc", "classes.dex", "assets/commands.txt"}
            expected.update(f"assets/{group}/{i}.pcm" for group, (_, ids, _) in FIXTURES.items() for i in ids)
            contents = [name for name in signed.namelist() if not name.startswith("META-INF/")]
            check(signed.testzip() is None and len(contents) == len(expected) and set(contents) == expected,
                  "Bad test package contents")
        (directory / "tests.apk").replace(destination)
    print("PASS instrumentation build, signature and audio checks", flush=True)
    return cert


def adb(*args, timeout=45):
    result = subprocess.run([*ADB, *map(str, args)], capture_output=True, timeout=timeout, env=child_env())
    check(result.returncode == 0, "ADB failed. Check that the QA emulator is running")
    return result.stdout.decode("utf-8", errors="replace").strip()


def shell(*args):
    return adb("shell", *args)


def target_version(release=False, beta4=False, beta411=False, beta42=False):
    check(sum((release, beta4, beta411, beta42)) <= 1, "Conflicting target versions")
    if beta42:
        return BETA42
    if beta411:
        return BETA411
    return BETA4 if beta4 else VERSIONS[release]


def guard(release=False, beta4=False, beta411=False, beta42=False):
    code, version = target_version(release, beta4, beta411, beta42)
    check(adb("emu", "avd", "name").splitlines()[:1] == ["JoviQA29Dec"], "Unexpected AVD")
    check(any(shell("getprop", k) == "1" for k in ("ro.boot.qemu", "ro.kernel.qemu")), "Emulator required")
    check(shell("getprop", "sys.boot_completed") == "1" and shell("getprop", "ro.build.version.sdk") == "36",
          "Expected booted API 36 emulator")
    check(shell("am", "get-current-user") == "0", "Expected primary QA user")
    check(shell("getprop", "ro.product.cpu.abi") == "x86_64", "Expected x86_64 AVD")
    package = shell("dumpsys", "package", APP)
    check(re.search(rf"\bversionCode={code}(?:\s|$)", package)
          and re.search(rf"\bversionName={re.escape(version)}(?:\s|$)", package)
          and bool(re.search(r"\bDEBUGGABLE\b", package)) == (not release),
          f"Install the {'release' if release else 'debug'} {version} APK")
    check(not shell("pm", "list", "packages", INS), "Test package already present")


def installed():
    apk = shell("pm", "path", APP).removeprefix("package:")
    check(re.fullmatch(r"/data/app/[A-Za-z0-9_~=./-]+/base\.apk", apk), "Unexpected app installation")
    digest = shell("sha256sum", apk).split()
    check(digest and re.fullmatch("[0-9a-f]{64}", digest[0]), "Invalid APK digest")
    return apk, digest[0]


def verify_target(local, digest, release):
    with local.open("rb") as stream:
        check(hashlib.file_digest(stream, "sha256").hexdigest() == digest, "Installed APK differs from local APK")
    cert = signer(local)
    check((cert == RELEASE_CERT) == release, "Incorrect target certificate")
    return cert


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
    kind = "command" if profile in ASR else "trial"
    rows = [e for e in events if e["event"] == kind]
    check([r["id"] for r in rows] == PLAN[profile], "Missing, repeated or out-of-order trial")
    kinds = [e["event"] for e in events]
    check(kinds[0] == "ready" and kinds[-2:] == ["ready", "done"] and kinds.count("ready") == 2
          and kinds.count("done") == 1 and "error" not in kinds, "Missing preflight or completion")
    report = {"total": len(rows)}
    if profile in ASR:
        check(kinds == ["ready", *(["command"] * len(rows)), "ready", "done"], "Invalid ASR trace")
        report.update(complete=sum(r["complete"] for r in rows),
                      exact=sum(r["exact"] for r in rows), review=sum(r["review"] for r in rows),
                      abbreviated=sum(r["abbreviated"] for r in rows), empty=sum(r["empty"] for r in rows),
                      missed=[r["id"] for r in rows if not r["exact"]])
        report["abbreviated_ids"] = [r["id"] for r in rows if r["abbreviated"]]
        report["unexpected"] = [r["id"] for r in rows if not (r["exact"] or r["abbreviated"])]
        report["pass"] = (set(report["abbreviated_ids"]) <= set(PLAN["focus"])
                          and report["exact"] >= (22 if profile == "commands" else 3)
                          and all(r["complete"] and not r["review"] and not r["empty"]
                                  and r["exact"] != r["abbreviated"] for r in rows))
        report["verbatim_pass"] = report["pass"] and report["exact"] == report["total"]
        return report
    check(kinds.count("home") == 1 and kinds.count("background") == 1
          and kinds.index("home") < kinds.index("background") < kinds.index("trial"), "Missing launcher check")
    overlap = [e["count"] for e in events if e["event"] == "overlap"]
    check(len(overlap) == 1 and kinds.index("overlap") > max(i for i, k in enumerate(kinds) if k == "trial"),
          "Missing recorder count")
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
        check(kinds.count("opting_in") == 1 and kinds.count("restored") == 1
              and kinds.index("opting_in") < kinds.index("home") and kinds.index("restored") > kinds.index("overlap"),
              "Combination mode not restored")
        expected = COMBO
        report["extra"] = {r["id"]: r["reply"] for r in rows if r["id"] not in expected}
        # 30 is a flashlight instruction. It must never run without consent.
        valid = valid and report["extra"][30] in {"retry", "confirmation", "listening", "none"}
        valid = valid and all(r["command"] == -1 and r["reply"] != "device_action" for r in rows)
    matched = [r for r in rows if r["panel"] and r["id"] in expected and expected[r["id"]] == r["reply"]
               and r["reply_ms"] >= 0 and r["id"] not in report.get("missing_command", [])
               and r["id"] not in report["no_signal"]]
    report.update(supported=len(expected), matched=len(matched),
                  missed=[i for i in expected if not any(r["id"] == i for r in matched)],
                  reply_ms=[r["reply_ms"] for r in matched],
                  within_2s=sum(r["reply_ms"] <= 2000 for r in matched))
    report["pass"] = valid and len(matched) == len(expected)
    report["within_2s_pass"] = report["pass"] and report["within_2s"] == len(expected)
    return report


def execute(profile, events):
    command = [*ADB, "shell", "am", "instrument", "-w"]
    if profile not in ASR:
        command.append("--no-hidden-api-checks")
    command += ["-e", "profile", profile, RUNNER]
    proc = subprocess.Popen(command, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, env=child_env())
    q = queue.Queue()

    def reader():
        for line in proc.stdout:
            q.put(line.decode("utf8", "replace").strip())
        q.put(None)

    threading.Thread(target=reader, daemon=True).start()
    deadline = time.monotonic() + (520 if profile in ASR else 340)
    success = False
    denied = False
    try:
        while True:
            line = q.get(timeout=max(0, deadline - time.monotonic()))
            if line is None:
                break
            if "Permission Denial" in line or "SecurityException" in line:
                denied = True
            if line == "INSTRUMENTATION_CODE: -1":
                success = True
            if not line.startswith("VOICE25 "):
                continue
            event = json.loads(line.removeprefix("VOICE25 "))
            events.append(event)
            print(profile, json.dumps(event), flush=True)
            if event["event"] == "home":
                check(profile not in ASR, "Unexpected overlay event")
                shell("input", "keyevent", "3")
                time.sleep(1.1)
                check(launcher(), "Launcher not active after HOME")
                put(ACCESS, SERVICE)
            elif event["event"] == "background":
                check(launcher(), "Jovi foreground during the background trial")
        check(not denied, "Android denied instrumentation or audio routing. No voice result")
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


def parse_args(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument("action", choices=["build", "all", *PLAN])
    parser.add_argument("--disposable", action="store_true", help="Allow trials on the dedicated AVD")
    version_flags = parser.add_mutually_exclusive_group()
    version_flags.add_argument("--beta4", action="store_true", help="Require Jovi 4.0.0-beta01 debug and Silero VAD")
    version_flags.add_argument("--beta411", action="store_true", help="Require Jovi 4.1.1-beta debug and Silero VAD")
    version_flags.add_argument("--beta42", action="store_true", help="Require Jovi 4.2.0-beta debug and Silero VAD")
    version_flags.add_argument("--release", action="store_true", help="Require official signed non-debuggable 3.0.0")
    parser.add_argument("--apk", type=Path, help="Local target APK matching installed bytes (else pull from AVD)")
    parser.add_argument("--audio", choices=["clean", "low", "noise", "distant", "fan", "hiss", "late",
                                            "padded", "fast", "rapid", "tempo", "drop"], default="clean",
                        help="very quiet speech after silence (padded), faster playback (fast 1.25x, rapid 1.14x), "
                             "time compression (tempo 1.25x, similar pitch) or after hiss (drop)")
    parser.add_argument("--repeat", type=int, choices=range(1, 11), default=1)
    return parser.parse_args(argv)


def main():
    args = parse_args()
    OUT.mkdir(parents=True, exist_ok=True)
    os.environ.update(JAVA_HOME=str(DEV / "android-studio/jbr"), ANDROID_HOME=str(SDK),
                      ANDROID_USER_HOME=str(DEV / "JoviUser"), TEMP=str(DEV / "Temp"), TMP=str(DEV / "Temp"))
    os.environ["PATH"] = str(DEV / "android-studio/jbr/bin") + os.pathsep + os.environ["PATH"]
    with tempfile.TemporaryDirectory(dir=OUT) as tmp:
        directory = Path(tmp)
        tests = directory / "tests.apk"
        if args.action == "build":
            build(tests, args.release, args.audio)
            return 0
        check(args.disposable, "Specify --disposable only for JoviQA29Dec")
        guard(args.release, args.beta4, args.beta411, args.beta42)
        remote, digest = installed()
        local = directory / "target.apk" if args.apk is None else args.apk
        if args.apk is None:
            adb("pull", remote, local, timeout=180)
        cert = verify_target(local, digest, args.release)
        check(cert == build(tests, args.release, args.audio), "Test and target certificates differ")
        guard(args.release, args.beta4, args.beta411, args.beta42)
        check(installed() == (remote, digest), "Installed APK changed before test")
        return trials(args, tests, digest, cert)


def trials(args, tests, digest, cert):
    stamp = datetime.datetime.now().strftime("%Y%m%d-%H%M%S-%f")
    code, version = target_version(args.release, getattr(args, "beta4", False), getattr(args, "beta411", False),
                                   getattr(args, "beta42", False))
    report = OUT / f"{stamp}-{code}-{args.audio}-{args.action}.json"
    results = {"version": version, "version_code": code, "installed_sha256": digest, "signer_sha256": cert,
               "audio": args.audio, "action": args.action, "repeat": args.repeat, "profiles": {}, "completed": False}
    print("REPORT", report, "APK", digest, flush=True)
    try:
        check(adb("install", "-t", "--no-incremental", tests, timeout=100).endswith("Success"),
              "Test APK installation failed")
        shell("input", "keyevent", "82")
        for attempt in range(1, args.repeat + 1):
            for profile in ALL if args.action == "all" else [args.action]:
                key = profile if attempt == 1 else f"{profile}-{attempt}"
                record = results["profiles"][key] = {"events": []}
                record["summary"] = run(profile, record["events"])
                record["accessibility_restored"] = True
                print("SUMMARY", key, json.dumps(record["summary"]), flush=True)
                report.write_text(json.dumps(results, indent=2), encoding="utf8")
        check(installed()[1] == digest, "Installed APK changed during test")
        results["completed"] = True
    finally:
        try:
            if shell("pm", "list", "packages", INS).splitlines() == ["package:" + INS]:
                check(adb("uninstall", INS).endswith("Success"), "QA uninstall failed")
            results["uninstalled"] = not shell("pm", "list", "packages", INS)
            check(results["uninstalled"], "QA package still installed")
        finally:
            report.write_text(json.dumps(results, indent=2), encoding="utf8")
    return 0 if all(record["summary"]["pass"] for record in results["profiles"].values()) else 2


if __name__ == "__main__":
    try:
        sys.exit(main())
    except (RuntimeError, OSError, subprocess.SubprocessError, queue.Empty, ValueError, KeyError) as exc:
        sys.exit("FAIL " + (str(exc) if isinstance(exc, RuntimeError) else type(exc).__name__))

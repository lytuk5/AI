"""Prepare Jovi on the disposable JoviQA29Dec AVD. Never clear, install or uninstall.

From the repository root, with the emulator unlocked in portrait orientation:
    python -X utf8 -B qa/jovi_setup.py --disposable --accept-test-policy --voice

Omit --voice for offline UI smoke tests without granting any Android permissions.
Omit --accept-test-policy to refuse a pending policy prompt. Exits on unexpected
profiles, enabled network/history, other foreground apps or active accessibility.
This resets the temporary Jovi session and sets only Jovi's app locale to vi-VN.
"""
import argparse
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

from jovi_smoke import Emulator, HOME, PACKAGE, check, history_off, label, matches, parse_ui

SERIAL = "emulator-5592"
AVD = "JoviQA29Dec"
POLICY = "Trước khi sử dụng Jovi"
AGREE = "Tôi đồng ý với Điều khoản sử dụng và đã đọc Chính sách quyền riêng tư."
INTRO = "Bạn muốn gọi mình là gì?"
ALIAS = "Dùng câu gọi “Luna ơi”"
RENAME = "Đổi tên trợ lý"
WAKE = "Bật nghe nền khi đã mở khóa"
ALIAS_DIALOG = "Câu đánh thức và giọng nói"
ALIAS_ENABLED = "Nhận thêm tên này khi bật nghe đánh thức"
PACK = "Ngôn ngữ nhận lệnh"


def guard(device, expected):
    check(device.shell("getprop", "sys.boot_completed") == "1"
          and device.shell("getprop", "ro.build.version.sdk") == "36"
          and device.shell("am", "get-current-user") == "0", "Expected booted API 36 QA user 0")
    check(device.shell("settings", "get", "secure", "enabled_accessibility_services") in ("", "null")
          and device.shell("settings", "get", "secure", "accessibility_enabled") in ("0", "null"),
          "Turn off accessibility on the QA emulator before running")
    package = device.shell("dumpsys", "package", PACKAGE)
    version = re.search(r"\bversionName=(3\.0\.0(?:-beta\.\d+)?)(?:\s|$)", package)
    code = re.search(r"\bversionCode=(\d+)\b", package)
    check(version and code and (not expected or version[1] == expected), "Unexpected Jovi version")
    print("Target", AVD, SERIAL, version[1], "code", code[1], flush=True)


def bounds(node):
    coords = re.fullmatch(r"\[(\d+),(\d+)]\[(\d+),(\d+)]", node.get("bounds", ""))
    check(coords, "Missing UI bounds")
    return tuple(map(int, coords.groups()))


def control(nodes, text, attribute):
    # Compose puts labels on Text children and toggle/button state on their parent.
    found = matches(nodes, text)
    check(len(found) == 1, f"Expected one '{text}'")
    for node in reversed(nodes):
        if node.get(attribute) == "true" and found[0] in node.iter():
            return node
    raise RuntimeError(f"Missing {attribute} for '{text}'")


def checked(nodes, text):
    return control(nodes, text, "checkable").get("checked") == "true"


def visible(device, nodes, text):
    """Scroll a single Jovi panel, respecting Compose's clipped AndroidView."""
    for _ in range(10):
        panes = [n for n in nodes if n.get("scrollable") == "true"
                 and n.get("class") != "android.widget.EditText"]
        check(len(panes) <= 1, "Ambiguous scrolling area")
        left, top, right, bottom = bounds(panes[0] if panes else nodes[0])
        found = matches(nodes, text)
        check(len(found) <= 1, f"Ambiguous '{text}'")
        if found:
            x, y, r, b = bounds(found[0])
            if x < r and b > y and top + 5 < (y + b) // 2 < bottom - 5:
                return nodes
        check(panes and bottom - top > 100, f"Cannot reach '{text}'")
        # Slow gestures avoid skipping controls in long settings pages.
        column, mid, delta = (left + right) // 2, (top + bottom) // 2, (bottom - top) // 4
        device.shell("input", "swipe", column, mid + delta, column, mid - delta, 560)
        nodes = snapshot(device)
    raise RuntimeError(f"Missing '{text}' after scrolling")


def snapshot(device, *expected):
    deadline = time.monotonic() + 22
    while time.monotonic() < deadline:
        nodes = parse_ui(device.shell("-n", "-tt", "uiautomator", "dump", "/dev/tty"))
        if nodes and (not expected or any(matches(nodes, text) for text in expected)):
            return nodes
        time.sleep(.25)
    raise RuntimeError("Missing Jovi screen " + "/".join(expected))


def onboard(device, accept):
    device.shell("cmd", "locale", "set-app-locales", PACKAGE, "--user", "0", "--locales", "vi-VN")
    device.shell("am", "start", "-W", "-S", "-n", PACKAGE + "/.MainActivity")
    nodes = snapshot(device, POLICY, INTRO, HOME)
    if matches(nodes, POLICY):
        check(accept, "Pending policy. Specify --accept-test-policy only for the disposable QA install")
        button = control(nodes, "Xác nhận", "clickable")
        check(not checked(nodes, AGREE) and button.get("enabled") == "false", "Policy gate open by default")
        device.tap(control(nodes, AGREE, "checkable"))
        nodes = device.screen(POLICY)
        check(checked(nodes, AGREE), "Policy choice did not stick")
        device.tap(control(nodes, "Xác nhận", "clickable"))
        nodes = snapshot(device, INTRO, HOME)
        print("PASS policy disabled initially, then explicitly accepted on QA emulator", flush=True)
    else:
        print("Existing policy acceptance", flush=True)
    if matches(nodes, INTRO):
        check(matches(nodes, "Jovi"), "Unexpected initial profile")
        device.click(visible(device, nodes, "Bắt đầu"), "Bắt đầu")
        check(matches(device.home(), "Jovi"), "Initial name did not persist")
        print("PASS first launch with default name", flush=True)
    history_off(device)
    print("PASS offline home and disabled history after restart", flush=True)


def profile(device):
    home = device.home()
    check(matches(home, "Luna") or matches(home, "Jovi"), "Refusing to replace a non-test profile")
    device.click(home, RENAME)
    nodes = device.screen("Tên trợ lý")
    fields = [n for n in nodes if n.get("class") == "android.widget.EditText"]
    check(fields and label(fields[0]) in ("Jovi", "Luna"), "Unexpected assistant field")
    if label(fields[0]) == "Jovi":
        device.tap(fields[0])
        focused = [n for n in snapshot(device) if n.get("class") == "android.widget.EditText"
                   and n.get("focused") == "true"]
        check(len(focused) == 1 and label(focused[0]) == "Jovi", "Assistant field not focused")
        device.shell("input", "keyevent", 123, 67, 67, 67, 67)  # End, four deletes
        device.shell("input", "text", "Luna")
        if "mInputShown=true" in device.shell("dumpsys", "input_method"):
            device.shell("input", "keyevent", 4)
        nodes = device.screen(ALIAS)
    if not checked(nodes, ALIAS):
        device.tap(control(nodes, ALIAS, "checkable"))
        nodes = device.screen(ALIAS)
    check(checked(nodes, ALIAS), "Wake name not selected")
    device.click(visible(device, nodes, "Lưu tên trợ lý"), "Lưu tên trợ lý")
    device.screen("Trang chủ")
    check(matches(device.home(restart=True), "Luna"), "Name lost on restart")
    print("PASS Luna profile saved and reloaded", flush=True)


def settings(device):
    options = matches(device.home(), "Cài đặt")
    check(options, "Missing Settings tab")
    device.tap(max(options, key=lambda n: bounds(n)[1]))  # Bottom navigation, not header icon
    nodes = snapshot(device, "Ẩn cài đặt", "Mở cài đặt", WAKE)
    if matches(nodes, "Mở cài đặt"):
        device.click(nodes, "Mở cài đặt")
        nodes = device.screen("Ẩn cài đặt")
    return visible(device, nodes, WAKE)


def voice(device):
    profile(device)
    nodes = settings(device)
    check(not checked(nodes, "Nghe cả khi tắt màn hình (tốn pin hơn)"), "Screen-off listening already enabled")
    device.click(visible(device, nodes, ALIAS_DIALOG), ALIAS_DIALOG)
    dialog = device.screen(ALIAS_ENABLED)
    check(checked(dialog, ALIAS_ENABLED), "Luna wake name not saved")
    system = [label(n) for n in dialog if label(n).startswith("Cho phép khung nổi dùng dịch vụ nhận dạng Android")]
    check(len(system) == 1 and not checked(dialog, system[0]), "External recognition must be off")
    device.shell("input", "keyevent", 4)
    combo = "Gọi và nói lệnh trong một câu · Thử nghiệm"
    nodes = visible(device, snapshot(device), combo)
    check(not checked(nodes, combo), "Combined wake and command must initially be off")
    device.click(visible(device, nodes, PACK), PACK)
    language = "Tiếng Việt"
    device.click(device.screen(language), language)
    device.click(device.screen(PACK), PACK)
    check(checked(device.screen(language), language), "Vietnamese speech pack not selected")
    device.shell("input", "keyevent", 4)
    print("PASS Luna wake name, local recognition only, Vietnamese pack and combo off", flush=True)

    # Target only Jovi. No generic taps on system permissions or other apps.
    permissions = ("android.permission.RECORD_AUDIO", "android.permission.POST_NOTIFICATIONS")
    for permission in permissions:
        device.shell("pm", "grant", "--user", "0", PACKAGE, permission)
    package = device.shell("dumpsys", "package", PACKAGE)
    check(all(p + ": granted=true" in package for p in permissions), "Missing mic or notification permission")
    device.home(restart=True)
    nodes = settings(device)
    if not checked(nodes, WAKE):
        device.tap(control(nodes, WAKE, "checkable"))
        check(checked(device.screen(WAKE), WAKE), "Failed to enable background wake")
    device.home(restart=True)
    check(checked(settings(device), WAKE), "Background wake lost on restart")
    device.click(device.screen(WAKE), "Trang chủ")
    check(matches(device.home(), "Luna"), "Unexpected final assistant profile")
    print("PASS microphone and notification grants, unlocked background wake persisted", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument("--adb", default=str(Path(r"D:\AndroidDev\Sdk\platform-tools\adb.exe")))
    parser.add_argument("--serial", choices=[SERIAL], default=SERIAL)
    parser.add_argument("--avd", choices=[AVD], default=AVD)
    parser.add_argument("--version", help="Require an exact Jovi 3.0.0 or beta version")
    parser.add_argument("--disposable", required=True, action="store_true")
    parser.add_argument("--accept-test-policy", action="store_true", help="Accept only on this synthetic test install")
    parser.add_argument("--voice", action="store_true", help="Set Luna, grant mic and notifications, enable background wake")
    args = parser.parse_args()
    device = Emulator(args)
    guard(device, args.version)
    onboard(device, args.accept_test_policy)
    if args.voice:
        voice(device)


if __name__ == "__main__":
    try:
        main()
    except (RuntimeError, OSError, subprocess.TimeoutExpired, ET.ParseError) as error:
        sys.exit("FAIL " + (str(error) if isinstance(error, RuntimeError) else type(error).__name__))

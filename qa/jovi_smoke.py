"""Offline Jovi UI regression checks. See qa/README.md for emulator setup."""
import argparse
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PACKAGE = "vn.jovi.assistant"
HOME = "Nhập lệnh hoặc câu hỏi"
OFF = "Tra cứu mạng tắt"
CHAT = "Trò chuyện AI"
WEATHER = "Bạn có thể bật tra cứu trên mạng"
PRIVATE = "Jovi chưa gửi nội dung này"
ACTION = "Jovi chưa thực hiện thao tác nào"
FORECAST = "Chat AI ngoại tuyến không có dự báo mới"


def check(ok, reason):
    if not ok:
        raise RuntimeError(reason)


def label(node):
    return node.get("text") or node.get("content-desc", "")


def matches(nodes, text):
    return [n for n in nodes if label(n).casefold() == text.casefold()]


def editor(nodes):
    fields = [n for n in nodes if n.get("class") == "android.widget.EditText"]
    check(len(fields) == 1, "Expected one Jovi input field")
    return fields[0]


def parse_ui(raw):
    # The PTY also carries uiautomator's diagnostic text after the XML.
    start, end = raw.find("<hierarchy"), raw.rfind("</hierarchy>")
    if start < 0 or end < 0:
        return []
    root = ET.fromstring(raw[start:end + len("</hierarchy>")])
    nodes = list(root.iter("node"))
    check(nodes and nodes[0].get("package") == PACKAGE, "Jovi must be in the foreground")
    return [n for n in nodes if n.get("package") == PACKAGE]


class Emulator:
    def __init__(self, options):
        check(options.disposable and re.fullmatch(r"emulator-\d+", options.serial),
              "Only an explicitly selected disposable emulator is allowed")
        self.adb = [options.adb, "-s", options.serial]
        check(any(self.shell("getprop", key) == "1" for key in ("ro.kernel.qemu", "ro.boot.qemu")),
              "Android emulator required")
        check(self.run("emu", "avd", "name").splitlines()[:1] == [options.avd], "Wrong AVD")

    def run(self, *args):
        result = subprocess.run([*self.adb, *map(str, args)], stdin=subprocess.DEVNULL,
                                capture_output=True, timeout=50)
        check(result.returncode == 0, "ADB command failed")
        return result.stdout.decode("utf-8", errors="replace").strip()

    def shell(self, *args):
        return self.run("shell", *args)

    def screen(self, expected):
        end = time.monotonic() + 16
        received = False
        while time.monotonic() < end:
            # Force a remote PTY. Never save the hierarchy, even on the emulator.
            nodes = parse_ui(self.shell("-n", "-tt", "uiautomator", "dump", "/dev/tty"))
            received = received or bool(nodes)
            if matches(nodes, expected):
                return nodes
            time.sleep(0.3)
        check(received, "No UI hierarchy from uiautomator. Check screen lock and Platform Tools")
        raise RuntimeError(f"Missing Jovi control '{expected}'. Check locale and setup")

    def tap(self, node):
        coords = re.fullmatch(r"\[(\d+),(\d+)]\[(\d+),(\d+)]", node.get("bounds", ""))
        check(coords and node.get("enabled") == "true", "Invalid or disabled Jovi control")
        x1, y1, x2, y2 = map(int, coords.groups())
        check(x1 < x2 and y1 < y2, "Empty bounds")
        self.shell("input", "tap", (x1 + x2) // 2, (y1 + y2) // 2)
        time.sleep(0.45)

    def click(self, nodes, text):
        found = matches(nodes, text)
        check(len(found) == 1, f"Expected one '{text}' control")
        self.tap(found[0])

    def home(self, restart=False):
        if restart:
            self.shell("am", "start", "-W", "-S", "-n", PACKAGE + "/.MainActivity")
        nodes = self.screen(HOME)
        check(matches(nodes, OFF), "Online lookup must be off")
        return nodes

    def type_text(self, screen, text):
        check(re.fullmatch("[a-zA-Z0-9 ]+", text), "Only synthetic ASCII fixtures allowed")
        self.tap(editor(self.screen(screen)))
        field = editor(self.screen(screen))
        check(field.get("focused") == "true", "Jovi field did not receive focus")
        self.shell("input", "text", text.replace(" ", "%s"))
        nodes = self.screen(screen)
        check(editor(nodes).get("text") == text, "Input did not match the fixture")
        return nodes


def history_off(device):
    device.click(device.home(restart=True), "Hội thoại")
    device.click(device.screen("Lịch sử"), "Lịch sử")
    nodes = device.screen("Đóng")
    check(any("Chưa bật lưu lịch sử" in label(n) for n in nodes), "History must be off")
    device.click(nodes, "Đóng")
    device.click(device.screen("Lịch sử"), "Trang chủ")
    device.home()


def verify_turn(nodes, question, reply, private=False):
    # Count separate visible rows, not just distinct strings.
    labels = [label(n) for n in nodes]
    questions = labels.count(question)
    answers = sum(reply in text for text in labels)
    check(questions == (0 if private else 1) and answers == 1 and labels.count("Đọc lại") == 1,
          f"Unexpected rows (questions={questions}, expected replies={answers}, "
          f"read buttons={labels.count('Đọc lại')})")
    if private:
        check(not any("123456" in text for text in labels) and "Sửa lệnh" not in labels,
              "Synthetic private input visible or editable")


def command(device, method, question, reply, private=False):
    device.click(device.home(restart=True), HOME)
    nodes = device.type_text("Tiếp tục", question)
    if method == "enter":
        device.shell("input", "keyevent", 66)
    else:
        device.click(nodes, "Tiếp tục")
    time.sleep(1.5)
    result = device.screen("Đọc lại")
    check(matches(result, OFF), "Online lookup changed")
    verify_turn(result, question, reply, private)
    # A tab change must neither resubmit nor lose the existing turn.
    device.click(result, "Trang chủ")
    device.click(device.home(), "Hội thoại")
    verify_turn(device.screen("Đọc lại"), question, reply, private)


def chat(device):
    for question, reply in (("Mo Google Maps", ACTION), ("Goi me", ACTION),
                            ("Mo camera", ACTION), ("Thoi tiet Ha Noi ngay mai", FORECAST)):
        print("Chat AI", question, flush=True)
        device.click(device.home(), "Trò chuyện AI trên máy")
        nodes = device.type_text(CHAT, question)
        device.click(nodes, "Gửi")
        result = device.screen("Đọc lại")
        check(matches(result, CHAT), "Left the on-device chat")
        verify_turn(result, question, reply)
        # Finish only this temporary session. Never press a history deletion button.
        device.click(result, "Quay lại")
    device.home()


def main():
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("--serial", required=True)
    parser.add_argument("--avd", required=True)
    parser.add_argument("--disposable", required=True, action="store_true")
    parser.add_argument("--suite", choices=("home", "chat", "all"), default="all")
    options = parser.parse_args()
    device = Emulator(options)
    history_off(device)
    print("PASS offline, history disabled and navigation", flush=True)
    if options.suite != "chat":
        for method, question, reply in (
                ("button", "thoi tiet tp hcm", WEATHER),
                ("enter", "thoi tiet tp hcm", WEATHER),
                ("enter", "thoi tiet o tp hcm", WEATHER),
                ("enter", "may gio roi", "Bây giờ là"),
                ("enter", "ma otp 123456", PRIVATE)):
            print("Home", method, "synthetic OTP" if reply == PRIVATE else question, flush=True)
            command(device, method, question, reply, private=reply == PRIVATE)
        print("PASS home", flush=True)
    if options.suite != "home":
        device.home(restart=True)
        chat(device)
        print("PASS chat", flush=True)


if __name__ == "__main__":
    try:
        main()
    except (RuntimeError, OSError, subprocess.TimeoutExpired, ET.ParseError) as error:
        # ADB exceptions may include the input text or a UI dump.
        sys.exit("FAIL " + (str(error) if isinstance(error, RuntimeError) else type(error).__name__))

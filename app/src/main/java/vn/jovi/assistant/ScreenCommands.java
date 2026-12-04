package vn.jovi.assistant;

import android.accessibilityservice.AccessibilityService;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.accessibility.AccessibilityNodeInfo;

import java.text.Normalizer;
import java.util.ArrayDeque;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.regex.Pattern;

final class ScreenCommands {
    private static final int MAX_NODES = 800;
    private static final int MAX_READ_LENGTH = 500;
    private static final Pattern CLICK = Pattern.compile(
            "^(?:bấm|bam|nhấn|nhan|chạm|cham|click|tap) +(.+)$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern TYPE = Pattern.compile(
            "^(?:nhập|nhap|gõ|go|type|enter text) +(.+)$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern SENSITIVE = Pattern.compile(
            "\\b(?:password|passcode|passphrase|otp|pin|verification code|security code|recovery code"
                    + "|one.time (?:code|password)|credit card|card number|cvv|cvc|private key"
                    + "|mật khẩu|mã pin|mã otp|mã xác (?:thực|minh)|mã khôi phục|số thẻ)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern RESTRICTED_CLICK = Pattern.compile(
            "\\b(?:send|purchase|buy|delete|remove|confirm|submit|pay|checkout|place order|order now"
                    + "|transfer|authorize|authorise|approve|accept|allow|grant|enable|install"
                    + "|gửi|mua|xóa|xoá|xác nhận|nộp|thanh toán|đặt (?:hàng|mua)|chuyển tiền"
                    + "|ủy quyền|uỷ quyền|phê duyệt|chấp thuận|chấp nhận|cho phép|cấp quyền|bật|cài đặt)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    static boolean handles(String phrase) {
        return parse(phrase) != null;
    }

    static boolean run(AccessibilityService service, AccessibilityNodeInfo root, String phrase,
            Consumer<String> feedback) {
        Command command = parse(phrase);
        if (command == null) return false;

        boolean vi = "vi".equals(service.getResources().getConfiguration().getLocales().get(0).getLanguage());
        if (root == null || blockedPackage(root.getPackageName()) || sensitive(root)) {
            feedback.accept(vi ? "Không thể thao tác trên màn hình này." : "Screen controls are unavailable here.");
            return true;
        }
        if (command.action() == Action.CLICK && restrictedClick(command.payload())) {
            blockedClick(vi, feedback);
            return true;
        }
        if (command.action() == Action.BACK) {
            if (service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)) {
                feedback.accept(service.getString(R.string.command_done));
            } else {
                failed(vi, feedback);
            }
            return true;
        }

        var queue = new ArrayDeque<AccessibilityNodeInfo>();
        queue.add(root);
        var labels = new LinkedHashSet<String>();
        var packageName = root.getPackageName();
        AccessibilityNodeInfo target = null;
        AccessibilityNodeInfo clickDestination = null;
        int matches = 0;
        int visited = 0;
        int readLength = 0;
        boolean truncated = false;
        while (!queue.isEmpty()) {
            visited++;
            var node = queue.remove();
            if (!node.isVisibleToUser() || sensitive(node)
                    || !Objects.equals(packageName, node.getPackageName())) continue;

            switch (command.action()) {
                case READ -> {
                    if (!node.isEditable()) {
                        String label = value(node.getText());
                        String visible = label.isEmpty() ? value(node.getContentDescription()) : label;
                        if (!visible.isEmpty()) {
                            int remaining = MAX_READ_LENGTH - readLength - 2;
                            if (remaining <= 0) break;
                            String excerpt = visible.length() > remaining ? visible.substring(0, remaining) : visible;
                            if (labels.add(excerpt)) readLength += excerpt.length() + 2;
                        }
                    }
                }
                case CLICK -> {
                    String label = node.isEditable() ? "" : value(node.getText());
                    String description = value(node.getContentDescription());
                    if (command.payload().equals(normalize(label))
                            || command.payload().equals(normalize(description))) {
                        var destination = clickTarget(root, node);
                        if (destination != null && !destination.equals(clickDestination)) {
                            matches++;
                            target = node;
                            clickDestination = destination;
                        }
                    }
                }
                case TYPE -> {
                    if (node.isEditable() && node.isEnabled() && node.isFocused()
                            && hasAction(node, AccessibilityNodeInfo.ACTION_SET_TEXT)) {
                        matches++;
                        target = node;
                    }
                }
                case UP, DOWN -> {
                    if (node.isEnabled() && supportsScroll(node, command.action())) {
                        matches++;
                        target = node;
                    }
                }
                default -> { }
            }
            if (command.action() == Action.READ && readLength >= MAX_READ_LENGTH - 2) break;
            if (matches > 1) break;
            int children = node.getChildCount();
            for (int i = 0; i < children; i++) {
                if (visited + queue.size() >= MAX_NODES) {
                    truncated = true;
                    break;
                }
                var child = node.getChild(i);
                if (child != null) queue.add(child);
            }
        }

        if (command.action() == Action.READ) {
            feedback.accept(labels.isEmpty()
                    ? (vi ? "Không tìm thấy nội dung có thể đọc." : "There is no readable content.")
                    : String.join(". ", labels));
            return true;
        }
        if (matches > 1) {
            feedback.accept(vi ? "Có nhiều mục phù hợp." : "More than one item matches.");
            return true;
        }
        if (truncated || matches != 1 || target == null) {
            failed(vi, feedback);
            return true;
        }
        var activeRoot = service.getRootInActiveWindow();
        if (!root.equals(activeRoot)) {
            failed(vi, feedback);
        } else {
            perform(service, root, target, clickDestination, command, vi, feedback);
        }
        return true;
    }

    private static Command parse(String phrase) {
        if (phrase == null) return null;
        return switch (CommandParser.command(phrase)) {
            case "đọc màn hình", "doc man hinh", "read screen", "read the screen" -> new Command(Action.READ, "");
            case "cuộn lên", "cuon len", "scroll up" -> new Command(Action.UP, "");
            case "cuộn xuống", "cuon xuong", "scroll down" -> new Command(Action.DOWN, "");
            case "quay lại", "quay lai", "trở về", "tro ve", "go back", "back" -> new Command(Action.BACK, "");
            default -> {
                String spoken = CommandParser.stripWakeWord(phrase);
                var click = CLICK.matcher(spoken);
                if (click.matches()) yield new Command(Action.CLICK, normalize(click.group(1)));
                var type = TYPE.matcher(spoken);
                if (type.matches()) yield new Command(Action.TYPE, type.group(1));
                yield null;
            }
        };
    }

    private static AccessibilityNodeInfo clickTarget(AccessibilityNodeInfo root, AccessibilityNodeInfo node) {
        for (int depth = 0; depth < MAX_NODES && node != null; depth++, node = node.getParent()) {
            if (sensitive(node) || !node.isVisibleToUser() || !node.isEnabled()
                    || !Objects.equals(root.getPackageName(), node.getPackageName())) return null;
            if (hasAction(node, AccessibilityNodeInfo.ACTION_CLICK)) return node;
            if (node.equals(root)) return null;
        }
        return null;
    }

    private static boolean supportsScroll(AccessibilityNodeInfo node, Action action) {
        return hasAction(node, scrollAction(action)) || (node.isScrollable()
                && !hasAction(node, AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_LEFT.getId())
                && !hasAction(node, AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_RIGHT.getId())
                && hasAction(node, fallbackScrollAction(action)));
    }

    private static int scrollAction(Action action) {
        return (action == Action.UP ? AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP
                : AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN).getId();
    }

    private static int fallbackScrollAction(Action action) {
        return action == Action.UP ? AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                : AccessibilityNodeInfo.ACTION_SCROLL_FORWARD;
    }

    private static void perform(AccessibilityService service, AccessibilityNodeInfo root, AccessibilityNodeInfo target,
            AccessibilityNodeInfo clickDestination, Command command, boolean vi, Consumer<String> feedback) {
        if (!target.refresh() || !target.isVisibleToUser() || sensitive(target)) {
            failed(vi, feedback);
            return;
        }
        boolean done;
        if (command.action() == Action.CLICK) {
            String label = target.isEditable() ? "" : value(target.getText());
            String description = value(target.getContentDescription());
            var clickable = command.payload().equals(normalize(label)) || command.payload().equals(normalize(description))
                    ? clickTarget(root, target) : null;
            if (!Objects.equals(clickDestination, clickable)) {
                failed(vi, feedback);
                return;
            }
            if (clickable != null && (restrictedClick(clickable.getText())
                    || restrictedClick(clickable.getContentDescription())
                    || restrictedClick(value(clickable.getViewIdResourceName()).replace('_', ' ')))) {
                blockedClick(vi, feedback);
                return;
            }
            done = clickable != null && clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        } else {
            done = switch (command.action()) {
            case TYPE -> {
                if (!target.isEnabled() || !target.isEditable() || !target.isFocused()) yield false;
                var arguments = new Bundle();
                arguments.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, command.payload());
                yield target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments);
            }
            case UP, DOWN -> {
                int directional = scrollAction(command.action());
                yield target.isEnabled() && supportsScroll(target, command.action())
                        && target.performAction(hasAction(target, directional) ? directional : fallbackScrollAction(command.action()));
            }
            default -> false;
            };
        }
        if (done) feedback.accept(service.getString(R.string.command_done));
        else failed(vi, feedback);
    }

    private static boolean blockedPackage(CharSequence packageName) {
        String name = value(packageName);
        return name.isEmpty() || name.equals("android") || name.equals("com.android.settings")
                || name.startsWith("com.android.systemui") || name.endsWith(".permissioncontroller")
                || name.endsWith(".packageinstaller") || name.endsWith(".credentialmanager");
    }

    private static boolean sensitive(AccessibilityNodeInfo node) {
        if (node.isPassword() || (Build.VERSION.SDK_INT >= 34 && node.isAccessibilityDataSensitive())) return true;
        int inputType = node.getInputType();
        int variation = inputType & InputType.TYPE_MASK_VARIATION;
        int inputClass = inputType & InputType.TYPE_MASK_CLASS;
        if (inputClass == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD) {
            return true;
        }
        if (inputClass == InputType.TYPE_CLASS_TEXT && (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD
                || variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) return true;
        return sensitiveLabel(node.getText()) || sensitiveLabel(node.getContentDescription())
                || sensitiveLabel(node.getHintText()) || sensitiveLabel(value(node.getViewIdResourceName()).replace('_', ' '));
    }

    private static boolean sensitiveLabel(CharSequence text) {
        return SENSITIVE.matcher(value(text)).find();
    }

    private static boolean hasAction(AccessibilityNodeInfo node, int action) {
        for (var supported : node.getActionList()) {
            if (supported.getId() == action) return true;
        }
        return false;
    }

    private static String value(CharSequence text) {
        return text == null ? "" : text.toString().trim();
    }

    private static String normalize(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    }

    private static boolean restrictedClick(CharSequence text) {
        return RESTRICTED_CLICK.matcher(value(text)).find();
    }

    private static void blockedClick(boolean vi, Consumer<String> feedback) {
        feedback.accept(vi ? "Hãy tự xác nhận thao tác này trên màn hình."
                : "Confirm this action yourself on the screen.");
    }

    private static void failed(boolean vi, Consumer<String> feedback) {
        feedback.accept(vi ? "Không thể thực hiện lệnh trên màn hình này." : "Could not perform the screen command.");
    }

    private enum Action { READ, CLICK, TYPE, UP, DOWN, BACK }

    private record Command(Action action, String payload) { }
}

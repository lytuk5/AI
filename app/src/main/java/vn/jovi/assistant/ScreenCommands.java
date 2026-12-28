package vn.jovi.assistant;

import android.accessibilityservice.AccessibilityService;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.accessibility.AccessibilityNodeInfo;

import java.text.Normalizer;
import java.util.ArrayDeque;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;

import vn.jovi.assistant.ScreenInput.Action;

final class ScreenCommands {
    private static final int MAX_NODES = 800;

    static boolean handles(String phrase) {
        return ScreenInput.parse(phrase) != null;
    }

    static boolean run(AccessibilityService service, AccessibilityNodeInfo root, String phrase,
            Consumer<String> feedback) {
        return run(service, root, phrase, feedback, ScreenPage.capture(root));
    }

    static boolean run(AccessibilityService service, AccessibilityNodeInfo root, String phrase,
            Consumer<String> feedback, ScreenPage expected) {
        ScreenInput command = ScreenInput.parse(phrase);
        if (command == null) return false;

        boolean vi = "vi".equals(service.getResources().getConfiguration().getLocales().get(0).getLanguage());
        if (root == null || expected == null || blockedPackage(root.getPackageName())
                || !permitted(service, root, root, command.readOnly())) {
            feedback.accept(service.getString(R.string.screen_unavailable));
            return true;
        }
        if ((command.action() == Action.CLICK && ScreenSafety.restrictedClick(command.payload()))
                || (command.action() == Action.TYPE && (command.payload().length() > 500
                        || ScreenSafety.sensitiveText(command.payload())))) {
            blockedClick(vi, feedback);
            return true;
        }
        if (command.navigation()) {
            int action = switch (command.action()) {
                case HOME -> AccessibilityService.GLOBAL_ACTION_HOME;
                case RECENTS -> AccessibilityService.GLOBAL_ACTION_RECENTS;
                default -> AccessibilityService.GLOBAL_ACTION_BACK;
            };
            if (canActNow(service, root, expected) && service.performGlobalAction(action)) {
                feedback.accept(service.getString(R.string.action_requested));
            } else {
                failed(vi, feedback);
            }
            return true;
        }

        var queue = new ArrayDeque<AccessibilityNodeInfo>();
        queue.add(root);
        var readout = command.readOnly() ? new ScreenReadout() : null;
        boolean summarize = command.action() == Action.SUMMARY;
        var bounds = new android.graphics.Rect();
        var packageName = root.getPackageName();
        AccessibilityNodeInfo target = null;
        AccessibilityNodeInfo clickDestination = null;
        int matches = 0;
        int inspected = 1;
        boolean truncated = false;
        while (!queue.isEmpty()) {
            var node = queue.remove();
            if (!node.isVisibleToUser()) continue;
            if (root.getWindowId() != node.getWindowId() || !Objects.equals(packageName, node.getPackageName())
                    || sensitive(node)) {
                // A code or password may appear in a different node from its hint.
                feedback.accept(service.getString(R.string.screen_unavailable));
                return true;
            }

            switch (command.action()) {
                case READ, SUMMARY -> {
                    if (node.isEditable() || node.isShowingHintText()) break;
                    node.getBoundsInScreen(bounds);
                    if (!bounds.isEmpty() && !readout.add(bounds.top, bounds.left, node.getText(),
                            node.getContentDescription(), summarize)) {
                        feedback.accept(service.getString(R.string.screen_unavailable));
                        return true;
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
                case UP, DOWN, LEFT, RIGHT -> {
                    if (node.isEnabled() && supportsScroll(node, command.action())) {
                        matches++;
                        target = node;
                    }
                }
                default -> { }
            }
            if (matches > 1) break;
            int children = node.getChildCount();
            for (int i = 0; i < children; i++) {
                if (++inspected > MAX_NODES) {
                    truncated = true;
                    break;
                }
                var child = node.getChild(i);
                if (child == null) {
                    truncated = true;
                    break;
                }
                queue.add(child);
            }
            if (truncated) break;
        }

        if (command.readOnly()) {
            if (truncated) {
                failed(vi, feedback);
                return true;
            }
            String result = readout.extract(summarize, vi);
            if (result == null) feedback.accept(service.getString(R.string.screen_unavailable));
            else if (!canActNow(service, root, expected, true)) failed(vi, feedback);
            else if (result.isEmpty()) feedback.accept(service.getString(summarize
                    ? R.string.screen_too_short : R.string.screen_no_text));
            else feedback.accept(summarize ? service.getString(R.string.screen_highlights, result) : result);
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
        perform(service, root, target, clickDestination, command, vi, feedback, expected);
        return true;
    }

    private static boolean canActNow(AccessibilityService service, AccessibilityNodeInfo root, ScreenPage expected) {
        return canActNow(service, root, expected, false);
    }

    private static boolean canActNow(AccessibilityService service, AccessibilityNodeInfo root, ScreenPage expected,
                                     boolean readOnly) {
        var current = ScreenPage.freshRoot(service);
        return permitted(service, root, current, readOnly) && expected.matches(ScreenPage.capture(current))
                && permitted(service, root, service.getRootInActiveWindow(), readOnly);
    }

    private static boolean permitted(AccessibilityService service, AccessibilityNodeInfo root,
            AccessibilityNodeInfo current, boolean readOnly) {
        return current != null && root.equals(current)
                && ScreenSafety.sameWindow(root.getWindowId(), value(root.getPackageName()),
                        current.getWindowId(), value(current.getPackageName()))
                && WakeService.canHearCommand(service)
                && (readOnly ? AppPolicy.canReadScreen(service, value(current.getPackageName()))
                             : AppPolicy.canControl(service, value(current.getPackageName())))
                && !sensitive(current);
    }

    private static AccessibilityNodeInfo clickTarget(AccessibilityNodeInfo root, AccessibilityNodeInfo node) {
        for (int depth = 0; depth < MAX_NODES && node != null; depth++, node = node.getParent()) {
            if (node.getWindowId() != root.getWindowId() || sensitive(node) || !node.isVisibleToUser() || !node.isEnabled()
                    || !Objects.equals(root.getPackageName(), node.getPackageName())) return null;
            if (hasAction(node, AccessibilityNodeInfo.ACTION_CLICK)) return node;
            if (node.equals(root)) return null;
        }
        return null;
    }

    private static boolean supportsScroll(AccessibilityNodeInfo node, Action action) {
        return hasAction(node, scrollAction(action)) || ((action == Action.UP || action == Action.DOWN)
                && node.isScrollable()
                && !hasAction(node, AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_LEFT.getId())
                && !hasAction(node, AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_RIGHT.getId())
                && hasAction(node, fallbackScrollAction(action)));
    }

    private static int scrollAction(Action action) {
        return switch (action) {
            case UP -> AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.getId();
            case DOWN -> AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.getId();
            case LEFT -> AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_LEFT.getId();
            case RIGHT -> AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_RIGHT.getId();
            default -> throw new IllegalArgumentException("Not a scroll action");
        };
    }

    private static int fallbackScrollAction(Action action) {
        return action == Action.UP ? AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                : AccessibilityNodeInfo.ACTION_SCROLL_FORWARD;
    }

    private static void perform(AccessibilityService service, AccessibilityNodeInfo root, AccessibilityNodeInfo target,
            AccessibilityNodeInfo clickDestination, ScreenInput command, boolean vi, Consumer<String> feedback,
            ScreenPage expected) {
        if (!target.refresh() || !target.isVisibleToUser()
                || !ScreenSafety.sameWindow(root.getWindowId(), value(root.getPackageName()),
                        target.getWindowId(), value(target.getPackageName())) || sensitive(target)) {
            failed(vi, feedback);
            return;
        }
        if (command.action() == Action.TYPE && !target.isShowingHintText() && !value(target.getText()).isEmpty()) {
            feedback.accept(vi ? "Hãy chọn ô nhập trống để tránh ghi đè nội dung."
                    : "Choose an empty field to avoid overwriting existing text.");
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
            if (restrictedNode(target) || (clickable != null && restrictedNode(clickable))) {
                blockedClick(vi, feedback);
                return;
            }
            done = clickable != null && canActNow(service, root, expected)
                    && clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        } else {
            done = switch (command.action()) {
            case TYPE -> {
                if (!target.isEnabled() || !target.isEditable() || !target.isFocused()
                        || !hasAction(target, AccessibilityNodeInfo.ACTION_SET_TEXT)) yield false;
                var arguments = new Bundle();
                arguments.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, command.payload());
                yield canActNow(service, root, expected) && target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments);
            }
            case UP, DOWN, LEFT, RIGHT -> {
                int directional = scrollAction(command.action());
                yield target.isEnabled() && supportsScroll(target, command.action()) && canActNow(service, root, expected)
                        && target.performAction(hasAction(target, directional) ? directional : fallbackScrollAction(command.action()));
            }
            default -> false;
            };
        }
        if (done) feedback.accept(service.getString(R.string.action_requested));
        else failed(vi, feedback);
    }

    private static boolean blockedPackage(CharSequence packageName) {
        String name = value(packageName);
        return name.isEmpty() || name.equals("android") || name.equals("com.android.settings")
                || name.startsWith("com.android.systemui") || name.endsWith(".permissioncontroller")
                || name.endsWith(".packageinstaller") || name.endsWith(".credentialmanager");
    }

    static boolean sensitive(AccessibilityNodeInfo node) {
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
        return ScreenSafety.sensitiveText(node.getPaneTitle()) || ScreenSafety.sensitiveText(node.getText()) || ScreenSafety.sensitiveText(node.getContentDescription())
                || ScreenSafety.sensitiveText(node.getHintText())
                || ScreenSafety.sensitiveText(ScreenSafety.resourceWords(node.getViewIdResourceName()));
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

    private static boolean restrictedNode(AccessibilityNodeInfo node) {
        return ScreenSafety.restrictedNode(node.getText(), node.getContentDescription(), node.getViewIdResourceName());
    }

    private static void blockedClick(boolean vi, Consumer<String> feedback) {
        feedback.accept(vi ? "Hãy tự xác nhận thao tác này trên màn hình."
                : "Confirm this action yourself on the screen.");
    }

    private static void failed(boolean vi, Consumer<String> feedback) {
        feedback.accept(vi ? "Không thể thực hiện lệnh trên màn hình này." : "Could not perform the screen command.");
    }
}

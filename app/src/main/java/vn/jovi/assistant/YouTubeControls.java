package vn.jovi.assistant;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class YouTubeControls {
    private static final Pattern RESULT = Pattern.compile(
            "^(?:(?:mo|phat) (?:ket qua|video) (?:(?:thu|so) )?|(?:open|play) (?:the )?(?:(?:result|video) )?)(nhat|mot|dau tien|hai|ba|tu|bon|nam|first|second|third|fourth|fifth|[1-5])(?: (?:result|video))?$");
    private static final Pattern VIDEO_ROW = Pattern.compile("(?s).*[–-] (?:play video|phát video)$");
    private static final String ID = YouTubeSearch.PACKAGE + ":id/";

    static int resultNumber(String command) {
        Matcher match = RESULT.matcher(CommandParser.foldAccents(command));
        if (!match.matches()) return 0;
        return switch (match.group(1)) {
            case "first", "nhat", "mot", "dau tien", "1" -> 1;
            case "second", "hai", "2" -> 2;
            case "third", "ba", "3" -> 3;
            case "fourth", "tu", "bon", "4" -> 4;
            default -> 5;
        };
    }

    static boolean showsQuery(AccessibilityNodeInfo root, String query) {
        for (String id : new String[]{"search_edit_text", "search_query"}) {
            for (var node : root.findAccessibilityNodeInfosByViewId(ID + id)) {
                CharSequence text = node.getText();
                if (node.isVisibleToUser() && text != null && query.equalsIgnoreCase(text.toString().trim())) return true;
            }
        }
        return false;
    }

    private static final Pattern PROMOTED = Pattern.compile(
            "(?:^|[\\s,.·|–-])(?:sponsored|advertisement|ad|ads|promoted|quang cao|duoc tai tro|tai tro)(?:$|[\\s,.·|–-])");

    static String videoTitle(String description) {
        if (description == null) return null;
        String label = description.trim().toLowerCase(Locale.ROOT);
        if (!VIDEO_ROW.matcher(label).matches() || PROMOTED.matcher(CommandParser.foldAccents(label)).find()) {
            return null;
        }
        String title = label.replaceFirst(" *[–-] (?:play video|phát video)$", "").trim();
        return title.isEmpty() || SensitiveData.privateQuery(title) ? null : title;
    }

    static boolean confirmsPlayback(String expected, String title, String button) {
        if (expected == null || expected.isEmpty() || title == null || button == null
                || !expected.equalsIgnoreCase(title.trim())) return false;
        return switch (button.trim().toLowerCase(Locale.ROOT)) {
            case "pause", "pause video", "tạm dừng", "tạm dừng video" -> true;
            default -> false;
        };
    }

    static boolean playing(AccessibilityNodeInfo root, String expected) {
        var players = root.findAccessibilityNodeInfosByViewId(ID + "watch_player");
        if (players.size() != 1 || !players.get(0).isVisibleToUser()) return false;
        var player = players.get(0);
        List<AccessibilityNodeInfo> controls = new ArrayList<>();
        collect(player, node -> node.isVisibleToUser() && node.isClickable()
                && confirmsPlayback(expected, expected, description(node)), controls);
        if (controls.size() != 1) return false;
        for (String id : new String[]{"player_video_title", "video_title", "title"}) {
            for (var node : player.findAccessibilityNodeInfosByViewId(ID + id)) {
                if (node.isVisibleToUser() && node.getText() != null
                        && confirmsPlayback(expected, node.getText().toString(), description(controls.get(0)))) return true;
            }
        }
        return false;
    }

    record Selection(AccessibilityNodeInfo row, String title) {
        boolean open() {
            return row.refresh() && row.isVisibleToUser() && row.isEnabled() && row.isClickable()
                    && title.equals(videoTitle(description(row))) && click(row);
        }
    }

    static Selection select(AccessibilityNodeInfo root, int number) {
        List<AccessibilityNodeInfo> rows = new ArrayList<>();
        collect(root, node -> node.isClickable() && node.isVisibleToUser()
                && node.isEnabled() && videoTitle(description(node)) != null, rows);
        Rect viewport = bounds(root);
        var unique = new java.util.HashMap<Rect, AccessibilityNodeInfo>();
        for (AccessibilityNodeInfo row : rows) {
            Rect area = bounds(row);
            if (area.isEmpty()) continue;
            Rect visible = new Rect(area);
            if (visible.intersect(viewport) && visible.height() * 2 >= area.height()) {
                var previous = unique.putIfAbsent(area, row);
                if (previous != null && !previous.equals(row)) return null;
            }
        }
        var ordered = new ArrayList<>(unique.entrySet());
        ordered.sort(Comparator.<java.util.Map.Entry<Rect, AccessibilityNodeInfo>>comparingInt(e -> e.getKey().top)
                .thenComparingInt(e -> e.getKey().left));
        if (number < 1 || ordered.size() < number) return null;
        var row = ordered.get(number - 1).getValue();
        return new Selection(row, videoTitle(description(row)));
    }

    private static Rect bounds(AccessibilityNodeInfo node) {
        Rect bounds = new Rect();
        node.getBoundsInScreen(bounds);
        return bounds;
    }

    static boolean playback(AccessibilityNodeInfo root, boolean pause) {
        if (root == null) return false;
        List<AccessibilityNodeInfo> buttons = new ArrayList<>();
        for (AccessibilityNodeInfo player : root.findAccessibilityNodeInfosByViewId(ID + "watch_player")) {
            collect(player, node -> node.isClickable() && node.isVisibleToUser()
                && switch (description(node)) {
                    case "pause", "tạm dừng", "tạm dừng video", "pause video" -> true;
                    case "play", "phát", "phát video", "play video" -> true;
                    default -> false;
                }, buttons);
        }
        if (buttons.size() != 1) return false;
        AccessibilityNodeInfo button = buttons.get(0);
        boolean currentlyPlaying = switch (description(button)) {
            case "pause", "tạm dừng", "tạm dừng video", "pause video" -> true;
            default -> false;
        };
        return currentlyPlaying != pause || click(button);
    }

    static boolean revealPlayer(AccessibilityNodeInfo root) {
        if (root == null) return false;
        for (AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByViewId(ID + "player_overlays")) {
            if (node.isVisibleToUser() && click(node)) return true;
        }
        return false;
    }

    private static boolean click(AccessibilityNodeInfo node) {
        return node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }

    private static String description(AccessibilityNodeInfo node) {
        CharSequence text = node.getContentDescription();
        return text == null ? "" : text.toString().trim().toLowerCase(Locale.ROOT);
    }

    private static void collect(AccessibilityNodeInfo node, Predicate<AccessibilityNodeInfo> accepts,
                                List<AccessibilityNodeInfo> matches) {
        if (node == null) return;
        var pending = new java.util.ArrayDeque<AccessibilityNodeInfo>();
        pending.add(node);
        int left = 512;
        while (!pending.isEmpty()) {
            var current = pending.remove();
            if (--left < 0 || current.getChildCount() > left - pending.size()
                    || !YouTubeSearch.PACKAGE.contentEquals(String.valueOf(current.getPackageName()))) {
                matches.clear();
                return;
            }
            if (accepts.test(current)) matches.add(current);
            for (int i = 0; i < current.getChildCount(); i++) {
                var child = current.getChild(i);
                if (child == null) {
                    matches.clear();
                    return;
                }
                pending.add(child);
            }
        }
    }
}

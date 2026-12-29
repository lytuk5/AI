package vn.jovi.assistant;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.regex.Pattern;

final class YouTubeControls {
    private static final String VI_START = "(?:mo|phat|chon|bat|open) (?:" + SpokenActions.HELP + " )?";
    private static final String SONG = "bai(?: hat| nhac)?";
    private static final String ROW = "(?:result|video|song|track)";
    private static final String NUMBER = "(nhat|mot|dau tien|hai|ba|tu|bon|nam|first|second|third|fourth|fifth|[1-5])";
    private static final Pattern RESULT = Pattern.compile(
            "(?:" + VI_START + "(?:(?:ket qua|video) (?:(?:thu|so) )?|" + SONG + " (?:(?:thu|so) |(?=dau tien)))"
            + "|(?:open|play|choose) (?:the )?(?:" + ROW + " )?)" + NUMBER
            + "(?: " + ROW + ")?(?:" + SpokenActions.SUFFIX + "| please)");
    // An invalid ordinal such as “mở bài thứ sáu” must not fall through to app lookup.
    private static final Pattern RESULT_PREFIX = Pattern.compile(
            VI_START + "(?:(?:ket qua|video) (?:thu|so|[0-9]+)|" + SONG + " (?:thu|so|dau tien))\\b"
            + "|(?:open|play|choose) (?:the )?(?:" + ROW + " [0-9]+"
            + "|(?:first|second|third|fourth|fifth|sixth|seventh|eighth|ninth|tenth|[0-9]+) " + ROW + ")\\b");
    private static final Pattern CORRECT = Pattern.compile(
            "(?:(?:khong|no|nham roi|sorry)[, ]+)?(?:y (?:toi|minh|tui) la |doi (?:sang|thanh) |i meant |make it )?"
            + "(?:(?:mo|phat|chon) )?(?:(?:" + SONG + "|ket qua|video|cai) (?:thu|so) |"
            + "(?:the )?(?=(?:first|second|third|fourth|fifth) " + ROW + "))" + NUMBER
            + "(?: " + ROW + ")?(?: co| nhe| please)?");
    private static final Pattern VIDEO_ROW = Pattern.compile("(?s).*[–-] (?:play video|phát video)$");
    private static final String ID = YouTubeSearch.PACKAGE + ":id/";

    static int resultNumber(String command) {
        return ordinal(RESULT, command);
    }

    static boolean looksLikeResult(String command) {
        return command != null && (resultNumber(command) != 0
                || RESULT_PREFIX.matcher(CommandParser.foldAccents(command)).lookingAt());
    }

    private static int ordinal(Pattern pattern, String command) {
        if (command == null || command.length() > 160) return 0;
        var match = pattern.matcher(CommandParser.foldAccents(command));
        if (!match.matches()) return 0;
        return switch (match.group(1)) {
            case "first", "nhat", "mot", "dau tien", "1" -> 1;
            case "second", "hai", "2" -> 2;
            case "third", "ba", "3" -> 3;
            case "fourth", "tu", "bon", "4" -> 4;
            default -> 5;
        };
    }

    // Only called while a specific result is awaiting confirmation. Never replay a search,
    // use dictated words as a command, or change the destination application.
    static String correctedResult(String original, String answer) {
        int current = resultNumber(CommandParser.command(original));
        if (current == 0 || answer == null || answer.length() > 160 || SensitiveData.privateQuery(answer))
            return null;
        String command = CommandParser.command(answer);
        if (CommandSession.negated(command)) return null;
        int revised = ordinal(CORRECT, command);
        if (revised == 0 || revised == current) return null;
        return (command.matches(".*\\b(?:first|second|third|fourth|fifth)\\b.*")
                ? "open video " : "mở video thứ ") + revised;
    }

    private static boolean belongs(AccessibilityNodeInfo node, int window) {
        return node != null && node.getWindowId() == window
                && YouTubeSearch.PACKAGE.contentEquals(String.valueOf(node.getPackageName()));
    }

    static boolean showsQuery(AccessibilityNodeInfo root, String query) {
        if (root == null || query == null || query.isEmpty() || !belongs(root, root.getWindowId())) return false;
        boolean found = false;
        for (String id : new String[]{"search_edit_text", "search_query"}) {
            for (var node : root.findAccessibilityNodeInfosByViewId(ID + id)) {
                CharSequence text = node.getText();
                if (!node.isVisibleToUser()) continue;
                if (!belongs(node, root.getWindowId()) || text == null || !query.equalsIgnoreCase(text.toString().trim()))
                    return false;
                found = true;
            }
        }
        return found;
    }

    private static final Pattern PROMOTED = Pattern.compile(
            "(?<![\\p{L}\\p{N}])(?:sponsored|advertisement|ads?|promoted|quang cao|duoc tai tro|tai tro)"
                    + "(?![\\p{L}\\p{N}])");
    private static final Pattern UNTRUSTED_TITLE = Pattern.compile("[\\p{Cf}\\p{Cc}\\p{Zl}\\p{Zp}]");

    static String videoTitle(String description) {
        if (description == null || description.length() > 512 || UNTRUSTED_TITLE.matcher(description).find())
            return null;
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
        if (root == null || !belongs(root, root.getWindowId())) return false;
        var players = root.findAccessibilityNodeInfosByViewId(ID + "watch_player");
        if (players.size() != 1 || !players.get(0).isVisibleToUser()
                || !belongs(players.get(0), root.getWindowId())) return false;
        var player = players.get(0);
        List<AccessibilityNodeInfo> controls = new ArrayList<>();
        collect(player, node -> node.isVisibleToUser() && node.isClickable() && node.isEnabled()
                && confirmsPlayback(expected, expected, description(node)), controls);
        if (controls.size() != 1) return false;
        boolean found = false;
        for (String id : new String[]{"player_video_title", "video_title", "title"}) {
            for (var node : player.findAccessibilityNodeInfosByViewId(ID + id)) {
                if (!node.isVisibleToUser()) continue;
                if (!belongs(node, root.getWindowId()) || node.getText() == null
                        || !confirmsPlayback(expected, node.getText().toString(), description(controls.get(0)))) return false;
                found = true;
            }
        }
        return found;
    }

    record Selection(AccessibilityNodeInfo row, String title, int window, Rect area) {
        boolean open() {
            return row.refresh() && belongs(row, window) && area.equals(bounds(row))
                    && row.isVisibleToUser() && row.isEnabled() && row.isClickable()
                    && title.equals(videoTitle(description(row))) && click(row);
        }
    }

    static Selection select(AccessibilityNodeInfo root, int number) {
        if (root == null || number < 1 || number > 5 || !belongs(root, root.getWindowId())) return null;
        List<AccessibilityNodeInfo> rows = new ArrayList<>();
        collect(root, node -> node.isClickable() && node.isVisibleToUser()
                && node.isEnabled() && videoTitle(description(node)) != null, rows);
        Rect viewport = bounds(root);
        var unique = new java.util.HashMap<Rect, AccessibilityNodeInfo>();
        for (AccessibilityNodeInfo row : rows) {
            Rect area = bounds(row);
            if (area.isEmpty()) continue;
            Rect visible = new Rect(area);
            if (visible.intersect(viewport) && visible.height() * 2L >= area.height() && visible.width() * 2L >= area.width()) {
                var previous = unique.putIfAbsent(area, row);
                if (previous != null && !previous.equals(row)) return null;
            }
        }
        var ordered = new ArrayList<>(unique.entrySet());
        ordered.sort(Comparator.<java.util.Map.Entry<Rect, AccessibilityNodeInfo>>comparingInt(e -> e.getKey().top)
                .thenComparingInt(e -> e.getKey().left));
        if (ordered.size() < number) return null;
        var row = ordered.get(number - 1).getValue();
        String title = videoTitle(description(row));
        return title == null ? null : new Selection(row, title, root.getWindowId(), ordered.get(number - 1).getKey());
    }

    private static Rect bounds(AccessibilityNodeInfo node) {
        Rect bounds = new Rect();
        node.getBoundsInScreen(bounds);
        return bounds;
    }

    static boolean playback(AccessibilityNodeInfo root, boolean pause) {
        if (root == null || !belongs(root, root.getWindowId())) return false;
        List<AccessibilityNodeInfo> buttons = new ArrayList<>();
        var players = root.findAccessibilityNodeInfosByViewId(ID + "watch_player");
        if (players.size() != 1 || !belongs(players.get(0), root.getWindowId()) || !players.get(0).isVisibleToUser())
            return false;
        collect(players.get(0), node -> node.isEnabled() && node.isClickable() && node.isVisibleToUser()
                && switch (description(node)) {
                    case "pause", "tạm dừng", "tạm dừng video", "pause video" -> true;
                    case "play", "phát", "phát video", "play video" -> true;
                    default -> false;
                }, buttons);
        if (buttons.size() != 1) return false;
        AccessibilityNodeInfo button = buttons.get(0);
        String action = description(button);
        if (!button.refresh() || !belongs(button, root.getWindowId()) || !action.equals(description(button))
                || !button.isEnabled() || !button.isVisibleToUser() || !button.isClickable()) return false;
        boolean currentlyPlaying = switch (action) {
            case "pause", "tạm dừng", "tạm dừng video", "pause video" -> true;
            default -> false;
        };
        return currentlyPlaying != pause || click(button);
    }

    static boolean revealPlayer(AccessibilityNodeInfo root) {
        if (root == null || !belongs(root, root.getWindowId())) return false;
        var overlays = root.findAccessibilityNodeInfosByViewId(ID + "player_overlays");
        if (overlays.size() != 1) return false;
        var overlay = overlays.get(0);
        return overlay.refresh() && belongs(overlay, root.getWindowId()) && overlay.isEnabled()
                && overlay.isVisibleToUser() && overlay.isClickable() && click(overlay);
    }

    private static boolean click(AccessibilityNodeInfo node) {
        try {
            return node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        } catch (IllegalStateException | SecurityException unavailable) {
            return false;
        }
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
                    || !belongs(current, node.getWindowId())) {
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

package vn.jovi.assistant;

import java.util.regex.Pattern;

/** Recognizes a single, explicit command. Labels stay accent-sensitive and text stays verbatim. */
record ScreenInput(Action action, String payload) {
    enum Action { READ, CLICK, TYPE, UP, DOWN, LEFT, RIGHT, BACK, HOME, RECENTS }

    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final Pattern CLICK = Pattern.compile(
            "^(?:bấm|bam|nhấn|nhan|chạm|cham|click|tap) +(.+)$", FLAGS);
    private static final Pattern TYPE = Pattern.compile(
            "^(?:nhập|nhap|gõ|go|type|enter text) +(.+)$", FLAGS);

    private ScreenInput(Action action) { this(action, ""); }

    boolean navigation() {
        return action == Action.BACK || action == Action.HOME || action == Action.RECENTS;
    }

    static ScreenInput parse(String phrase) {
        String label = CommandParser.command(phrase);
        String folded = CommandParser.foldAccents(label);
        return switch (folded) {
            case "doc man hinh", "doc chu tren man hinh", "doc noi dung man hinh",
                    "doc noi dung tren man hinh", "doc van ban tren man hinh",
                    "read screen", "read the screen", "read screen text" -> new ScreenInput(Action.READ);
            // Swipe names describe finger motion. Accessibility scroll actions describe the viewport.
            case "vuot len", "vuot len tren", "swipe up" -> new ScreenInput(Action.DOWN);
            case "vuot xuong", "vuot xuong duoi", "swipe down" -> new ScreenInput(Action.UP);
            case "vuot trai", "vuot sang trai", "swipe left" -> new ScreenInput(Action.RIGHT);
            case "vuot phai", "vuot sang phai", "swipe right" -> new ScreenInput(Action.LEFT);
            case "cuon len", "cuon len tren", "luot len", "scroll up" -> new ScreenInput(Action.UP);
            case "cuon xuong", "cuon xuong duoi", "luot xuong", "scroll down" -> new ScreenInput(Action.DOWN);
            case "cuon trai", "cuon sang trai", "scroll left" -> new ScreenInput(Action.LEFT);
            case "cuon phai", "cuon sang phai", "scroll right" -> new ScreenInput(Action.RIGHT);
            case "quay lai", "tro lai", "tro ve", "go back", "back" -> new ScreenInput(Action.BACK);
            case "ve man hinh chinh", "tro ve man hinh chinh", "ra man hinh chinh",
                    "man hinh chinh", "go home", "go to home screen", "home" -> new ScreenInput(Action.HOME);
            case "ung dung gan day", "hien ung dung gan day", "cac ung dung gan day",
                    "da nhiem", "recent apps", "show recent apps", "recents" -> new ScreenInput(Action.RECENTS);
            default -> {
                // Unaccented “nhan” may mean “nhận” (answer) or “nhắn” (send a message).
                if (label.startsWith("nhan ") && (folded.equals("nhan cuoc goi") || folded.startsWith("nhan cuoc goi ")
                        || folded.equals("nhan tin") || folded.startsWith("nhan tin ")
                        || folded.startsWith("nhan cho "))) yield null;
                var click = CLICK.matcher(label);
                if (click.matches()) yield new ScreenInput(Action.CLICK, click.group(1));
                var type = TYPE.matcher(CommandParser.stripWakeWord(phrase));
                if (type.matches()) yield new ScreenInput(Action.TYPE, type.group(1));
                yield null;
            }
        };
    }
}

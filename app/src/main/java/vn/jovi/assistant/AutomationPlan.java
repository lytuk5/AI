package vn.jovi.assistant;

import java.util.regex.Pattern;

/** Only typed actions are persisted. A destination always belongs to the current review. */
record AutomationPlan(boolean battery, int volume, int brightness, int media, boolean directions) {
    static final int CUSTOM = 5;
    private static final Pattern PREFIX = Pattern.compile(
            "^(?:(?:mo|bat|chay|kich hoat|open|start|run) )?(?:kich ban|che do|routine|mode) ");
    static int select(String phrase) {
        String name = CommandParser.foldAccents(CommandParser.command(phrase));
        if (name.matches("(?:(?:mo|quan ly|tao) )?(?:tu dong hoa|kich ban)|(?:open |manage )?(?:automation|routines)"))
            return CUSTOM;
        if (name.equals("bat dau hoc") || name.equals("bat dau hoc bai")) return 0;
        if (name.equals("di lam thoi")) return 1;
        if (name.equals("tap the duc")) return 2;
        if (name.equals("giai tri")) return 3;
        if (PREFIX.matcher(name).find()) name = PREFIX.matcher(name).replaceFirst("");
        else if (name.matches("(?:(?:start|open|run) )?[a-z ]+ (?:routine|mode)"))
            name = name.replaceFirst("^(?:start|open|run) ", "").replaceFirst(" (?:routine|mode)$", "");
        else return -1;
        return switch (name) {
            case "hoc", "hoc bai", "hoc tap", "study" -> 0;
            case "ra ngoai", "di ra ngoai", "going out", "outdoor" -> 1;
            case "tap luyen", "tap the duc", "workout", "exercise" -> 2;
            case "giai tri", "entertainment" -> 3;
            case "lai xe", "driving", "drive" -> 4;
            case "tuy chinh", "custom" -> CUSTOM;
            default -> -1;
        };
    }

    static AutomationPlan defaults(int index) {
        return switch (index) {
            case 0 -> new AutomationPlan(false, 15, 45, 2, false);
            case 1 -> new AutomationPlan(true, 40, 75, 0, false);
            case 2 -> new AutomationPlan(true, 45, -1, 1, false);
            case 3 -> new AutomationPlan(false, 40, 60, 1, false);
            case 4 -> new AutomationPlan(true, 50, -1, 0, true);
            default -> new AutomationPlan(false, -1, -1, 0, false);
        };
    }

    String encode() {
        return battery + "," + volume + "," + brightness + "," + media + "," + directions;
    }

    static AutomationPlan restore(int index, String raw) {
        if (raw == null || raw.length() > 32) return defaults(index);
        String[] values = raw.split(",", -1);
        if (values.length != 5) return defaults(index);
        try {
            AutomationPlan candidate = new AutomationPlan(Boolean.parseBoolean(values[0]),
                    Integer.parseInt(values[1]), Integer.parseInt(values[2]),
                    Integer.parseInt(values[3]), Boolean.parseBoolean(values[4]));
            // parseBoolean silently converts corrupt text to false. Only accept our own format.
            if (candidate.encode().equals(raw)) return candidate;
        } catch (IllegalArgumentException ignored) {
            // Malformed or out-of-range local values.
        }
        return defaults(index);
    }

    AutomationPlan {
        if (volume < -1 || volume > 100 || brightness != -1 && (brightness < 5 || brightness > 100)
                || media < 0 || media > 4) throw new IllegalArgumentException();
    }

    boolean empty() {
        return !battery && volume == -1 && brightness == -1 && media == 0 && !directions;
    }
}

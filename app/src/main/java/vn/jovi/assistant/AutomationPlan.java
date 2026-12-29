package vn.jovi.assistant;

import java.util.regex.Pattern;

/** Only typed actions are persisted. A destination always belongs to the current review. */
record AutomationPlan(boolean battery, int volume, int brightness, int media, boolean directions) {
    static final int CUSTOM = 5;
    static final int FAVORITE = 6;

    static int favorite(Object stored) {
        return stored instanceof Integer id && id >= 0 && id <= CUSTOM ? id : -1;
    }
    private static final Pattern PREFIX = Pattern.compile(
            "^(?:(?:mo|bat|chay|kich hoat|open|start|run) )?(?:kich ban|che do|routine|mode) ");
    static int select(String phrase) {
        String name = CommandParser.foldAccents(CommandParser.command(phrase));
        if (name.matches("(?:(?:mo|chay|bat|xem|kich hoat) )?(?:kich ban|che do) (?:yeu thich|quen thuoc|thuong dung)(?: cua (?:toi|minh))?"
                + "|(?:(?:open|show|run) )?(?:my )?favou?rite routine")) return FAVORITE;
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

    java.util.List<DeviceInput> steps(String destination) {
        var steps = new java.util.ArrayList<DeviceInput>();
        if (battery) steps.add(new DeviceInput(DeviceInput.Kind.BATTERY, -1));
        if (volume >= 0) steps.add(new DeviceInput(DeviceInput.Kind.VOLUME_SET, volume));
        if (brightness >= 0) steps.add(new DeviceInput(DeviceInput.Kind.BRIGHTNESS_SET, brightness));
        if (media != 0) {
            DeviceInput.Kind kind = switch (media) {
                case 1 -> DeviceInput.Kind.PLAY;
                case 2 -> DeviceInput.Kind.PAUSE;
                case 3 -> DeviceInput.Kind.NEXT;
                case 4 -> DeviceInput.Kind.PREVIOUS;
                default -> throw new IllegalArgumentException();
            };
            steps.add(new DeviceInput(kind, -1));
        }
        if (directions) steps.add(new DeviceInput(DeviceInput.Kind.DIRECTIONS, -1, destination));
        return steps;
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

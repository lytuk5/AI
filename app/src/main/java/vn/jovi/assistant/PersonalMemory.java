package vn.jovi.assistant;

import android.content.Context;
import android.content.SharedPreferences;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** Opt-in preferences. Never capture a transcript, an action, or a passive listening history. */
final class PersonalMemory {
    private PersonalMemory() {}

    // Share the existing genre and its key. A pre-upgrade genre remains dormant until opt-in.
    private static final String FILE = "music_preference";
    private static final String GENRE = "genre";
    private static final String ENABLED = "preferences_enabled";
    private static final String VOLUME = "media_percent";
    private static final String VOLUME_DAY = "media_saved_day";
    private static final String MUSIC_DAY = "genre_saved_day";
    static final int UNSET = -1;
    static final long NO_DATE = Long.MIN_VALUE;

    enum Mode {
        ENABLE, DISABLE, SHOW, CLEAR,
        SAVE_VOLUME, SHOW_VOLUME, FORGET_VOLUME, APPLY_VOLUME, YESTERDAY_VOLUME,
        SAVE_MUSIC, SHOW_MUSIC, FORGET_MUSIC, PLAY_MUSIC, YESTERDAY_MUSIC,
        CLARIFY, INVALID
    }

    record Request(Mode mode, int percent, MusicMemory.Genre genre) {
        Request(Mode mode) { this(mode, UNSET, null); }
        static Request volume(int value) { return new Request(Mode.SAVE_VOLUME, value, null); }
        static Request music(MusicMemory.Genre value) { return new Request(Mode.SAVE_MUSIC, UNSET, value); }
    }

    private static final String LEVEL = "(?:muc )?am luong(?: da phuong tien)?";
    private static final String SAVED = "(?:da luu|da nho|yeu thich|mac dinh|thuong dung)(?: cua (?:toi|minh))?";
    private static final Pattern SAVE_VOLUME = Pattern.compile(
            "(?:(?:ghi nho|nho|luu)(?: cho (?:toi|minh))? " + LEVEL
            + "(?: " + SAVED + "| cua (?:toi|minh))?(?: la| o muc| muc| o)? "
            + "|(?:remember|save) (?:my )?(?:preferred |favorite )?(?:media )?volume(?: preset)?(?: at| is| as| to)? )"
            + "(.+?)(?: nhe| nha| please)?");
    private static final Pattern APPLY_VOLUME = Pattern.compile(
            "(?:dat|chinh|de|khoi phuc|dung|ap dung|bat) (?:lai )?" + LEVEL + "(?: ve)? " + SAVED
            + "|(?:set|restore|use|apply) (?:my |the )?(?:saved|preferred|favorite|usual) (?:media )?volume(?: preset)?");
    private static final Pattern READ_VOLUME = Pattern.compile(
            "(?:(?:xem|doc|kiem tra) )?" + LEVEL + " " + SAVED + "(?: la)?(?: bao nhieu(?: phan tram)?)?"
            + "|(?:what is |read |show )?(?:my |the )?(?:saved|preferred|favorite|usual) (?:media )?volume(?: preset)?");
    private static final Pattern FORGET_VOLUME = Pattern.compile(
            "(?:quen|xoa) " + LEVEL + "(?: " + SAVED + ")?(?: di)?"
            + "|(?:forget|delete|clear) (?:my |the )?(?:saved |preferred |favorite )?(?:media )?volume(?: preset)?");
    private static final Pattern YESTERDAY_VOLUME = Pattern.compile(
            "(?:(?:dat|chinh|de|khoi phuc|bat) (?:lai )?)?" + LEVEL + "(?: ve)? (?:giong )?nhu hom qua"
            + "|(?:(?:set|restore|use) )?(?:my |the )?(?:media )?volume (?:like|as|same as) yesterday"
            + "|(?:restore|use) yesterday['’]s volume");
    private static final Pattern YESTERDAY_MUSIC = Pattern.compile(
            "(?:bat|mo|phat|tim|nghe)(?: cho (?:toi|minh))? nhac (?:giong )?nhu hom qua"
            + "|(?:play|find) (?:the )?(?:same )?music (?:like|as) yesterday");
    private static final Pattern SHOW = Pattern.compile(
            "(?:(?:ban )?(?:dang )?(?:ghi )?nho gi ve (?:toi|minh)|(?:xem|doc) (?:cac )?so thich da luu"
            + "|what do you remember about me|show my (?:saved )?preferences)");
    private static final Pattern CLEAR = Pattern.compile(
            "(?:quen|xoa) (?:het |tat ca )?(?:cac )?so thich(?: da luu| cua (?:toi|minh))?"
            + "|(?:forget|delete|clear) (?:all )?my (?:saved )?preferences");
    private static final Pattern CLARIFY = Pattern.compile(
            "(?:(?:lam|dat|chinh|bat)(?: lai)? )?(?:giong )?nhu hom qua|(?:same as|like) yesterday");
    private static final Pattern INVALID = Pattern.compile(
            "(?:ghi nho|luu (?:muc )?am luong|nho (?:muc )?am luong|remember|save (?:my )?(?:media )?volume)\\b.*");

    /** Full utterances only. No wake-up fragments, quoted text or previous commands are replayed. */
    static Request parse(String raw) {
        if (raw == null || raw.length() > CommandSession.MAX_REQUEST) return null;
        String command = CommandParser.command(raw);
        String folded = CommandParser.foldAccents(command);
        String text = folded.replaceFirst(" (?:nhe|nha|giup toi|giup minh|please)$", "");
        if (SHOW.matcher(text).matches()) return new Request(Mode.SHOW);
        if (CLEAR.matcher(text).matches()) return new Request(Mode.CLEAR);
        if (CLARIFY.matcher(text).matches()) return new Request(Mode.CLARIFY);
        if (YESTERDAY_VOLUME.matcher(text).matches()) return new Request(Mode.YESTERDAY_VOLUME);
        if (YESTERDAY_MUSIC.matcher(text).matches()) return new Request(Mode.YESTERDAY_MUSIC);
        // Accent folding makes "đừng" and "dùng" collide. Leave negations to the session guard.
        if ((!text.startsWith("dung ") || command.startsWith("dùng ")) && APPLY_VOLUME.matcher(text).matches())
            return new Request(Mode.APPLY_VOLUME);
        if (READ_VOLUME.matcher(text).matches()) return new Request(Mode.SHOW_VOLUME);
        if (FORGET_VOLUME.matcher(text).matches()) return new Request(Mode.FORGET_VOLUME);
        var save = SAVE_VOLUME.matcher(folded);
        if (save.matches()) {
            if (SensitiveData.privateQuery(raw)) return new Request(Mode.INVALID);
            var level = DeviceInput.parse("volume " + save.group(1));
            if (level == null || level.kind() != DeviceInput.Kind.VOLUME_SET || !valid(level.percent()))
                return new Request(Mode.INVALID);
            return Request.volume(level.percent());
        }
        var music = MusicMemory.parse(raw);
        if (music != null) {
            return switch (music.mode()) {
                case SAVE -> Request.music(music.genre());
                case READ -> new Request(Mode.SHOW_MUSIC);
                case PLAY -> new Request(Mode.PLAY_MUSIC);
                case ERASE -> new Request(Mode.FORGET_MUSIC);
                case INVALID -> new Request(Mode.INVALID);
            };
        }
        return INVALID.matcher(folded).matches() ? new Request(Mode.INVALID) : null;
    }

    static boolean valid(int value) { return value >= 0 && value <= 100; }

    static String savedDate(long day, Locale locale) {
        if (day < LocalDate.MIN.toEpochDay() || day > LocalDate.MAX.toEpochDay()) return "";
        return LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale));
    }

    /** The date represents an explicit save, not when audio was last played or adjusted. */
    record State(boolean enabled, int percent, long volumeDay, MusicMemory.Genre genre, long musicDay) {
        static State from(Map<String, ?> values) {
            boolean enabled = Boolean.TRUE.equals(values.get(ENABLED));
            MusicMemory.Genre genre = null;
            for (var item : MusicMemory.Genre.values()) {
                if (item.name().equals(values.get(GENRE))) genre = item;
            }
            int level = enabled && values.get(VOLUME) instanceof Integer p && valid(p) ? p : UNSET;
            long volumeDay = level != UNSET && values.get(VOLUME_DAY) instanceof Long day ? day : NO_DATE;
            long musicDay = enabled && genre != null && values.get(MUSIC_DAY) instanceof Long day ? day : NO_DATE;
            return new State(enabled, level, volumeDay, genre, musicDay);
        }

        boolean empty() { return percent == UNSET && genre == null; }

        // Only UI controls generate ENABLE and DISABLE. Commands can never grant consent.
        State edited(Request req, long today) {
            if (!enabled && req.mode != Mode.ENABLE && req.mode != Mode.CLEAR) return null;
            return switch (req.mode) {
                case ENABLE -> enabled ? null : new State(true, UNSET, NO_DATE, genre, NO_DATE);
                case CLEAR, DISABLE -> new State(enabled && req.mode == Mode.CLEAR, UNSET, NO_DATE, null, NO_DATE);
                case SAVE_VOLUME -> valid(req.percent)
                        ? new State(true, req.percent, today, genre, musicDay) : null;
                case SAVE_MUSIC -> req.genre == null ? null : new State(true, percent, volumeDay, req.genre, today);
                case FORGET_VOLUME -> new State(true, UNSET, NO_DATE, genre, musicDay);
                case FORGET_MUSIC -> new State(true, percent, volumeDay, null, NO_DATE);
                default -> null;
            };
        }

        // Only reconstruct these two ordinary commands. The session reviews each before it runs.
        String resolve(Mode mode, long today, boolean vi) {
            if (!enabled) return null;
            return switch (mode) {
                case APPLY_VOLUME, YESTERDAY_VOLUME ->
                        valid(percent) && (mode == Mode.APPLY_VOLUME || volumeDay == today - 1)
                        ? (vi ? "Đặt âm lượng " : "Set volume to ") + percent + "%" : null;
                case PLAY_MUSIC, YESTERDAY_MUSIC ->
                        genre != null && (mode == Mode.PLAY_MUSIC || musicDay == today - 1)
                        ? genre.query() : null;
                default -> null;
            };
        }
    }

    static SharedPreferences preferences(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    static State read(Context c) { return State.from(preferences(c).getAll()); }
    static boolean enabled(Context c) { return read(c).enabled; }

    /** One atomic edit, including on erasure. Stale confirmation dialogs cannot resurrect a deleted choice. */
    static synchronized boolean change(Context c, State expected, Request request) {
        if (!WakeService.canHearCommand(c) || !expected.equals(read(c))) return false;
        State next = expected.edited(request, LocalDate.now().toEpochDay());
        if (next == null) return false;
        var edit = preferences(c).edit().clear();
        if (next.enabled) edit.putBoolean(ENABLED, true);
        if (valid(next.percent)) edit.putInt(VOLUME, next.percent).putLong(VOLUME_DAY, next.volumeDay);
        if (next.genre != null) {
            edit.putString(GENRE, next.genre.name());
            if (next.musicDay != NO_DATE) edit.putLong(MUSIC_DAY, next.musicDay);
        }
        edit.apply();
        return true;
    }

    static boolean vietnamese(Context c) {
        return "vi".equals(c.getResources().getConfiguration().getLocales().get(0).getLanguage());
    }

    static String summary(Context c, State state) {
        if (state.empty()) return c.getString(R.string.pm_empty);
        String level = valid(state.percent) ? c.getString(R.string.pm_volume, state.percent) : "";
        String music = state.genre != null ? c.getString(R.string.pm_genre, state.genre.label(vietnamese(c))) : "";
        return (level + " " + music).trim();
    }

    static String prompt(Context c, Request req) {
        return switch (req.mode) {
            case ENABLE -> c.getString(R.string.pm_enable_prompt);
            case DISABLE -> c.getString(R.string.pm_disable_prompt);
            case CLEAR -> c.getString(R.string.pm_clear_prompt);
            case SAVE_VOLUME -> c.getString(R.string.pm_save_volume, req.percent);
            case SAVE_MUSIC -> c.getString(R.string.pref_ask, req.genre.label(vietnamese(c)));
            case FORGET_VOLUME -> c.getString(R.string.pm_forget_volume);
            case FORGET_MUSIC -> c.getString(R.string.pref_forget);
            default -> throw new IllegalArgumentException();
        };
    }

    /** Called for fresh requests only. A null reply means the turn is consumed locally. */
    static String handle(Context c, Request req, CommandSession.Confirmation confirmation, long now,
                         Consumer<String> ask, Consumer<String> feedback) {
        if (!WakeService.canHearCommand(c)) {
            feedback.accept(c.getString(R.string.wake_unlock));
            return null;
        }
        State state = read(c);
        if (req.mode == Mode.INVALID) {
            feedback.accept(c.getString(R.string.pm_invalid));
        } else if (req.mode == Mode.CLARIFY) {
            feedback.accept(c.getString(R.string.pm_clarify));
        } else if (!state.enabled) {
            feedback.accept(c.getString(R.string.pm_off));
        } else switch (req.mode) {
            case SHOW -> feedback.accept(summary(c, state));
            case SHOW_VOLUME -> feedback.accept(valid(state.percent) ? c.getString(R.string.pm_volume, state.percent)
                    : c.getString(R.string.pm_no_volume));
            case SHOW_MUSIC -> feedback.accept(state.genre != null ? c.getString(R.string.pref_current,
                    state.genre.label(vietnamese(c))) : c.getString(R.string.pref_empty));
            case APPLY_VOLUME, PLAY_MUSIC, YESTERDAY_VOLUME, YESTERDAY_MUSIC -> {
                String action = state.resolve(req.mode, LocalDate.now().toEpochDay(), vietnamese(c));
                if (action != null) return action;
                feedback.accept(c.getString(switch (req.mode) {
                    case APPLY_VOLUME -> R.string.pm_no_volume;
                    case PLAY_MUSIC -> R.string.pref_empty;
                    default -> R.string.pm_no_yesterday;
                }));
            }
            case SAVE_MUSIC, SAVE_VOLUME, FORGET_MUSIC, FORGET_VOLUME, CLEAR -> {
                if (req.mode == Mode.FORGET_MUSIC && state.genre == null
                        || req.mode == Mode.FORGET_VOLUME && !valid(state.percent)
                        || req.mode == Mode.CLEAR && state.empty()) {
                    feedback.accept(c.getString(R.string.pm_nothing));
                    return null;
                }
                confirmation.request("preferences", now, ignored -> {
                    if (!change(c, state, req)) {
                        feedback.accept(c.getString(R.string.command_cancelled));
                    } else if (req.mode == Mode.SAVE_MUSIC || req.mode == Mode.SAVE_VOLUME) {
                        feedback.accept(c.getString(R.string.pm_saved));
                    } else {
                        feedback.accept(c.getString(R.string.pm_forgotten));
                    }
                });
                ask.accept(prompt(c, req));
            }
            default -> feedback.accept(c.getString(R.string.pm_invalid));
        }
        return null;
    }
}

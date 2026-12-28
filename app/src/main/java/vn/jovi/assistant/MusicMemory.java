package vn.jovi.assistant;

import android.content.Context;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** Explicit, closed set of preferences. No user-supplied strings in storage or command construction. */
final class MusicMemory {
    private static final String FILE = "music_preference";
    private static final String KEY = "genre";
    enum Genre {
        CHILL("chill","chill"), LOFI("lofi","lofi"), PIANO("piano","piano"),
        SOFT("nhẹ","soft"), STUDY("học bài","study"), JAZZ("jazz","jazz"),
        INSTRUMENTAL("không lời","instrumental"), CLASSICAL("cổ điển","classical"),
        ROCK("rock","rock"), POP("pop","pop"), ACOUSTIC("acoustic","acoustic"),
        VIET("Việt","Vietnamese"), YOUNG("trẻ","nhạc trẻ"), RELAX("thư giãn","relaxing"),
        SLEEP("ngủ ngon","sleep"), GYM("tập gym","workout"), MEDITATE("thiền","meditation"),
        INDIE("indie","indie"), RAP("rap","rap"), EDM("edm","edm"), BOLERO("bolero","bolero");
        final String vi, en;
        Genre(String vi, String en) { this.vi=vi; this.en=en; }
        String query() { return "tìm video nhạc " + vi + " trên YouTube"; }
        String label(boolean vietnamese) { return vietnamese ? "nhạc " + vi : en; }
    }

    enum Mode { SAVE, PLAY, READ, ERASE, INVALID }
    record Request(Mode mode, Genre genre) {}
    private static final Pattern SAVE = Pattern.compile(
            "(?:(?:nho|ghi nho|luu)(?: rang| la)? (?:toi|minh|tui|em|to) thich (?:nghe )?nhac "
            + "|(?:nho|ghi nho|luu) (?:the loai )?nhac yeu thich(?: cua (?:toi|minh))? la (?:nhac )?"
            + "|remember (?:that )?i (?:like|love|prefer) (?:listening to )?|remember my favorite music is )"
            + "(.+?)(?: music| nhe| nha| please)?");
    private static final Pattern PLAY = Pattern.compile(
            "(?:(?:bat|mo|tim|phat)(?: cho (?:toi|minh))?|(?:cho (?:toi|minh) )?nghe) nhac "
            + "(?:yeu thich(?: cua (?:toi|minh))?|(?:ma )?(?:toi|minh) thich)(?: nhe| di)?"
            + "|(?:play|find|search for) my favou?rite music");
    private static final Pattern READ = Pattern.compile(
            "(?:(?:toi|minh) thich (?:nghe )?(?:the loai )?nhac gi|nhac yeu thich cua (?:toi|minh) la gi"
            + "|(?:ban )?(?:dang )?(?:ghi )?nho gi ve (?:toi|minh)|what (?:music do i like|is my favou?rite music|do you remember about me))");
    private static final Pattern ERASE = Pattern.compile(
            "(?:quen|xoa|bo nho) (?:so thich (?:am )?nhac|nhac yeu thich)(?: cua (?:toi|minh))?(?: di| nhe)?"
            + "|(?:forget|clear|delete) my (?:favou?rite music|music preference)");

    static Request parse(String raw) {
        if (raw == null || raw.length() > CommandSession.MAX_REQUEST) return null;
        String folded=CommandParser.foldAccents(CommandParser.command(raw));
        if (PLAY.matcher(folded).matches()) return new Request(Mode.PLAY,null);
        if (READ.matcher(folded).matches()) return new Request(Mode.READ,null);
        if (ERASE.matcher(folded).matches()) return new Request(Mode.ERASE,null);
        var save=SAVE.matcher(folded);
        if (save.matches() && !SensitiveData.privateQuery(raw)) {
            String term=save.group(1);
            if (term.equals("lo fi") || term.equals("lo-fi")) term="lofi";
            for (Genre g:Genre.values())
                if (CommandParser.foldAccents(CommandParser.command(g.vi)).equals(term)
                        || g.en.equalsIgnoreCase(term)) return new Request(Mode.SAVE,g);
        }
        if (save.matches() || folded.matches("(?:remember (?:i|my|that i)|ghi nho (?:toi|minh|tui|nhac)|nho la|quen nhac|forget my|luu so thich)(?: .*)?"))
            return new Request(Mode.INVALID,null);
        return null;
    }

    static Genre read(Context context) {
        String value=context.getSharedPreferences(FILE,0).getString(KEY,"");
        for (Genre g:Genre.values()) if (g.name().equals(value)) return g;
        return null;
    }
    static void set(Context context, Genre genre) {
        var edit=context.getSharedPreferences(FILE,0).edit();
        if (genre==null) edit.remove(KEY);
        else edit.putString(KEY,genre.name());
        edit.apply();
    }
    static void handle(Context c, Request req, CommandSession.Confirmation confirmation, long now,
                       Consumer<String> ask, Consumer<String> feedback) {
        boolean vi=c.getResources().getConfiguration().getLocales().get(0).getLanguage().equals("vi");
        Genre old=read(c);
        if (req.mode==Mode.INVALID) {
            feedback.accept(c.getString(R.string.pref_hint));
        } else if (req.mode!=Mode.SAVE && old==null) {
            feedback.accept(c.getString(R.string.pref_empty));
        } else if (req.mode==Mode.READ) {
            feedback.accept(c.getString(R.string.pref_current,old.label(vi)));
        } else {
            boolean erase=req.mode==Mode.ERASE;
            confirmation.request("music", now, ignored -> {
                if (!WakeService.canHearCommand(c)) { feedback.accept(c.getString(R.string.wake_unlock)); return; }
                if (old!=read(c)) { feedback.accept(c.getString(R.string.command_cancelled)); return; }
                set(c,req.genre);
                feedback.accept(erase ? c.getString(R.string.pref_deleted)
                        : c.getString(R.string.pref_current,req.genre.label(vi)));
            });
            ask.accept(erase ? c.getString(R.string.pref_forget) : c.getString(R.string.pref_ask,req.genre.label(vi)));
        }
    }
}

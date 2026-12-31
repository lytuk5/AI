package vn.jovi.assistant;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

final class WakeAlias {
    static final String KEY = "confirmed_wake_alias";
    private static final String SYSTEM_SPEECH = "allow_panel_system_speech_v1";

    static boolean systemSpeechEnabled(Context context) {
        return context.getSharedPreferences("wake_settings", Context.MODE_PRIVATE)
                .getBoolean(SYSTEM_SPEECH, false);
    }
    // Curated names verified against Gr.fst in the pinned models. Never pass
    // free-form text to Vosk, which silently drops unknown words from phrases.
    private static final Set<String> ENGLISH = new LinkedHashSet<>(Arrays.asList(
            "luna nova bella alexa sofia sophia ruby lily daisy sunny max jarvis alice mia oliver lucy teddy oscar sam echo milo joanna violet nina kiwi maya anna eva honey kiki".split(" ")));
    private static final Set<String> VIETNAMESE = new LinkedHashSet<>(Arrays.asList(
            ("nắng linh mai lan tú an khôi anh minh ngọc hạ thư nhi hải thảo ngân châu hà khánh vy "
            + "yến quỳnh bơ bông mèo nam bảo trúc hoa nhật bình thanh phúc tuấn phương tâm hồng "
            + "đào ánh tuyết loan sơn trí quang dũng thuận phú hương xuân hằng huy hoàng chi phượng "
            + "tuyền long yên tường quế lâm hùng kim thịnh đức vinh trinh nga hào thùy mỹ như thủy "
            + "hạnh cát uyên đan dương đạt vũ tiên huệ diễm thành toàn khang hân trang cúc nhân tùng "
            + "hiếu hoài quyền hưng phong thọ nghĩa quý phước nhã diệu duy giang huyền thiên cường "
            + "trâm bích thái lộc quyên vân gấu thỏ táo cún mít xoài bắp đậu bống kem kẹo").split(" ")));
    private static final Map<String, String> PLAIN_NAMES = plainNames();

    // Only resolve unaccented spelling when exactly one approved syllable fits.
    // Keep ambiguous spellings (e.g. Ha for Hạ or Hà) out of the grammar.
    private static Map<String, String> plainNames() {
        Map<String, String> result = new HashMap<>();
        for (String token : VIETNAMESE) {
            String plain = CommandParser.foldAccents(token);
            result.put(plain, result.containsKey(plain) ? "" : token);
        }
        return result;
    }
    // Avoid homophones in the actual grammar. "joe vee" and "joe v" compete
    // for the same audio and split confidence between otherwise correct results.
    private static final Set<String> US_DEFAULTS = new LinkedHashSet<>(Arrays.asList(
            "hey jovi", "jovi jovi", "jovi oy", "joe vee joe vee", "joey joey", "joby joby"));
    // The bundled Vietnamese model has no "jovi" token. Use syllables from its own vocabulary.
    private static final Set<String> VI_DEFAULTS = new LinkedHashSet<>(Arrays.asList(
            "hey chô vi", "hê chô vi", "chô vi chô vi", "chô vi ơi"));
    // The Vietnamese decoder can render the English "hey" as "khi". This path
    // needs stronger evidence and cannot authorize a same-utterance question.
    private static final String HEY_ACOUSTIC = "khi chô vi";
    private static final Set<String> VI_SPELLINGS = new LinkedHashSet<>(Arrays.asList(
            "giô vi ơi", "giô vi giô vi", "hey giô vi", "hê giô vi", "hê jovi",
            "dô vi ơi", "dô vi dô vi", "hey dô vi", "hê dô vi"));
    private final String name;
    private final VoicePack pack;
    private final String spoken;

    WakeAlias(String candidate) {
        this(candidate, VoicePack.EN);
    }

    WakeAlias(String candidate, VoicePack preferred) {
        String normalized = candidate == null ? "" : Normalizer.normalize(
                candidate.replaceAll("[\\s\\p{Z}]+", " ").trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFC);
        name = ENGLISH.contains(normalized) ? normalized : vietnameseName(normalized);
        String syllables = switch (name) {
            case "luna" -> "lu na";
            case "nova" -> "nô va";
            case "ruby" -> "ru bi";
            case "lily" -> "li li";
            case "mia" -> "mi a";
            case "kiki" -> "ki ki";
            case "nina" -> "ni na";
            default -> "";
        };
        if (!name.isEmpty() && !ENGLISH.contains(name)) pack = VoicePack.VI;
        else if (name.isEmpty() || !syllables.isEmpty()) pack = preferred;
        else pack = VoicePack.EN;
        spoken = pack == VoicePack.VI && !syllables.isEmpty() ? syllables : name;
    }

    private static String vietnameseName(String candidate) {
        String[] words = candidate.split(" ", -1);
        if (words.length > 2) return "";
        for (int i = 0; i < words.length; i++) {
            if (!VIETNAMESE.contains(words[i])) words[i] = PLAIN_NAMES.get(words[i]);
            if (words[i] == null || words[i].isEmpty()) return "";
        }
        if (words.length == 1) return words[0];
        return words[0].equals(words[1]) ? "" : words[0] + " " + words[1];
    }

    static boolean supports(String name) { return !new WakeAlias(name).name.isEmpty(); }
    static String[] options() {
        return java.util.stream.Stream.concat(VIETNAMESE.stream(), ENGLISH.stream())
                .sorted().map(name -> Character.toUpperCase(name.charAt(0)) + name.substring(1))
                .toArray(String[]::new);
    }

    static void setEnabled(Context context, boolean enabled) {
        String name = enabled ? new WakeAlias(AssistantProfile.name(context)).name : "";
        context.getSharedPreferences("wake_settings", Context.MODE_PRIVATE).edit().putString(KEY, name).apply();
    }

    static String selected(Context c) {
        String enabled = c.getSharedPreferences("wake_settings", 0).getString(KEY, "");
        return new WakeAlias(AssistantProfile.name(c)).name.equals(enabled) ? enabled : "";
    }

    static WakeAlias current(Context context) {
        return new WakeAlias(selected(context), VoicePack.selected(context));
    }

    VoicePack pack() { return pack; }

    boolean sameAs(WakeAlias other) {
        return other != null && pack == other.pack && name.equals(other.name);
    }

    static boolean isDefault(String text) {
        return text != null && (US_DEFAULTS.contains(text) || VI_DEFAULTS.contains(text)
                || VI_SPELLINGS.contains(text) || HEY_ACOUSTIC.equals(text)
                || text.equals("jovi ơi") || text.equals("joe v joe v") || text.equals("jovie jovie"));
    }

    private Set<String> phrases() {
        var phrases = new LinkedHashSet<>(pack == VoicePack.VI ? VI_DEFAULTS : US_DEFAULTS);
        if (!spoken.isEmpty()) {
            phrases.add("hey " + spoken);
            if (pack == VoicePack.VI) phrases.add("hê " + spoken);
            phrases.add(spoken + " " + spoken);
            phrases.add(spoken + (pack == VoicePack.VI ? " ơi" : " oy"));
        }
        return phrases;
    }

    // Keep the default detector independent. In a joint Vietnamese grammar
    // the first syllable of Luna can steal probability from the beginning of Jovi.
    WakeAlias separateDefault() {
        return pack == VoicePack.VI && !name.isEmpty() ? new WakeAlias("", VoicePack.VI) : null;
    }

    String grammar() { return grammar(false); }

    // Recheck only a likely "<name> ơi" followed immediately by more speech.
    // Keep the normal name detector separate. The extra phrases let the
    // recognizer align the final "ơi" instead of assigning the rest of the
    // sentence to unrelated wake syllables. Never dispatch the grammar text.
    String combinedGrammar() { return grammar(true); }

    private String callPrefix() { return (spoken.isEmpty() ? "chô vi" : spoken) + " ơi "; }

    boolean startsWithCall(String text) { return pack == VoicePack.VI && text.startsWith(callPrefix()); }

    private String grammar(boolean withQueries) {
        JSONArray phrases = new JSONArray();
        for (String phrase : phrases()) phrases.put(phrase);
        if (pack == VoicePack.VI) {
            // Confusable, common vocatives need a competing path. Never accept them as wake-ups.
            phrases.put("chị ơi").put("bạn ơi").put("mẹ ơi").put("cô vi ơi");
            if (name.isEmpty()) {
                // Vosk estimates phrase probabilities from occurrences in the
                // grammar. Keep the frequent "trợ lý ơi" competitive with Jovi.
                for (int i = 0; i < 3; i++) phrases.put("trợ lý ơi");
                phrases.put(HEY_ACOUSTIC).put("khi chơi").put("lý ơi").put("phi ơi");
            } else if (spoken.contains(" ")) {
                // Multi-syllable names also compete with all the default
                // phrases above. Balance the complete vocative against a
                // truncated name, keeping the competing non-wake phrases
                // and the original per-word, timing and playback checks.
                if (!withQueries) {
                    for (int i = 0; i < 4; i++) phrases.put(spoken + " ơi");
                    for (int i = 0; i < 2; i++) phrases.put(spoken + " " + spoken);
                }
            } else {
                // Short names compete with common speech. Include negative
                // examples and give the complete calls more weight than a
                // lone syllable, without relaxing the confidence threshold.
                phrases.put("người ơi").put("là ai").put("a lô a lô");
                if (!withQueries) {
                    phrases.put("lô lô").put("tôi ơi").put("tư ơi").put("từ ơi")
                            .put("đâu rồi").put("đi thôi");
                    for (int i = 0; i < 3; i++) phrases.put("người ơi");
                    for (int i = 0; i < 2; i++) {
                        phrases.put("hey " + spoken).put("hê " + spoken)
                                .put(spoken + " " + spoken).put(spoken + " ơi");
                    }
                }
            }
        } else if (!name.isEmpty() && !name.equals("alexa")) {
            phrases.put("hey alexa");
        }
        if (withQueries) {
            for (String start : new String[]{"mở", "vào", "mở ứng dụng", "mở gia lô", "mở youtube",
                    "mở tích tóc", "đừng mở", "không mở", "điện thoại", "bây giờ", "hôm nay",
                    "mấy giờ", "ngày mấy", "thứ mấy", "pin còn bao nhiêu", "cho mình hỏi",
                    "pin", "pin còn", "ngày", "hôm nay là thứ mấy", "mấy giờ rồi",
                    "bây giờ là mấy giờ", "hôm nay ngày mấy", "ngày bao nhiêu"}) {
                phrases.put(callPrefix() + start);
            }
        }
        return phrases.put("[unk]").toString();
    }

    // Independent recognition can only confirm an entire multi-syllable call.
    // Short names need the timed word scores from the normal recognizer.
    boolean completeCall(String normalized) {
        if (pack != VoicePack.VI || normalized == null || normalized.isEmpty()) return false;
        if (VI_DEFAULTS.contains(normalized) || VI_SPELLINGS.contains(normalized)
                || normalized.equals("jovi ơi") || normalized.equals("jovi jovi")) return true;
        if (!spoken.contains(" ")) return false;
        return normalized.equals(spoken + " ơi") || normalized.equals(spoken + " " + spoken)
                || normalized.equals(name + " ơi") || normalized.equals(name + " " + name);
    }

    boolean matches(String text) {
        if (text == null) return false;
        return isDefault(text) || phrases().contains(text)
                || (!name.isEmpty() && (text.equals("hey " + name) || text.equals(name + " " + name)
                || text.equals(name + " ơi") || text.equals(name + " oy")));
    }

    static boolean reliable(double confidence, double duration) {
        return confidence >= 0.80 && confidence <= 1 && duration >= 0.07 && duration <= 1.5;
    }

    static boolean validWord(double previousEnd, double start, double end, double confidence) {
        return start >= 0 && reliable(confidence, end - start)
                && (previousEnd == -1 || (start >= previousEnd && start <= previousEnd + 0.6));
    }

    // The Vietnamese decoy "cô vi ơi" can split the first syllable's posterior
    // with "chô". Keep the timing checks and the overall phrase threshold intact.
    static boolean validSyllable(String token, double previousEnd, double start, double end, double confidence) {
        if ("chô".equals(token) && confidence >= 0.70 && confidence < 0.80) {
            return validWord(previousEnd, start, end, 0.80);
        }
        return validWord(previousEnd, start, end, confidence);
    }

    // A normal wake always requires the complete final utterance. In particular, the
    // foreground name tester never treats an unknown suffix as an instruction.
    boolean detected(JSONObject result) {
        return boundary(result, false) >= 0;
    }

    // Only the opt-in, unlocked local question path may use this timestamp. Vosk's
    // restricted decoder maps the question onto unrelated vocabulary. Its suffix
    // is timing evidence only and must never be interpreted as command text.
    double commandStartSeconds(JSONObject result) {
        return boundary(result, true);
    }

    // This estimate can only request a second pass, never authorize a wake.
    // Both decoders must place the vocative at the beginning and agree on
    // its location. The second pass must meet all normal combined thresholds.
    double retryCandidate(JSONObject result) {
        if (result == null || result.has("partial")) return -1;
        String text = result.optString("text", "");
        if (!startsWithCall(text) || text.length() > 240) return -1;
        String prefix = callPrefix();
        String tail = text.substring(prefix.length());
        if (tail.isEmpty() || tail.equals("[unk]") || matches(tail)) return -1;
        for (String repeat : phrases()) if (tail.startsWith(repeat + " ")) return -1;
        int count = prefix.split(" ").length;
        JSONArray data = result.optJSONArray("result");
        if (data == null || data.length() <= count || data.length() > 48) return -1;
        String[] words = text.split(" ", -1);
        if (data.length() != words.length) return -1;
        double previous = -1;
        for (int i = 0; i < count; i++) {
            JSONObject word = data.optJSONObject(i);
            if (word == null || !words[i].equals(word.optString("word"))) return -1;
            double start = word.optDouble("start"), end = word.optDouble("end");
            double score = word.optDouble("conf");
            if (!(score >= (i == count - 1 ? .45 : .90) && score <= 1)
                    || !validWord(previous, start, end, 1)
                    || (i > 0 && start - previous > .30)) return -1;
            previous = end;
        }
        return previous;
    }

    static boolean aligned(double estimate, double verified) {
        return estimate > 0 && verified > 0 && Math.abs(verified - estimate) <= .12;
    }

    record Word(String token, double start, double end, double confidence) {}

    private static Word[] finalWords(JSONObject result) {
        if (result == null || result.has("partial")) return null;
        JSONArray details = result.optJSONArray("result");
        if (details == null || details.length() < 2 || details.length() > 48) return null;
        Word[] words = new Word[details.length()];
        for (int i = 0; i < words.length; i++) {
            JSONObject word = details.optJSONObject(i);
            if (word == null) return null;
            words[i] = new Word(word.optString("word"), word.optDouble("start"),
                    word.optDouble("end"), word.optDouble("conf"));
        }
        return words;
    }

    private double boundary(JSONObject result, boolean combined) {
        Word[] words = finalWords(result);
        return words == null ? -1 : validatedBoundary(result.optString("text", ""), words, combined);
    }

    double liveBoundary(JSONObject result, boolean combined, int samples, boolean mediaPlaying) {
        Word[] words = finalWords(result);
        return words == null ? -1 : liveBoundary(result.optString("text", ""), words, combined,
                samples, mediaPlaying);
    }

    // Both the foreground tester and background listener use a fresh
    // segment with WakeAudio's 300 ms lead.
    double liveBoundary(String text, Word[] words, boolean combined, int samples, boolean mediaPlaying) {
        double end = validatedBoundary(text, words, combined);
        if (end < 0 || samples <= 0) return -1;
        double start = words[0].start;
        double seconds = samples / (double) WakeAudio.RATE;
        // The restricted grammar may omit surrounding speech, leaving only an
        // apparent name in a longer conversation. Allow an initial click, a
        // natural pause after the name, and one Vosk frame of timestamp jitter.
        if (start > (mediaPlaying ? .75 : 1.15) || end - start < .22 || end - start > 3
                || words[words.length - 1].end > seconds + .04
                || (!combined && (seconds - end < .15 || seconds - end > 1.65))) return -1;
        // More than another lead-in after the captured onset can mean that
        // noise or unrelated speech started the segment. Require stronger
        // evidence for a delayed name, without scoring the question suffix.
        boolean delayed = start > .60;
        if (mediaPlaying || delayed) {
            int count = 0;
            double score = 0;
            double previous = -1;
            for (Word word : words) {
                if (word.end > end) break;
                if (mediaPlaying && previous >= 0 && word.start - previous > .30) return -1;
                previous = word.end;
                // The Vietnamese "cô" decoy splits the "chô" posterior. Keep
                // the relaxed floor only when the name starts promptly.
                if (!delayed && "chô".equals(word.token)) continue;
                if (mediaPlaying && word.confidence < .85) return -1;
                score += word.confidence;
                count++;
            }
            if (count == 0 || score / count < .94) return -1;
        }
        return end;
    }

    double validatedBoundary(String text, Word[] words, boolean combined) {
        if (text == null || text.isEmpty() || words == null) return -1;
        boolean acoustic = HEY_ACOUSTIC.equals(text);
        if (acoustic && pack != VoicePack.VI) return -1;
        String phrase = text;
        if (combined) {
            phrase = null;
            for (String candidate : phrases()) {
                if (text.startsWith(candidate + " ")) {
                    phrase = candidate;
                    break;
                }
            }
            if (phrase == null) return -1;
            String tail = text.substring(phrase.length() + 1);
            if (tail.equals("[unk]")) return -1;
            // A short Vietnamese date question is sometimes forced onto the
            // acoustic "hey" spelling by the wake-only vocabulary. Reject a
            // real second wake, but never interpret low-confidence tail words
            // as a wake or an action. The free-form decoder still has to match
            // a complete permitted request after this verified prefix.
            if (matches(tail) && !HEY_ACOUSTIC.equals(tail)) return -1;
            for (String candidate : phrases()) {
                if (tail.startsWith(candidate + " ")) return -1;
            }
        } else if (!matches(text)) return -1;
        // A custom grammar lacks the full set of Jovi sound-alikes. Only
        // the independent default decoder may accept "Jovi" in this mode.
        if (pack == VoicePack.VI && !name.isEmpty() && isDefault(phrase)) return -1;
        String[] tokens = text.split(" ", -1);
        int prefixCount = phrase.split(" ").length;
        if (tokens.length != words.length) return -1;
        boolean anotherHey = combined && text.endsWith(" " + HEY_ACOUSTIC)
                && words.length == prefixCount + 3;
        double total = 0;
        double previous = -1;
        double boundary = -1;
        for (int i = 0; i < words.length; i++) {
            Word word = words[i];
            if (word == null || tokens[i].isEmpty() || !tokens[i].equals(word.token)) return -1;
            if (i < prefixCount) {
                if (!validSyllable(word.token, previous, word.start, word.end, word.confidence)) return -1;
                if (acoustic && word.confidence < 0.90) return -1;
                if (phrase.equals("chô vi ơi") && i == 1 && word.confidence < 0.90) return -1;
                if (combined && (word.confidence < 0.85
                        || (i > 0 && word.start - previous > 0.3))) return -1;
                total += word.confidence;
                boundary = word.end;
            } else {
                // With a very short query the wake vocabulary may emit only
                // its last syllable. The retained audio starts at the name,
                // including the omitted syllables. Never bridge a long pause
                // within a decoded suffix or weaken the name threshold.
                double maxGap = i == prefixCount && words.length == prefixCount + 1 ? 0.95 : 0.6;
                if (!(word.start >= previous && word.start - previous <= maxGap
                        && word.end > word.start && word.end - boundary <= 8.0
                        && word.confidence >= 0 && word.confidence <= 1)) return -1;
                if (word.confidence < 0.90) anotherHey = false;
            }
            previous = word.end;
        }
        if (anotherHey) return -1;
        if (combined && (boundary - words[0].start > 3.0 || previous - boundary < 0.35)) return -1;
        double minimum = acoustic ? 0.96 : combined ? 0.94 : 0.88;
        return total / prefixCount >= minimum ? boundary : -1;
    }

    static String strip(Context c, String text) {
        return current(c).stripPrefix(text);
    }

    String stripPrefix(String text) {
        if (text == null) return "";
        String sep = "[\\s\\p{Z},.!?，:…–—-]+";
        String jovi = "(?:jovi|jovie|(?:chô|giô|dô|joe)" + sep + "(?:vi|vy|vee|v))";
        String names = jovi;
        String repeated = jovi + sep + jovi + "|joey" + sep + "joey|joby" + sep + "joby";
        if (!name.isEmpty()) {
            String custom = name.replace(" ", sep);
            String plain = CommandParser.foldAccents(name);
            if (!plain.equals(name) && name.equals(vietnameseName(plain))) {
                custom = "(?:" + custom + "|" + plain.replace(" ", sep) + ")";
            }
            if (!spoken.equals(name)) custom = "(?:" + custom + "|" + spoken.replace(" ", sep) + ")";
            names += "|" + custom;
            repeated += "|" + custom + sep + custom;
        }
        String call = "(?:" + names + ")";
        String suffix = sep + "(?:ơi|oi|oy)";
        String pattern = "(?iu)^\\s*(?:" + repeated + "|" + call + suffix
                + "|(?:hey|hê|hây)" + sep + call + "(?:" + suffix + ")?)(?:" + sep + "|$)";
        var match = Pattern.compile(pattern).matcher(Normalizer.normalize(text, Normalizer.Form.NFC));
        return match.find() ? match.replaceFirst("") : text;
    }

    static void configure(Activity a) {
        String saved = AssistantProfile.name(a);
        WakeAlias alias = new WakeAlias(saved, VoicePack.selected(a));
        var content = new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(20 * a.getResources().getDisplayMetrics().density);
        content.setPadding(pad, pad / 2, pad, pad);
        var info = new TextView(a);
        boolean available = !alias.name.isEmpty();
        if (available) info.setText(a.getString(R.string.alias_examples, saved));
        else if ("jovi".equalsIgnoreCase(saved)) info.setText(R.string.alias_default);
        else info.setText(a.getString(R.string.alias_unknown, saved));
        content.addView(info);
        var opt = new CheckBox(a);
        opt.setFilterTouchesWhenObscured(true);
        opt.setText(R.string.alias_enable);
        opt.setChecked(!selected(a).isEmpty());
        if (available) content.addView(opt);
        opt.setOnCheckedChangeListener((button, checked) -> {
            setEnabled(a, checked);
            if (a instanceof MainActivity home) home.updateWakeOptions();
        });
        var status = new TextView(a);
        status.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setText(R.string.alias_instructions);
        var test = new Button(a);
        test.setFilterTouchesWhenObscured(true);
        test.setText(R.string.alias_try);
        content.addView(test);
        content.addView(status);
        var systemSpeech = new CheckBox(a);
        systemSpeech.setFilterTouchesWhenObscured(true);
        systemSpeech.setText(R.string.wake_panel_system_speech);
        systemSpeech.setChecked(systemSpeechEnabled(a));
        systemSpeech.setOnCheckedChangeListener((button, checked) -> {
            a.getSharedPreferences("wake_settings", Context.MODE_PRIVATE).edit()
                    .putBoolean(SYSTEM_SPEECH, checked).apply();
            if (!checked) TikTokService.dismissWakePanel();
        });
        content.addView(systemSpeech);
        var scroll = new ScrollView(a);
        scroll.addView(content);
        var dialog = new AlertDialog.Builder(a).setTitle(R.string.alias_title).setView(scroll)
                .setPositiveButton(android.R.string.ok, null).create();
        var speech = SpeechPace.controls(a, content);
        if (a instanceof MainActivity home && !WakeService.requested(a)) {
            var enable = new Button(a);
            enable.setFilterTouchesWhenObscured(true);
            enable.setText(R.string.wake_toggle);
            enable.setOnClickListener(view -> {
                dialog.dismiss();
                home.changeBackgroundWake(true);
            });
            content.addView(enable, content.indexOfChild(status) + 1);
        }
        bindTrial(a, alias, dialog, scroll, status, test, opt, speech::stop, speech::destroy);
    }

    // Use the unsaved name. A preview never writes preferences or dispatches a command.
    static void preview(MainActivity a, String candidate) {
        if (!supports(candidate) && !"jovi".equalsIgnoreCase(candidate)) return;
        WakeAlias alias = new WakeAlias(candidate, VoicePack.selected(a));
        LinearLayout content = new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(22 * a.getResources().getDisplayMetrics().density);
        content.setPadding(pad, pad / 2, pad, pad);
        TextView status = new TextView(a);
        status.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setText(R.string.alias_preview_hint);
        content.addView(status);
        Button test = new Button(a);
        test.setFilterTouchesWhenObscured(true);
        test.setText(R.string.alias_try);
        content.addView(test);
        ScrollView scroll = new ScrollView(a);
        scroll.addView(content);
        var dialog = new AlertDialog.Builder(a).setTitle(a.getString(R.string.alias_preview_title, candidate))
                .setView(scroll).setNegativeButton(android.R.string.cancel, null).create();
        bindTrial(a, alias, dialog, scroll, status, test, null, () -> {}, () -> {});
    }

    private static void bindTrial(Activity a, WakeAlias alias, AlertDialog dialog, ScrollView scroll,
                                  TextView status, Button test, CheckBox opt, Runnable stop, Runnable dispose) {
        boolean preview = opt == null;
        OfflineVoiceInput[] trial = new OfflineVoiceInput[1];
        test.setOnClickListener(v -> {
            if (!alias.pack().available(a)) {
                status.setText(R.string.mini_pack_required);
                return;
            }
            if (a.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                status.setText(R.string.alias_preview_permission);
                if (a instanceof MainActivity) {
                    a.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 31);
                }
                return;
            }
            if (VoiceInput.inUse() || WakeService.offlineInUse() || trial[0] != null) {
                status.setText(R.string.voice_busy);
                return;
            }
            stop.run();
            test.setEnabled(false);
            if (!preview) opt.setEnabled(false);
            status.setText(R.string.alias_loading);
            java.util.function.Consumer<String> done = message -> {
                trial[0] = null;
                status.setText(message);
                test.setEnabled(true);
                if (!preview) opt.setEnabled(true);
            };
            trial[0] = new OfflineVoiceInput(a, new Handler(Looper.getMainLooper()), alias.pack(), false,
                    () -> status.setText(R.string.alias_now), null,
                    phrase -> {
                        boolean standard = WakeService.isWakePhrase(phrase);
                        String message = a.getString(standard ? R.string.alias_default_ok : R.string.alias_ok);
                        if (preview && standard && !alias.name.isEmpty()) message = a.getString(R.string.alias_preview_default);
                        if (!preview && !standard && !opt.isChecked()) message += " " + a.getString(R.string.alias_test_disabled);
                        if (!preview && !WakeService.requested(a)) message += " " + a.getString(R.string.wake_inactive);
                        done.accept(message);
                    }, done, alias);
            trial[0].start();
        });
        dialog.setOnDismissListener(d -> {
            if (trial[0] != null) trial[0].cancel();
            dispose.run();
        });
        dialog.show();
        // A dialog owns focus while visible. Abort tests on Home, lock or any overlay.
        scroll.getViewTreeObserver().addOnWindowFocusChangeListener(focused -> {
            if (focused) return;
            stop.run();
            if (trial[0] != null) {
                trial[0].cancel();
                trial[0] = null;
                test.setEnabled(true);
                if (!preview) opt.setEnabled(true);
                status.setText(preview ? R.string.alias_preview_hint : R.string.alias_instructions);
            }
        });
    }
}

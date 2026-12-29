package vn.jovi.assistant;

import java.util.regex.Pattern;

/** Classify text before passing any user input to the online service. */
enum QuestionRoute {
    NONE, TIME, DATE, INTRO, HELP, ONLINE, TOO_LONG, PRIVATE;

    private static final Pattern GREETING = Pattern.compile("(?:xin chao|chao|hello|hi)[ ,!]+(.+)");

    static boolean greetsAssistant(String phrase, String displayName) {
        if (displayName == null || displayName.isBlank()) return false;
        var match = GREETING.matcher(CommandParser.foldAccents(CommandParser.command(phrase)));
        if (!match.matches()) return false;
        String name = CommandParser.foldAccents(java.text.Normalizer.normalize(
                displayName, java.text.Normalizer.Form.NFC).toLowerCase(java.util.Locale.ROOT));
        return match.group(1).equals(name.replaceFirst("\\.+$", ""));
    }

    private static final Pattern TIME_QUERY = Pattern.compile(
            "(?:(?:bay gio|hien tai|gio) (?:la )?)?may gio(?: roi)?"
                    + "|what(?: is|'s) the time(?: now)?|what time is it(?: now)?");
    private static final Pattern DATE_QUERY = Pattern.compile(
            "(?:hom nay (?:la )?)?(?:thu may(?:,? ngay (?:may|bao nhieu))?|ngay (?:may|bao nhieu)|ngay gi)(?: hom nay)?"
                    + "|what day is (?:it|today)|what(?: is|'s) (?:the date(?: today)?|today's date)");
    private static final Pattern INTRO_QUERY = Pattern.compile(
            "(?:(?:ban|em) )?(?:la ai|ten (?:la )?gi)|(?:xin )?chao(?: (?:ban|jovi))?|(?:hello|hi)(?: jovi)?"
                    + "|ten (?:cua )?ban (?:la )?gi|ban ten gi vay|minh goi ban la gi|who are you|what(?: is|'s) your name");
    private static final Pattern HELP_QUERY = Pattern.compile(
            "(?:(?:ban|em) )?(?:co the lam (?:duoc )?gi|lam duoc (?:nhung )?gi)"
                    + "|tro giup|huong dan(?: su dung(?: jovi)?)?|help|what can you do");

    private static final Pattern QUESTION_START = Pattern.compile(
            "^(?:ai|gi|sao|tai sao|vi sao|the nao|nhu the nao|khi nao|bao gio|bao nhieu|o dau"
                    + "|cai gi|dieu gi|lam sao|lam the nao|lieu|giai thich|cho (?:toi|minh) biet"
                    + "|cach|may gio|ngay nao|nuoc nao|con gi|noi nao|tinh nao|thanh pho nao"
                    + "|who|what|why|how|when|where|which|is|are|was|were|does|do|did|can|could|would|should"
                    + "|thoi tiet|nhiet do|du bao thoi tiet|hom nay troi|ngay mai troi|tra cuu|tra tren mang"
                    + "|what's|who's|where's|explain|tell me|look up|weather|temperature|forecast) ");
    private static final Pattern QUESTION_END = Pattern.compile(
            " (?:la gi|la ai|o dau|the nao|nhu the nao|bao nhieu|khi nao|ngay may|may gio|phai khong"
                    + "|la nuoc nao|nghia la gi|bao lau|la ngay nao|nam nao|duoc khong|la thanh pho nao"
                    + "|bao nhieu do|may do|bao nhieu nguoi|co nghia gi|la cai gi|ra sao|la o dau)$");
    // Guard unsupported commands too. Recognizers sometimes append a question mark to a dictation.
    private static final Pattern ACTION = Pattern.compile(
            "^(?:(?:hay|vui long|lam on|giup toi|ban co the|co the|please|can you|could you) )?"
                    + "(?:mo|vao|bam|nhan|cham|nhap|go|doc|cuon|goi|gui|tra loi|dat|hen|dung|huy|chon"
                    + "|xac nhan|soan|tim|phat|tam dung|video tiep|quay lai|tro ve|bat|tat|luot|vuot"
                    + "|open|click|tap|type|enter|read|scroll|call|send|reply|set|stop|choose|confirm"
                    + "|chan|bo chan|tu choi|nghe may|nhac may|cup may|tang|giam|man hinh chinh"
                    + "|cancel|search|play|pause|swipe|text|message|compose|sms|dial|start|back|turn on|turn off"
                    + "|block|unblock|answer|reject|decline|hang up|pick up|increase|decrease|go home)\\b");

    static QuestionRoute classify(String phrase) {
        if (phrase == null || phrase.isEmpty()) return NONE;
        if (phrase.length() > 1000) return TOO_LONG;
        String spoken = CommandParser.stripWakeWord(phrase);
        String command = CommandParser.foldAccents(CommandParser.command(phrase));
        if (command.isEmpty()) return NONE;
        if (PersonalMemory.parse(phrase) != null || NaturalPhrases.suggestion(phrase) != null
                || Recall.query(phrase) != null) return NONE;
        String direct = command.replaceFirst("^(?:cho (?:toi|minh) biet|tell me) ", "");
        if (TIME_QUERY.matcher(direct).matches()) return TIME;
        if (DATE_QUERY.matcher(direct).matches()) return DATE;
        if (INTRO_QUERY.matcher(direct).matches()) return INTRO;
        if (HELP_QUERY.matcher(direct).matches()) return HELP;
        if (SensitiveData.privateQuery(phrase) || SensitiveData.privateQuery(spoken)) return PRIVATE;
        if (CommandParser.isCancel(command) || ACTION.matcher(command).find()) return NONE;
        if (ShortDialogue.incomplete(command) || CommandSession.negated(CommandParser.command(phrase))
                || command.matches("(?:ghi chu|tao ghi chu|them ghi chu|so tay|viec hom nay|phan tich anh|tu dong hoa|kich ban|note|take a note|analy[sz]e image)\\b.*"))
            return NONE;
        // Bare date follow-ups must not fall through to a web search after context expires.
        if (WeatherContext.followUp(command) && !WebSummary.weather(phrase)) return NONE;
        boolean question = spoken.endsWith("?") || WebSummary.weather(phrase) || command.startsWith("will it rain ")
                || QUESTION_START.matcher(command).find()
                || command.matches(".*\\b(?:thoi tiet|nhiet do|bao nhieu|la o dau|la nhu the nao|la gi vay|weather)\\b.*")
                || QUESTION_END.matcher(command).find()
                || (command.endsWith(" khong") && (command.startsWith("co ") || command.contains(" co ")));
        return question ? ONLINE : NONE;
    }
}

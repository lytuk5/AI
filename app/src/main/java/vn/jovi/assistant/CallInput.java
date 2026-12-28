package vn.jovi.assistant;

import java.util.regex.Pattern;

/** Parse only explicit incoming-call commands and complete numbers. */
record CallInput(Action action, String number) {
    enum Action { ANSWER, REJECT, BLOCK, UNBLOCK }

    @Override public String toString() { return "CallInput[" + action + ", redacted]"; }

    private static final Pattern NUMBER_COMMAND = Pattern.compile(
            "^(bo chan|chan|unblock|block)(?: (.*))?$");
    private static final Pattern PREFIX = Pattern.compile(
            "^(?:(?:cuoc goi(?: den)? tu |cuoc goi |calls? from )?(?:so dien thoai |so |the number |number )?)");
    private static final Pattern VALID = Pattern.compile("\\+?[0-9]{7,15}");

    static CallInput parse(String phrase) {
        String command = CommandParser.foldAccents(CommandParser.command(phrase));
        return switch (command) {
            case "nhac may", "bat may", "nghe may", "nhan cuoc goi", "nhan cuoc goi den",
                    "tra loi cuoc goi", "tra loi cuoc goi den", "nghe dien thoai",
                    "answer", "answer call", "answer the call", "answer incoming call",
                    "accept call", "accept the call", "pick up the phone", "pick up" ->
                    new CallInput(Action.ANSWER, "");
            case "tu choi cuoc goi", "tu choi cuoc goi den", "tu choi nghe may",
                    "bo qua cuoc goi", "ngat cuoc goi den", "reject call", "decline call",
                    "reject the call", "decline the call", "reject incoming call" ->
                    new CallInput(Action.REJECT, "");
            default -> {
                var match = NUMBER_COMMAND.matcher(command);
                if (!match.matches()) yield null;
                boolean block = match.group(1).equals("chan") || match.group(1).equals("block");
                String target = match.group(2) == null ? "" : PREFIX.matcher(match.group(2)).replaceFirst("");
                yield new CallInput(block ? Action.BLOCK : Action.UNBLOCK, parseNumber(target));
            }
        };
    }

    boolean incoming() { return action == Action.ANSWER || action == Action.REJECT; }

    private static String parseNumber(String text) {
        if (text.length() > 160 || multipleNumbers(text)) return "";
        var digits = new StringBuilder();
        for (String token : text.split(" ")) {
            switch (token) {
                case "cong", "plus" -> digits.append('+');
                case "khong", "zero" -> digits.append('0');
                case "mot", "one" -> digits.append('1');
                case "hai", "two" -> digits.append('2');
                case "ba", "three" -> digits.append('3');
                case "bon", "tu", "four" -> digits.append('4');
                case "nam", "lam", "five" -> digits.append('5');
                case "sau", "six" -> digits.append('6');
                case "bay", "seven" -> digits.append('7');
                case "tam", "eight" -> digits.append('8');
                case "chin", "nine" -> digits.append('9');
                default -> digits.append(token);
            }
        }
        return numeric(digits.toString());
    }

    private static final Pattern TWO_NUMBERS = Pattern.compile("[0-9]{7,}[\\s\\p{Z}]+[0-9]{7,}");

    static boolean multipleNumbers(String text) {
        return TWO_NUMBERS.matcher(text).find();
    }

    static String numeric(String number) {
        if (number == null || number.length() > 80 || multipleNumbers(number)) return "";
        String digits = number.replaceAll("[ ()\\-.]", "");
        return VALID.matcher(digits).matches() ? digits : "";
    }
}

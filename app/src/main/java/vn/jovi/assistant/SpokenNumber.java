package vn.jovi.assistant;

/** Vietnamese numbers in accent-folded commands. Only parse a complete token from the grammar. */
final class SpokenNumber {
    private SpokenNumber() {}

    private static final String UNIT = "(?:khong|mot|hai|ba|bon|tu|nam|lam|sau|bay|tam|chin)";
    static final String UNDER_100 = "(?:(?:(?:hai|ba|bon|nam|sau|bay|tam|chin) )?"
            + "muoi(?: " + UNIT + ")?|khong|mot|hai|ba|bon|nam|sau|bay|tam|chin)";

    static int parse(String text) {
        if (Character.isDigit(text.charAt(0))) return Integer.parseInt(text);
        var words = text.split(" ");
        if (words.length == 1 && !text.equals("muoi")) return digit(text);
        int tens = words[0].equals("muoi") ? 1 : digit(words[0]);
        int ones = words[words.length - 1].equals("muoi") ? 0 : digit(words[words.length - 1]);
        return ones < 0 ? -1 : tens * 10 + ones;
    }

    private static int digit(String word) {
        return switch (word) {
            case "khong" -> 0;
            case "mot" -> 1;
            case "hai" -> 2;
            case "ba" -> 3;
            case "bon", "tu" -> 4;
            case "nam", "lam" -> 5;
            case "sau" -> 6;
            case "bay" -> 7;
            case "tam" -> 8;
            case "chin" -> 9;
            default -> -1;
        };
    }
}

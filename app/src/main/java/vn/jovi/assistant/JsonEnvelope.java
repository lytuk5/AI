package vn.jovi.assistant;

import java.util.HashSet;
import java.util.regex.Pattern;

/** Validate the bounded response before Android's lenient JSONTokener can merge keys or coerce invalid literals. */
final class JsonEnvelope {
    private static final Pattern LITERAL = Pattern.compile(
            "true|false|null|-?(?:0|[1-9][0-9]*+)(?:\\.[0-9]++)?(?:[eE][+-]?[0-9]++)?");
    private final String text;
    private int pos;

    private JsonEnvelope(String text) { this.text = text; }

    static void validate(String text) throws WebRequest.HttpError {
        JsonEnvelope json = new JsonEnvelope(text);
        json.space();
        if (!json.take('{')) throw invalid();
        json.container(true, 1);
        json.space();
        if (json.pos != text.length()) throw invalid();
    }

    private static WebRequest.HttpError invalid() { return new WebRequest.HttpError(502); }

    private void space() {
        while (pos < text.length() && " \t\r\n".indexOf(text.charAt(pos)) >= 0) pos++;
    }

    private boolean take(char wanted) {
        if (pos >= text.length() || text.charAt(pos) != wanted) return false;
        pos++;
        return true;
    }

    private void container(boolean object, int depth) throws WebRequest.HttpError {
        if (depth > 32) throw invalid();
        char end = object ? '}' : ']';
        space();
        if (take(end)) return;
        var keys = new HashSet<String>();
        do {
            space();
            if (object) {
                if (!keys.add(string())) throw invalid();
                space();
                if (!take(':')) throw invalid();
                space();
            }
            if (take('{')) container(true, depth + 1);
            else if (take('[')) container(false, depth + 1);
            else if (pos < text.length() && text.charAt(pos) == '"') string();
            else {
                var literal = LITERAL.matcher(text).region(pos, text.length());
                if (!literal.lookingAt()) throw invalid();
                pos = literal.end();
            }
            space();
        } while (take(','));
        if (!take(end)) throw invalid();
    }

    private String string() throws WebRequest.HttpError {
        if (!take('"')) throw invalid();
        var decoded = new StringBuilder();
        boolean high = false;
        while (pos < text.length()) {
            char c = text.charAt(pos++);
            if (c == '"') {
                if (high) throw invalid();
                return decoded.toString();
            }
            if (c < 32) throw invalid();
            if (c == '\\') {
                if (pos >= text.length()) throw invalid();
                char escape = text.charAt(pos++);
                if (escape == 'u') {
                    int value = 0;
                    for (int i = 0; i < 4; i++) {
                        if (pos >= text.length()) throw invalid();
                        char digit = text.charAt(pos++);
                        int n = Character.digit(digit, 16);
                        if (digit > 127 || n < 0) throw invalid();
                        value = value * 16 + n;
                    }
                    c = (char) value;
                } else {
                    int i = "\"\\/bfnrt".indexOf(escape);
                    if (i < 0) throw invalid();
                    c = "\"\\/\b\f\n\r\t".charAt(i);
                }
            }
            if (high != Character.isLowSurrogate(c)) throw invalid();
            high = Character.isHighSurrogate(c);
            decoded.append(c);
        }
        throw invalid();
    }
}

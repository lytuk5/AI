package vn.jovi.assistant;

import java.util.regex.Pattern;
import java.util.HashSet;
import java.util.Arrays;

/** Private local retrieval only. Never inject retrieved text into the command or online pipelines. */
final class Recall {
    private static final Pattern FIND=Pattern.compile(
            "(?:(?:tim|xem|tra|doc)(?: lai)? (?:trong )?lich su(?: hoi dap)?(?: ve)?"
            + "|(?:tim|doc|xem|nhac) lai (?:cau tra loi|cau hoi)(?: da luu| cu)?(?: ve)?"
            + "|(?:truoc day )?(?:toi|minh) da hoi gi ve"
            + "|search (?:my )?history(?: for)?|find (?:my )?saved answer(?: about)?"
            + "|what did i ask about)(?: (.*))?");
    static String query(String raw) {
        if (raw==null || raw.length()>CommandSession.MAX_REQUEST) return null;
        String folded=CommandParser.foldAccents(CommandParser.command(raw));
        var m=FIND.matcher(folded);
        if (folded.matches("(?:nhac lai|xem lai|doc lai) cau tra loi (?:gan nhat|cuoi cung|vua luu)|last saved answer")) return "*";
        if (m.matches()) {
            String topic=m.group(1);
            return "*".equals(topic) || topic==null || topic.length()>100 || SensitiveData.privateQuery(raw) ? "" : topic;
        }
        return null;
    }
    private static final Pattern BREAK=Pattern.compile("[^\\p{L}\\p{N}]+");
    private static HashSet<String> tokens(String text) {
        var result=new HashSet<>(Arrays.asList(BREAK.split(CommandParser.foldAccents(CommandParser.command(text)))));
        result.removeAll(Arrays.asList("", "la", "gi", "cua", "o", "cho", "minh", "toi", "about", "what", "is", "the", "in"));
        return result;
    }

    static int best(String query, java.util.List<Turn> recent) {
        if (query.equals("*")) return recent.size()-1;
        var wanted=tokens(query);
        if (wanted.isEmpty()) return -1;
        int index=-1, best=-1;
        for (int i=recent.size()-1;i>=0;i--) {
            var row=recent.get(i);
            var subject=tokens(row.getQuestion());
            var present=new HashSet<>(subject);
            present.addAll(tokens(row.getAnswer()));
            if (!present.containsAll(wanted)) continue;
            subject.retainAll(wanted);
            int score=subject.size();
            if(score>best){index=i;best=score;}
            if(best==wanted.size()) break;
        }
        return index;
    }
}

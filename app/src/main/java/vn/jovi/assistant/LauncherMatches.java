package vn.jovi.assistant;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.ToIntFunction;
import java.util.regex.Pattern;

/** Rank launcher entries, including localized activity labels, without launching anything. */
final class LauncherMatches<T> {
    record Result<T>(Map<String, T> matches, boolean review, int problem) {}

    private static final Pattern SEPARATORS = Pattern.compile("[\\s\\p{Z}._\\-‐‑–—]+");
    private static final Pattern SUBTITLE = Pattern.compile("(?:[:：]| [\\-–—|] )");
    private final String label, folded, alias, canonical, official, compact;
    private final boolean allowSuggestions, restricted;
    private final Map<String, T> direct = new LinkedHashMap<>();
    private final Map<String, T> system = new LinkedHashMap<>();
    private final Map<String, T> exact = new LinkedHashMap<>();
    private final Map<String, T> accent = new LinkedHashMap<>();
    private final Map<String, T> suggestions = new LinkedHashMap<>();
    private final Map<String, T> variants = new LinkedHashMap<>();
    private final Map<String, T> named = new LinkedHashMap<>();

    LauncherMatches(String target) {
        label = AppPolicy.normalizeLabel(target);
        folded = AppPolicy.foldLabel(label);
        compact = compact(folded);
        alias = AppCommands.systemAlias(label);
        canonical = AppNames.launcherAlias(label);
        official = AppNames.official(canonical);
        restricted = AppPolicy.financialName(label);
        allowSuggestions = AppNames.safe(label);
    }

    boolean restricted() { return restricted; }
    boolean allowSuggestions() { return allowSuggestions; }

    void add(String pkg, String activityLabel, String appLabel, boolean systemApp, boolean nickname, T entry) {
        if (restricted) return;
        if (allowSuggestions && nickname) named.putIfAbsent(pkg, entry);
        if (!alias.isEmpty() && systemApp && (alias.equals(AppCommands.knownPackage(pkg))
                || alias.equals(AppCommands.systemAlias(activityLabel)) || alias.equals(AppCommands.systemAlias(appLabel)))) {
            system.putIfAbsent(pkg, entry);
        }
        if (!canonical.isEmpty()) {
            boolean trusted = pkg.equals(official)
                    || (canonical.equals("TikTok") && pkg.equals(AppNames.official("TikTok VN")));
            if (trusted) direct.putIfAbsent(pkg, entry);
            if (trusted || variant(activityLabel) || variant(appLabel)) variants.putIfAbsent(pkg, entry);
            return;
        }
        if (AppPolicy.normalizeLabel(activityLabel).equals(label) || AppPolicy.normalizeLabel(appLabel).equals(label)) {
            exact.putIfAbsent(pkg, entry);
        } else if (AppPolicy.foldLabel(activityLabel).equals(folded) || AppPolicy.foldLabel(appLabel).equals(folded)) {
            accent.putIfAbsent(pkg, entry);
        } else if (allowSuggestions && (suggestion(activityLabel) || suggestion(appLabel))) {
            suggestions.putIfAbsent(pkg, entry);
        }
    }

    private boolean variant(String name) {
        return canonical.equalsIgnoreCase(name) || (canonical + " Lite").equalsIgnoreCase(name)
                || AppPolicy.normalizeLabel(name).equals(label);
    }

    private static String compact(String text) {
        return SEPARATORS.matcher(text).replaceAll("");
    }

    // A spoken name may omit punctuation or a store subtitle. Never assume that an
    // arbitrary prefix identifies an app. Even one such match needs confirmation.
    private boolean suggestion(String name) {
        String title = SUBTITLE.split(AppPolicy.foldLabel(name), 2)[0];
        return (compact.length() >= 4 && (compact.equals(compact(title))
                || compact.equals(compact(AppPolicy.foldLabel(name))))) || AppNames.close(label, name);
    }

    Result<T> resolve(ToIntFunction<String> problem) {
        if (restricted) return new Result<>(java.util.Collections.emptyMap(), false, R.string.app_policy_blocked);
        Map<String, T> candidates;
        boolean review = false;
        if (!system.isEmpty()) candidates = system;
        else if (!canonical.isEmpty()) {
            candidates = variants;
            review = direct.isEmpty() || !canonical.equalsIgnoreCase(label);
        } else if (!exact.isEmpty()) candidates = exact;
        else if (!accent.isEmpty()) candidates = accent;
        else {
            candidates = named.isEmpty() ? suggestions : named;
            review = true;
        }
        var selected = new LinkedHashMap<>(candidates);
        selected.putAll(named);
        review |= !named.isEmpty() || selected.size() > 1;
        int reason = 0;
        var it = selected.keySet().iterator();
        while (it.hasNext()) {
            String pkg = it.next();
            int issue = problem.applyAsInt(pkg);
            if (issue == 0) continue;
            it.remove();
            // Do not replace a denied official app with an allowed look-alike.
            if (direct.containsKey(pkg)) return new Result<>(java.util.Collections.emptyMap(), false, issue);
            if (reason == 0 || issue == R.string.app_launch_permission) reason = issue;
        }
        return new Result<>(selected, review, selected.isEmpty() ? reason : 0);
    }
}

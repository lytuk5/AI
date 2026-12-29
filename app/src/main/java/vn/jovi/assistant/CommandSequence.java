package vn.jovi.assistant;

import android.content.Context;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;

/** Local steps followed by at most one explicitly approved destination. */
record CommandSequence(List<Step> steps, boolean cancelled, int unsupportedStep) {
    private static final int LIMIT = 3;
    private static final String JOIN = "(?:(?:va |roi )?sau do|va roi|roi va|xong roi|roi|va|xong|tiep theo|and then|after that|then|and)";
    private static final Pattern BREAK = Pattern.compile(
            "(?:[,;?] ?| )" + JOIN + "(?:,? |$)|[;?] ?|,(?![0-9]) ?");
    private static final CommandSequence CANCELLED = new CommandSequence(Collections.emptyList(), true, 0);

    private static CommandSequence unsupported(int step) {
        return new CommandSequence(Collections.emptyList(), false, step);
    }

    record Step(String text, ShortDialogue.Topic topic, DeviceInput change, String app) {
        boolean needsConfirmation() { return change != null || app != null; }
        boolean opensSettings() {
            return change != null && (change.kind() == DeviceInput.Kind.BLUETOOTH_SETTINGS
                    || change.kind() == DeviceInput.Kind.WIFI_SETTINGS);
        }
        boolean external() { return app != null || opensSettings(); }

        String review(Context context, DeviceTarget target) {
            if (opensSettings()) return context.getString(change.kind() == DeviceInput.Kind.WIFI_SETTINGS
                    ? R.string.confirm_wifi : R.string.confirm_bluetooth);
            if (app != null) return context.getString(R.string.sequence_launch_review, app,
                    target.available() ? target.packageName() : AppNames.official(app));
            return text;
        }

        DeviceTarget destination(Context context) {
            if (!opensSettings()) return AppNames.checkedTarget(context, app);
            return change.kind() == DeviceInput.Kind.WIFI_SETTINGS
                    ? DeviceTarget.settings(context, android.provider.Settings.ACTION_WIFI_SETTINGS)
                    : DeviceTarget.bluetooth(context);
        }
    }

    private static Step step(String clause, boolean last) {
        var request = CommandSession.request(clause);
        var command = CommandParser.command(request);
        if (command.isEmpty() || CommandSession.negated(command) || CommandParser.isCancel(command)
                || CommandSession.orphanConfirmation(command) || SensitiveData.privateQuery(request)) return null;
        String normalized = NaturalPhrases.rewrite(request);
        var device = DeviceInput.parse(normalized);
        if (device != null && device.kind() != DeviceInput.Kind.BATTERY && device.kind() != DeviceInput.Kind.VOLUME_READ) {
            // Only an explicit Wi-Fi settings request may be appended to a sequence.
            boolean wifi = device.kind() == DeviceInput.Kind.WIFI_SETTINGS
                    && CommandParser.foldAccents(command).matches("(?:(?:mo|vao) cai dat wi[ ‑-]?fi|open wi[ ‑-]?fi settings)");
            if (DeviceCommands.localOnly(device) || (last && (device.kind() == DeviceInput.Kind.BLUETOOTH_SETTINGS || wifi)))
                return new Step(normalized, null, device, null);
            return null;
        }
        // No fuzzy matches, nicknames, dictated arguments or app-specific actions in a plan.
        // Require a complete opening verb and the exact known name before looking up the package.
        if (last && AppCommands.opensApp(request) && AppCommands.opensApp(normalized)) {
            String name = AppCommands.label(normalized);
            String canonical = AppNames.sequenceName(name);
            if (!canonical.isEmpty())
                return new Step(normalized, null, null, canonical);
            return null;
        }
        // Do not infer omitted arguments, pronouns or quantities from a previous turn.
        var topic = ShortDialogue.topicOf(new ShortDialogue().resolve(normalized, 0));
        return topic == null ? null : new Step(topic.query, topic, null, null);
    }

    // null leaves the original request untouched for its usual handler. Once a local
    // prefix is recognized, an unsafe or incomplete suffix blocks the entire plan.
    static CommandSequence parse(String phrase) {
        if (phrase == null || phrase.length() > CommandSession.MAX_REQUEST) return null;
        String raw = CommandParser.command(phrase);
        String folded = CommandParser.foldAccents(raw);
        if (raw.length() != folded.length()) return null;
        var split = BREAK.matcher(folded);
        if (!split.find() || step(raw, false) != null) return null;
        var parsed = new ArrayList<Step>(LIMIT);
        int start = 0;
        do {
            String clause = raw.substring(start, split.start()).trim();
            if (CommandParser.isCancel(clause) || CommandSession.negated(clause)) return CANCELLED;
            var next = step(clause, false);
            if (next == null) {
                // Preserve hesitation commas, addresses and existing single-command parsers.
                if (split.group().trim().equals(",")) continue;
                if (parsed.isEmpty()) {
                    var first = step(clause, true);
                    return first != null && first.opensSettings() ? unsupported(1) : null;
                }
                return unsupported(parsed.size() + 1);
            }
            if (parsed.size() == LIMIT - 1) return unsupported(LIMIT + 1);
            parsed.add(next);
            start = split.end();
            // "rồi" also ends Vietnamese questions, e.g. "mấy giờ rồi".
            if (step(raw.substring(start), true) != null) break;
        } while (split.find());
        if (parsed.isEmpty()) return null;
        String tail = raw.substring(start).trim();
        if (CommandParser.isCancel(tail) || CommandSession.negated(tail)) return CANCELLED;
        var last = step(tail, true);
        if (last == null || SensitiveData.privateQuery(phrase) || AppPolicy.financialName(phrase))
            return unsupported(parsed.size() + 1);
        parsed.add(last);
        return new CommandSequence(Collections.unmodifiableList(parsed), false, 0);
    }

    void runOnDevice(Context context, CommandSession.Confirmation gate,
                     Function<Step, DeviceCommands.Result> local, Consumer<String> ask, Consumer<String> feedback) {
        gate.clear();
        if (!WakeService.canHearCommand(context)) {
            feedback.accept(context.getString(R.string.wake_unlock));
            return;
        }
        if (steps.isEmpty()) {
            if (cancelled) feedback.accept(context.getString(R.string.command_cancelled));
            else if (unsupportedStep > LIMIT) feedback.accept(context.getString(R.string.sequence_limit, LIMIT));
            else feedback.accept(context.getString(R.string.sequence_unsupported_end, unsupportedStep));
            return;
        }
        // Validate the destination before changing volume, brightness or torch. Recheck
        // the same component and installation at launch, after its own confirmation.
        Step last = steps.get(steps.size() - 1);
        DeviceTarget target = last.external() ? last.destination(context) : null;
        if (target != null && !target.available()) {
            feedback.accept(context.getString(R.string.sequence_unavailable_step,
                    steps.size(), last.review(context, target), context.getString(target.problem())));
            return;
        }
        for (int i = 0; i < steps.size(); i++) {
            var step = steps.get(i);
            if (step.change() == null || step.external()) continue;
            var prepared = AutomationActions.prepare(context, step.change());
            if (prepared.problem() != 0) {
                feedback.accept(context.getString(R.string.sequence_unavailable_step, i + 1,
                        step.review(context, target), context.getString(prepared.problem())));
                return;
            }
        }
        runIndexed(gate, SystemClock::elapsedRealtime, (index, step) -> {
            if (!WakeService.canHearCommand(context)) return DeviceCommands.Result.failed(context, R.string.wake_unlock);
            var result = step.external()
                    ? step.destination(context).checkedAgainst(target).open(context) : local.apply(step);
            if (result.success() && step.external()) {
                // A successful startActivity is a handoff. It does not prove the app became visible.
                return new DeviceCommands.Result(true, step.app() != null
                        ? context.getString(R.string.sequence_request_sent, step.app())
                        : context.getString(R.string.sequence_settings_sent));
            }
            if (result.success()) return result;
            return new DeviceCommands.Result(false, context.getString(R.string.sequence_failed_step,
                    index + 1, steps.size(), result.message()));
        }, (index, report) -> {
            if (!WakeService.canHearCommand(context)) {
                gate.clear();
                feedback.accept(context.getString(R.string.wake_unlock));
                return;
            }
            String review = context.getString(R.string.sequence_review, index + 1,
                    steps.size(), steps.get(index).review(context, target));
            ask.accept(report.isEmpty() ? review : report + "\n" + review);
        }, response -> feedback.accept(WakeService.canHearCommand(context)
                ? response : context.getString(R.string.wake_unlock)));
    }

    void run(CommandSession.Confirmation gate, LongSupplier now,
             Function<Step, DeviceCommands.Result> execute, BiConsumer<Integer, String> ask, Consumer<String> finish) {
        runIndexed(gate, now, (index, step) -> execute.apply(step), ask, finish);
    }

    // Only the current, one-shot confirmation holds the continuation. Clearing it
    // on cancellation, timeout, lock or a new turn drops all remaining steps.
    private void runIndexed(CommandSession.Confirmation gate, LongSupplier now,
                            BiFunction<Integer, Step, DeviceCommands.Result> execute,
                            BiConsumer<Integer, String> ask, Consumer<String> finish) {
        if (steps.isEmpty()) return;
        class Turn {
            int index;
            final StringBuilder report = new StringBuilder();

            void advance() {
                var next = steps.get(index);
                if (!next.needsConfirmation()) {
                    perform(next);
                    return;
                }
                gate.request(next.text(), now.getAsLong(), confirmed -> perform(next));
                ask.accept(index, report.toString());
            }

            void perform(Step step) {
                var result = execute.apply(index, step);
                if (report.length() > 0) report.append('\n');
                report.append(result.message());
                if (!result.success() || ++index == steps.size()) finish.accept(report.toString());
                else advance();
            }
        }
        new Turn().advance();
    }
}

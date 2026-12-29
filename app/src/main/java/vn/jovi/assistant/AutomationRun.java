package vn.jovi.assistant;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** A reviewed routine is synchronous. Check all steps before sending the first request. */
final class AutomationRun {
    private AutomationRun() {}

    record Report(int failure, boolean preflight, List<String> messages) {
        boolean failed() { return failure >= 0; }
    }

    static <T> Report apply(List<T> steps, Function<T, String> check,
                            Function<T, DeviceCommands.Result> execute) {
        for (int i = 0; i < steps.size(); i++) {
            String problem = check.apply(steps.get(i));
            if (problem != null) return new Report(i, true, java.util.Collections.singletonList(problem));
        }
        var messages = new ArrayList<String>();
        for (int i = 0; i < steps.size(); i++) {
            var result = execute.apply(steps.get(i));
            messages.add(result.message());
            if (!result.success()) return new Report(i, false, messages);
        }
        return new Report(-1, false, messages);
    }
}

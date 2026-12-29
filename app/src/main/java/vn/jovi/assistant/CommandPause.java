package vn.jovi.assistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.widget.Button;

final class CommandPause {
    private static final String KEY = "vi_pause_ms";
    private static final int[] TIMES = {1400, (int) SpeechCommandPolicy.PAUSE_MS, 1950, 2700};
    private CommandPause() {}

    static int index(int ms) {
        for (int i = 0; i < TIMES.length; i++) if (TIMES[i] == ms) return i;
        return 1;
    }

    static int read(Context context) {
        try {
            int value = context.getSharedPreferences("speech_pack", Context.MODE_PRIVATE)
                    .getInt(KEY, TIMES[1]);
            return TIMES[index(value)];
        } catch (ClassCastException invalidSetting) {
            return TIMES[1];
        }
    }

    static void bind(Activity owner, Button button) {
        String[] options = owner.getResources().getStringArray(R.array.pause_options);
        Runnable update = () -> button.setText(owner.getString(R.string.pause_selected, options[index(read(owner))]));
        update.run();
        button.setOnClickListener(view -> new AlertDialog.Builder(owner)
                .setTitle(R.string.pause_choose)
                .setSingleChoiceItems(options, index(read(owner)), (dialog, which) -> {
                    if (which < 0 || which >= TIMES.length || !WakeService.canHearCommand(owner)) return;
                    owner.getSharedPreferences("speech_pack", Context.MODE_PRIVATE).edit()
                            .putInt(KEY, TIMES[which]).apply();
                    update.run();
                    dialog.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null).show());
    }
}

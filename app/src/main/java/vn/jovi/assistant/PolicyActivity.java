package vn.jovi.assistant;

import android.os.Bundle;
import androidx.activity.ComponentActivity;

/** Read-only copy in Settings. Closing it never changes consent. */
public final class PolicyActivity extends ComponentActivity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        PolicyScreen.show(this, true, this::finish);
    }
}

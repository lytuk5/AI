package vn.jovi.assistant;

import android.content.Intent;
import android.os.Bundle;
import android.service.voice.VoiceInteractionSession;
import android.service.voice.VoiceInteractionSessionService;

public final class JoviAssistantSessionService extends VoiceInteractionSessionService {
    @Override public VoiceInteractionSession onNewSession(Bundle args) {
        return new VoiceInteractionSession(this) {
            @Override public void onShow(Bundle request, int flags) {
                setUiEnabled(false);
                super.onShow(request, flags);
                if (!PolicyConsent.accepted(getContext()) || !TikTokService.showWakePanel()) {
                    getContext().startActivity(new Intent(getContext(), MainActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                }
                hide();
            }
        };
    }
}

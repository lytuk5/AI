package vn.jovi.assistant

import android.app.KeyguardManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Lifetime is one foreground visit. No memory data belongs to the saved instance or the chat VM. */
internal class ChatMemorySession(private val activity: ComponentActivity) {
    private val store = ChatMemoryStore(activity.applicationContext)
    private var resumed = false
    private var authenticated = false
    private var signal: CancellationSignal? = null
    private var deadline = 0L
    private var approved = false
    private var operation: Job? = null

    var visible by mutableStateOf(false)
        private set
    var value by mutableStateOf<ChatMemory?>(null)
        private set
    var working by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    var reply by mutableStateOf<MemoryReply?>(null)
        private set

    // Match PrivateGate. The optional settings lock must also protect recall and personalization.
    private fun locked() = activity.getSharedPreferences("protected_settings", 0)
        .getBoolean("protected_settings", false)

    private fun accessible() = resumed && !activity.isFinishing && !activity.isDestroyed &&
        (authenticated || !locked()) && WakeService.canUseText(activity)

    fun resume() {
        resumed = true
        if (approved) finishAuthentication()
        else if (accessible()) reload()
    }

    fun pause() {
        resumed = false
        authenticated = false
        operation?.cancel()
        working = false
        visible = false
        value = null
        reply = null
    }

    fun destroy() {
        pause()
        cancelAuthentication()
    }

    fun open() {
        if (!resumed || !WakeService.canUseText(activity)) return
        if (locked() && !authenticated) {
            authenticate()
            return
        }
        reply = null
        visible = true
        if (!working) reload()
    }

    fun close() { visible = false }
    fun dismiss() { reply = null }

    fun answer(question: String, vi: Boolean): Boolean {
        reply = MemoryReply.respond(question, value.takeIf { accessible() }, vi, reply)
        return reply != null
    }

    fun reload() = perform { store.read() }

    fun change(expected: ChatMemory, next: ChatMemory) {
        if (!visible || expected != value) return
        perform { store.change(expected, next); next }
    }

    fun erase() {
        if (!visible) return
        perform { store.erase(); ChatMemory() }
    }

    private fun perform(action: () -> ChatMemory) {
        if (!accessible() || working) return
        failed = false
        working = true
        value = null
        reply = null
        operation = activity.lifecycleScope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) { action() }
                if (accessible()) value = loaded
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (accessible()) failed = true
            } finally {
                if (coroutineContext[Job]?.isActive == true) working = false
            }
        }
    }

    private val expire = Runnable { cancelAuthentication() }
    private fun cancelAuthentication() {
        val previous = signal
        activity.window.decorView.removeCallbacks(expire)
        signal = null
        approved = false
        previous?.cancel()
    }

    private fun finishAuthentication() {
        // Android 10 credentials may temporarily pause the activity.
        if (!approved || !resumed) return
        val valid = SystemClock.elapsedRealtime() < deadline &&
            activity.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true &&
            WakeService.canUseText(activity)
        cancelAuthentication()
        if (valid) {
            authenticated = true
            open()
        }
    }

    @Suppress("DEPRECATION")
    private fun authenticate() {
        if (signal != null) return
        val request = CancellationSignal()
        signal = request
        deadline = SystemClock.elapsedRealtime() + 45_000
        activity.window.decorView.postDelayed(expire, 45_000)
        try {
            check(activity.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true)
            val builder = BiometricPrompt.Builder(activity)
                .setTitle(activity.getString(R.string.gate_title))
                .setConfirmationRequired(true)
            if (Build.VERSION.SDK_INT >= 30) {
                builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            } else builder.setDeviceCredentialAllowed(true)
            builder.build().authenticate(request, activity.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        if (request !== signal || request.isCanceled) return
                        approved = true
                        finishAuthentication()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        if (request === signal) cancelAuthentication()
                    }
                })
        } catch (_: RuntimeException) {
            cancelAuthentication()
            Toast.makeText(activity, R.string.gate_unavailable, Toast.LENGTH_LONG).show()
        }
    }
}

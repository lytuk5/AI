package vn.jovi.assistant

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.core.net.toUri
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import java.time.ZonedDateTime
import kotlinx.coroutines.CancellationException
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class HealthActivity : ComponentActivity() {
    private var confirmed = false
    private var query: Job? = null
    private var speech: TextToSpeech? = null
    private var speechReady = false
    private var spokenResult: String? = null
    private lateinit var status: TextView
    private lateinit var permissionsButton: Button
    private val metric by lazy {
        HealthMetric.entries.firstOrNull { it.name == intent.getStringExtra(HealthCommands.EXTRA_METRIC) }
    }
    private val requestPermissions = registerForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) { granted ->
        // A permission response authorizes just the metric the user requested.
        confirmed = metric?.permission?.let { it in granted } == true
        if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val content = healthLayout()
        content.addView(TextView(this).apply {
            text = metric?.let { getString(it.title) } ?: "Health Connect"
            textSize = 24f
        })
        status = TextView(this).apply {
            textSize = 16f
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        content.addView(status)
        if (metric == null) HealthMetric.entries.forEach { choice ->
            content.addView(Button(this).apply {
                setText(choice.title)
                setOnClickListener {
                    if (WakeService.canHearCommand(this@HealthActivity))
                        startActivity(Intent(this@HealthActivity, HealthActivity::class.java)
                            .putExtra(HealthCommands.EXTRA_METRIC,choice.name))
                }
            })
        }
        permissionsButton = Button(this)
        content.addView(permissionsButton)
        content.addView(Button(this).apply {
            setText(R.string.health_back)
            setOnClickListener { finish() }
        })
        setContentView(android.widget.ScrollView(this).apply { addView(content) })
    }

    override fun onPostResume() {
        super.onPostResume()
        refresh()
    }

    override fun onPause() {
        confirmed = false
        query?.cancel()
        spokenResult = null
        speech?.stop()
        permissionsButton.visibility = View.GONE
        permissionsButton.setOnClickListener(null)
        status.text = ""
        super.onPause()
    }

    override fun onDestroy() {
        speech?.shutdown()
        speech = null
        super.onDestroy()
    }

    private fun requestSpeech(result: String) {
        spokenResult = result
        if (speech != null) {
            speakResult()
            return
        }
        speech = TextToSpeech(this) { code ->
            status.post {
                if (isFinishing || isDestroyed) return@post
                speechReady = code == TextToSpeech.SUCCESS
                if (speechReady) speakResult() else unavailable()
            }
        }
    }

    private fun unavailable() {
        if (spokenResult == null) return
        spokenResult = null
        android.widget.Toast.makeText(this, R.string.health_voice_unavailable, android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun speakResult() {
        val message = spokenResult ?: return
        val engine = speech ?: return
        if (!speechReady) return unavailable()
        if (!canDisplay()) return
        val language = resources.configuration.locales[0].language
        val voices = engine.voices ?: return unavailable()
        for (voice in voices) {
            if (!voice.isNetworkConnectionRequired && voice.locale.language == language
                && engine.setVoice(voice) == TextToSpeech.SUCCESS
                && engine.speak(message, TextToSpeech.QUEUE_FLUSH, null, "jovi-health-result") == TextToSpeech.SUCCESS
            ) {
                spokenResult = null
                return
            }
        }
        unavailable()
    }

    private fun canDisplay() = !isFinishing && !isDestroyed &&
        lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) &&
        WakeService.canHearCommand(this)

    private fun refresh() {
        query?.cancel()
        permissionsButton.visibility = View.GONE
        if (!WakeService.canHearCommand(this)) {
            status.setText(R.string.wake_unlock)
            offer(R.string.health_retry) { refresh() }
            return
        }
        if (metric != null && !confirmed) {
            status.setText(R.string.health_privacy)
            offer(R.string.health_confirm_once) {
                confirmed = true
                refresh()
            }
            return
        }
        when (HealthConnectClient.getSdkStatus(this)) {
            HealthConnectClient.SDK_AVAILABLE -> {
                val selected = metric
                if (selected == null) {
                    status.setText(R.string.health_privacy)
                    offer(R.string.health_manage) {
                        startActivity(Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS))
                    }
                } else read(selected)
            }
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> {
                status.setText(R.string.health_install_needed)
                offer(R.string.health_install) {
                    val packageName = "com.google.android.apps.healthdata"
                    val market = Intent(Intent.ACTION_VIEW, "market://details?id=$packageName".toUri())
                    try {
                        startActivity(market)
                    } catch (_: ActivityNotFoundException) {
                        startActivity(Intent(Intent.ACTION_VIEW,
                            "https://play.google.com/store/apps/details?id=$packageName".toUri()))
                    }
                }
            }
            else -> status.setText(R.string.health_unsupported)
        }
    }

    private fun read(selected: HealthMetric) {
        status.setText(R.string.health_checking)
        query = lifecycleScope.launch {
            try {
                val client = HealthConnectClient.getOrCreate(this@HealthActivity)
                val granted = client.permissionController.getGrantedPermissions()
                ensureActive()
                if (!canDisplay()) return@launch
                if (selected.permission !in granted) {
                    status.text = getString(R.string.health_permission_one, getString(selected.title))
                    offer(R.string.health_grant) {
                        requestPermissions.launch(setOf(selected.permission))
                    }
                    return@launch
                }
                val result = selected.read(client, ZonedDateTime.now(), resources)
                ensureActive()
                if (!canDisplay()) return@launch
                status.text = result
                offer(R.string.health_read_aloud) { requestSpeech(result) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: SecurityException) {
                ensureActive()
                status.setText(R.string.health_check_access)
                offer(R.string.health_manage) {
                    startActivity(Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS))
                }
            } catch (_: Exception) {
                ensureActive()
                status.setText(R.string.health_read_failed)
                offer(R.string.health_retry) { refresh() }
            }
        }
    }

    private fun offer(label: Int, action: () -> Unit) {
        permissionsButton.setText(label)
        permissionsButton.visibility = View.VISIBLE
        permissionsButton.filterTouchesWhenObscured = true
        permissionsButton.setOnClickListener {
            if (!canDisplay()) return@setOnClickListener
            try {
                action()
            } catch (_: ActivityNotFoundException) {
                status.setText(R.string.health_settings_missing)
            } catch (_: SecurityException) {
                status.setText(R.string.health_settings_failed)
            }
        }
    }
}

class HealthPrivacyActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val content = healthLayout()
        content.addView(TextView(this).apply {
            setText(R.string.health_privacy)
            textSize = 16f
        })
        content.addView(Button(this).apply {
            setText(R.string.health_back)
            setOnClickListener { finish() }
        })
        setContentView(android.widget.ScrollView(this).apply { addView(content) })
    }
}

private fun Activity.healthLayout() = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    val padding = (24 * resources.displayMetrics.density).toInt()
    setPadding(padding, padding, padding, padding)
}

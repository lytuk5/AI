package vn.jovi.assistant

import android.app.Activity
import android.app.KeyguardManager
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class HealthActivity : ComponentActivity() {
    private var query: Job? = null
    private var speech: TextToSpeech? = null
    private var speechReady = false
    private var spokenResult: String? = null
    private lateinit var status: TextView
    private lateinit var permissionsButton: Button
    private val metric by lazy {
        HealthMetric.entries.firstOrNull { it.name == intent.getStringExtra(HealthCommands.EXTRA_METRIC) }
    }
    private val permissions by lazy {
        metric?.let { setOf(it.permission) } ?: HealthMetric.entries.map { it.permission }.toSet()
    }
    private val requestPermissions = registerForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) { if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (metric != null) {
            speech = TextToSpeech(this) { result ->
                runOnUiThread {
                    speechReady = result == TextToSpeech.SUCCESS
                    speakResult()
                }
            }
        }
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
        setContentView(content)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onPause() {
        query?.cancel()
        spokenResult = null
        speech?.stop()
        status.text = ""
        super.onPause()
    }

    override fun onDestroy() {
        speech?.shutdown()
        speech = null
        super.onDestroy()
    }

    private fun speakResult() {
        val message = spokenResult ?: return
        val engine = speech ?: return
        if (!speechReady || !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
            || getSystemService(KeyguardManager::class.java).isKeyguardLocked) return
        val language = resources.configuration.locales[0].language
        val voices = engine.voices ?: return
        for (voice in voices) {
            if (!voice.isNetworkConnectionRequired && voice.locale.language == language
                && engine.setVoice(voice) == TextToSpeech.SUCCESS
                && engine.speak(message, TextToSpeech.QUEUE_FLUSH, null, "jovi-health-result") == TextToSpeech.SUCCESS
            ) {
                spokenResult = null
                return
            }
        }
    }

    private fun refresh() {
        query?.cancel()
        permissionsButton.visibility = View.GONE
        when (HealthConnectClient.getSdkStatus(this)) {
            HealthConnectClient.SDK_AVAILABLE -> read()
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

    private fun read() {
        status.setText(R.string.health_checking)
        query = CoroutineScope(Dispatchers.Main).launch {
            try {
                val client = HealthConnectClient.getOrCreate(this@HealthActivity)
                val missing = permissions - client.permissionController.getGrantedPermissions()
                when {
                    missing.isNotEmpty() -> {
                        status.setText(R.string.health_privacy)
                        offer(R.string.health_grant) { requestPermissions.launch(missing) }
                    }
                    metric == null -> {
                        status.setText(R.string.health_granted)
                        offer(R.string.health_manage) {
                            startActivity(Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS))
                        }
                    }
                    else -> {
                        val result = metric!!.read(client, ZonedDateTime.now(), resources)
                        status.text = result
                        spokenResult = result
                        speakResult()
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: SecurityException) {
                status.setText(R.string.health_check_access)
            } catch (_: Exception) {
                status.setText(R.string.health_read_failed)
            }
        }
    }

    private fun offer(label: Int, action: () -> Unit) {
        permissionsButton.setText(label)
        permissionsButton.visibility = View.VISIBLE
        permissionsButton.setOnClickListener {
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
        setContentView(content)
    }
}

private fun Activity.healthLayout() = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    val padding = (24 * resources.displayMetrics.density).toInt()
    setPadding(padding, padding, padding, padding)
}

package vn.jovi.assistant

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.view.View
import android.view.WindowManager
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import java.io.InputStream
import java.util.concurrent.atomic.AtomicReference

/** Mini imports individual, user-selected data packs. No URI grants are persisted. */
class VoiceImportActivity : ComponentActivity() {
    private var pending: VoicePack? = null
    private var working = false
    private lateinit var status: TextView
    private lateinit var spinner: ProgressBar
    private val buttons = mutableMapOf<VoicePack, Button>()
    private val vi get() = resources.configuration.locales[0].language == "vi"
    private fun l(v: String, e: String) = if (vi) v else e
    private val manage get() = intent.getBooleanExtra("manage", false)
    private val choose = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val pack = pending ?: return@registerForActivityResult
        pending = null
        if (uri != null) update(pack, uri) else refresh()
    }

    companion object {
        @JvmStatic fun open(host: Activity, manage: Boolean) {
            if (BuildConfig.MINI && WakeService.canUseText(host)) {
                host.startActivity(Intent(host, VoiceImportActivity::class.java).putExtra("manage", manage))
            }
        }

        @JvmStatic fun prompt(host: Activity, tag: String): Boolean {
            val pack = VoicePack.forTag(tag) ?: return false
            if (pack.available(host)) return false
            open(host, false)
            return true
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!BuildConfig.MINI || !PolicyConsent.accepted(this)) { finish(); return }
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        pending = VoicePack.forTag(savedInstanceState?.getString("tag"))
        val pad = (20 * resources.displayMetrics.density).toInt()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        fun label(body: String, size: Float = 16f) = TextView(this).apply {
            text = body
            textSize = size
            setPadding(0, pad / 2, 0, pad / 2)
            box.addView(this)
        }
        label(l("Giọng nói ngoại tuyến", "Offline speech"), 24f).isAccessibilityHeading = true
        label(l("Jovi Mini dùng được ngay bằng bàn phím. Để dùng mic, chọn tệp ZIP đúng ngôn ngữ. Giữ nguyên tệp nén khi chọn.",
            "Jovi Mini works with the keyboard immediately. For the microphone, select the matching ZIP file without unpacking it."))
        val selected = VoicePack.selected(this)
        for (pack in VoicePack.values().sortedBy { it != selected }) {
            val vn = pack == VoicePack.VI
            val title = if (vn) "Tiếng Việt" else "English (US)"
            val file = if (vn) "Jovi-Voice-vi-v1.zip" else "Jovi-Voice-en-v1.zip"
            val size = if (vn) 131 else 71
            label(title + if (pack == selected) l(" · Đang chọn", " · Selected") else "", 19f)
            label(file + "\n" + l("Khoảng $size MB sau khi nạp", "About $size MB after import"), 14f)
            buttons[pack] = Button(this).apply {
                isAllCaps = false
                filterTouchesWhenObscured = true
                setOnClickListener {
                    if (working || pending != null) return@setOnClickListener
                    if (pack.available(context)) {
                        if (manage) AlertDialog.Builder(this@VoiceImportActivity)
                            .setTitle(l("Gỡ gói $title?", "Remove $title?"))
                            .setMessage(l("Bạn sẽ cần tệp ZIP để nạp lại. Tệp bạn đã chọn vẫn được giữ nguyên.",
                                "You will need the ZIP to import again. Your original file stays in place."))
                            .setNegativeButton(android.R.string.cancel, null)
                            .setPositiveButton(l("Gỡ", "Remove")) { _, _ -> update(pack, null) }.show()
                    } else {
                        pending = pack
                        try { choose.launch(arrayOf("*/*")) }
                        catch (_: RuntimeException) {
                            pending = null
                            status.text = l("Không mở được trình chọn tệp.", "Could not open the file picker.")
                        }
                    }
                }
                box.addView(this)
            }
        }
        spinner = ProgressBar(this).apply { box.addView(this) }
        status = label("").apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        if (manage) box.addView(Button(this).apply {
            text = l("Tiết kiệm pin · Dừng nghe nền", "Save battery · Stop wake listening")
            isAllCaps = false
            filterTouchesWhenObscured = true
            setOnClickListener {
                getSharedPreferences("wake_settings", 0).edit().putBoolean("requested", false).apply()
                WakeService.setScreenOffEnabled(this@VoiceImportActivity, false)
                stopService(Intent(this@VoiceImportActivity, WakeService::class.java))
                TikTokService.dismissWakePanel()
                status.text = getString(R.string.wake_stopped)
            }
        })
        box.addView(Button(this).apply {
            text = l("Quay lại", "Back")
            isAllCaps = false
            setOnClickListener { finish() }
        })
        val content = ScrollView(this).apply { addView(box) }
        ViewCompat.setOnApplyWindowInsetsListener(content) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        setContentView(content)
        refresh()
    }

    override fun onResume() {
        super.onResume()
        if (!WakeService.canUseText(this)) { finish(); return }
        if (::status.isInitialized) refresh()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("tag", pending?.tag)
    }

    private fun refresh() {
        spinner.visibility = if (working) View.VISIBLE else View.GONE
        for ((pack, button) in buttons) {
            val installed = pack.available(this)
            button.isEnabled = !working && pending == null && (!installed || manage)
            val name = if (pack == VoicePack.VI) "Tiếng Việt" else "English"
            button.text = when {
                installed && manage -> l("Gỡ gói $name", "Remove $name")
                installed -> l("Đã có $name", "$name installed")
                else -> l("Nạp gói $name", "Import $name")
            }
        }
    }

    private suspend fun importVoice(pack: VoicePack, uri: Uri) {
        if (uri.scheme != "content") throw VoiceArchive.Invalid()
        val job = currentCoroutineContext()
        val signal = CancellationSignal()
        val stream = AtomicReference<InputStream?>()
        val watcher = CoroutineScope(job).launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
            try { awaitCancellation() } finally {
                if (!job.isActive) {
                    runCatching { signal.cancel() }
                    runCatching { stream.getAndSet(null)?.close() }
                }
            }
        }
        try {
            val resolver = applicationContext.contentResolver
            val afd = resolver.openAssetFileDescriptor(uri, "r", signal) ?: throw VoiceArchive.Invalid()
            afd.use {
                if (it.length > 150_000_000L) throw VoiceArchive.Invalid()
                it.createInputStream().use { input ->
                    stream.set(input)
                    job.ensureActive()
                    SpeechModel.install(applicationContext, pack, input) { job.isActive }
                }
            }
        } finally {
            stream.set(null)
            watcher.cancel()
        }
    }

    private fun update(pack: VoicePack, uri: Uri?) {
        if (working || !WakeService.canUseText(this) || (uri == null && !manage)) return
        if (VoiceInput.inUse() || WakeService.enabled() || WakeService.offlineInUse()) {
            status.text = l("Hãy dừng mic và nghe nền trước.", "Stop the microphone and wake listening first.")
            return
        }
        working = true
        refresh()
        status.text = l("Đang xử lý…", "Working…")
        CommandDecoders.clear()
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if (uri == null) SpeechModel.remove(applicationContext, pack)
                    else importVoice(pack, uri)
                }
                status.text = when {
                    uri == null -> l("Đã gỡ gói khỏi Jovi.", "Removed from Jovi.")
                    pack == VoicePack.selected(this@VoiceImportActivity) ->
                        l("Đã nạp. Quay lại và nhấn mic để nói.", "Imported. Go back and tap the microphone.")
                    else -> l("Đã nạp. Đổi ngôn ngữ nhận lệnh trong Cài đặt để dùng gói này.",
                        "Imported. Change the speech recognition language in Settings to use this pack.")
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: VoiceArchive.NoSpace) {
                status.text = l("Thiếu dung lượng. Dọn thêm bộ nhớ rồi thử lại.", "Free up storage and try again.")
            } catch (_: Exception) {
                status.text = if (uri == null) l("Không thể gỡ gói.", "Could not remove pack.")
                    else l("Không thể nạp. Kiểm tra đúng tệp ZIP, ngôn ngữ và dung lượng trống.",
                        "Import failed. Check the ZIP, language and available storage.")
            } finally {
                working = false
                refresh()
            }
        }
    }
}

package vn.jovi.assistant

import android.app.AlertDialog
import android.app.Application
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.InputFilter
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.net.toUri
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible

internal data class StudyScan(val uri: Uri, val mime: String, val capture: File?)

internal data class StudyState(
    val source: StudySource = StudySource(""),
    val status: Int = R.string.study_ready,
    val busy: Boolean = false,
    val title: Int = 0,
    val result: String = "",
    val answers: String = "",
    val pending: StudyScan? = null
)

// Preserve the last complete result when a replacement is unusable or cancelled.
internal fun StudyState.recover(reason: Int) = copy(status = reason, busy = false)

internal fun StudyState.withDocument(doc: StudySource): StudyState {
    if (doc.text.isBlank() && (source.text.isNotBlank() ||
            source.labels.isNotBlank() && doc.labels.isBlank())) return recover(R.string.study_empty)
    return StudyState(doc, if (doc.text.isBlank()) R.string.study_empty else R.string.study_ready)
}

internal class StudyModel(app: Application) : AndroidViewModel(app) {
    val state = MutableStateFlow(StudyState())
    var opened = false
    var capture: File? = null
    var question = ""
    private var job: Job? = null
    private var beforeTask: StudyState? = null

    fun reset(status: Int = R.string.study_ready) {
        job?.cancel()
        state.value.pending?.capture?.delete()
        question = ""
        beforeTask = null
        state.value = StudyState(status = status)
    }

    fun importFailed(message: Int) {
        job?.cancel()
        state.value = (beforeTask ?: state.value).recover(message)
        beforeTask = null
    }

    fun load(reader: () -> StudySource) {
        val prior = beforeTask ?: state.value
        execute(R.string.study_reading) { prior.withDocument(reader()) }
    }

    fun importFile(uri: Uri, type: String?, photo: File? = null) {
        val prior = beforeTask ?: state.value
        val app = getApplication<Application>()
        if (photo != null) {
            state.value = prior.copy(pending = StudyScan(uri, "image/jpeg", photo))
            return
        }
        execute(R.string.study_reading) {
            try {
                prior.withDocument(StudyReader.read(app, uri, type))
            } catch (need: StudyScanRequired) {
                prior.copy(pending = StudyScan(uri, need.mime, null))
            }
        }
    }

    fun resolveScan(scan: StudyScan, allow: Boolean) {
        if (state.value.pending !== scan) return
        state.value = state.value.copy(pending = null)
        val app = getApplication<Application>()
        if (!allow || !PolicyConsent.accepted(app)) {
            scan.capture?.delete()
            return
        }
        val prior = state.value
        execute(R.string.study_reading) {
            prior.withDocument(StudyReader.read(app, scan.uri, scan.mime,
                camera = scan.capture != null, approvedScan = true))
        }
        // A cancelled coroutine may never enter its body or the reader's finally.
        scan.capture?.let { file -> job?.invokeOnCompletion { file.delete() } }
    }

    fun analyze(action: Int, toVietnamese: Boolean = false) {
        val doc = state.value.source
        val query = question
        val translating = action == R.string.study_translate
        execute(if (translating) R.string.study_translating else R.string.study_reading) {
            var answers = ""
            val result = when (action) {
                R.string.study_summary -> StudyText.summary(doc.text)
                R.string.study_ask -> StudyText.answer(doc.text, query)
                R.string.study_quiz -> {
                    val quiz = StudyText.quiz(doc.text)
                    answers = quiz.mapIndexed { n, item -> (n + 1).toString() + ". " + item.second }.joinToString("\n")
                    quiz.mapIndexed { n, item -> (n + 1).toString() + ". " + item.first }.joinToString("\n\n")
                }
                R.string.study_translate -> StudyReader.translate(getApplication<Application>(), doc.text, toVietnamese)
                else -> error("Unknown study action")
            }
            val status = when {
                result.isNotBlank() -> R.string.study_ready
                action == R.string.study_ask -> R.string.study_none
                else -> R.string.study_short
            }
            StudyState(doc, status, title = action, result = result, answers = answers)
        }
    }

    private fun execute(status: Int, task: () -> StudyState) {
        job?.cancel()
        val previous = beforeTask ?: state.value
        beforeTask = previous
        state.value = previous.copy(status = status, busy = true)
        job = viewModelScope.launch {
            val completed = try {
                runInterruptible(Dispatchers.IO) { task() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: StudyLimit) {
                previous.recover(R.string.study_large)
            } catch (_: Exception) {
                previous.recover(if (status == R.string.study_translating)
                    R.string.study_translation_error else R.string.study_failed)
            }
            // Some content providers throw an I/O exception when interrupted. A cancelled
            // job must not restore a document after Clear or overwrite a newer import.
            ensureActive()
            if (completed.source !== previous.source) question = ""
            beforeTask = null
            state.value = completed
        }
    }

    fun stop() {
        job?.cancel()
        beforeTask?.let { state.value = it }
        beforeTask = null
    }

    override fun onCleared() {
        capture?.delete()
        state.value.pending?.capture?.delete()
    }
}

class StudyActivity : ComponentActivity() {
    private val model by lazy { androidx.lifecycle.ViewModelProvider(this)[StudyModel::class.java] }
    private lateinit var page: ScrollView
    private lateinit var controls: LinearLayout
    private lateinit var actions: LinearLayout
    private lateinit var status: TextView
    private lateinit var labels: TextView
    private lateinit var result: TextView
    private lateinit var original: TextView
    private lateinit var answers: Button
    private lateinit var stop: Button
    private lateinit var question: EditText
    private var scanDialog: AlertDialog? = null
    private val ink = Color.rgb(20, 46, 65)
    private val teal = Color.rgb(0, 100, 94)

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && PolicyConsent.accepted(this)) model.importFile(uri, null)
    }
    private val camera = registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val file = model.capture ?: return@registerForActivityResult
        model.capture = null
        val uri = runCatching { captureUri(file) }.getOrElse {
            file.delete()
            model.importFailed(R.string.study_camera_error)
            return@registerForActivityResult
        }
        try {
            revokeUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            if (success && PolicyConsent.accepted(this)) model.importFile(uri, "image/jpeg", file)
            else file.delete()
        } catch (_: SecurityException) {
            file.delete()
            model.importFailed(R.string.study_camera_error)
        }
    }

    private fun captureUri(file: File) = FileProvider.getUriForFile(this, packageName + ".study", file)

    private fun takePicture() {
        try {
            // Some Android images advertise camera support even with no working devices.
            if (getSystemService(android.hardware.camera2.CameraManager::class.java)
                    ?.cameraIdList.isNullOrEmpty()) {
                android.widget.Toast.makeText(this, R.string.study_camera_error, android.widget.Toast.LENGTH_LONG).show()
                return
            }
            val dir = File(cacheDir, "study_camera").apply { mkdirs() }
            val file = File.createTempFile("photo-", ".jpg", dir)
            model.capture = file
            camera.launch(captureUri(file))
        } catch (_: Exception) {
            model.capture?.delete()
            model.capture = null
            model.importFailed(R.string.study_camera_error)
        }
    }

    private fun confirmScan(scan: StudyScan) {
        if (scanDialog != null || isFinishing || isDestroyed) return
        scanDialog = AlertDialog.Builder(this)
            .setTitle(R.string.study_scan_title)
            .setMessage(getString(R.string.ml_disclosure) + "\n\n" + getString(R.string.study_scan_choice))
            .setPositiveButton(R.string.study_scan_allow) { _, _ -> model.resolveScan(scan, true) }
            .setNegativeButton(android.R.string.cancel) { _, _ -> model.resolveScan(scan, false) }
            .setOnCancelListener { model.resolveScan(scan, false) }
            .setOnDismissListener { scanDialog = null }
            .show()
    }

    override fun onDestroy() {
        scanDialog?.dismiss()
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (PolicyConsent.showIfNeeded(this)) return
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        savedInstanceState?.getString("capture")?.takeIf {
            it.matches(StudyReader.capturedPhoto)
        }?.let { model.capture = File(File(cacheDir, "study_camera"), it) }
        val pending = model.capture ?: model.state.value.pending?.capture
        val app = applicationContext
        lifecycleScope.launch(Dispatchers.IO) {
            StudyReader.cleanOldCopies(app.cacheDir, System.currentTimeMillis(), pending)
        }
        buildPage()
        lifecycleScope.launch { model.state.collect { render(it) } }
        if (!model.opened && intent.action == Intent.ACTION_SEND) {
            AlertDialog.Builder(this).setTitle(R.string.study_confirm).setMessage(R.string.study_confirm_body)
                .setPositiveButton(R.string.study_open) { _, _ ->
                    model.opened = true
                    receive()
                }.setNegativeButton(android.R.string.cancel) { _, _ -> finish() }
                .setOnCancelListener { finish() }.show()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("capture", model.capture?.name)
        super.onSaveInstanceState(outState)
    }

    // Rebuild the document from its encoded form. Never forward the sender's
    // parcel, component name, ClipData, grant flags or nested intents.
    private fun checkedSharedDocument(encoded: String): Uri {
        require(encoded.length in 1..8192 && encoded.none { it.isISOControl() })
        val document = encoded.toUri()
        val authority = document.encodedAuthority
        require(document.scheme == "content" && !authority.isNullOrBlank() &&
            authority == document.authority && document.userInfo == null &&
            authority != packageName + ".study" && !document.encodedPath.isNullOrBlank())
        require(checkUriPermission(document, android.os.Process.myPid(), android.os.Process.myUid(),
            Intent.FLAG_GRANT_READ_URI_PERMISSION) == android.content.pm.PackageManager.PERMISSION_GRANTED)
        return document
    }

    private fun receive() {
        try {
            val uri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            val mime = intent.type?.substringBefore(';')?.trim()?.lowercase()
            when {
                uri != null -> {
                    // A sender must grant access to this exact document. Never rely on a
                    // broader permission such as Jovi's access to the user's contacts.
                    val document = checkedSharedDocument(uri.toString())
                    model.importFile(document, mime)
                }
                StudyReader.isText(mime) -> {
                    val text = requireNotNull(intent.getCharSequenceExtra(Intent.EXTRA_TEXT)).toString()
                    val vi = resources.configuration.locales[0].language == "vi"
                    model.load { StudyReader.sharedText(text, mime, vi) }
                }
                else -> model.importFailed(R.string.study_failed)
            }
        } catch (_: Exception) { model.importFailed(R.string.study_failed) }
        finally { setIntent(Intent()) }
    }

    private fun dp(value: Int) = (resources.displayMetrics.density * value).toInt()
    private fun LinearLayout.row() = LinearLayout(this@StudyActivity).also { addView(it) }
    private fun LinearLayout.label(size: Float = 16f) = TextView(this@StudyActivity).also {
        it.textSize = size
        it.setTextColor(ink)
        it.setLineSpacing(0f, 1.15f)
        it.setPadding(dp(4), dp(8), dp(4), dp(8))
        addView(it)
    }
    private fun LinearLayout.action(id: Int, primary: Boolean = false, run: () -> Unit): Button {
        val button = Button(this@StudyActivity).apply {
            setText(id)
            isAllCaps = false
            textSize = 15f
            setPadding(dp(8), dp(10), dp(8), dp(10))
            minHeight = dp(48)
            setTextColor(if (primary) Color.WHITE else teal)
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(if (primary) teal else Color.rgb(218, 239, 235))
            }
            setOnClickListener { run() }
        }
        val params = if (orientation == LinearLayout.HORIZONTAL) LinearLayout.LayoutParams(0, -2, 1f)
            else LinearLayout.LayoutParams(-1, -2)
        params.setMargins(dp(3), dp(4), dp(3), dp(4))
        addView(button, params)
        return button
    }

    private fun buildPage() {
        page = ScrollView(this).apply {
            setBackgroundColor(Color.rgb(248, 250, 252))
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
            }
        }
        ViewCompat.setOnApplyWindowInsetsListener(page) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(24))
        }
        page.addView(column)
        with(column) {
            label(25f).apply { setText(R.string.study_title); setTypeface(null, Typeface.BOLD) }
            label(15f).setText(R.string.study_guide)
            label(15f).setText(R.string.ml_disclosure)
            controls = row().apply {
                action(R.string.study_open, true) {
                    try {
                        picker.launch(StudyReader.inputTypes)
                    } catch (_: Exception) { model.importFailed(R.string.study_failed) }
                }
                action(R.string.study_camera, true) { takePicture() }
            }
            status = label().apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
            stop = action(R.string.study_stop) { model.stop() }
            labels = label()
            actions = row().apply {
                orientation = LinearLayout.VERTICAL
                row().apply {
                    action(R.string.study_summary) { model.analyze(R.string.study_summary) }
                    action(R.string.study_quiz) { model.analyze(R.string.study_quiz) }
                }
                action(R.string.study_translate) {
                    AlertDialog.Builder(this@StudyActivity).setTitle(R.string.study_translate)
                        .setMessage(getString(R.string.ml_disclosure) + "\n\n" + getString(R.string.study_consent))
                        .setPositiveButton("EN → VI") { _, _ -> model.analyze(R.string.study_translate, true) }
                        .setNegativeButton("VI → EN") { _, _ -> model.analyze(R.string.study_translate, false) }
                        .setNeutralButton(android.R.string.cancel, null).show()
                }
                question = EditText(this@StudyActivity).apply {
                    setHint(R.string.study_question)
                    setTextColor(ink)
                    setHintTextColor(Color.DKGRAY)
                    filters = arrayOf(InputFilter.LengthFilter(300))
                    imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                    isSaveEnabled = false
                    doAfterTextChanged { model.question = it?.toString().orEmpty() }
                }
                addView(question)
                action(R.string.study_ask, true) {
                    model.analyze(R.string.study_ask)
                }
            }
            result = label(17f).apply { setTextIsSelectable(true) }
            answers = action(R.string.study_answers) {
                AlertDialog.Builder(this@StudyActivity).setTitle(R.string.study_answers)
                    .setMessage(model.state.value.answers).setPositiveButton(android.R.string.ok, null)
                    .create().apply {
                        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                        show()
                    }
            }
            row().apply {
                action(R.string.study_clear) { model.reset(); setIntent(Intent()) }
                action(R.string.study_back) { finish() }
            }
            original = label().apply { setTextIsSelectable(true) }
        }
        setContentView(page)
    }

    private var displayed: StudySource? = null

    private fun render(state: StudyState) {
        val doc = state.source
        state.pending?.let { confirmScan(it) }
        controls.isVisible = !state.busy
        stop.isVisible = state.busy
        if (displayed !== doc) {
            displayed = doc
            question.setText(model.question)
            original.isVisible = doc.text.isNotEmpty()
            original.text = getString(R.string.study_section, getString(R.string.study_original), doc.text)
        }
        actions.isVisible = !state.busy && doc.text.isNotBlank()
        status.text = buildString {
            append(getString(state.status))
            if (!state.busy && state.status in setOf(R.string.study_empty, R.string.study_large,
                    R.string.study_failed, R.string.study_camera_error) &&
                    (doc.text.isNotBlank() || doc.labels.isNotBlank())) {
                append("\n" + getString(R.string.study_previous))
            }
            if (doc.total > 0) {
                val unit = if (doc.slides) R.plurals.study_slides else R.plurals.study_pages
                append("\n" + resources.getQuantityString(unit, doc.total, doc.pages, doc.total))
            }
            if (doc.truncated) append("\n" + getString(R.string.study_cut))
        }
        labels.isVisible = doc.labels.isNotEmpty()
        labels.text = getString(R.string.study_section, getString(R.string.study_labels), doc.labels)
        result.isVisible = !state.busy && state.result.isNotEmpty()
        result.text = if (state.title != 0) getString(R.string.study_section, getString(state.title), state.result) else ""
        answers.isVisible = !state.busy && state.answers.isNotEmpty()
        page.post { page.scrollTo(0, if (state.status == R.string.study_ready && result.isVisible) result.top else 0) }
    }
}

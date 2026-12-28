package vn.jovi.assistant

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Xml
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.io.InputStream
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile
import org.xmlpull.v1.XmlPullParser

internal data class StudySource(val text: String, val labels: String = "", val pages: Int = 0, val total: Int = 0,
                               val truncated: Boolean = false, val slides: Boolean = false)
internal class StudyLimit : Exception()
internal class StudyScanRequired(val mime: String) : Exception()

internal object StudyReader {
    private var initialized = false

    @Synchronized private fun prepareMlKit(context: Context) {
        checkpoint()
        check(PolicyConsent.accepted(context))
        if (!initialized) {
            com.google.mlkit.common.MlKit.initialize(context.applicationContext)
            initialized = true
        }
    }

    const val DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    const val PPTX = "application/vnd.openxmlformats-officedocument.presentationml.presentation"
    private const val TSV = "text/tab-separated-values"
    private val tableTypes = setOf("text/csv", "text/comma-separated-values", TSV)
    private val plainText = tableTypes + setOf("text/plain", "text/markdown", "text/x-markdown")
    val inputTypes = (plainText + setOf("image/*", "application/pdf", DOCX, PPTX)).toTypedArray()
    fun isText(mime: String?) = mime != null && mime in plainText
    const val MAX_BYTES = 20 * 1024 * 1024

    private fun checkpoint() {
        if (Thread.currentThread().isInterrupted) throw InterruptedException()
    }

    // Resolve the exact processing mode before opening a stream. A MIME type reported
    // by the picker is pinned across confirmation, so it cannot silently change modes.
    internal fun checkedType(raw: String?, approvedScan: Boolean = false): String {
        val mime = raw.orEmpty().substringBefore(';').trim().lowercase()
        val scan = mime == "application/pdf" || (mime.startsWith("image/") && mime.length > 6)
        require(scan || isText(mime) || mime == DOCX || mime == PPTX)
        if (scan && !approvedScan) throw StudyScanRequired(mime)
        return mime
    }

    private val cachedDocument = Regex("""study-[0-9]+\.tmp""")
    internal val capturedPhoto = Regex("""photo-[0-9]+\.jpg""")

    // Interrupted processes may never reach finally. Leave recent and unrelated files
    // alone, including captures owned by another open study window.
    internal fun cleanOldCopies(cache: File, now: Long, pending: File?) {
        val cutoff = now - TimeUnit.DAYS.toMillis(1)
        fun clean(dir: File, pattern: Regex) {
            dir.listFiles()?.forEach { file ->
                if (file != pending && pattern.matches(file.name) && file.isFile &&
                    file.lastModified() in 1L..cutoff) file.delete()
            }
        }
        clean(cache, cachedDocument)
        clean(File(cache, "study_camera"), capturedPhoto)
    }

    fun read(context: Context, uri: Uri, type: String?, camera: Boolean = false,
             approvedScan: Boolean = false): StudySource {
        checkpoint()
        check(PolicyConsent.accepted(context))
        require(uri.scheme == "content" && !uri.authority.isNullOrBlank())
        val own = uri.authority?.substringAfterLast('@') == context.packageName + ".study"
        require(own == camera)
        val mime = checkedType(type ?: context.contentResolver.getType(uri), approvedScan)
        checkpoint()
        if (isText(mime)) {
            val vi = context.resources.configuration.locales[0].language == "vi"
            return requireNotNull(context.contentResolver.openInputStream(uri)).use { readText(it, mime, vi) }
        }
        val temp = File.createTempFile("study-", ".tmp", context.cacheDir)
        try {
            requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                temp.outputStream().use { output ->
                    var total = 0
                    val bytes = ByteArray(32768)
                    while (true) {
                        checkpoint()
                        val n = input.read(bytes)
                        if (n < 0) break
                        if (n == 0 || n > MAX_BYTES - total) throw StudyLimit()
                        total += n
                        output.write(bytes, 0, n)
                    }
                }
            }
            checkpoint()
            if (mime == "application/pdf" || mime.startsWith("image/")) prepareMlKit(context)
            return when {
                mime == "application/pdf" -> pdf(temp)
                mime == DOCX -> docx(temp)
                mime == PPTX -> presentation(temp)
                mime.startsWith("image/") -> photo(temp)
                else -> throw IllegalArgumentException()
            }
        } finally {
            temp.delete()
        }
    }

    // No temporary file for text. Retain enough bytes for the largest UTF-8 prefix,
    // still enforcing the byte limit for providers without a declared file size.
    internal fun readText(input: InputStream, mime: String, vi: Boolean): StudySource {
        val keep = (StudyText.LIMIT + 4) * 3
        var prefix = ByteArray(8192)
        var total = 0
        val discard = lazy { ByteArray(8192) }
        while (true) {
            checkpoint()
            if (total == prefix.size && total < keep) prefix = prefix.copyOf(minOf(total * 2, keep))
            val n = if (total >= keep) input.read(discard.value)
                else input.read(prefix, total, prefix.size - total)
            if (n < 0) break
            if (n == 0 || n > MAX_BYTES - total) throw StudyLimit()
            total += n
        }
        return decodeText(prefix, mime, vi, minOf(total, keep))
    }

    internal fun decodeText(bytes: ByteArray, mime: String = "text/plain", vi: Boolean = false,
                            size: Int = bytes.size): StudySource {
        // Windows text exports may use UTF-16. Require an explicit byte order mark.
        val first = bytes.getOrNull(0)?.toInt()
        val second = if (size >= 2) bytes[1].toInt() else null
        val utf16 = (first == -1 && second == -2) || (first == -2 && second == -1)
        val charset = if (utf16) Charsets.UTF_16 else Charsets.UTF_8
        val buffer = java.nio.ByteBuffer.wrap(bytes, 0, size)
        val output = java.nio.CharBuffer.allocate(minOf(size, StudyText.LIMIT + 3))
        val result = charset.newDecoder().decode(buffer, output, true)
        if (result.isError) result.throwException()
        output.flip()
        val text = output.toString().removePrefix("\uFEFF")
        require('\u0000' !in text)
        return fromText(text, mime, vi)
    }

    internal fun sharedText(raw: String, mime: String?, vi: Boolean): StudySource {
        checkpoint()
        require(isText(mime) && '\u0000' !in raw)
        return fromText(raw, requireNotNull(mime), vi)
    }

    fun fromText(raw: CharSequence, mime: String, vi: Boolean): StudySource {
        if (mime !in tableTypes) return fromText(raw)
        // Preserve leading/trailing tab separators. Show only complete records.
        val clipped = raw.length > StudyText.LIMIT
        return StudyTable.read(raw.take(StudyText.LIMIT).toString(), mime == TSV, vi, clipped)
    }

    fun fromText(raw: CharSequence): StudySource {
        val text = raw.take(StudyText.LIMIT).toString().trimEnd { it.isHighSurrogate() }.trim()
        return StudySource(text, truncated = raw.length > StudyText.LIMIT)
    }

    // Verify both the declared size and the number of bytes actually decompressed.
    // Only read known internal parts into memory. Do not extract files or resolve URLs.
    private class Parts(private val zip: ZipFile) {
        private var left = 4 * 1024 * 1024
        fun read(name: String): ByteArray {
            checkpoint()
            val entry = requireNotNull(zip.getEntry(name))
            if (entry.size !in 0L..left.toLong()) throw StudyLimit()
            val xml = ByteArray(entry.size.toInt())
            zip.getInputStream(entry).use { input ->
                var offset = 0
                while (offset < xml.size) {
                    checkpoint()
                    val n = input.read(xml, offset, xml.size - offset)
                    require(n > 0)
                    offset += n
                }
                require(input.read() == -1)
            }
            left -= xml.size
            return xml
        }
    }

    private inline fun parse(xml: ByteArray, visit: (XmlPullParser, Int) -> Unit) {
        val p = Xml.newPullParser()
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        p.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
        p.setInput(xml.inputStream(), null)
        while (true) {
            checkpoint()
            val event = p.nextToken()
            require(event != XmlPullParser.DOCDECL && p.depth < 128)
            if (event == XmlPullParser.END_DOCUMENT) break
            visit(p, event)
        }
    }

    private fun docx(file: File) = ZipFile(file).use { zip ->
        val text = StringBuilder()
        appendOfficeText(Parts(zip).read("word/document.xml"), text, false)
        fromText(text)
    }

    private fun appendOfficeText(xml: ByteArray, text: StringBuilder, slides: Boolean) {
        var inText = false
        parse(xml) { p, event ->
            if (text.length > StudyText.LIMIT) return
            if (slides && event == XmlPullParser.START_TAG && p.depth == 1) {
                require(p.name == "sld")
                if (p.getAttributeValue(null, "show").orEmpty().lowercase() in setOf("0", "false", "off")) return
            }
            when (event) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "t" -> inText = true
                    "tab" -> text.append(' ')
                    "br", "cr" -> text.append('\n')
                }
                XmlPullParser.END_TAG -> when (p.name) {
                    "t" -> inText = false
                    "p" -> text.append('\n')
                }
                XmlPullParser.TEXT, XmlPullParser.CDSECT, XmlPullParser.ENTITY_REF ->
                    if (inText) text.append(p.text.orEmpty().take(StudyText.LIMIT + 1 - text.length))
            }
        }
    }

    private val slide = Regex("""(?:/ppt/)?slides/slide[0-9]{1,10}\.xml""")

    internal fun slidePart(target: String): String {
        require(slide.matches(target))
        return if (target.startsWith('/')) target.drop(1) else "ppt/$target"
    }

    private fun presentation(file: File) = ZipFile(file).use { zip ->
        val parts = Parts(zip)
        val ids = mutableListOf<String>()
        // Filenames and ZIP order need not match the actual presentation order.
        parse(parts.read("ppt/presentation.xml")) { p, event ->
            if (event == XmlPullParser.START_TAG && p.name == "sldId" && p.depth == 3) {
                val index = (0 until p.attributeCount).first { p.getAttributeName(it) == "id" &&
                    p.getAttributeNamespace(it).endsWith("/relationships") }
                ids.add(p.getAttributeValue(index))
                if (ids.size > 4096) throw StudyLimit()
            }
        }
        val wanted = ids.take(50).toSet()
        val targets = mutableMapOf<String, String>()
        parse(parts.read("ppt/_rels/presentation.xml.rels")) { p, event ->
            if (event == XmlPullParser.START_TAG && p.name == "Relationship") {
                val id = p.getAttributeValue(null, "Id").orEmpty()
                if (id in wanted) {
                    require(p.getAttributeValue(null, "TargetMode").orEmpty() in setOf("", "Internal"))
                    require(p.getAttributeValue(null, "Type").orEmpty().endsWith("/slide"))
                    require(targets.put(id, slidePart(p.getAttributeValue(null, "Target").orEmpty())) == null)
                }
            }
        }
        val text = StringBuilder()
        var count = 0
        for (id in ids.take(50)) {
            if (text.length >= StudyText.LIMIT) break
            appendOfficeText(parts.read(targets.getValue(id)), text, true)
            count++
        }
        fromText(text).copy(pages = count, total = ids.size, slides = true)
    }

    private val word = Regex("""[\p{L}\p{N}][\p{L}\p{M}\p{N}]+""")
    internal fun legibility(text: String): Int =
        word.findAll(text.take(2048)).sumOf { it.value.length.coerceAtMost(18) }

    // ImageDecoder already applies EXIF. A sideways scan may have no orientation metadata.
    // Prefer the upright result on ties and never concatenate competing readings.
    private const val RETRY_BELOW = 15
    private fun recognize(ocr: TextRecognizer, bitmap: Bitmap, retry: Boolean = true): Pair<String, Boolean> {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60)
        var best = ""
        var score = -1
        var retried = false
        for (rotation in intArrayOf(0, 90, 270, 180)) {
            checkpoint()
            val remaining = deadline - System.nanoTime()
            if (remaining <= 0) break
            if (rotation != 0) retried = true
            val image = InputImage.fromBitmap(bitmap, rotation)
            val candidate = try {
                val scan = Tasks.await(ocr.process(image), remaining, TimeUnit.NANOSECONDS)
                val lines = scan.textBlocks.flatMap { it.lines }
                if (lines.size !in 2..240 || lines.any { it.boundingBox == null }) scan.text
                else ScanLayout.readingOrder(scan.text, lines.map {
                    val b = requireNotNull(it.boundingBox)
                    ScanLayout.Line(it.text,b.centerX(),b.centerY(),b.width(),b.height(),it.angle)
                })
            } catch (e: java.util.concurrent.ExecutionException) {
                // A failed optional orientation is never a reason to drop a valid first pass.
                if (rotation == 0) throw e
                break
            }
            val current = legibility(candidate)
            if (current > score || score == 0 && best.isBlank() && candidate.isNotBlank()) {
                score = current
                best = candidate
            }
            if (!retry || score >= RETRY_BELOW) break
        }
        return best to retried
    }

    private fun photo(file: File): StudySource {
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
            val longSide = maxOf(info.size.width, info.size.height)
            if (longSide > 32768 || info.size.width.toLong() * info.size.height > 120_000_000L) throw StudyLimit()
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            if (longSide > 2048) decoder.setTargetSize(
                (info.size.width * 2048 / longSide).coerceAtLeast(1),
                (info.size.height * 2048 / longSide).coerceAtLeast(1))
        }
        checkpoint()
        val image = InputImage.fromBitmap(bitmap, 0)
        val text = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).use {
            recognize(it, bitmap).first
        }
        checkpoint()
        val labels = try {
            ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS).use { client ->
                Tasks.await(client.process(image), 45, TimeUnit.SECONDS)
                    .sortedByDescending { it.confidence }.take(6)
                    .joinToString(" · ") { it.text + " " + (it.confidence * 100).toInt() + "%" }
            }
        } catch (e: InterruptedException) { throw e }
          catch (_: Exception) { "" }
        return fromText(text).copy(labels = labels)
    }

    private fun pdf(file: File): StudySource {
        val text = StringBuilder()
        var pages = 0
        var retryBudget = 2
        checkpoint()
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
                TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).use { ocr ->
                    while (pages < minOf(12, renderer.pageCount) && text.length < StudyText.LIMIT) {
                        checkpoint()
                        val bmp = renderer.openPage(pages).use { page ->
                            require(page.width > 0 && page.height > 0)
                            val scale = 1920.0 / maxOf(page.width, page.height)
                            androidx.core.graphics.createBitmap((page.width * scale).toInt().coerceAtLeast(1),
                                (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888).apply {
                                eraseColor(Color.WHITE)
                                page.render(this, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            }
                        }
                        // Recycle only after every asynchronous reader has returned. If cancelled
                        // mid-task, let the outstanding task release its own bitmap reference.
                        val (pageText, retried) = recognize(ocr, bmp, retryBudget > 0)
                        bmp.recycle()
                        if (retried) retryBudget--
                        if (pages++ > 0) text.append("\n\n")
                        text.append(pageText.take(StudyText.LIMIT + 1 - text.length.coerceAtMost(StudyText.LIMIT + 1)))
                    }
                }
                return fromText(text).copy(pages = pages, total = renderer.pageCount)
            }
        }
    }

    fun translate(context: Context, text: String, toVietnamese: Boolean): String {
        prepareMlKit(context)
        val en = TranslateLanguage.ENGLISH
        val vi = TranslateLanguage.VIETNAMESE
        val options = TranslatorOptions.Builder().setSourceLanguage(if (toVietnamese) en else vi)
            .setTargetLanguage(if (toVietnamese) vi else en).build()
        return Translation.getClient(options).use { client ->
            checkpoint()
            Tasks.await(client.downloadModelIfNeeded(), 3, TimeUnit.MINUTES)
            checkpoint()
            StudyText.chunks(text).joinToString("\n") {
                checkpoint()
                Tasks.await(client.translate(it), 60, TimeUnit.SECONDS)
            }
        }
    }
}

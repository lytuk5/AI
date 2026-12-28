package vn.jovi.assistant

import java.text.BreakIterator
import java.text.Normalizer
import java.util.Locale
import kotlin.math.ln
import kotlin.math.sqrt

/** Extractive tools only. Source text is never interpreted as a Jovi command. */
internal object StudyText {
    const val LIMIT = 60_000
    private val words = Regex("""[\p{L}\p{M}\p{N}]+""")
    private val marks = Regex("""\p{M}+""")
    private val ignore = ("the a an is are in of on to from and for with or by what how who where when " +
        "why which does do did that this can be as was at it about " +
        "các và của là cho với về được trong một những có như gì đâu ai nào vì sao khi tại " +
        "thế này để đó từ hãy biết bao nhiêu không hay ra").split(" ").toSet()
    private fun normalize(s: String) = Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(marks, "").replace('đ', 'd')
    private fun terms(s: String) = words.findAll(Normalizer.normalize(s, Normalizer.Form.NFC).lowercase(Locale.ROOT))
        .map { it.value }.filterNot { it in ignore }.map { normalize(it) }.toSet()

    private data class Line(val index: Int, val text: String, val terms: Set<String>)
    internal fun sentences(text: String, size: Int): Sequence<String> = sequence {
        val iterator = BreakIterator.getSentenceInstance(Locale.ROOT)
        for (paragraph in text.take(LIMIT).lineSequence()) {
            if (Thread.currentThread().isInterrupted) throw InterruptedException()
            iterator.setText(paragraph)
            var start = iterator.first()
            while (true) {
                if (Thread.currentThread().isInterrupted) throw InterruptedException()
                val end = iterator.next()
                if (end == BreakIterator.DONE) break
                yieldAll(chunks(paragraph.substring(start, end), size))
                start = end
            }
        }
    }

    private fun lines(text: String): List<Line> {
        val result = mutableListOf<Line>()
        val seen = mutableSetOf<String>()
        for (piece in sentences(text, 420)) {
            if (!seen.add(piece.lowercase(Locale.ROOT))) continue
            val terms = terms(piece)
            if (terms.isNotEmpty()) result.add(Line(result.size, piece, terms))
        }
        return result
    }

    fun chunks(text: String, size: Int = 900): List<String> {
        require(size >= 2)
        val result = mutableListOf<String>()
        var from = 0
        while (from < text.length) {
            var to = minOf(from + size, text.length)
            if (to < text.length) {
                val cut = text.substring(from, to).indexOfLast { it.isWhitespace() }
                if (cut >= size / 2) to = from + cut
                if (to > from + 1 && text[to - 1].isHighSurrogate()) to--
            }
            text.substring(from, to).trim().takeIf { it.isNotEmpty() }?.let(result::add)
            from = to
        }
        return result
    }

    private fun ranked(text: String, limit: Int? = null): List<Line> {
        val all = lines(text)
        val counts = all.asSequence().flatMap { it.terms.asSequence() }.groupingBy { it }.eachCount()
        // Compute each weight once. Sorting must preserve the input order of tied sentences.
        val weights = counts.mapValues { (_, count) -> ln(1.0 + count) }
        val scores = DoubleArray(all.size) { index ->
            val line = all[index]
            line.terms.sumOf { weights.getValue(it) } / sqrt(line.terms.size.toDouble()) +
                if (index == 0) 0.5 else 0.0
        }
        if (limit == null) return all.sortedByDescending { scores[it.index] }
        val best = ArrayList<Line>(limit + 1)
        for (line in all) {
            val position = best.indexOfFirst { scores[it.index] < scores[line.index] }
            if (position < 0 && best.size == limit) continue
            best.add(if (position < 0) best.size else position, line)
            if (best.size > limit) best.removeAt(limit)
        }
        return best
    }

    fun summary(text: String) = ranked(text, 4).sortedBy { it.index }
        .joinToString("\n\n") { "• " + it.text }

    fun answer(text: String, question: String): String {
        val query = question.take(300)
        val keys = terms(query)
        if (keys.isEmpty()) return ""
        // Preserve coverage as the main score. Prefer an intact phrase over scattered
        // matches on ties, including unaccented searches in Vietnamese documents.
        fun phrase(s: String) = words.findAll(normalize(s))
            .map { it.value }.joinToString(" ", prefix = " ", postfix = " ")
        val exact = if (keys.size > 1) phrase(query) else null
        val best = ArrayList<Pair<Line, Int>>(4)
        for (line in lines(text)) {
            if (Thread.currentThread().isInterrupted) throw InterruptedException()
            val hits = line.terms.count { it in keys }
            if (hits * 2 < keys.size) continue
            val score = hits * 2 + if (exact != null && hits == keys.size && exact in phrase(line.text)) 1 else 0
            val place = best.indexOfFirst { it.second < score }.let { if (it < 0) best.size else it }
            if (place >= 3) continue
            best.add(place, line to score)
            if (best.size > 3) best.removeAt(3)
        }
        return best.joinToString("\n\n") { "“" + it.first.text + "”" }
    }

    fun quiz(text: String): List<Pair<String, String>> {
        val used = mutableSetOf<String>()
        return ranked(text).asSequence().filter { it.terms.size >= 2 }.mapNotNull { line ->
            val candidates = words.findAll(line.text).filter {
                val word = it.value.lowercase(Locale.ROOT)
                word !in ignore && normalize(word) !in used &&
                    (word.length >= 2 || word.first().isDigit())
            }
            val key = candidates.maxByOrNull { if (it.value.first().isDigit()) 20 else it.value.length }
                ?.value ?: return@mapNotNull null
            used.add(normalize(key))
            line.text.replace(words) { if (it.value.equals(key, true)) "____" else it.value } to key
        }.take(5).toList()
    }
}

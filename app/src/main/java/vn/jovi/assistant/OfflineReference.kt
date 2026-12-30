package vn.jovi.assistant

/** Extractive answers are sufficient for a fact. For an explicit request to explain
 * it, supply the same local passage to the generator and retain the original citation. */
internal object OfflineReference {
    private val ask = Regex("""^(?:giải thích(?: (?:thêm|ngắn gọn|đơn giản|dễ hiểu))?|giai thich(?: (?:them|ngan gon|don gian|de hieu))?|diễn giải|nói rõ hơn|explain(?: briefly)?)\s+(.+)$""")
    private val again = Regex("""(?:giai thich (?:them|ky hon|ro hon|don gian hon|de hieu hon|cau tra loi (?:tren|do)|dieu do)|noi (?:don gian|ro) hon|explain (?:that|more|in simple terms))""")

    fun retrieve(question: String, prior: String?, vi: Boolean): String? {
        if (question.length > 220) return null
        val q = CommandParser.command(question)
        val source = prior?.takeIf { OfflineKnowledge.isGrounded(it) && AiPrompt.contextAllowed(question) }
        if (source != null && again.matches(CommandParser.foldAccents(q))) return source
        val inner = ask.matchEntire(q)?.groupValues?.get(1) ?: return null
        return OfflineKnowledge.answer(inner, vi)
            ?: source?.let { OfflineKnowledge.followUp(inner, it, vi) }
    }

    private val attributed = Regex(
        """(?:https?://|www\.|(?:^|\s)(?:nguồn|nguon|sources?|references?|tài liệu tham khảo)\s*:|<\||</?tool_call>)""",
        RegexOption.IGNORE_CASE
    )
    private val number = Regex("""\p{Nd}+(?:[.,]\p{Nd}+)*(?:\s*(?:%|°[CF]?))?""")

    fun present(generated: AiExchange, source: String?, vi: Boolean): AiExchange {
        if (source == null || !OfflineKnowledge.isGrounded(source)) return generated
        val heading = if (vi) "Dữ kiện từ kho ngoại tuyến" else "Offline reference"
        val explanation = if (vi) "Diễn giải của AI" else "AI explanation"
        val summary = generated.answer.trim()
        val figures = number.findAll(source.substringBefore("\n\n")).map { it.value }.toSet()
        if (summary.isEmpty() || source.startsWith(summary) || attributed.containsMatchIn(summary)
            || number.findAll(summary).any { it.value !in figures })
            return generated.copy(answer=source, capped=false)
        // Keep only the exact library fact as the basis for local follow-ups.
        return generated.copy(answer="$heading\n$source\n\n$explanation\n$summary", reference=source)
    }
}

/** An on-device, bounded topic digest, rebuilt from permitted turns. */
internal object TopicSummary {
    private class Tag(val words: Regex, val vi: String, val en: String)
    private val tags = listOf(
        Tag(Regex("""\b(?:toan hoc|dai so|hinh hoc|geometry|algebra|mathematics)\b"""),"toán học","mathematics"),
        Tag(Regex("""\b(?:van hoc|tho ca|truyen kieu|literature|poetry)\b"""),"văn học","literature"),
        Tag(Regex("""\b(?:lich su|history)\b"""),"lịch sử","history"),
        Tag(Regex("""\b(?:dia ly|dia li|thu do|geography|capital of)\b"""),"địa lý","geography"),
        Tag(Regex("""\b(?:lap trinh|python|javascript|kotlin|programming)\b"""),"lập trình","programming"),
        Tag(Regex("""\b(?:tieng anh|english grammar|learn english)\b"""),"tiếng Anh","English"),
        Tag(Regex("""\b(?:sinh hoc|quang hop|thuc vat|biology|photosynthesis)\b"""),"sinh học","biology"),
        Tag(Regex("""\b(?:vat ly|vat li|physics)\b"""),"vật lý","physics"),
        Tag(Regex("""\b(?:nau an|nau com|cooking)\b"""),"nấu ăn","cooking")
    )
    fun of(history: List<AiExchange>, vi: Boolean): String {
        val terms = history.asReversed().asSequence().filter { it.useAsContext && !it.skipForContext &&
                AiPrompt.contextAllowed(it.question) && AiPrompt.contextAllowed(it.answer) }
            .mapNotNull { turn ->
                val words = CommandParser.foldAccents(CommandParser.command(turn.question))
                tags.firstOrNull { it.words.containsMatchIn(words) }
            }.distinct().take(3).map { if (vi) it.vi else it.en }.toList()
        return if (terms.isEmpty()) "" else
            (if (vi) "\nChủ đề đã trao đổi trước đó gồm " else "\nEarlier topics include ") +
                terms.joinToString(", ") + "."
    }
}

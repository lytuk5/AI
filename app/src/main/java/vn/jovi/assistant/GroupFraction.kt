package vn.jovi.assistant

/** Word problems about a single, known population. No free-form text is echoed. */
internal object GroupFraction {
    private const val PERSON = "(ban|hoc sinh|sinh vien|nguoi|thanh vien|em)"
    private val group = Regex(
        """(?:(?:mot )?(?:lop(?: hoc)?|nhom|doi|cau lac bo) )?co ([1-9]\d{0,6}) $PERSON[,.]? """ +
        """(?:trong do )?(\d{1,4})(?:\s*/\s*| phan )(\d{1,4}) (?:so )?\2 """ +
        """((?:\p{L}+ ){0,9}\p{L}+)[.,]? (?:hoi )?(?:co |con lai )?(?:bao nhieu|may) \2 (.+)"""
    )
    private val ambiguous = Regex(
        """\b(?:khong|chua|chang|it|hon|khoang|gan|chi|con|nhat|toi da|hoac|nhung|tru|va|neu|chuyen|moi)\b"""
    )
    private val change = Regex("""([1-9]\d{0,6}) $PERSON ([a-z ]+) chuyen sang ([a-z ]+)""")
    private val negative = Regex("""^(?:khong|chua) """)
    private const val UNKNOWN = "Chưa đủ dữ kiện để tính số người thuộc nhóm được hỏi. Bạn cho biết thêm mối liên hệ giữa hai nhóm nhé."

    // Legacy reply callers request only a direct solution. In chat a missing
    // premise should elicit a clarification instead of an invented answer.
    fun solve(q: String, chat: Boolean): String? {
        val match = group.matchEntire(q) ?: return null
        val (size, label, top, bottom, given, query) = match.destructured
        val total = size.toLong()
        val numerator = top.toLong()
        val denominator = bottom.toLong()
        val product = total * numerator
        val unsure = if (chat) UNKNOWN else null
        if (denominator == 0L) return if (chat) "Mẫu số phải khác 0. Bạn kiểm tra lại phân số nhé." else null
        if (!chat && negative.containsMatchIn(given)) return null
        val predicate = given.replaceFirst(negative, "")
        val target = query.substringBefore(" neu ")
        val asked = target.replaceFirst(negative, "")
        if (ambiguous.containsMatchIn(predicate) || ambiguous.containsMatchIn(asked)) return unsure
        val binary = (predicate == "nam" && asked == "nu") || (predicate == "nu" && asked == "nam")
        if (predicate != asked && !binary) return unsure
        val complement = (predicate != given) xor (target != asked) xor binary
        if (numerator > denominator || product % denominator != 0L)
            return "Tỉ lệ $top/$bottom trên $size người không cho số người nguyên hợp lệ. Bạn kiểm tra lại số liệu nhé."
        val part = product / denominator
        val unit = when (label) {
            "ban" -> "bạn"
            "hoc sinh" -> "học sinh"
            "sinh vien" -> "sinh viên"
            "thanh vien" -> "thành viên"
            "em" -> "em"
            else -> "người"
        }
        val first = "$size × $top/$bottom = $part."
        val count = if (complement) total - part else part
        val steps = if (complement) "$first $size − $part = $count." else first
        if (target != query) {
            val shift = change.matchEntire(query.substringAfter(" neu ")) ?: return unsure
            val (delta, population, from, to) = shift.destructured
            if (population != label || binary || from == to || ambiguous.containsMatchIn(from) ||
                ambiguous.containsMatchIn(to) || (from != predicate && to != predicate)) return unsure
            val incoming = (to == predicate) xor (target != asked)
            val result = if (incoming) count + delta.toLong() else count - delta.toLong()
            if (result !in 0..total)
                return "Số người chuyển nhóm vượt quá số người hiện có. Bạn kiểm tra lại dữ kiện nhé."
            val op = if (incoming) "+" else "−"
            return "Sau khi chuyển nhóm có $result $unit. $steps $count $op $delta = $result."
        }
        val assumption = if (binary) "Nếu chỉ có hai nhóm nam và nữ, " else ""
        val intro = if (complement) "Còn lại" else "Có"
        val prefix = if (binary) assumption + intro.lowercase() else intro
        return "$prefix $count $unit. $steps"
    }
}

package vn.jovi.assistant

import java.math.BigInteger
import vn.jovi.assistant.CommandParser.foldAccents

/** Counts of a single kind of item, optionally boxed and then shared. */
internal object CountCalculation {
    private const val OWNER = "(?:lan|nam|an|mai|hoa|hung|minh|toi|em|cua hang)"
    private const val UNIT = "(?:qua|trai|vien|cay|chiec|quyen|cuon|cai|chai)"
    private const val OBJECT = "(?:tao|cam|keo|bi|banh|but|sach|vo|nuoc|trung|hoa)"
    private const val ITEM = "$UNIT(?: $OBJECT)?"
    private const val COUNT = """(?:\d{1,7}|khong|mot|hai|ba|bon|nam|sau|bay|tam|chin|muoi)(?: (?:muoi|mot|hai|ba|bon|tu|nam|lam|sau|bay|tam|chin|tram|linh|le)){0,5}"""
    private val initial = Regex("^(?:($OWNER) )?co (?:($COUNT) (hop|tui|goi|thung|ro) moi \\3 (?:co |dung )?)?($COUNT) ($ITEM)(?= |$)")
    private val action = Regex("^ (?:roi |sau do |va )?(?:($OWNER) )?" +
        "(mua(?: them)?|nhan them|duoc cho(?: them)?|them|cho (?:ban|em)|tang (?:ban|em)|cho di|ban(?: di)?|an(?: het)?|dung(?: het)?) ($COUNT) ($ITEM)(?= |$)")
    private val ask = Regex(" (?:hoi |vay )?(?:($OWNER) )?(?:co |con |con lai |co tat ca |co tong cong |tong cong )?(?:bao nhieu|may) ($ITEM)")
    private val share = Regex(" (?:roi |sau do |va )?chia deu (?:cho )?($COUNT) (ban|nguoi|em) (?:hoi )?moi \\2 " +
        "(?:nhan duoc |duoc |co )?(?:bao nhieu|may) ($ITEM)")
    private val labels = listOf("quả", "trái", "viên", "cây", "chiếc", "quyển", "cuốn", "cái", "chai",
        "táo", "cam", "kẹo", "bi", "bánh", "bút", "sách", "vở", "nước", "trứng", "hoa").associateBy(::foldAccents)
    private val adding = setOf("mua", "mua them", "nhan them", "duoc cho", "duoc cho them", "them")
    private fun count(raw: String) = VietnameseQuantity.parse(raw)?.value?.toBigIntegerExact()

    fun solve(q: String, steps: Boolean): String? {
        val start = initial.find(q) ?: return null
        val (owner, boxes, _, quantity, item) = start.destructured
        var remaining = q.drop(start.value.length)
        var n = count(quantity) ?: return null
        val work = mutableListOf<String>()
        if (boxes.isNotEmpty()) {
            val multiple = count(boxes) ?: return null
            work += "$multiple × $n = ${multiple * n}"
            n *= multiple
        }
        fun same(kind: String) = kind == item || kind == item.substringBefore(' ')
        var impossible = false
        while (true) {
            val m = action.find(remaining) ?: break
            val (who, op, amount, kind) = m.destructured
            if (!same(kind) || who.isNotEmpty() && who != owner) return null
            val change = count(amount) ?: return null
            val increase = op in adding
            val next = if (increase) n + change else n - change
            val sign = if (increase) "+" else "−"
            work += "$n $sign $change = $next"
            if (next.signum() < 0) impossible = true
            n = next
            remaining = remaining.drop(m.value.length)
        }
        val label = item.split(' ').joinToString(" ") { labels.getValue(it) }
        val division = share.matchEntire(remaining)
        val answer = if (division != null) {
            val (people, _, kind) = division.destructured
            if (!same(kind)) return null
            val divisor = count(people) ?: return null
            if (divisor == BigInteger.ZERO) return "Bạn muốn chia cho bao nhiêu người? Số người phải lớn hơn 0."
            val (each, rest) = n.divideAndRemainder(divisor)
            work += "$n ÷ $divisor = $each, dư $rest."
            "Mỗi người được $each $label." + if (rest.signum() == 0) "" else " Còn dư $rest $label."
        } else {
            val (who, kind) = ask.matchEntire(remaining)?.destructured ?: return null
            if (!same(kind) || who.isNotEmpty() && who != owner || work.isEmpty()) return null
            "Có $n $label."
        }
        if (impossible) return "Có bước lấy nhiều hơn số hiện có. Bạn kiểm tra lại số lượng nhé."
        return if (steps) work.joinToString("\n", postfix = "\n$answer") else answer
    }
}

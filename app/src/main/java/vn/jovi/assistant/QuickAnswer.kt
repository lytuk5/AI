package vn.jovi.assistant

import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.math.RoundingMode
import java.util.Locale
import vn.jovi.assistant.VietnameseQuantity.Amount
import vn.jovi.assistant.VietnameseQuantity.display

/** Whole-question calculator. Resolve locally before handing free text to the model. */
internal object QuickAnswer {
    private val whitespace = Regex("""[\s\p{Z}]+""")
    private val clauses = Regex("""[,.](?= )""")
    private val lead = Regex("""^(?:tinh(?: giup (?:toi|minh))?|calculate|what is|what's) """)
    private val tail = Regex("""(?: *=| (?:bang bao nhieu|la bao nhieu|bang may|duoc bao nhieu)(?: (?:tien|dong))?)$""")
    private val change = Regex(
        """(.+?) (giam|tang)(?: gia)? (.+?) *(?:%| phan tram)""" +
        """(?: (?:thi )?(?:con|con lai|thanh|la) (?:bao nhieu|may)(?: (?:tien|dong))?)?"""
    )
    private val secondChange = Regex(
        """(.+?) *(?:%| phan tram),? (?:roi |sau do |tiep tuc )(giam|tang)(?: tiep| them)? (.+)"""
    )
    private val detail = Regex("""^(?:giai thich(?: cach tinh| tung buoc)?|tinh tung buoc|show steps for) """)
    private val percent = Regex("""(.+?) *(?:%| phan tram) (?:cua|tren) (.+)""")
    private val portion = Regex("""(.+?) *(?:/| phan ) *(.+?) (?:cua|tren) (.+)""")
    private val separator = Regex("""[+\-×x*÷/]| (?:cong|tru|nhan(?: voi)?|chia(?: cho)?|plus|minus|times|divided by) """)
    private val calendar = Regex("""(?:\d{1,2}/\d{1,2}(?:-\d{1,2}/\d{1,2}|/\d{2,4})?|\d{4}-\d{1,2}(?:-\d{1,2})?)""")
    private val fullDate = Regex("""(?:\d{1,2} *([/-]) *\d{1,2} *\1 *\d{2,4}|\d{4} *([/-]) *\d{1,2} *\2 *\d{1,2})""")
    private val simpleFraction = Regex("""([+-]?\d{1,15})(?:/| phan )(\d{1,15})""")
    private val englishNumber = Regex("""[+-]?\d{1,15}(?:\.\d{1,8})?""")
    private const val CLARIFY = "Cách viết số chưa rõ. Bạn viết lại bằng chữ số, dùng dấu phẩy cho phần thập phân và ghi đủ các hàng nghìn nhé."
    private const val ZERO = "Không thể chia cho 0."

    fun reply(question: String, vi: Boolean): String? = calculate(question, vi, chat = false)
    fun resolve(question: String, vi: Boolean): String? = calculate(question, vi, chat = true)
    fun explain(question: String, vi: Boolean): String? = calculate(question, vi, chat = true, steps = true)

    private val percentFollowUp = Regex("""(?:vay )?(?:con|neu la|neu|doi thanh) (.+?) *(?:%| phan tram)(?: thi sao| thi the nao)?""")

    fun needsBase(key: String): Boolean {
        val rate = percentFollowUp.matchEntire(key)?.groupValues?.get(1) ?: return false
        return VietnameseQuantity.parse(rate)?.dong == false
    }

    /** Recalculate from the original base. Never parse or evaluate a model answer. */
    fun replaceRate(question: String, prior: String): String? {
        val raw = CommandParser.foldAccents(CommandParser.command(question))
        val rate = percentFollowUp.matchEntire(raw)?.groupValues?.get(1) ?: return null
        if (VietnameseQuantity.parse(rate)?.dong != false) return null
        val original = CommandParser.foldAccents(CommandParser.command(prior))
            .replaceFirst(detail, "").replaceFirst(lead, "")
        if ("giam " in original) PurchaseCalculation.revise(original.replace(clauses, ""), rate)?.let { return it }
        val text = original.replaceFirst(tail, "").trim()
        percent.matchEntire(text)?.let { return "$rate% cua " + it.groupValues[2] }
        change.matchEntire(text)?.let {
            if (secondChange.matches(it.groupValues[3])) return null
            return it.groupValues[1] + " " + it.groupValues[2] + " $rate%"
        }
        return null
    }

    private fun calculate(question: String, vi: Boolean, chat: Boolean, steps: Boolean = false): String? {
        if (question.length > 220) return null
        val raw = question.trim().lowercase(Locale.ROOT).replace(whitespace, " ")
        if (" nhắn " in raw || " nhãn " in raw) return null
        val plain = CommandParser.foldAccents(raw).replace('−', '-')
        val stripped = plain.removeSuffix("?").trimEnd().removeSuffix(".").replaceFirst(detail, "")
        val show = steps || detail.containsMatchIn(plain)
        val text = stripped.replaceFirst(lead, "").replaceFirst(tail, "").trim()
        if (text.isBlank() || (stripped == text && (calendar.matches(text) || fullDate.matches(text)))) return null
        if (vi) {
            // Keep the question ending: it selects the requested quantity, not just the operands.
            if ("bao nhieu" in stripped || "bao lau" in stripped || " may " in stripped) {
                val problem = stripped.replaceFirst(lead, "").replace(clauses, "")
                PurchaseCalculation.solve(problem, show)?.let { return it }
                TripCalculation.solve(problem, show)?.let { return it }
                CountCalculation.solve(problem, show)?.let { return it }
            }
            GroupFraction.solve(text, chat)?.let { return it }
            change.matchEntire(text)?.let {
                val (base, op, rate) = it.destructured
                return adjust(base, op, rate, show)
            }
            percent.matchEntire(text)?.let {
                val (rate, base) = it.destructured
                return share(rate, "100", base, true, show)
            }
            portion.matchEntire(text)?.let {
                val (top, bottom, base) = it.destructured
                return share(top, bottom, base, false, show)
            }
            fractions(standardFractions(text), show)?.let { return it }
        }
        if (chat) ArithmeticExpression.solve(text, vi, show, stripped != text || detail.containsMatchIn(plain))?.let { return it }
        for (sep in separator.findAll(text)) {
            if (sep.range.first == 0 || sep.range.last == text.lastIndex) continue
            val op = sep.value.trim()
            // Leave unqualified compact date-like inputs alone.
            if ((op == "/" || op == "-") && !show && text == stripped && ' ' !in text) continue
            val left = text.take(sep.range.first).trimEnd()
            val right = text.drop(sep.range.last + 1).trimStart()
            val a = amount(left, vi)
            val b = amount(right, vi)
            if (a != null && b != null) return binary(a, b, op, vi, show)
            if (vi && VietnameseQuantity.looksNumeric(left) && VietnameseQuantity.looksNumeric(right))
                return CLARIFY
        }
        return null
    }

    internal fun amount(s: String, vi: Boolean): Amount? = when {
        vi -> VietnameseQuantity.parse(s)
        englishNumber.matches(s) -> Amount(BigDecimal(s))
        else -> null
    }

    private fun share(top: String, bottom: String, base: String, percent: Boolean, show: Boolean): String? {
        val n = amount(top, true)
        val d = amount(if (bottom == "tu") "bon" else bottom, true)
        val x = amount(base, true)
        if (n == null || d == null || x == null)
            return if (listOf(top, bottom, base).all(VietnameseQuantity::looksNumeric)) CLARIFY else null
        if (n.dong || d.dong) return null
        if (d.value.signum() == 0) return ZERO
        val product = n.value * x.value
        val (sign, value) = if (percent) "=" to product.movePointLeft(2) else divide(product, d.value)
        val rate = if (percent) display(n.value) + "%" else display(n.value) + "/" + display(d.value)
        val term = display(x.value, x.dong)
        val result = display(value, x.dong)
        if (!show) return "$rate × $term $sign $result"
        return "Nhân $term với ${display(n.value)}, rồi chia cho ${display(d.value)}.\n" +
            "$term × ${display(n.value)} = ${display(product, x.dong)}.\n" +
            "${display(product, x.dong)} ÷ ${display(d.value)} $sign $result"
    }

    private fun adjust(base: String, op: String, rate: String, show: Boolean): String? {
        val pair = secondChange.matchEntire(rate)?.groupValues
        val changes = if (pair == null) listOf(op to rate) else listOf(op to pair[1], pair[2] to pair[3])
        val invalid = if (VietnameseQuantity.looksNumeric(base) && changes.all { VietnameseQuantity.looksNumeric(it.second) })
            CLARIFY else null
        val amount = VietnameseQuantity.parse(base) ?: return invalid
        var current = amount.value
        val lines = mutableListOf<String>()
        for ((operation, number) in changes) {
            val percent = VietnameseQuantity.parse(number) ?: return invalid
            if (percent.dong) return null
            val increase = operation == "tang"
            if (current.signum() < 0 || percent.value.signum() < 0 || (!increase && percent.value > BigDecimal("100")))
                return "Bạn kiểm tra lại giá trị ban đầu và tỉ lệ thay đổi nhé."
            val first = display(current, amount.dong)
            val delta = (current * percent.value).movePointLeft(2)
            current = if (increase) current + delta else current - delta
            val difference = display(delta, amount.dong)
            val symbol = if (increase) "+" else "−"
            if (show || pair != null) lines += "${display(percent.value)}% × $first = $difference."
            lines += "$first $symbol $difference = ${display(current, amount.dong)}"
        }
        return lines.joinToString("\n")
    }

    internal fun divide(x: BigDecimal, y: BigDecimal): Pair<String, BigDecimal> = try {
        "=" to x.divide(y)
    } catch (_: ArithmeticException) {
        // Non-terminating quotient. A small nonzero amount must not become 0.
        val rounded = x.divide(y, 12, RoundingMode.HALF_UP)
        "≈" to if (rounded.signum() == 0) x.divide(y, MathContext(12, RoundingMode.HALF_UP)) else rounded
    }

    private fun binary(a: Amount, b: Amount, op: String, vi: Boolean, show: Boolean): String {
        val x = a.value
        val y = b.value
        val symbol = when (op) {
            "cong", "plus" -> "+"
            "tru", "minus" -> "-"
            "nhan", "nhan voi", "times" -> "×"
            "chia", "chia cho", "divided by" -> "÷"
            else -> op
        }
        val division = symbol == "/" || symbol == "÷"
        if (division && y.signum() == 0) return if (vi) ZERO else "Division by zero is undefined."
        if ((symbol in listOf("x", "×", "*") && a.dong && b.dong) || (division && !a.dong && b.dong))
            return "Đơn vị chưa rõ. Bạn cho biết số nào là tiền và số nào là hệ số nhé."
        val (sign, result) = when (symbol) {
            "+" -> "=" to (x + y)
            "-" -> "=" to (x - y)
            "×", "x", "*" -> "=" to (x * y)
            else -> divide(x, y)
        }
        val currency = (a.dong || b.dong) && !(division && a.dong && b.dong)
        fun format(v: BigDecimal, dong: Boolean = false) =
            if (vi) display(v, dong) else v.stripTrailingZeros().toPlainString()
        val left = format(x, a.dong)
        val right = format(y, b.dong)
        val answer = format(result, currency)
        val expression = "$left $symbol $right $sign $answer"
        if (!show) return expression
        val reason = when {
            sign == "≈" -> if (vi) "Thương có phần thập phân tuần hoàn nên kết quả được làm tròn." else "The repeating decimal is rounded."
            symbol == "+" -> "$answer − ($right) = $left"
            symbol == "-" -> "$answer + ($right) = $left"
            division -> "$answer × ($right) = $left"
            y.signum() != 0 -> "$answer ÷ ($right) = $left"
            else -> if (vi) "Mọi số nhân với 0 đều bằng 0." else "Multiplication by zero gives zero."
        }
        // Separate the result from the proof so that adjacent digits do not resemble a phone number.
        val verification = when {
            sign == "≈" || y.signum() == 0 && symbol in listOf("x", "×", "*") -> reason
            vi -> "Kiểm tra lại bằng phép tính ngược. $reason"
            else -> "Check with the inverse operation. $reason"
        }
        return "$expression\n$verification"
    }

    // Normalize both sides together. Only unsigned integer words inside
    // a complete fraction can be converted, never fragments of prose.
    private fun standardFractions(text: String): String {
        if (" phan " !in text) return text
        val op = separator.findAll(text).firstOrNull {
            it.value != "/" && it.range.first > 0 && it.range.last < text.lastIndex
        } ?: return text
        fun normalize(part: String): String? {
            val pieces = part.trim().split(" phan ", limit = 2)
            val numbers = pieces.mapIndexed { i, token ->
                val amount = VietnameseQuantity.parse(if (i == 1 && token == "tu") "bon" else token) ?: return null
                if (amount.dong || amount.value.scale() > 0 || amount.value.signum() < 0) return null
                amount.value.toPlainString()
            }
            return numbers.joinToString("/")
        }
        val a = normalize(text.take(op.range.first)) ?: return text
        val b = normalize(text.drop(op.range.last + 1)) ?: return text
        return a + op.value + b
    }

    // Compute compact fractions exactly. Only accept a complete binary expression.
    private fun fractions(s: String, show: Boolean): String? {
        if ('/' !in s && " phan " !in s) return null
        val parts = fractionExpression.matchEntire(s) ?: return null
        val (left, symbol, right) = parts.destructured
        val lhs = simpleFraction.matchEntire(left)
        val rhs = simpleFraction.matchEntire(right)
        if (lhs == null && rhs == null) return null
        val a = BigInteger(lhs?.groupValues?.get(1) ?: left)
        val b = BigInteger(lhs?.groupValues?.get(2) ?: "1")
        val c = BigInteger(rhs?.groupValues?.get(1) ?: right)
        val d = BigInteger(rhs?.groupValues?.get(2) ?: "1")
        if (b.signum() == 0 || d.signum() == 0) return ZERO
        val (numerator, denominator) = when (symbol) {
            "+", "cong" -> (a * d + c * b) to (b * d)
            "-", "tru" -> (a * d - c * b) to (b * d)
            "*", "×", "x", "nhan" -> (a * c) to (b * d)
            else -> (a * d) to (b * c)
        }
        if (denominator.signum() == 0) return ZERO
        val gcd = numerator.gcd(denominator) * BigInteger.valueOf(denominator.signum().toLong())
        val result = if (denominator == gcd) (numerator / gcd).toString()
            else "${numerator / gcd}/${denominator / gcd}"
        val work = when (symbol) {
            "+", "cong" -> "($a × $d + $c × $b) / ($b × $d)"
            "-", "tru" -> "($a × $d − $c × $b) / ($b × $d)"
            "*", "×", "x", "nhan" -> "($a × $c) / ($b × $d)"
            else -> "($a × $d) / ($b × $c)"
        }
        val intermediate = if (!show) "" else if (gcd == BigInteger.ONE) " = $work" else " = $work = $numerator/$denominator"
        val op = when (symbol) {
            "cong" -> "+"
            "tru" -> "−"
            "nhan" -> "×"
            "chia" -> "÷"
            else -> symbol
        }
        return "${left.replace(" phan ", "/")} $op ${right.replace(" phan ", "/")}$intermediate = $result"
    }
    private const val RATIONAL = """[+-]?\d{1,15}(?:(?:/| phan )\d{1,15})?"""
    private val fractionExpression = Regex("""($RATIONAL) *(cong|tru|nhan|chia|[+×x*÷-]) *($RATIONAL)""")
}

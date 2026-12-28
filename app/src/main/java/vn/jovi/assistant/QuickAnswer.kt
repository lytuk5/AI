package vn.jovi.assistant

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/** Deterministic answers that need neither inference, storage nor Internet access. */
internal object QuickAnswer {
    private val number = """([+-]?\d{1,15}(?:[.,]\d{1,8})?)"""
    private val expression = Regex(
        """(?:(?:tinh|tinh giup toi|calculate|what is|what's)\s+)?$number\s*""" +
        """(\+|-|×|x|\*|÷|/|cong|tru|nhan|chia|plus|minus|times|divided by)\s*$number""" +
        """(?:\s*(?:=|bang bao nhieu|la bao nhieu|bang may))?[?]?$"""
    )
    fun reply(question: String, vi: Boolean): String? {
        if (question.length > 120) return null
        val q = CommandParser.foldAccents(question.trim().lowercase(Locale.ROOT))
        val (left, op, right) = expression.matchEntire(q)?.destructured ?: return null
        // Echo the operands and operator. A bare pair like 20/10 can also be a date.
        if ((op == "/" || op == "-") && q.none { it.isWhitespace() || it == '=' || it == '?' }) return null
        if (',' in q && !vi) return null
        val x = BigDecimal(left.replace(',', '.'))
        val y = BigDecimal(right.replace(',', '.'))
        val result = when (op) {
            "+", "cong", "plus" -> x + y
            "-", "tru", "minus" -> x - y
            "×", "x", "*", "nhan", "times" -> x * y
            else -> {
                if (y.signum() == 0) return if (vi) "Không thể chia cho 0." else "Division by zero is undefined."
                x.divide(y, 12, RoundingMode.HALF_UP)
            }
        }
        val approximate = op in listOf("/", "÷", "chia", "divided by") && (result * y).compareTo(x) != 0
        val value = result.stripTrailingZeros().toPlainString()
        val sign = if (approximate) "≈" else "="
        return "$left $op $right $sign " + if (vi) value.replace('.', ',') else value
    }
}

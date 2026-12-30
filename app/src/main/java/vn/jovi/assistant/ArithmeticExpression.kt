package vn.jovi.assistant

import java.math.BigInteger

/** Bounded, whole expressions only. Retain exact fractions until the last operation. */
internal object ArithmeticExpression {
    private val delimiters = Regex("""[()+\-×x*÷/]| (?:cong|tru|nhan(?: voi)?|chia(?: cho)?|plus|minus|times|divided by) """)
    private val symbols = setOf("+", "−", "×", "÷")

    private fun symbol(raw: String) = when (raw.trim()) {
        "+", "cong", "plus" -> "+"
        "-", "tru", "minus" -> "−"
        "x", "*", "×", "nhan", "nhan voi", "times" -> "×"
        "/", "÷", "chia", "chia cho", "divided by" -> "÷"
        else -> raw
    }

    fun solve(text: String, vi: Boolean, show: Boolean, explicit: Boolean): String? {
        val grouped = '(' in text || ')' in text
        // Preserve compact identifiers, dates and phone numbers without an explicit math cue.
        if (!explicit && !grouped && ' ' !in text) return null
        val matches = delimiters.findAll(text).take(25).toList()
        if (matches.size !in 2..24) return null
        val tokens = mutableListOf<String>()
        var start = 0
        for (match in matches) {
            val part = text.substring(start, match.range.first).trim()
            if (part.isNotEmpty()) tokens += part
            tokens += symbol(match.value)
            start = match.range.last + 1
        }
        if (start < text.length) tokens += text.substring(start).trim()
        if (!grouped && tokens.count { it in symbols } < 2) return null
        return Parser(tokens, vi, show).calculate(grouped)
    }

    private class Fraction(val n: BigInteger, val d: BigInteger) {
        fun format(vi: Boolean): String {
            if (d.signum() == 0) return "?"
            val precise = try {
                n.toBigDecimal().divide(d.toBigDecimal())
            } catch (_: ArithmeticException) {
                val factor = n.gcd(d) * BigInteger.valueOf(d.signum().toLong())
                return (n / factor).toString() + "/" + (d / factor)
            }
            return if (vi) VietnameseQuantity.display(precise) else precise.stripTrailingZeros().toPlainString()
        }
    }

    private class Parser(val tokens: List<String>, val vi: Boolean, val show: Boolean) {
        private var index = 0
        private var operations = 0
        private var zero = false
        private val work = mutableListOf<String>()
        private val normalized = tokens.toMutableList()

        fun calculate(grouped: Boolean): String? {
            val result = expression(1) ?: return null
            if (index != tokens.size || operations < (if (grouped) 1 else 2)) return null
            if (zero) return if (vi) "Không thể chia cho 0." else "Division by zero is undefined."
            val formula = normalized.joinToString(" ").replace("( ", "(").replace(" )", ")")
            val answer = formula + " = " + result.format(vi)
            return if (!show) answer else (work + answer).joinToString("\n")
        }

        private fun operand(): Fraction? {
            val negative = tokens.getOrNull(index) == "−"
            if (negative) index++
            val token = tokens.getOrNull(index) ?: return null
            if (token == "(") {
                index++
                val inner = expression(1) ?: return null
                if (tokens.getOrNull(index++) != ")") return null
                return if (negative) Fraction(-inner.n, inner.d) else inner
            }
            val value = QuickAnswer.amount(token, vi)?.takeUnless { it.dong }?.value ?: return null
            if (negative && value.signum() < 0) return null
            normalized[index++] = if (vi) VietnameseQuantity.display(value) else value.toPlainString()
            val scaled = (if (negative) -value else value).setScale(value.scale().coerceAtLeast(0))
            return Fraction(scaled.unscaledValue(), BigInteger.TEN.pow(scaled.scale()))
        }

        // Consume multiplication and division before addition and subtraction.
        private fun expression(minPriority: Int): Fraction? {
            var left = operand() ?: return null
            while (index < tokens.size) {
                val op = tokens[index]
                val priority = when (op) {
                    "+", "−" -> 1
                    "×", "÷" -> 2
                    else -> break
                }
                if (priority < minPriority) break
                index++
                val right = expression(priority + 1) ?: return null
                operations++
                val result = when (op) {
                    "+" -> Fraction(left.n * right.d + right.n * left.d, left.d * right.d)
                    "−" -> Fraction(left.n * right.d - right.n * left.d, left.d * right.d)
                    "×" -> Fraction(left.n * right.n, left.d * right.d)
                    else -> Fraction(left.n * right.d, left.d * right.n)
                }
                if (result.d.signum() == 0) zero = true
                if (show && !zero) work += left.format(vi) + " " + op + " " + right.format(vi) + " = " + result.format(vi)
                left = result
            }
            return left
        }
    }
}

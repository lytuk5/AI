package vn.jovi.assistant

import java.math.BigDecimal

/**
 * Local calculator notation, independent of the device locale. Parse all of a
 * quantity or none of it. In particular, never delete unknown punctuation.
 */
internal object VietnameseQuantity {
    data class Amount(val value: BigDecimal, val dong: Boolean = false)

    private val money = Regex(""" ?(?:₫|dong|vnd|d)$""")
    private val shortThousands = Regex("""[0-9.,]+k""")
    private val decimal = Regex("""\d{1,15}(?:,\d{1,8})?""")
    private val thousands = Regex("""[1-9]\d{0,2}([. ])\d{3}(?:\1\d{3}){0,3}(?:,\d{1,8})?""")
    private val dottedDecimal = Regex("""\d{1,15}\.\d{1,8}""")
    private val notation = Regex("""[0-9., ]+""")
    private val wordPair = Regex(SpokenNumber.UNDER_100)
    private val digits = listOf("khong", "mot", "hai", "ba", "bon", "nam", "sau", "bay", "tam", "chin")
    private val scales = mapOf("ti" to 1_000_000_000L, "ty" to 1_000_000_000L,
        "trieu" to 1_000_000L, "nghin" to 1_000L, "ngan" to 1_000L)

    fun parse(text: String): Amount? {
        val number = text.replaceFirst(money, "")
        val negative = number.startsWith('-') || number.startsWith("am ")
        val raw = when {
            number.startsWith("am ") -> number.drop(3)
            number.startsWith('-') || number.startsWith('+') -> number.drop(1).trimStart()
            else -> number
        }
        val value = when {
            notation.matches(raw) -> literal(raw)
            shortThousands.matches(raw) -> literal(raw.dropLast(1))?.movePointRight(3)
            else -> words(raw)
        }
        if (value == null || value.precision() - value.scale() > 15) return null
        return Amount(if (negative) value.negate() else value, number != text)
    }

    // "80.000" means 80000 in Vietnamese. Also accept an ungrouped decimal
    // point when it cannot be the thousands separator, e.g. "1.25" or "0.125".
    private fun literal(s: String): BigDecimal? = when {
        decimal.matches(s) -> BigDecimal(s.replace(',', '.'))
        thousands.matches(s) -> BigDecimal(s.replace(".", "").replace(" ", "").replace(',', '.'))
        dottedDecimal.matches(s) && (s.substringBefore('.') == "0" || s.substringAfter('.').length != 3) ->
            BigDecimal(s)
        else -> null
    }

    private fun words(s: String): BigDecimal? {
        if (s.endsWith(" ruoi")) {
            // "hai triệu rưỡi" has a well-defined half-unit. "hai triệu ba"
            // could stand for 2,300,000 or 2,000,003 and must be clarified.
            val whole = s.removeSuffix(" ruoi")
            val unit = scales[whole.substringAfterLast(' ')] ?: return null
            val count = chunk(whole.substringBeforeLast(' ')) ?: return null
            return BigDecimal.valueOf(unit * count + unit / 2)
        }
        // "1,5 triệu" and "một phẩy năm triệu" scale the entire operand.
        val last = scales[s.substringAfterLast(' ')]
        val body = if (last == null) s else s.substringBeforeLast(' ')
        val suffix = BigDecimal.valueOf(last ?: 1)
        if (last != null && notation.matches(body)) return literal(body)?.multiply(suffix)
        if (" phay " in body) {
            val whole = chunk(body.substringBefore(" phay ")) ?: return null
            val after = body.substringAfter(" phay ").split(' ')
            if (after.size !in 1..8) return null
            if (after.size == 1 && after[0].all { it in '0'..'9' } && after[0].length in 1..8)
                return BigDecimal("$whole.${after[0]}").multiply(suffix)
            val fraction = StringBuilder()
            for (digit in after) {
                val n = digits.indexOf(digit)
                if (n == -1) return null
                fraction.append(n)
            }
            return BigDecimal("$whole.$fraction").multiply(suffix)
        }

        var total = 0L
        var previous = Long.MAX_VALUE
        var start = 0
        val tokens = s.split(' ')
        for ((index, token) in tokens.withIndex()) {
            val factor = scales[token] ?: continue
            if (factor >= previous) return null
            val part = chunk(tokens.subList(start, index).joinToString(" ")) ?: return null
            if (part == 0) return null
            total += part * factor
            previous = factor
            start = index + 1
        }
        if (start < tokens.size) {
            val tail = tokens.subList(start, tokens.size).joinToString(" ")
            // Do not infer omitted units, e.g. "hai triệu ba trăm".
            if (start > 0 && previous > 1000 && !tail.startsWith("khong tram ")) return null
            if (start > 0 && ' ' !in tail && !tail.matches(threeDigits)) return null
            total += chunk(tail) ?: return null
        }
        return BigDecimal.valueOf(total)
    }

    private val threeDigits = Regex("""\d{3}""")
    private val upToThree = Regex("""\d{1,3}""")
    private fun chunk(s: String): Int? {
        if (upToThree.matches(s)) return s.toInt()
        if (wordPair.matches(s)) return SpokenNumber.parse(s)
        val words = s.split(' ')
        if (words.size < 2 || words[1] != "tram") return null
        val hundred = digits.indexOf(words[0])
        if (hundred < 0) return null
        val tail = when {
            words.size == 2 -> 0
            words[2] == "linh" || words[2] == "le" ->
                if (words.size == 4) digits.indexOf(words[3]).takeIf { it > 0 } ?: return null else return null
            else -> {
                val pair = words.drop(2).joinToString(" ")
                if (!wordPair.matches(pair)) return null
                SpokenNumber.parse(pair).takeIf { it >= 10 } ?: return null
            }
        }
        return hundred * 100 + tail
    }

    // This guard is used only after matching a whole operation. Avoid turning
    // a text question, device command or date into a number-format correction.
    private val amountForm = Regex(
        """(?:[+-] ?|am )?(?:[0-9.,]+k?|khong|mot|hai|ba|bon|nam|sau|bay|tam|chin|muoi)""" +
        """(?: (?:[0-9.,]+|phay|ruoi|linh|le|khong|mot|hai|ba|bon|tu|nam|lam|sau|bay|tam|chin|muoi|tram|nghin|ngan|trieu|ti|ty))*""" +
        """(?: ?(?:₫|d|dong|vnd))?"""
    )
    fun looksNumeric(text: String) = amountForm.matches(text) && text.any { it.isLetterOrDigit() }

    fun display(x: BigDecimal, dong: Boolean = false): String {
        val raw = x.stripTrailingZeros().toPlainString().replace('.', ',')
        if (!dong) return raw
        val whole = raw.substringBefore(',').removePrefix("-")
        val grouped = whole.reversed().chunked(3).joinToString(".").reversed()
        val fraction = if (',' in raw) "," + raw.substringAfter(',') else ""
        val sign = if (x.signum() < 0) "-" else ""
        return "$sign$grouped$fraction đồng"
    }
}

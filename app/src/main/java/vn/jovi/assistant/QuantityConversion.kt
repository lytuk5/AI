package vn.jovi.assistant

import java.math.BigDecimal
import vn.jovi.assistant.VietnameseQuantity.display

/** Exact factors for elapsed time, length, mass and volume. No calendar or density guesses. */
internal object QuantityConversion {
    private class UnitDef(val dimension: String, val name: String, val factor: BigDecimal)
    private val units = buildMap {
        fun add(dimension: String, label: String, multiplier: Long, vararg aliases: String) {
            val unit = UnitDef(dimension, label, multiplier.toBigDecimal())
            for (alias in aliases) put(alias, unit)
        }
        add("time", "giây", 1, "giay", "s")
        add("time", "phút", 60, "phut", "min")
        add("time", "giờ", 3600, "gio", "tieng", "h")
        add("time", "ngày", 86400, "ngay")
        add("time", "tuần", 604800, "tuan")
        add("length", "mm", 1, "mm", "milimet", "mi li met")
        add("length", "cm", 10, "cm", "centimet", "xen ti met")
        add("length", "m", 1000, "m", "met")
        add("length", "km", 1000000, "km", "kilomet", "ki lo met", "cay so")
        add("mass", "mg", 1, "mg", "miligam")
        add("mass", "g", 1000, "g", "gam", "gram")
        add("mass", "kg", 1000000, "kg", "kilogam", "kilogram", "ki lo gam", "ky")
        add("mass", "tấn", 1000000000, "tan")
        add("volume", "ml", 1, "ml", "mililit", "mi li lit")
        add("volume", "lít", 1000, "lit", "l")
    }
    private val unitNames = units.keys.joinToString("|")
    private val question = Regex(
        """(?:doi )?(.+?) (?:(?:bang|la|co|doi (?:ra|sang)|tuong duong|ra|sang) )?(?:(?:bao nhieu|may) )?($unitNames)"""
    )
    private val quantity = Regex(
        """(.+?)(?: |(?<=\d))($unitNames)(?: (ruoi)| (.+?)(?: |(?<=\d))($unitNames))?"""
    )
    private val lead = Regex("""^(?:giai thich(?: cach (?:doi|tinh)| tung buoc)?|tinh(?: giup (?:toi|minh))?) """)
    private val nextUnit = Regex("""(?:vay )?(?:con |doi (?:ra|sang) |tinh (?:ra|bang) )($unitNames)(?: thi sao)?""")

    private fun key(question: String): String = CommandParser.foldAccents(CommandParser.command(question))
    fun needsSource(key: String) = nextUnit.matches(key)
    private fun parse(raw: String): MatchResult? {
        if (raw.length !in 1..160) return null
        val text = key(raw).replaceFirst(lead, "")
        val match = question.matchEntire(text) ?: return null
        // Do not convert an isolated compound measurement or a list of units.
        if (text == match.groupValues[1] + " " + match.groupValues[2]) return null
        return match
    }

    fun followUp(question: String, prior: String): String? {
        val target = nextUnit.matchEntire(key(question))?.groupValues?.get(1) ?: return null
        val original = parse(prior)?.groupValues?.get(1) ?: return null
        return "$original doi sang $target"
    }

    fun solve(raw: String, steps: Boolean = false): String? {
        val (input, target) = parse(raw)?.destructured ?: return null
        val (first, source, half, second, smaller) = quantity.matchEntire(input)?.destructured ?: return null
        val a = VietnameseQuantity.parse(first)?.takeUnless { it.dong }?.value ?: return null
        val from = units.getValue(source)
        val to = units.getValue(target)
        if (from.dimension != to.dimension) return "Hai đơn vị khác loại. Bạn muốn đổi giữa những đơn vị nào cùng loại?"
        var total = a * from.factor
        var label = display(a) + " " + from.name
        val multiplier = from.factor.stripTrailingZeros().toPlainString()
        var work = display(a) + " × " + multiplier
        if (half.isNotEmpty() || second.isNotEmpty()) {
            if (a.signum() < 0 || a.stripTrailingZeros().scale() > 0) return null
            if (half.isNotEmpty()) {
                label += " rưỡi"
                total += from.factor * BigDecimal("0.5")
                work = display(a + BigDecimal("0.5")) + " × " + multiplier
            } else {
                val less = units.getValue(smaller)
                if (less.dimension != from.dimension || less.factor >= from.factor) return null
                val b = VietnameseQuantity.parse(second)?.takeUnless { it.dong }?.value ?: return null
                if (b.signum() < 0) return null
                total += b * less.factor
                label += " " + display(b) + " " + less.name
                work += " + " + display(b) + " × " + display(less.factor)
            }
        }
        val (sign, result) = QuickAnswer.divide(total, to.factor)
        val answer = "$label $sign " + display(result) + " " + to.name
        if (!steps && !key(raw).startsWith("giai thich ")) return answer
        val base = units.values.first { it.dimension == from.dimension && it.factor == BigDecimal.ONE }.name
        val division = if (to.factor == BigDecimal.ONE) "" else
            "\n" + display(total) + " ÷ " + display(to.factor) + " $sign " + display(result) + " " + to.name
        return "$work = " + display(total) + " " + base + division + "\n" + answer
    }
}

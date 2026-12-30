package vn.jovi.assistant

import java.math.BigDecimal
import vn.jovi.assistant.VietnameseQuantity.display

/** Uniform motion and elapsed time. No destination, traffic estimate or clock lookup. */
internal object TripCalculation {
    private const val KM = "(?:km|kilomet|ki lo met|cay so)"
    private const val KPH = "$KM(?: ?/ ?| (?:tren|mot|moi) )(?:h|gio)"
    private const val TRAVELLER = "(?:(?:(?:mot|chiec) )?(?:xe(?: may| dap| hoi| o to)?|o to|tau|toi|minh|em) )?"
    private const val SPEED = "(?:van toc|toc do)(?: trung binh)?"
    private const val HOW_MANY = "(?:bao nhieu|may)"
    private val lead = Regex("^(?:neu )?$TRAVELLER(?:(?:di|chay|di chuyen)(?: duoc)? )?")
    private val askTime = Regex(" (?:thi )?(?:di )?(?:can |mat |het |trong )?(bao lau|$HOW_MANY (?:gio|tieng|phut|giay))$")
    private val askSpeed = Regex(" (?:thi )?(?:hoi )?(?:$SPEED (?:cua xe )?(?:la )?)?$HOW_MANY $KPH$" +
            "| (?:thi )?(?:hoi )?$SPEED (?:cua xe )?(?:la )?bao nhieu$")
    private val askDistance = Regex(" (?:thi )?(?:hoi )?(?:xe )?(?:(?:di |chay )?duoc |di |chay |quang duong (?:la )?)?$HOW_MANY $KM$")
    private val distance = Regex("^(?:quang duong )?(.+?) ?$KM(?= |$)")
    private val speed = Regex("^(?:voi )?(?:$SPEED (?:la )?)?(.+?) ?$KPH(?= |$)")
    private val duration = Regex("""(?:(?:trong|mat|het) )?(.+?) ?(gio|tieng|h|phut|giay)(?: (ruoi)| (.+?) ?phut)?""")
    private val movement = Regex("^(?:de )?(?:di|chay) (?:duoc )?")
    private val firstDuration = Regex("""^(.+?) voi (.+)$""")
    private const val CLOCK = """(\d{1,2})(?::(\d{2})| ?(?:gio|h)(?: ?(\d{1,2})(?: ?phut)?)?)"""
    private val interval = Regex("(?:tu )?$CLOCK (?:den|toi) $CLOCK( hom sau)? (?:la |cach nhau )?(bao lau|$HOW_MANY (?:gio|tieng|phut|giay))")
    private const val INVALID = "Bạn kiểm tra lại số liệu nhé. Quãng đường không được âm, thời gian và tốc độ phải lớn hơn 0."
    private val hour = 3600.toBigDecimal()
    private val minute = 60.toBigDecimal()

    private fun number(text: String) = VietnameseQuantity.parse(text)?.takeUnless { it.dong }?.value

    private fun seconds(text: String): BigDecimal? {
        val (first, unit, half, minutes) = duration.matchEntire(text)?.destructured ?: return null
        val n = number(first) ?: return null
        val factor = when (unit) {
            "giay" -> BigDecimal.ONE
            "phut" -> minute
            else -> hour
        }
        if (half.isEmpty() && minutes.isEmpty()) return n * factor
        if (n.stripTrailingZeros().scale() > 0 || n.signum() < 0) return null
        if (half.isNotEmpty()) return (n + BigDecimal("0.5")) * factor
        val rest = number(minutes) ?: return null
        if (factor != hour || rest.signum() < 0 || rest >= minute) return null
        return n * hour + rest * minute
    }

    // Work in seconds, rounding only once at the requested unit.
    private fun elapsed(numerator: BigDecimal, denominator: BigDecimal, query: String): String {
        val (factor, label) = when (query.substringAfterLast(' ')) {
            "phut" -> minute to "phút"
            "gio", "tieng" -> hour to "giờ"
            else -> BigDecimal.ONE to "giây"
        }
        val (sign, n) = QuickAnswer.divide(numerator, denominator * factor)
        if (query != "bao lau" || n < minute) return "$sign ${display(n)} $label"
        val hours = n.divideToIntegralValue(hour)
        val minutes = n.remainder(hour).divideToIntegralValue(minute)
        val seconds = n.remainder(minute)
        val parts = listOf(hours to "giờ", minutes to "phút", seconds to "giây")
            .filter { it.first.signum() != 0 }.joinToString(" ") { "${display(it.first)} ${it.second}" }
        return "$sign $parts"
    }

    private fun clock(m: MatchResult, steps: Boolean): String {
        val g = m.groupValues
        fun time(i: Int): Int {
            val h = g[i].toInt()
            val min = (g[i + 1] + g[i + 2]).toIntOrNull() ?: 0
            return if (h < 24 && min < 60) h * 60 + min else -1
        }
        val start = time(1)
        val end = time(4)
        if (start < 0 || end < 0) return "Bạn kiểm tra lại giờ từ 0 đến 23 và phút từ 0 đến 59 nhé."
        if (end < start && g[7].isEmpty()) return "Giờ kết thúc sớm hơn giờ bắt đầu. Bạn muốn tính đến hôm sau phải không?"
        val endMinutes = end + if (g[7].isEmpty()) 0 else 1440
        val delta = endMinutes - start
        val explanation = if (steps) "$endMinutes − $start = $delta phút.\n" else ""
        return explanation + "Thời gian " + elapsed(delta.toBigDecimal() * minute, BigDecimal.ONE, g[8])
    }

    fun solve(q: String, steps: Boolean): String? {
        interval.matchEntire(q)?.let { return clock(it, steps) }
        val time = askTime.find(q)
        val velocity = askSpeed.find(q)
        val query = time ?: velocity ?: askDistance.find(q) ?: return null
        var input = q.take(query.range.first).replaceFirst(lead, "")
        // “Trong hai giờ với tốc độ…” and “với tốc độ… trong hai giờ”.
        firstDuration.matchEntire(input)?.let {
            val (start, end) = it.destructured
            if (seconds(start) != null) input = "$end $start"
        }
        // Speed must be tried before distance so “km trên giờ” remains a single unit.
        fun take(pattern: Regex): BigDecimal? {
            val m = pattern.find(input) ?: return null
            val value = number(m.groupValues[1]) ?: return null
            input = input.drop(m.value.length).trimStart()
            return value
        }
        val vFirst = take(speed)
        if (vFirst != null) input = input.replaceFirst(movement, "")
        val km = take(distance)
        val kph = vFirst ?: take(speed)
        val secs = if (input.isEmpty()) null else seconds(input) ?: return null
        if (km == null && kph == null) return null
        if (km != null && km.signum() < 0 || kph != null && kph.signum() <= 0 ||
                secs != null && secs.signum() <= 0) return INVALID
        if (time != null) {
            if (secs != null) return null
            if (km == null) return "Bạn muốn đi quãng đường dài bao nhiêu km?"
            if (kph == null) return "Bạn cho biết tốc độ trung bình bao nhiêu km/h để tính thời gian nhé."
            val hint = if (steps) "Lấy quãng đường chia cho tốc độ trung bình.\n" else ""
            return "$hint${display(km)} km ÷ ${display(kph)} km/h " + elapsed(km * hour, kph, query.groupValues[1])
        }
        if (secs == null) return if (km == null || kph == null)
            "Bạn cho biết thời gian di chuyển để tính tiếp nhé." else null
        val needSpeed = velocity != null
        if (needSpeed && kph != null || !needSpeed && km != null) return null
        val x = (if (needSpeed) km else kph) ?: return null
        val (sign, result) = if (needSpeed) QuickAnswer.divide(x * hour, secs) else QuickAnswer.divide(x * secs, hour)
        val hint = if (steps) "Đổi thời gian ra giờ bằng cách chia số giây cho 3600.\n" else ""
        val s = "${display(secs)} ÷ 3600"
        val work = if (needSpeed) "${display(x)} ÷ ($s)" else "${display(x)} × ($s)"
        val unit = if (needSpeed) "km/h" else "km"
        return "$hint$work $sign ${display(result)} $unit"
    }
}

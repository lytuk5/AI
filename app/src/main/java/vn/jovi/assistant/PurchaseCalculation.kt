package vn.jovi.assistant

import java.math.BigDecimal
import vn.jovi.assistant.VietnameseQuantity.display

/** A complete, explicitly priced bill. Never look up prices or infer an exchange rate. */
internal object PurchaseCalculation {
    private const val BUYER = "(?:toi|minh|em|lan|an|nam)"
    private const val MEASURE = "(?:kg|ki lo gam|ky|lit)"
    private const val UNIT = "(?:$MEASURE|cai|chiec|cay|qua|trai|vien|cuon|quyen|ly|coc|goi|hop|chai|phan|suat|doi)"
    private const val ITEM = "(?:ca phe|tra sua|tra|nuoc(?: suoi)?|sua|but(?: chi| bi)?|sach|vo|banh(?: mi)?|keo|com|ao|quan|giay|ve|tao|cam|gao|thit|ca|trung|hang|mon)"
    private const val PRODUCT = "(?:$UNIT(?: $ITEM)?|$ITEM)"
    private const val NUMBER = """(?:[+-]?\d[\d.,]*|[a-z]+)(?: (?:\d[\d.,]*|[a-z]+)){0,12}?"""
    private val item = Regex("($NUMBER) ($PRODUCT)(?: (.*))?")
    private val measure = Regex(MEASURE)
    private val before = Regex("moi ($PRODUCT) (?:co )?(?:gia |la |het )?(.+)")
    private val after = Regex("(?:gia |la )?(.+?)(?: ?/ ?| (?:mot|moi|1) )($PRODUCT)")
    private val marker = Regex("""(?:\dk|nghin|ngan|trieu|ty|ti)(?: ruoi)?$""")
    private val buyer = Regex("^(?:neu )?(?:($BUYER) )?(?:da )?")
    private val budget = Regex("^co (.+?) (?:roi |va )?(?=mua )")
    private val question = Regex(
        " (?:thi |vay |hoi )?(?:($BUYER) )?(?:tong(?: cong)? |tat ca |ca thay )?" +
        "(?:moi (nguoi|ban) )?(?:(?:phai |can )?(?:tra lai|duoc tra lai|duoc thoi lai|thoi lai|con lai|con|tra|thanh toan|het|la|dong) )?" +
        "(?:het )?bao nhieu(?: (?:tien|dong))?$"
    )
    private val refund = Regex("""\b(?:tra lai|thoi lai|con lai|con)\b""")
    private val paid = Regex(" (?:roi )?(?:($BUYER) )?(?:dua|tra bang) (.+)$")
    private val split = Regex(" chia (?:deu )?(?:cho )?(.+?) (?:nguoi|ban)$")
    private val shipping = Regex(" (?:roi |va )?(?:cong )?(?:them )?(?:phi ship|phi van chuyen|tien ship|ship) (.+)$")
    private val shippingAfter = Regex(" (?:roi |va )?(?:cong them |cong |them )(.+?) (?:phi ship|phi van chuyen|tien ship)$")
    private val discount = Regex(" ((?:ca don|ca hoa don) )?(?:duoc )?giam (?:gia )?(.+?) *(?:%| phan tram)(?= |$)")
    private val join = Regex(" va (?:mua )?")
    private val joinedMeasure = Regex("""(?<=\d)(?=kg |lit )""")
    private const val INVALID = "Bạn kiểm tra lại số lượng, đơn giá và mức giảm từ 0% đến 100% nhé."
    private const val NEED_PRICE = "Bạn cho biết đơn giá bằng đồng cho từng món nhé."
    private const val AMBIGUOUS = "Đây là giá mỗi món hay giá của cả nhóm? Bạn ghi rõ đơn giá từng món nhé."
    private val classifiers = mapOf(
        "but" to setOf("cay", "chiec"), "sach" to setOf("quyen", "cuon"), "vo" to setOf("quyen", "cuon"),
        "banh" to setOf("cai", "chiec"), "ao" to setOf("cai", "chiec"), "quan" to setOf("cai", "chiec")
    )

    private fun money(x: BigDecimal) = display(x, dong = true)
    private fun amount(text: String) = VietnameseQuantity.parse(text)?.takeUnless { it.dong }?.value
    private fun price(text: String): BigDecimal? {
        val n = VietnameseQuantity.parse(text) ?: return null
        return n.value.takeIf { n.dong || marker.containsMatchIn(text) }
    }

    // A discount revision must leave all other quantities and the original question intact.
    fun revise(q: String, rate: String): String? {
        val d = discount.find(q) ?: return null
        if (solve(q, false) == null || d.next() != null) return null
        return q.replaceRange(d.range, " ${d.groupValues[1]}giam $rate%")
    }

    fun solve(q: String, steps: Boolean): String? {
        val ask = question.find(q) ?: return null
        val prefix = buyer.find(q) ?: return null
        val person = prefix.groupValues[1]
        if (ask.groupValues[1].isNotEmpty() && person != ask.groupValues[1]) return null
        var body = q.take(ask.range.first).drop(prefix.value.length).replace(joinedMeasure, " ")
        val cash = budget.find(body)
        val available = cash?.let { price(it.groupValues[1]) ?: return null }
        if (cash != null) body = body.drop(cash.value.length)
        val payment = paid.find(body)
        val tender = payment?.let {
            if (it.groupValues[1].isNotEmpty() && person != it.groupValues[1]) return null
            price(it.groupValues[2]) ?: return null
        }
        if (payment != null) body = body.take(payment.range.first)
        val divide = split.find(body)
        val people = divide?.let { amount(it.groupValues[1]) ?: return null }
        if (divide != null) body = body.take(divide.range.first)
        val delivery = shipping.find(body) ?: shippingAfter.find(body)
        val fee = delivery?.let { price(it.groupValues[1]) ?: return null }
        if (delivery != null) body = body.take(delivery.range.first)
        val off = discount.find(body)
        val percent = off?.let { amount(it.groupValues[2]) ?: return null }
        if (off != null) {
            if (off.range.last != body.lastIndex) return null
            body = body.take(off.range.first)
        }
        if (available != null && tender != null) return null
        val funds = available ?: tender
        if (people != null && funds != null || ask.groupValues[2].isNotEmpty() != (people != null)) return null
        val change = refund.containsMatchIn(ask.value)
        if (!change && funds != null) return null
        if (change && funds == null && (percent == null || "lai" in ask.value)) return null

        val lines = mutableListOf<String>()
        var total = BigDecimal.ZERO
        if (body.startsWith("hoa don ")) {
            total = price(body.removePrefix("hoa don ").removePrefix("la ")) ?: return null
        } else {
            val buying = body.startsWith("mua ")
            val items = body.removePrefix("mua ").split(join)
            if (items.size > 5 || !buying && !body.startsWith("mot ") && !body.startsWith("1 ")) return null
            var problem: String? = null
            for (entry in items) {
                val (quantity, product, detail) = item.matchEntire(entry)?.destructured ?: return null
                val count = amount(quantity) ?: return null
                val unit = product.substringBefore(' ')
                val each = before.matchEntire(detail)
                val suffix = after.matchEntire(detail)
                val label = each?.groupValues?.get(1) ?: suffix?.groupValues?.get(2)
                if (label != null && label != unit && label != product && label !in classifiers[product].orEmpty()) return null
                val rawPrice = each?.groupValues?.get(2) ?: suffix?.groupValues?.get(1)
                    ?: detail.removePrefix("co ").removePrefix("gia ")
                // Validate every line before issuing a correction. An unsupported clause
                // later in the question must not be mistaken for part of the bill.
                val cost = price(rawPrice)
                if (cost == null) {
                    if (rawPrice.isNotEmpty() && !VietnameseQuantity.looksNumeric(rawPrice)) return null
                    problem = NEED_PRICE
                    continue
                }
                if (count.signum() <= 0 || cost.signum() < 0 || count.stripTrailingZeros().scale() > 0 && !measure.matches(unit))
                    problem = INVALID
                if (label == null && count.compareTo(BigDecimal.ONE) != 0) problem = AMBIGUOUS
                val line = count * cost
                lines += "${display(count)} × ${money(cost)} = ${money(line)}"
                total += line
            }
            if (problem != null) return problem
            if (items.size > 1 && off != null && off.groupValues[1].isEmpty())
                return "Mức giảm áp dụng cho cả đơn hay chỉ món cuối? Bạn ghi rõ phạm vi giảm giá nhé."
            if (items.size > 1) lines += "Cộng tiền các món được ${money(total)}."
        }
        if (total.signum() < 0 || fee != null && fee.signum() < 0 || funds != null && funds.signum() < 0) return INVALID
        if (percent != null) {
            if (percent.signum() < 0 || percent > BigDecimal("100")) return INVALID
            val saving = (total * percent).movePointLeft(2)
            lines += "${display(percent)}% × ${money(total)} = ${money(saving)}"
            lines += "${money(total)} − ${money(saving)} = ${money(total - saving)}"
            total -= saving
        }
        if (fee != null) {
            lines += "${money(total)} + ${money(fee)} = ${money(total + fee)}"
            total += fee
        }
        val answer = when {
            funds != null -> {
                val diff = funds - total
                lines += "${money(funds)} − ${money(total)} = ${money(diff)}"
                if (diff.signum() < 0) "Còn thiếu ${money(diff.abs())}." else "Còn lại ${money(diff)}."
            }
            people != null -> {
                if (people.signum() <= 0 || people.stripTrailingZeros().scale() > 0)
                    return "Bạn cho biết số người là số nguyên lớn hơn 0 nhé."
                val (part, rest) = total.divideAndRemainder(people)
                lines += "${money(total)} ÷ ${display(people)} = ${money(part)}, dư ${money(rest)}."
                "Mỗi người trả ${money(part)}." + if (rest.signum() != 0) " Còn ${money(rest)} cần chia thêm." else ""
            }
            else -> "Tổng cộng ${money(total)}."
        }
        return if (steps && lines.isNotEmpty()) lines.joinToString("\n", postfix = "\n$answer") else answer
    }
}

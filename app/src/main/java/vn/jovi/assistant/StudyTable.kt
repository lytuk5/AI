package vn.jovi.assistant

/** Turn a delimited file into one searchable paragraph per record. Never evaluate formulas. */
internal object StudyTable {
    private const val MAX_COLUMNS = 256
    private val headings = setOf(
        "name", "city", "id", "date", "item", "product", "quantity", "price", "email",
        "student", "subject", "score", "amount", "total", "description", "status", "notes",
        "stt", "tên", "họ tên", "họ và tên", "thành phố", "địa chỉ", "mã", "ngày", "số lượng",
        "tên hàng", "sản phẩm", "đơn giá", "môn học", "điểm", "số tiền", "tổng", "ghi chú", "mssv"
    )

    private fun likelyHeader(first: List<String>, next: List<String>): Boolean {
        val names = first.map { it.lowercase() }
        if (names.any { it.isNotEmpty() && (it.length > 64 || it.none(Char::isLetter)) }) return false
        return names.any { it in headings } || next.indices.any { i ->
            val value = next[i].trimStart('+', '-', '₫', '$')
            value.firstOrNull()?.isDigit() == true && names[i].isNotEmpty() && names[i].none(Char::isDigit)
        }
    }

    private fun delimiter(text: String): Char {
        var quoted = false
        var commas = 0
        var semicolons = 0
        for (c in text) {
            when (c) {
                '"' -> quoted = !quoted
                ';' -> if (!quoted) semicolons++
                ',' -> if (!quoted) commas++
                '\r', '\n' -> if (!quoted && commas + semicolons > 0) break
            }
        }
        return if (semicolons > commas) ';' else ','
    }

    fun read(text: String, tsv: Boolean, vi: Boolean, clipped: Boolean): StudySource {
        require(text.length <= StudyText.LIMIT)
        if (Thread.currentThread().isInterrupted) throw InterruptedException()
        var start = 0
        val separator = when {
            tsv -> '\t'
            text.startsWith("sep=", ignoreCase = true) && text.length >= 6 &&
                text[4] in ",;" && text[5] in "\r\n" -> {
                start = 6
                text[4]
            }
            else -> delimiter(text)
        }
        val output = StringBuilder()
        var first: List<String>? = null
        var columns: List<String>? = null
        var count = 0
        var partial = clipped
        var full = false

        fun emit(row: List<String>) {
            if (full) return
            val offset = output.length
            output.append(if (vi) "Dòng " else "Row ").append(count + 1).append(" · ")
            for ((index, cell) in row.withIndex()) {
                if (index > 0) output.append(" | ")
                val label = columns?.get(index)
                if (label.isNullOrEmpty()) output.append(if (vi) "Cột " else "Column ").append(index + 1)
                else output.append(label)
                output.append(": ").append(cell.ifEmpty { if (vi) "(trống)" else "(empty)" })
                if (output.length >= StudyText.LIMIT) {
                    // Never present half of a row as a complete set of values.
                    output.setLength(offset)
                    full = true
                    partial = true
                    return
                }
            }
            output.append('\n')
            count++
        }

        val row = ArrayList<String>()
        val value = StringBuilder()
        fun endCell() {
            if (row.size >= MAX_COLUMNS) throw StudyLimit()
            row.add(value.toString().trim())
            value.setLength(0)
        }
        fun endRow() {
            endCell()
            if (row.size != 1 || row[0].isNotEmpty()) {
                val candidate = first
                if (candidate == null) first = row.toList()
                else {
                    require(row.size == candidate.size)
                    if (columns == null) {
                        val header = likelyHeader(candidate, row)
                        val duplicates = candidate.groupingBy { it.lowercase() }.eachCount()
                        columns = candidate.mapIndexed { index, name ->
                            when {
                                !header || name.isEmpty() -> ""
                                duplicates.getValue(name.lowercase()) > 1 -> name + " (" + (index + 1) + ")"
                                else -> name
                            }
                        }
                        if (!header) emit(candidate)
                    }
                    emit(row)
                }
            }
            row.clear()
        }

        var i = start
        var quoted = false
        var closed = false
        while (i < text.length) {
            if (Thread.currentThread().isInterrupted) throw InterruptedException()
            val c = text[i++]
            val newline = c == '\r' || c == '\n'
            if (c == '\r' && text.getOrNull(i) == '\n') i++
            when {
                quoted && c == '"' -> {
                    if (text.getOrNull(i) == '"') {
                        value.append('"')
                        i++
                    } else {
                        quoted = false
                        closed = true
                    }
                }
                quoted -> value.append(if (newline) ' ' else c)
                newline -> {
                    endRow()
                    closed = false
                }
                c == separator -> {
                    endCell()
                    closed = false
                }
                closed -> require(c == ' ' || c == '\t')
                c == '"' -> {
                    require(value.isEmpty())
                    quoted = true
                }
                else -> value.append(c)
            }
        }
        if (!clipped) {
            require(!quoted)
            endRow()
        }
        if (columns == null) first?.let { emit(it) }
        if (count == 0 && partial) throw StudyLimit()
        return StudySource(output.toString().trimEnd(), truncated = partial)
    }
}

package vn.jovi.assistant

import java.text.Normalizer
import java.util.Locale

internal data class Digest(
    val highlights: List<String>,
    val followUps: List<String>,
    val questions: List<String>,
    val filtered: Boolean
)

/** Select source excerpts only. Neither names nor instructions are supplied by a model. */
internal object ConversationDigest {
    private enum class Kind { TOPIC, TASK, QUESTION }
    private data class Excerpt(val order: Int, val kind: Kind, val text: String, val score: Int, val id: String)
    private val speaker = Regex("""^((?:\[[^]]{1,32}] *)?[\p{L}][\p{L}\p{M}\d ._'-]{0,39}(?<!\d): *)""")
    private val separators = Regex("""[^\p{L}\p{N}]+""")
    private val codeOnly = Regex("""(?:\p{Nd}[\s.-]*){4,}""")
    private val credentialPrompt = Regex(
        """\b(?:otp|password|passcode|mat khau|ma xac nhan|ma xac thuc|ma pin|verification code)(?: is| la)?[ :.?]*$"""
    )
    private val chatter = Regex(
        "(?:(?:xin )?chao(?: ban| moi nguoi| ca nha| ca nhom)?|alo|hello(?: everyone)?|hi(?: all)?|hey|" +
            "ok(?:ay| nhe| roi)?|cam on(?: ban| nhe)?|thanks?(?: you)?|uh|uhm|vang|da|ua|um|yeah|yes|a|u|o)"
    )
    private val decision = marker("chot|thong nhat|quyet dinh|ket luan|xac nhan|decided|decision|agreed|confirmed")
    private const val SPOKEN_HOUR = "(?:(?:mot|hai|ba|bon|nam|sau|bay|tam|chin|muoi|muoi mot|muoi hai) gio|" +
        "(?:one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve) (?:o clock|am|pm))"
    private val time = marker(SPOKEN_HOUR + "|" +
        """\d{1,2}(?:h\d{0,2}| gio| ?[ap]m)|hom nay|ngay mai|chieu mai|sang mai|toi mai|""" +
        "thu (?:hai|ba|tu|nam|sau|bay|[2-7])|chu nhat|tuan sau|han cuoi|deadline|today|tomorrow|" +
        "monday|tuesday|wednesday|thursday|friday|saturday|sunday|next week")
    private val dateOrClock = Regex("""\b\d{1,2}[:/.-]\d{1,2}\b""")
    private val action = marker("se|can phai|can gui|can nop|nho|phu trach|dam nhan|phan cong|han nop|" +
        "hay gui|vui long|gui truoc|gui lai|chuan bi|nop bai|hoan thanh truoc|viec can lam|" +
        "will|i ll|we ll|must|need to|needs to|please|assigned to|action item|follow up|to do|todo|due by")
    private val negative = marker("khong|dung gui|dung nop|dung lam|huy bo|khoi|chua|dung doi|dung huy|dung chuyen|dung lui|" +
        "not|don t|won t|never|already|done|completed|cancelled|canceled|no longer|haven t|hasn t")
    private val question = marker("khi nao|bao gio|may gio|o dau|ai se|ai phu trach|ai lam|ai gui|ai nhan|" +
        "duoc khong|hay chua|ra sao|the nao|bao nhieu|what time|who will|who is|when is|where is|can you|" +
        "could you|how do we|what about|who can|when will|where will")
    private val questionEnd = Regex("""\b(?:chua|khong nhi|phai khong|duoc khong|xong chua|nhi|dung khong)$""")
    private val questionStart = Regex("""^(?:have you|did you|are we|will you|shall we|is the|has the|can we|could we)\b""")
    private val tentative = marker("hay la|hay minh|tinh doi|du tinh|chua chot|chua chac|neu|gia su|co the|du kien|de xuat|du dinh|chac la|co le|if|may be|may have|might|would|" +
        "maybe|perhaps|possibly|propose|should|suggest|thinking of")
    private val meeting = marker("hop|meeting|meet|lich hen|appointment")
    private val rescheduled = marker("chot lai|doi lich|doi sang|doi gio|doi lai|doi cuoc hop|doi buoi hop|doi gio hop|" +
        "doi thoi gian|doi hop|doi ngay|doi qua|chuyen sang|chuyen qua|lui lich|lui sang|doi den|lui den|" +
        "doi buoi hen|doi lich hen|doi gio hen|doi thoi diem|hoan lich|hoan hop|hoan cuoc hop|huy lich|huy hop|huy buoi hop|huy cuoc hop|khong hop nua|" +
        "rescheduled|postponed|cancelled|canceled|moved to|moved from|moved the meeting|called off")
    private val completed = marker("da (?:gui|nop|lam|hoan thanh|xong|chuan bi|dat|dat xong|xu ly)|" +
        "xong roi|gui xong|nop xong|gui roi|nop roi|lam xong|chuan bi xong|hoan thanh roi|" +
        "already|sent|submitted|prepared|booked|finished|completed|done")
    private val withdrawn = marker("(?:khong can|khoi|dung|huy viec) (?:gui|nop|lam|chuan bi|dat|xu ly|viet)|" +
        "(?:no need to|no longer need to|do not|don t) (?:send|submit|prepare|book|write|finish|complete)")
    private val incomplete = marker("chua|khong|not|haven t|hasn t|never|will be|to be|will have|won t|isn t|wasn t")
    private val negatedUpdate = marker("(?:khong|dung|chua)(?: co| nen| duoc| can| muon)? (?:doi|chuyen|lui|huy|hoan)|chua|not|never|won t|don t|isn t|hasn t|shouldn t|mustn t")
    private val taskVerb = marker("gui|nop|lam|chuan bi|dat|xu ly|viet|send|sent|submit|submitted|prepare|prepared|" +
        "book|booked|write|finish|finished|complete|completed")
    private val taskTail = marker("truoc|sau khi|trong ngay|xong|roi|nua|giup|nhe|nha|by|before|already|please|anymore")
    private val meetingTail = marker("luc|tu|sang|chieu|toi|vao|ngay|mai|tai|phong|lan nay|doi|bi|da|se|chuyen|" +
        "lui|huy|hoan|nua|at|from|is|was|on|in|to|has|will|moved|rescheduled|postponed|cancelled|canceled")
    private val firstPerson = Regex("""^(?:minh|toi|em|anh|chi|i|we)\b""")
    private val anonymous = setOf("da", "dung", "khong", "khoi", "no", "do", "don", "please", "already", "vui", "hay")
    private val implicitDate = Regex(
        """^(?:chot lai|doi lich|doi gio|doi sang|doi qua|chuyen sang|chuyen qua|lui sang|lui den|rescheduled|postponed|moved) """ +
            """(?:(?:sang|qua|den|luc|to|for) )?(?:$SPOKEN_HOUR\b|\d{1,2}(?:h\d{0,2}| gio| ?[ap]m| \d{2})\b|hom nay\b|mai\b|ngay mai\b|thu\b|chieu\b|sang\b|""" +
            """tomorrow\b|monday\b|tuesday\b|wednesday\b|thursday\b|friday\b|saturday\b|sunday\b)"""
    )
    private val leadingArticle = Regex("""^(?:the |a |an |viec )""")

    private fun marker(options: String) = Regex("""\b(?:$options)\b""")

    // A short context window avoids collapsing separate conversations that happen to share a verb.
    private data class Reference(val index: Int, val target: String, val owner: String)
    private class Recency {
        private val recent = ArrayDeque<Reference>()
        fun link(current: Reference, replace: Boolean, allowImplicit: Boolean, keep: Boolean = true): Int? {
            while (recent.isNotEmpty() && current.index - recent.first().index > 12) recent.removeFirst()
            val previous = if (!replace) null else recent.singleOrNull {
                (current.target == it.target || allowImplicit && current.target.isEmpty()) &&
                    (current.owner.isEmpty() || current.owner == it.owner)
            }
            if (previous != null) recent.remove(previous)
            if (keep) recent.addLast(current.copy(target = current.target.ifEmpty { previous?.target.orEmpty() }))
            return previous?.index
        }
    }

    private fun subject(value: String, stop: Regex): String {
        val end = minOf(stop.find(value)?.range?.first ?: value.length,
            time.find(value)?.range?.first ?: value.length)
        return value.take(end).trim().replace(leadingArticle, "")
    }

    // Verb and complete object must agree. Avoid matching just "report" against "report for HR".
    private fun taskReference(index: Int, value: String, label: String): Reference? {
        val verb = taskVerb.find(value) ?: return null
        val tail = value.substring(verb.range.last + 1).trim().removePrefix("xong ")
        val objectText = subject(tail, taskTail)
        if (objectText.isBlank()) return null
        val verbKey = when (verb.value) {
            "sent" -> "send"
            "submitted" -> "submit"
            "prepared" -> "prepare"
            "booked" -> "book"
            "finished" -> "finish"
            "completed" -> "complete"
            else -> verb.value
        }
        val prefix = value.take(verb.range.first).trim()
        val owner = when {
            firstPerson.containsMatchIn(prefix) || prefix.isEmpty() || prefix == "da" -> label
            else -> prefix.substringBefore(' ').takeUnless {
                it in anonymous
            }.orEmpty()
        }
        return Reference(index, "$verbKey $objectText", owner)
    }

    fun summarize(text: String): Digest {
        if (text.length > StudyText.LIMIT) return Digest(emptyList(), emptyList(), emptyList(), true)
        val excerpts = mutableListOf<Excerpt>()
        val seen = mutableSetOf<String>()
        val superseded = mutableSetOf<Int>()
        val appointments = Recency()
        val tasks = Recency()
        var filtered = false
        var hideReply = false
        for (row in text.lineSequence()) {
            if (Thread.currentThread().isInterrupted) throw InterruptedException()
            val line = Normalizer.normalize(row.trim(), Normalizer.Form.NFC)
            if (line.isBlank()) continue
            // Check before splitting, so a password or code cannot escape its label at a sentence break.
            val unsafe = protectedLine(line)
            val skip = hideReply || unsafe
            hideReply = unsafe && credentialPrompt.containsMatchIn(
                CommandParser.foldAccents(line.takeLast(100).lowercase(Locale.ROOT))
            )
            if (skip) {
                filtered = true
                continue
            }
            val label = speaker.find(line)?.value.orEmpty()
            val name = label.substringAfterLast(']').trim().removeSuffix(":").lowercase(Locale.ROOT)
            val body = line.substring(label.length)
            for (part in StudyText.sentences(body, 240)) {
                val lower = part.lowercase(Locale.ROOT)
                val key = separators.replace(lower, " ").trim()
                val folded = CommandParser.foldAccents(key)
                if (key.isEmpty() || chatter.matches(folded)) continue
                val asking = '?' in part || question.containsMatchIn(folded) ||
                    questionStart.containsMatchIn(folded) || questionEnd.containsMatchIn(folded)
                val id = "$name:$asking:$key"
                if (id in seen) continue
                val quote = label + part
                if (codeOnly.matches(part) || MessagePrivacy.protectedText(quote)) {
                    filtered = true
                    continue
                }
                val decided = decision.containsMatchIn(folded)
                val dated = time.containsMatchIn(folded) || dateOrClock.containsMatchIn(part) || implicitDate.containsMatchIn(folded)
                val moved = (rescheduled.containsMatchIn(folded) || implicitDate.containsMatchIn(folded)) &&
                    !negatedUpdate.containsMatchIn(folded)
                val revoked = withdrawn.containsMatchIn(folded)
                val denied = negative.containsMatchIn(folded)
                val uncertain = folded.startsWith("lieu ") || tentative.containsMatchIn(folded)
                val finished = completed.containsMatchIn(folded) &&
                    !incomplete.containsMatchIn(folded)
                val kind = when {
                    asking -> Kind.QUESTION
                    moved || decided || denied || revoked || finished || uncertain -> Kind.TOPIC
                    action.containsMatchIn(folded) -> Kind.TASK
                    else -> Kind.TOPIC
                }
                val index = excerpts.size
                if (kind != Kind.QUESTION && !uncertain) {
                    val event = meeting.find(folded)
                    val implicit = event == null && moved && implicitDate.containsMatchIn(folded)
                    val previous = when {
                        (event != null && (dated || moved || decided) && (!denied || moved)) || implicit -> {
                            val target = event?.let {
                                subject(folded.substring(it.range.last + 1).trim(), meetingTail)
                            }.orEmpty()
                            appointments.link(Reference(index, target, ""), moved, implicit)
                        }
                        kind == Kind.TASK || finished || revoked -> {
                            taskReference(index, folded, CommandParser.foldAccents(name))?.let {
                                tasks.link(it, finished || revoked, allowImplicit = false, keep = kind == Kind.TASK)
                            }
                        }
                        else -> null
                    }
                    if (previous != null) {
                        seen.remove(excerpts[previous].id)
                        superseded.add(previous)
                    }
                }
                var score = minOf(8, key.count { it == ' ' })
                if (decided && !uncertain && !denied) score += 24
                if (dated) score += 12
                if (!uncertain && kind == Kind.TOPIC && (moved || revoked || finished)) score += 28
                seen.add(id)
                excerpts.add(Excerpt(index, kind, quote, score, id))
            }
        }
        // Prefer recent updates on ties, then restore the original order for reading.
        fun select(kind: Kind, limit: Int) = excerpts.filter { it.kind == kind && it.order !in superseded }
            .sortedWith(compareByDescending<Excerpt> { it.score }.thenByDescending { it.order })
            .take(limit).sortedBy { it.order }.map { it.text }
        return Digest(select(Kind.TOPIC, 3), select(Kind.TASK, 3), select(Kind.QUESTION, 2), filtered)
    }

    private fun protectedLine(line: String): Boolean {
        if (line.length <= 3000) return MessagePrivacy.protectedText(line)
        // Check overlapping windows on very long pasted paragraphs without weakening message limits.
        for (start in line.indices step 2400) {
            if (MessagePrivacy.protectedText(line.substring(start, minOf(start + 3000, line.length)))) return true
        }
        return false
    }
}

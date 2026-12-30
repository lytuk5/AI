package vn.jovi.assistant

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import org.junit.Assert.*
import org.junit.Test

class ChatMemoryHabitTest {
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val profile = ChatMemory(true)
        .save(null, MemoryKind.NAME, "Linh")!!
        .save(null, MemoryKind.PREFERENCE, "Vẽ tranh")!!
        .save(null, MemoryKind.PREFERENCE, "Đọc sách")!!
        .save(null, MemoryKind.FACT, "Đang học lập trình")!!
        .save(null, MemoryKind.HABIT, "Đi bộ mỗi sáng")!!
        .save(null, MemoryKind.HABIT, "Học tiếng Anh buổi tối")!!

    // Independent writer for the old wire format. A round-trip against the new encoder alone
    // would not catch incompatible changes to an existing user's encrypted archive.
    private fun legacy(vararg records: Pair<String, String>): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key) }
        val output = ByteArrayOutputStream()
        DataOutputStream(output).use { stream ->
            stream.writeByte(records.size)
            for ((kind, text) in records) {
                stream.writeUTF(kind)
                stream.writeUTF(text)
            }
        }
        return cipher.iv + cipher.doFinal(output.toByteArray())
    }

    @Test fun oldArchivesKeepExistingDataAndCanAddAHabit() {
        val bytes = legacy("NAME" to "Linh", "PREFERENCE" to "Vẽ tranh", "FACT" to "Đang học lập trình")
        val original = ChatMemoryCodec.open(bytes, key)
        assertEquals(0, original.hidden)
        assertEquals("Linh", original.name)
        assertEquals("Vẽ tranh", original.items[1].text)
        assertEquals("Đang học lập trình", original.items[2].text)
        val edited = original.save(null, MemoryKind.HABIT, "Đi bộ mỗi sáng")!!
        val reopened = ChatMemoryCodec.open(ChatMemoryCodec.seal(edited, key), key)
        assertEquals(original.items, reopened.items.dropLast(1))
        assertTrue(MemoryQuery.MORNING.reply(reopened, true)!!.contains("Đi bộ mỗi sáng"))
        assertEquals(original, reopened.delete(3))
        assertEquals(ChatMemory(true), ChatMemoryCodec.open(legacy(), key))
    }

    @Test fun hiddenRecordsNeverLeakOrDisappearOnAnUnrelatedWrite() {
        val bytes = legacy("NAME" to "Linh", "FACT" to "Lịch học của tôi", "PREFERENCE" to "Đọc sách")
        val recovered = ChatMemoryCodec.open(bytes, key)
        assertEquals(1, recovered.hidden)
        assertEquals("Linh", recovered.name)
        assertEquals(2, recovered.items.size)
        assertEquals(3, recovered.total)
        val edited = recovered.save(null, MemoryKind.HABIT, "Đi bộ")!!.delete(0)!!
        val updated = ChatMemoryCodec.update(bytes, key, recovered, edited)
        assertEquals(1, edited.hidden)
        assertEquals(edited, ChatMemoryCodec.open(updated, key))
        assertThrows(IllegalStateException::class.java) { ChatMemoryCodec.update(updated, key, recovered, edited) }
        assertThrows(IllegalArgumentException::class.java) {
            ChatMemoryCodec.update(bytes, key, recovered, edited.copy(hidden = 0))
        }
        assertThrows(IllegalArgumentException::class.java) { ChatMemoryCodec.seal(recovered, key) }
        for (query in MemoryQuery.entries) {
            assertFalse(query.reply(recovered, true).orEmpty().contains("Lịch học"))
        }
        assertEquals(recovered, ChatMemoryCodec.open(bytes, key))
        val cleaned = recovered.copy(hidden = 0)
        assertEquals(cleaned, ChatMemoryCodec.open(ChatMemoryCodec.update(bytes, key, recovered, cleaned), key))
        assertNotNull(cleaned.save(null, MemoryKind.HABIT, "Đi bộ"))
    }

    @Test fun hiddenEntriesStillCountTowardsCapacityUntilUserConfirmsRemoval() {
        val bytes = legacy("FACT" to "Lịch học của tôi", *Array(11) { "FACT" to "Item $it" })
        val saved = ChatMemoryCodec.open(bytes, key)
        assertEquals(ChatMemory.LIMIT, saved.total)
        assertNull(saved.save(null, MemoryKind.HABIT, "Walking"))
        val cleared = ChatMemoryCodec.open(ChatMemoryCodec.update(bytes, key, saved, saved.copy(hidden = 0)), key)
        assertEquals(0, cleared.hidden)
        assertNotNull(cleared.save(null, MemoryKind.HABIT, "Walking"))
    }

    @Test fun unknownFormatsCorruptionAndInconsistentArchivesStillFailClosed() {
        for (bytes in listOf(legacy("FUTURE" to "Hello"), legacy("NAME" to "Mai", "NAME" to "Vy"),
            legacy(*Array(13) { "FACT" to "Record $it" }))) {
            assertThrows(IllegalArgumentException::class.java) { ChatMemoryCodec.open(bytes, key) }
        }
        val tampered = legacy("NAME" to "A", "FACT" to "Lịch học của tôi")
        tampered[0] = (tampered[0].toInt() xor 1).toByte()
        assertThrows(java.security.GeneralSecurityException::class.java) { ChatMemoryCodec.open(tampered, key) }
    }

    @Test fun habitAnswersStayInScopeAndRespectTimesOfDayAcrossLanguages() {
        val saved = profile.save(null, MemoryKind.HABIT, "Đọc báo buổi trưa")!!
            .save(null, MemoryKind.HABIT, "Baking in the afternoon")!!
            .save(null, MemoryKind.HABIT, "Tôi chơi đàn")!!
        val queries = mapOf(
            "Jovi ơi, buổi sáng mình thường làm gì?" to MemoryQuery.MORNING,
            "What do I usually do in the morning?" to MemoryQuery.MORNING,
            "Tôi thường làm gì vào buổi trưa?" to MemoryQuery.NOON,
            "What do I usually do at noon?" to MemoryQuery.NOON,
            "Buổi chiều, tui hay làm gì?" to MemoryQuery.AFTERNOON,
            "Show my afternoon routine" to MemoryQuery.AFTERNOON,
            "Thói quen buổi tối của tôi là gì?" to MemoryQuery.EVENING,
            "What do I usually do at night?" to MemoryQuery.EVENING,
            "Thói quen của mình là gì?" to MemoryQuery.HABITS,
            "Tôi thường làm gì?" to MemoryQuery.HABITS,
            "What are my habits?" to MemoryQuery.HABITS
        )
        for ((question, expected) in queries) assertEquals(question, expected, MemoryQuery.parse(question))
        assertEquals("Thói quen · Đi bộ mỗi sáng", MemoryQuery.MORNING.reply(saved, true))
        assertEquals("Habit · Đọc báo buổi trưa", MemoryQuery.NOON.reply(saved, false))
        assertEquals("Habit · Baking in the afternoon", MemoryQuery.AFTERNOON.reply(saved, false))
        assertEquals("Thói quen · Học tiếng Anh buổi tối", MemoryQuery.EVENING.reply(saved, true))
        assertEquals(5, MemoryQuery.HABITS.reply(saved, true)!!.lines().size)
        assertFalse(MemoryQuery.NOON.reply(profile, true)!!.contains("Đi bộ"))
        assertFalse(MemoryQuery.PREFERENCES.reply(saved, true)!!.contains("tiếng Anh"))
        assertTrue(MemoryQuery.ALL.reply(saved, true)!!.contains("Tôi chơi đàn"))
    }

    @Test fun combinedSuggestionsOnlyUseTheRequestedCategories() {
        val plan = MemoryQuery.parse("Gợi ý theo thói quen và sở thích của mình")!!
        assertEquals(MemoryQuery.PLAN, plan)
        assertEquals(plan, MemoryQuery.parse("Suggest activities based on my habits and interests"))
        val answer = plan.reply(profile, true)!!
        assertTrue(answer.contains("Đi bộ mỗi sáng"))
        assertTrue(answer.contains("thử vẽ"))
        assertFalse(answer.contains("lập trình"))
        val habits = MemoryQuery.parse("Gợi ý cách duy trì thói quen của tôi")!!
        assertEquals(habits, MemoryQuery.parse("Suggest ideas based on my habits"))
        assertTrue(habits.reply(profile, true)!!.contains("giày"))
        assertFalse(habits.reply(profile, false)!!.contains("sketch"))
        val withoutHabits = profile.delete(5)!!.delete(4)!!
        assertFalse(plan.reply(withoutHabits, true)!!.contains("thử vẽ"))
        assertFalse(habits.reply(withoutHabits, true)!!.contains("giày"))
    }

    @Test fun anotherIdeaRequiresAVisibleSuggestionAndCurrentAuthorization() {
        val first = MemoryReply.respond("Gợi ý theo sở thích", profile, true, null)!!
        assertTrue(first.answer.contains("thử vẽ"))
        val second = MemoryReply.respond("Gợi ý khác", profile, true, first)!!
        assertTrue(second.answer.contains("năm trang"))
        assertTrue(MemoryReply.respond("Another idea", profile, false, second)!!.answer.contains("sketch"))
        assertNull(MemoryReply.respond("Gợi ý khác", profile, true, null))
        val unrelated = MemoryReply.respond("Thói quen của tôi là gì?", profile, true, first)
        assertNull(MemoryReply.respond("Gợi ý khác", profile, true, unrelated))
        for (memory in listOf(null, ChatMemory(), ChatMemory(true))) {
            val answer = MemoryReply.respond("Another idea", memory, false, first)!!.answer
            assertFalse(answer.contains("Linh"))
            assertFalse(answer.contains("five pages"))
            assertFalse(answer.contains("sketch"))
        }
        assertFalse(first.toString().contains("Linh"))
    }

    @Test fun onlyExplicitEditorChangesAreAllowedAndSensitiveRequestsAreNotEchoed() {
        assertNull(ChatMemory().save(null, MemoryKind.HABIT, "Đi bộ"))
        assertNull(profile.save(null, MemoryKind.HABIT, "đi bộ mỗi sáng"))
        for (request in listOf("Nhớ giúp mình mật khẩu là táo", "Lưu thói quen đọc sách",
            "Xóa thói quen của tôi", "Remember my password " + "x".repeat(1000), "Please forget my habits")) {
            val reply = MemoryReply.respond(request, profile, true, null)!!
            assertEquals("", reply.question)
            assertEquals(MemoryQuery.EDIT.reply(profile, true), reply.answer)
        }
        for (question in listOf("Đừng nói thói quen của tôi là gì", "What are my habits and my password?",
            "Dịch câu buổi sáng mình thường làm gì", "Gợi ý theo sở thích rồi gửi email", "what are my habits" + " ".repeat(801))) {
            assertNull(question, MemoryReply.respond(question, profile, true, null))
        }
    }

    @Test fun explicitSaveRequestsArePrivateEvenWithAPolitePrefix() {
        for (q in listOf("Bạn hãy ghi nhớ tôi thích mèo", "Lưu giúp tôi thói quen đi bộ",
            "Nhớ rằng mật khẩu của tôi là dữ liệu giả", "Jovi vui lòng ghi nhớ điều này")) {
            assertEquals(MemoryQuery.EDIT, MemoryQuery.parse(q))
            val result = requireNotNull(MemoryReply.respond(q, profile, true, null))
            assertEquals("", result.question)
            assertTrue(result.answer.contains("mở Ghi nhớ"))
            assertFalse(result.answer.contains("mật khẩu"))
        }
        assertEquals(MemoryQuery.ALL, MemoryQuery.parse("Bạn ghi nhớ gì về tôi?"))
        assertNull(MemoryQuery.parse("Bạn hãy viết một bài văn"))
    }

    @Test fun timeQueriesDistinguishPronounsAndCinemaFromTimeOfDay() {
        val data = ChatMemory(true)
            .save(null, MemoryKind.HABIT, "Tôi xem phim chiếu rạp")!!
            .save(null, MemoryKind.HABIT, "Sáng đi bộ")!!
            .save(null, MemoryKind.HABIT, "Tối đi tập thể thao")!!
            .save(null, MemoryKind.HABIT, "Chiều đọc truyện")!!
            .save(null, MemoryKind.HABIT, "Hoc buoi chieu")!!
        val after = requireNotNull(MemoryQuery.AFTERNOON.reply(data, true))
        assertFalse(after.contains("phim"))
        assertTrue(after.contains("truyện") && after.contains("Hoc buoi chieu"))
        assertTrue(MemoryQuery.MORNING.reply(data, true)!!.contains("đi bộ"))
        val night = requireNotNull(MemoryQuery.EVENING.reply(data,true))
        assertTrue(night.contains("thể thao") && !night.contains("phim"))
    }
}

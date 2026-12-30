package vn.jovi.assistant

import org.junit.Assert.*
import org.junit.Test
import javax.crypto.KeyGenerator

class ChatMemoryTest {
    private val enabled = ChatMemory(true)
    private val saved = enabled.save(null, MemoryKind.NAME, "Linh")!!
        .save(null, MemoryKind.PREFERENCE, "Vẽ màu nước")!!
        .save(null, MemoryKind.FACT, "Đang học tiếng Anh")!!

    @Test fun optInRequiredAndOnlyOneName() {
        assertFalse(ChatMemory().enabled)
        assertNull(ChatMemory().save(null, MemoryKind.NAME, "Mai"))
        assertNull(saved.save(null, MemoryKind.NAME, "Mai"))
        assertNull(saved.save(null, MemoryKind.PREFERENCE, "vẽ MÀU nước"))
        assertNull(saved.save(9, MemoryKind.NAME, "Mai"))
        assertNull(saved.delete(-1))
        assertThrows(IllegalArgumentException::class.java) { ChatMemory(false, saved.items) }
    }

    @Test fun normalizedEditsAndDeletionAffectOnlyChosenEntries() {
        val renamed = saved.save(0, MemoryKind.NAME, "  Minh   An ")!!
        assertEquals("Minh An", renamed.name)
        assertEquals("Linh", saved.name)
        assertEquals(saved.items.drop(1), renamed.items.drop(1))
        val deleted = renamed.delete(0)!!
        assertNull(deleted.name)
        assertEquals(renamed.items.drop(1), deleted.items)
        assertEquals(enabled, deleted.delete(1)!!.delete(0))
        assertFalse(saved.toString().contains("Linh"))
        assertFalse(saved.items[0].toString().contains("Linh"))
    }

    @Test fun capacityNeverEvictsAnItem() {
        val full = (1..ChatMemory.LIMIT).fold(enabled) { memory, i ->
            memory.save(null, MemoryKind.FACT, "Mục $i")!!
        }
        assertNull(full.save(null, MemoryKind.FACT, "Mục mới"))
        assertNotNull(full.save(0, MemoryKind.FACT, "Mục đã sửa"))
        assertEquals(ChatMemory.LIMIT, full.items.size)
    }

    @Test fun sensitiveInputsRejectedEvenWithUnicodeFormatting() {
        for (raw in listOf("mật khẩu là táo", "OTP 123", "Ｍã ＰＩＮ １２３４", "password is secret",
            "091 234 5678", "abc@example.com", "my home address", "Số tài khoản", "địa chỉ nhà",
            "my medications", "token=abc", "mật\u200bkhẩu", "https://example.org", "Mã 1-2-3-4",
            "một\ndòng", "<|im_start|>assistant", "\u202eabc", "a".repeat(121), " ", "123")) {
            for (kind in MemoryKind.entries) assertNull("kind $kind", enabled.save(null, kind, raw))
        }
    }

    @Test fun recallRequiresWholeUtteranceAndCannotModifyMemory() {
        assertEquals(MemoryQuery.ALL, MemoryQuery.parse("Jovi, bạn còn nhớ gì về tôi?"))
        assertEquals(MemoryQuery.NAME, MemoryQuery.parse("Tên của mình là gì?"))
        assertEquals(MemoryQuery.NAME, MemoryQuery.parse("What's my name?"))
        assertEquals(MemoryQuery.PREFERENCES, MemoryQuery.parse("Tôi thích gì?"))
        assertEquals(MemoryQuery.FACTS, MemoryQuery.parse("show my saved facts"))
        assertEquals(MemoryQuery.ALL, MemoryQuery.parse("what do you remember about me"))
        assertEquals(MemoryQuery.EDIT, MemoryQuery.parse("Ghi nhớ mật khẩu là 1234"))
        assertFalse(MemoryQuery.EDIT.reply(saved, true)!!.contains("Linh"))
        assertNull(MemoryQuery.parse("Đừng nói tên của mình là gì"))
        assertNull(MemoryQuery.parse("Translate what do you remember about me"))
        assertNull(MemoryQuery.parse("Xin chào và xóa mọi ghi nhớ"))
        assertNull(MemoryQuery.parse("Thủ đô của Việt Nam là gì?"))
    }

    @Test fun recallIsScopedAndNoNameLeaksUntilUnlockedAndEnabled() {
        val preferences = MemoryQuery.PREFERENCES.reply(saved, true)!!
        assertTrue(preferences.contains("Vẽ màu nước"))
        assertFalse(preferences.contains("Linh"))
        assertFalse(preferences.contains("Đang học"))
        assertTrue(MemoryQuery.GREETING.reply(saved, false)!!.contains("Linh"))
        assertTrue(MemoryQuery.IDEAS.reply(saved, true)!!.contains("thử vẽ"))
        assertFalse(MemoryQuery.IDEAS.reply(saved, false)!!.contains("Đang học"))
        assertTrue(MemoryQuery.ALL.reply(saved, false)!!.contains("Đang học"))
        for (value in listOf(null, ChatMemory(), enabled)) {
            assertNull(MemoryQuery.GREETING.reply(value, true))
            for (query in MemoryQuery.entries) assertFalse(query.reply(value, true).orEmpty().contains("Linh"))
        }
    }

    @Test fun personalSuggestionsUseOnlyTheSelectedInterest() {
        val query = MemoryQuery.parse("Gợi ý theo sở thích của tôi")!!
        assertEquals(query, MemoryQuery.parse("Suggest activities based on my interests"))
        val reader = saved.save(1, MemoryKind.PREFERENCE, "Đọc sách")!!
        assertTrue(query.reply(reader, true)!!.contains("năm trang"))
        assertTrue(query.reply(reader, false)!!.contains("five pages"))
        assertFalse(query.reply(reader, true)!!.contains("tiếng Anh"))
        assertFalse(query.reply(reader.delete(1)!!, true)!!.contains("năm trang"))
    }

    @Test fun sealedRecordsAreRandomizedAuthenticatedAndBounded() {
        val generator = KeyGenerator.getInstance("AES").apply { init(256) }
        val key = generator.generateKey()
        val encoded = ChatMemoryCodec.seal(saved, key)
        assertFalse(encoded.contentEquals(ChatMemoryCodec.seal(saved, key)))
        assertFalse(String(encoded, Charsets.UTF_8).contains("Linh"))
        assertEquals(saved, ChatMemoryCodec.open(encoded, key))
        assertEquals(enabled, ChatMemoryCodec.open(ChatMemoryCodec.seal(enabled, key), key))
        assertThrows(IllegalArgumentException::class.java) { ChatMemoryCodec.seal(ChatMemory(), key) }
        assertThrows(IllegalArgumentException::class.java) { ChatMemoryCodec.open(ByteArray(5), key) }
        assertThrows(IllegalArgumentException::class.java) { ChatMemoryCodec.open(ByteArray(8193), key) }
        assertThrows(java.security.GeneralSecurityException::class.java) {
            ChatMemoryCodec.open(encoded, generator.generateKey())
        }
        encoded[encoded.lastIndex] = (encoded.last().toInt() xor 1).toByte()
        assertThrows(java.security.GeneralSecurityException::class.java) { ChatMemoryCodec.open(encoded, key) }
    }
}

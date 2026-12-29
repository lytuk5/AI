package vn.jovi.assistant

import org.junit.Assert.*
import org.junit.Test

class AssistantProfileTest {
    @Test fun cleanNames() {
        assertEquals("Luna",AssistantProfile.clean("  Luna  "))
        assertEquals("Minh Anh",AssistantProfile.clean("Minh   Anh"))
        assertEquals("Ánh",AssistantProfile.clean("A\u0301nh"))
        assertEquals("",AssistantProfile.clean("12345678"))
        assertEquals("",AssistantProfile.clean("abc@example.com"))
        assertEquals("",AssistantProfile.clean("a".repeat(33)))
    }
    @Test fun localGreeting() {
        val p=AssistantProfile("Luna","An",1)
        assertEquals("Xin chào, An! Tớ là Luna, trợ lý của cậu.",p.introduce(true))
        assertTrue(p.introduce(false).contains("Luna"))
        assertFalse(p.keepHistory)
    }
    @Test fun supportedNames() {
        val options=WakeAlias.options()
        assertEquals(options.size,options.toSet().size)
        assertTrue(options.size > 30)
        assertTrue(options.toSet().containsAll(listOf("Luna", "Nova", "Nắng", "Linh")))
        assertFalse(options.contains("Mây"))
        assertTrue(options.all(WakeAlias::supports))
        assertFalse(WakeAlias.supports("Tên hiển thị"))
        assertTrue(WakeAlias.supports(" LUNA "))
    }
}

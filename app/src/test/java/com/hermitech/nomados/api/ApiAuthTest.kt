package com.hermitech.nomados.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ApiAuthTest {
    @Test fun eachTokenNamesItsOwnClient() {
        val c = ApiConfig(tokens = mapOf("cortexboard" to "a".repeat(64), "treasury" to "b".repeat(64)))
        assertEquals("cortexboard", c.clientFor("a".repeat(64)))
        assertEquals("treasury", c.clientFor("b".repeat(64)))
        assertNull(c.clientFor("c".repeat(64)))
        assertNull(c.clientFor(""))
        assertEquals("http://127.0.0.1:8791/mcp", c.mcpUrl())
    }

    @Test fun newTokensAreLongAndUnique() {
        val a = ApiSettings.newToken(); val b = ApiSettings.newToken()
        assertEquals(64, a.length); assertTrue(a != b); assertTrue(a.all { it in "0123456789abcdef" })
    }

    @Test fun readsBearerTokensAndBlocksRebinding() {
        assertEquals("abc", LoopbackServer.bearer("Bearer abc"))
        assertEquals("abc", LoopbackServer.bearer("bearer   abc "))
        assertNull(LoopbackServer.bearer("Basic abc")); assertNull(LoopbackServer.bearer(null)); assertNull(LoopbackServer.bearer("Bearer "))
        assertTrue(LoopbackServer.originAllowed(null)); assertTrue(LoopbackServer.originAllowed("http://127.0.0.1:3000"))
        assertFalse(LoopbackServer.originAllowed("https://evil.example")); assertFalse(LoopbackServer.originAllowed("not a url"))
    }

    @Test fun writesStartOffAndThePacketIsSeparate() {
        val c = ApiConfig()
        assertTrue(c.write.isEmpty()); assertFalse(c.emergencyPacket); assertFalse(c.enabled)
        assertEquals(ApiArea.entries.toSet(), c.read)
    }
}

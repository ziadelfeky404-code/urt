package com.example

import com.example.network.PairingRateLimiter
import com.example.network.UrtProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrtContractCatalogTest {

    @Test
    fun publicCommandsDoNotRequireToken() {
        assertFalse(UrtProtocol.requiresToken("ping"))
        assertFalse(UrtProtocol.requiresToken("get_info"))
        assertFalse(UrtProtocol.requiresToken("pair"))
        assertTrue(UrtProtocol.requiresToken("set_clipboard"))
        assertTrue(UrtProtocol.requiresToken("run_command"))
        assertTrue(UrtProtocol.requiresToken("ring"))
    }

    @Test
    fun parseRequestAndFormatErrorEnvelope() {
        val raw = """{"id":"abc-123","type":"run_command","payload":{"commandId":"lock_screen"},"token":"tok"}"""
        val req = UrtProtocol.parseRequest(raw)
        assertNotNull(req)
        assertEquals("abc-123", req?.id)
        assertEquals("run_command", req?.type)
        assertNull(UrtProtocol.parseRequest("{bad json"))

        val errLine = UrtProtocol.error("abc-123", "ERR_NOT_ALLOWED", "Blocked")
        assertTrue(errLine.contains("\"ok\":false"))
        assertTrue(errLine.contains("ERR_NOT_ALLOWED"))
    }

    @Test
    fun pairingCodeFormatAndRateLimiter() {
        val code = UrtProtocol.generateSixDigitCode()
        assertEquals(6, code.length)
        assertTrue(code.all { it.isDigit() })

        val limiter = PairingRateLimiter(maxAttempts = 3, lockoutSeconds = 60L)
        assertFalse(limiter.isLockedOut(1000L))
        assertFalse(limiter.recordFailure(1000L))
        assertFalse(limiter.recordFailure(1001L))
        assertTrue(limiter.recordFailure(1002L))
        assertTrue(limiter.isLockedOut(1030L))
        assertFalse(limiter.isLockedOut(1065L))
    }

    @Test
    fun commandWhitelistBlocksUnknownActions() {
        val whitelist = UrtProtocol.defaultWhitelistedCommands()
        assertTrue(UrtProtocol.isCommandAllowed("lock_screen", whitelist))
        assertTrue(UrtProtocol.isCommandAllowed("ring_device", whitelist))
        assertFalse(UrtProtocol.isCommandAllowed("rm_rf_root", whitelist))
    }
}

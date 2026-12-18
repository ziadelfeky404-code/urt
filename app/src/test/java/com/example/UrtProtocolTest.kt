package com.example

import com.example.core.QrCodeHelper
import com.example.filetransfer.LanFileServer
import com.example.kdeconnect.KdeConnectPacket
import com.example.model.SignalingEnvelope
import com.example.network.StunProbe
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class UrtProtocolTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun parseJsonQrPayload_extractsFields() {
        val raw = """{"host":"192.168.1.42","port":8443,"name":"Workstation","pin":"654321","certPin":"abc123"}"""
        val parsed = QrCodeHelper.parsePairingPayload(raw)
        assertNotNull(parsed)
        assertEquals("192.168.1.42", parsed?.host)
        assertEquals(8443, parsed?.port)
        assertEquals("Workstation", parsed?.name)
        assertEquals("654321", parsed?.pin)
        assertEquals("abc123", parsed?.certPin)
    }

    @Test
    fun parseInvalidQrPayload_returnsNull() {
        assertNull(QrCodeHelper.parsePairingPayload("https://example.com/not-urt"))
    }

    @Test
    fun stunBindingRequest_hasCorrectHeaderAndCookie() {
        val txId = ByteArray(12) { it.toByte() }
        val packet = StunProbe.buildBindingRequest(txId)
        assertEquals(20, packet.size)
        assertEquals(0x00.toByte(), packet[0])
        assertEquals(0x01.toByte(), packet[1])
        assertEquals(0x21.toByte(), packet[4])
        assertEquals(0x12.toByte(), packet[5])
        assertEquals(0xA4.toByte(), packet[6])
        assertEquals(0x42.toByte(), packet[7])
    }

    @Test
    fun stunXorMappedAddress_decodesIpAndPort() {
        // Port 54321 (0xD431) XOR 0x2112 = 0xF523
        // IP 192.168.1.10 (C0.A8.01.0A) XOR 21.12.A4.42 = E1.BA.A5.48
        val resp = byteArrayOf(
            0x01, 0x01, 0x00, 0x0C,
            0x21, 0x12, 0xA4.toByte(), 0x42,
            0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11,
            // Attr 0x0020 (XOR-MAPPED-ADDRESS), len 8
            0x00, 0x20, 0x00, 0x08,
            0x00, 0x01, 0xF5.toByte(), 0x23,
            0xE1.toByte(), 0xBA.toByte(), 0xA5.toByte(), 0x48
        )
        val parsed = StunProbe.parseXorMappedAddress(resp, resp.size)
        assertNotNull(parsed)
        assertEquals("192.168.1.10", parsed?.first)
        assertEquals(54321, parsed?.second)
    }

    @Test
    fun parseRangeHeader_returnsExpectedStartByte() {
        assertEquals(0L, LanFileServer.parseRangeStart(null, 1000L))
        assertEquals(512L, LanFileServer.parseRangeStart("bytes=512-", 1000L))
        assertEquals(999L, LanFileServer.parseRangeStart("bytes=5000-", 1000L))
    }

    @Test
    fun signalingEnvelope_roundTripsJson() {
        val env = SignalingEnvelope(
            type = "sdp_offer",
            deviceId = "Pixel_9",
            sdp = "v=0"
        )
        val encoded = json.encodeToString(env)
        val decoded = json.decodeFromString<SignalingEnvelope>(encoded)
        assertEquals(env, decoded)
    }

    @Test
    fun kdeConnectPacket_serializesCorrectly() {
        val pkt = KdeConnectPacket(
            id = 12345L,
            type = "kdeconnect.ping",
            body = mapOf("message" to "Hello")
        )
        val raw = json.encodeToString(pkt)
        val decoded = json.decodeFromString<KdeConnectPacket>(raw)
        assertEquals("kdeconnect.ping", decoded.type)
        assertEquals("Hello", decoded.body["message"])
    }
}

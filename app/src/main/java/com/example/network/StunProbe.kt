package com.example.network

import com.example.core.UrtLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.security.SecureRandom

data class StunResult(
    val reflexiveAddress: String?,
    val port: Int?,
    val latencyMs: Long
)

object StunProbe {

    private const val STUN_HOST = "stun.l.google.com"
    private const val STUN_PORT = 19302
    private const val MAGIC_COOKIE = 0x2112A442

    fun buildBindingRequest(transactionId: ByteArray): ByteArray {
        require(transactionId.size == 12)
        val buf = ByteArray(20)
        // Message Type: 0x0001 (Binding Request)
        buf[0] = 0x00
        buf[1] = 0x01
        // Message Length: 0x0000
        buf[2] = 0x00
        buf[3] = 0x00
        // Magic Cookie: 0x2112A442
        buf[4] = 0x21
        buf[5] = 0x12
        buf[6] = 0xA4.toByte()
        buf[7] = 0x42
        // 12-byte Transaction ID
        System.arraycopy(transactionId, 0, buf, 8, 12)
        return buf
    }

    fun parseXorMappedAddress(response: ByteArray, length: Int): Pair<String, Int>? {
        if (length < 20) return null
        var offset = 20
        while (offset + 4 <= length) {
            val attrType = ((response[offset].toInt() and 0xFF) shl 8) or (response[offset + 1].toInt() and 0xFF)
            val attrLen = ((response[offset + 2].toInt() and 0xFF) shl 8) or (response[offset + 3].toInt() and 0xFF)
            offset += 4
            if (offset + attrLen > length) break

            // 0x0020 = XOR-MAPPED-ADDRESS, 0x0001 = MAPPED-ADDRESS
            if (attrType == 0x0020 && attrLen >= 8 && response[offset + 1].toInt() == 0x01) {
                val xPort = ((response[offset + 2].toInt() and 0xFF) shl 8) or (response[offset + 3].toInt() and 0xFF)
                val port = xPort xor (MAGIC_COOKIE ushr 16)
                val ipBytes = byteArrayOf(
                    (response[offset + 4].toInt() xor 0x21).toByte(),
                    (response[offset + 5].toInt() xor 0x12).toByte(),
                    (response[offset + 6].toInt() xor 0xA4).toByte(),
                    (response[offset + 7].toInt() xor 0x42).toByte()
                )
                return InetAddress.getByAddress(ipBytes).hostAddress!! to port
            } else if (attrType == 0x0001 && attrLen >= 8 && response[offset + 1].toInt() == 0x01) {
                val port = ((response[offset + 2].toInt() and 0xFF) shl 8) or (response[offset + 3].toInt() and 0xFF)
                val ipBytes = response.copyOfRange(offset + 4, offset + 8)
                return InetAddress.getByAddress(ipBytes).hostAddress!! to port
            }
            offset += (attrLen + 3) and 0x3.inv()
        }
        return null
    }

    suspend fun discoverReflexiveAddress(): StunResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        runCatching {
            val txId = ByteArray(12).also { SecureRandom().nextBytes(it) }
            val request = buildBindingRequest(txId)
            val addr = InetAddress.getByName(STUN_HOST)
            DatagramSocket().use { socket ->
                socket.soTimeout = 1800
                socket.send(DatagramPacket(request, request.size, addr, STUN_PORT))
                val rx = ByteArray(512)
                val packet = DatagramPacket(rx, rx.size)
                socket.receive(packet)
                val parsed = parseXorMappedAddress(rx, packet.length)
                val latency = System.currentTimeMillis() - start
                if (parsed != null) {
                    UrtLogger.net("STUN", "Reflexive ICE candidate ${parsed.first}:${parsed.second} (${latency}ms)")
                }
                StunResult(parsed?.first, parsed?.second, latency)
            }
        }.getOrElse {
            val latency = System.currentTimeMillis() - start
            UrtLogger.warn("STUN", "STUN probe offline/unavailable: ${it.message}")
            StunResult(null, null, latency)
        }
    }
}

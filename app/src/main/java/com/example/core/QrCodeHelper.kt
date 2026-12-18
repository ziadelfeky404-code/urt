package com.example.core

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import com.example.model.QrPairingPayload
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.serialization.json.Json

object QrCodeHelper {

    private val json = Json { ignoreUnknownKeys = true }

    fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap? {
        return runCatching {
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
            val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            for (x in 0 until sizePx) {
                for (y in 0 until sizePx) {
                    bitmap.setPixel(x, y, if (matrix.get(x, y)) Color.BLACK else Color.WHITE)
                }
            }
            bitmap
        }.getOrNull()
    }

    fun buildPairingUri(payload: QrPairingPayload): String {
        return Uri.Builder()
            .scheme("urt")
            .authority("pair")
            .appendQueryParameter("host", payload.host)
            .appendQueryParameter("port", payload.port.toString())
            .appendQueryParameter("name", payload.name)
            .appendQueryParameter("pin", payload.pin)
            .appendQueryParameter("fp", payload.certPin)
            .build()
            .toString()
    }

    fun parsePairingPayload(raw: String): QrPairingPayload? {
        val trimmed = raw.trim()
        if (trimmed.startsWith("{")) {
            return runCatching { json.decodeFromString<QrPairingPayload>(trimmed) }.getOrNull()
        }
        if (trimmed.startsWith("urt://")) {
            return runCatching {
                val uri = Uri.parse(trimmed)
                val host = uri.getQueryParameter("host")?.takeIf { it.isNotBlank() } ?: return null
                val port = uri.getQueryParameter("port")?.toIntOrNull() ?: 8443
                val name = uri.getQueryParameter("name")?.ifBlank { "Windows PC" } ?: "Windows PC"
                val pin = uri.getQueryParameter("pin") ?: ""
                val fp = uri.getQueryParameter("fp") ?: ""
                QrPairingPayload(host = host, port = port, name = name, pin = pin, certPin = fp)
            }.getOrNull()
        }
        return null
    }

    fun decodeYuvFrame(
        yuvBytes: ByteArray,
        width: Int,
        height: Int
    ): String? {
        return runCatching {
            val source = PlanarYUVLuminanceSource(
                yuvBytes,
                width,
                height,
                0,
                0,
                width,
                height,
                false
            )
            val bitmap = BinaryBitmap(HybridBinarizer(source))
            MultiFormatReader().decode(bitmap).text
        }.getOrNull()
    }
}

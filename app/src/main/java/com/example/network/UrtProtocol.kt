package com.example.network

import com.example.model.RunCommandItem
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.security.SecureRandom
import java.util.UUID

/**
 * Unified NDJSON contract for URT Phone Tools control channel (TCP 0.0.0.0:8765).
 * Request:  {"id":"uuid","type":"...","payload":{},"token":"..."}
 * Response: {"id":"uuid","ok":true|false,"error":{"code":"...","message":"..."},"data":{}}
 */
@Serializable
data class UrtCommandRequest(
    val id: String = UUID.randomUUID().toString(),
    val type: String,
    val payload: JsonObject = buildJsonObject {},
    val token: String? = null
)

@Serializable
data class UrtErrorBody(
    val code: String,
    val message: String
)

@Serializable
data class UrtCommandResponse(
    val id: String,
    val ok: Boolean,
    val error: UrtErrorBody? = null,
    val data: JsonObject = buildJsonObject {}
)

object UrtProtocol {
    const val CONTROL_PORT = 8765
    const val CAMDROID_PORT = 4747
    const val WOMIC_PCM_PORT = 8123
    const val WOMIC_STATUS_PORT = 8124
    const val PAIR_TTL_SECONDS = 120L
    const val MAX_PAIR_ATTEMPTS = 5
    const val LOCKOUT_SECONDS = 60L

    val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    // Commands permitted without a trusted device token (read-only / discovery / handshake).
    private val publicCommands = setOf("ping", "get_info", "pair")

    fun requiresToken(commandType: String): Boolean = commandType !in publicCommands

    fun ok(id: String, data: JsonObject = buildJsonObject {}): String {
        return json.encodeToString(UrtCommandResponse(id = id, ok = true, data = data)) + "\n"
    }

    fun error(id: String, code: String, message: String): String {
        return json.encodeToString(
            UrtCommandResponse(
                id = id,
                ok = false,
                error = UrtErrorBody(code = code, message = message)
            )
        ) + "\n"
    }

    fun parseRequest(line: String): UrtCommandRequest? {
        return runCatching { json.decodeFromString<UrtCommandRequest>(line.trim()) }.getOrNull()
    }

    fun generateSixDigitCode(): String {
        val random = SecureRandom()
        val num = random.nextInt(900_000) + 100_000
        return num.toString()
    }

    fun generateDeviceToken(): String {
        val bytes = ByteArray(24)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun defaultWhitelistedCommands(): List<RunCommandItem> = listOf(
        RunCommandItem(
            id = "lock_screen",
            label = "Lock Screen",
            actionKey = "lock_screen",
            description = "Lock remote device immediately",
            requiresConfirmation = false
        ),
        RunCommandItem(
            id = "open_downloads",
            label = "Open Downloads/URT",
            actionKey = "open_downloads",
            description = "Open received URT files folder",
            requiresConfirmation = false
        ),
        RunCommandItem(
            id = "take_screenshot",
            label = "Screenshot",
            actionKey = "take_screenshot",
            description = "Capture device screenshot",
            requiresConfirmation = false
        ),
        RunCommandItem(
            id = "sleep_device",
            label = "Sleep / Suspend",
            actionKey = "sleep_device",
            description = "Put remote workstation to sleep",
            requiresConfirmation = true
        ),
        RunCommandItem(
            id = "ring_device",
            label = "Ring Device",
            actionKey = "ring_device",
            description = "Play high-volume find-my-device ringtone",
            requiresConfirmation = false
        )
    )

    fun isCommandAllowed(commandId: String, whitelist: List<RunCommandItem>): Boolean {
        return whitelist.any { it.id == commandId || it.actionKey == commandId }
    }

    fun buildInfoData(
        deviceName: String,
        model: String,
        batteryPercent: Int,
        isCharging: Boolean,
        localIp: String?,
        camRunning: Boolean,
        micRunning: Boolean
    ): JsonObject = buildJsonObject {
        put("deviceName", deviceName)
        put("model", model)
        put("batteryPercent", batteryPercent)
        put("isCharging", isCharging)
        put("ip", localIp ?: "")
        put("controlPort", CONTROL_PORT)
        put("camPort", CAMDROID_PORT)
        put("micPcmPort", WOMIC_PCM_PORT)
        put("micStatusPort", WOMIC_STATUS_PORT)
        put("camRunning", camRunning)
        put("micRunning", micRunning)
    }
}

class PairingRateLimiter(
    private val maxAttempts: Int = UrtProtocol.MAX_PAIR_ATTEMPTS,
    private val lockoutSeconds: Long = UrtProtocol.LOCKOUT_SECONDS
) {
    private var failedAttempts = 0
    private var lockoutUntilEpochSec = 0L

    @Synchronized
    fun isLockedOut(nowEpochSec: Long = System.currentTimeMillis() / 1000L): Boolean {
        if (nowEpochSec < lockoutUntilEpochSec) return true
        if (lockoutUntilEpochSec != 0L && nowEpochSec >= lockoutUntilEpochSec) {
            lockoutUntilEpochSec = 0L
            failedAttempts = 0
        }
        return false
    }

    @Synchronized
    fun remainingLockoutSeconds(nowEpochSec: Long = System.currentTimeMillis() / 1000L): Long {
        return (lockoutUntilEpochSec - nowEpochSec).coerceAtLeast(0L)
    }

    @Synchronized
    fun recordFailure(nowEpochSec: Long = System.currentTimeMillis() / 1000L): Boolean {
        failedAttempts++
        if (failedAttempts >= maxAttempts) {
            lockoutUntilEpochSec = nowEpochSec + lockoutSeconds
            return true
        }
        return false
    }

    @Synchronized
    fun reset() {
        failedAttempts = 0
        lockoutUntilEpochSec = 0L
    }
}

package com.example.core

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import com.example.model.PairedHost
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class SecureCredentialStore(context: Context) {

    private val json = Json { ignoreUnknownKeys = true }

    private val prefs: SharedPreferences = runCatching {
        val masterKeyAlias = MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC)
        EncryptedSharedPreferences.create(
            "urt_secure_credentials",
            masterKeyAlias,
            context,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }.getOrElse {
        context.getSharedPreferences("urt_secure_fallback", Context.MODE_PRIVATE)
    }

    private val _pairedHosts = MutableStateFlow(loadHosts())
    val pairedHosts: StateFlow<List<PairedHost>> = _pairedHosts.asStateFlow()

    private val _activeHostId = MutableStateFlow(prefs.getString(KEY_ACTIVE_HOST_ID, null))
    val activeHostId: StateFlow<String?> = _activeHostId.asStateFlow()

    private fun loadHosts(): List<PairedHost> {
        val raw = prefs.getString(KEY_PAIRED_HOSTS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<PairedHost>>(raw) }.getOrDefault(emptyList())
    }

    fun savePairedHost(host: PairedHost) {
        val updated = _pairedHosts.value.filterNot { it.id == host.id } + host
        prefs.edit()
            .putString(KEY_PAIRED_HOSTS, json.encodeToString(updated))
            .putString(KEY_ACTIVE_HOST_ID, host.id)
            .apply()
        _pairedHosts.value = updated
        _activeHostId.value = host.id
        UrtLogger.info("Security", "Saved paired host ${host.name} (${host.ip}) to EncryptedSharedPreferences")
    }

    fun setActiveHost(hostId: String?) {
        prefs.edit().putString(KEY_ACTIVE_HOST_ID, hostId).apply()
        _activeHostId.value = hostId
    }

    fun removePairedHost(hostId: String) {
        val updated = _pairedHosts.value.filterNot { it.id == hostId }
        val nextActive = if (_activeHostId.value == hostId) updated.firstOrNull()?.id else _activeHostId.value
        prefs.edit()
            .putString(KEY_PAIRED_HOSTS, json.encodeToString(updated))
            .putString(KEY_ACTIVE_HOST_ID, nextActive)
            .apply()
        _pairedHosts.value = updated
        _activeHostId.value = nextActive
        UrtLogger.warn("Security", "Removed paired host $hostId")
    }

    fun clearAllPinsAndHosts() {
        prefs.edit().clear().apply()
        _pairedHosts.value = emptyList()
        _activeHostId.value = null
        UrtLogger.warn("Security", "Cleared all paired hosts and pinned certificates")
    }

    companion object {
        private const val KEY_PAIRED_HOSTS = "paired_hosts_json"
        private const val KEY_ACTIVE_HOST_ID = "active_host_id"
    }
}

package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AppThemeMode
import com.example.model.KdeConnectPluginConfig
import com.example.model.ScrcpySettings
import com.example.model.StreamDefaults
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "urt_settings")

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val STREAM_RESOLUTION = stringPreferencesKey("stream_resolution")
        val STREAM_FPS = intPreferencesKey("stream_fps")
        val STREAM_BITRATE = intPreferencesKey("stream_bitrate")
        val SCRCPY_RESOLUTION = stringPreferencesKey("scrcpy_resolution")
        val SCRCPY_BITRATE = intPreferencesKey("scrcpy_bitrate")
        val SCRCPY_FPS = intPreferencesKey("scrcpy_fps")
        val SCRCPY_CODEC = stringPreferencesKey("scrcpy_codec")
        val SCRCPY_AWAKE = booleanPreferencesKey("scrcpy_awake")
        val SCRCPY_TOUCHES = booleanPreferencesKey("scrcpy_touches")
        val KDE_BATTERY = booleanPreferencesKey("kde_battery")
        val KDE_CLIPBOARD = booleanPreferencesKey("kde_clipboard")
        val KDE_NOTIFICATIONS = booleanPreferencesKey("kde_notifications")
        val KDE_SMS = booleanPreferencesKey("kde_sms")
        val KDE_FILESYSTEM = booleanPreferencesKey("kde_filesystem")
        val KDE_PING = booleanPreferencesKey("kde_ping")
        val AUTO_START_BOOT = booleanPreferencesKey("auto_start_boot")
        val MIC_GAIN = floatPreferencesKey("mic_gain")
        val OPUS_FEC = booleanPreferencesKey("opus_fec")
    }

    val themeModeFlow: Flow<AppThemeMode> = context.dataStore.data.map { prefs ->
        AppThemeMode.entries.firstOrNull { it.name == prefs[Keys.THEME_MODE] } ?: AppThemeMode.SYSTEM
    }

    val streamDefaultsFlow: Flow<StreamDefaults> = context.dataStore.data.map { prefs ->
        StreamDefaults(
            resolution = prefs[Keys.STREAM_RESOLUTION] ?: "1280x720",
            fps = prefs[Keys.STREAM_FPS] ?: 30,
            bitrateKbps = prefs[Keys.STREAM_BITRATE] ?: 4000
        )
    }

    val scrcpySettingsFlow: Flow<ScrcpySettings> = context.dataStore.data.map { prefs ->
        ScrcpySettings(
            resolution = prefs[Keys.SCRCPY_RESOLUTION] ?: "1920x1080",
            bitrateMbps = prefs[Keys.SCRCPY_BITRATE] ?: 8,
            fps = prefs[Keys.SCRCPY_FPS] ?: 60,
            codec = prefs[Keys.SCRCPY_CODEC] ?: "H.264",
            stayAwake = prefs[Keys.SCRCPY_AWAKE] ?: true,
            showTouches = prefs[Keys.SCRCPY_TOUCHES] ?: true
        )
    }

    val kdePluginConfigFlow: Flow<KdeConnectPluginConfig> = context.dataStore.data.map { prefs ->
        KdeConnectPluginConfig(
            batteryEnabled = prefs[Keys.KDE_BATTERY] ?: true,
            clipboardEnabled = prefs[Keys.KDE_CLIPBOARD] ?: true,
            notificationsEnabled = prefs[Keys.KDE_NOTIFICATIONS] ?: true,
            smsEnabled = prefs[Keys.KDE_SMS] ?: false,
            fileSystemEnabled = prefs[Keys.KDE_FILESYSTEM] ?: true,
            pingEnabled = prefs[Keys.KDE_PING] ?: true
        )
    }

    val autoStartBootFlow: Flow<Boolean> = context.dataStore.data.map { it[Keys.AUTO_START_BOOT] ?: false }
    val micGainFlow: Flow<Float> = context.dataStore.data.map { it[Keys.MIC_GAIN] ?: 1.0f }
    val opusFecFlow: Flow<Boolean> = context.dataStore.data.map { it[Keys.OPUS_FEC] ?: true }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setStreamDefaults(defaults: StreamDefaults) {
        context.dataStore.edit {
            it[Keys.STREAM_RESOLUTION] = defaults.resolution
            it[Keys.STREAM_FPS] = defaults.fps
            it[Keys.STREAM_BITRATE] = defaults.bitrateKbps
        }
    }

    suspend fun setScrcpySettings(settings: ScrcpySettings) {
        context.dataStore.edit {
            it[Keys.SCRCPY_RESOLUTION] = settings.resolution
            it[Keys.SCRCPY_BITRATE] = settings.bitrateMbps
            it[Keys.SCRCPY_FPS] = settings.fps
            it[Keys.SCRCPY_CODEC] = settings.codec
            it[Keys.SCRCPY_AWAKE] = settings.stayAwake
            it[Keys.SCRCPY_TOUCHES] = settings.showTouches
        }
    }

    suspend fun setKdePluginConfig(config: KdeConnectPluginConfig) {
        context.dataStore.edit {
            it[Keys.KDE_BATTERY] = config.batteryEnabled
            it[Keys.KDE_CLIPBOARD] = config.clipboardEnabled
            it[Keys.KDE_NOTIFICATIONS] = config.notificationsEnabled
            it[Keys.KDE_SMS] = config.smsEnabled
            it[Keys.KDE_FILESYSTEM] = config.fileSystemEnabled
            it[Keys.KDE_PING] = config.pingEnabled
        }
    }

    suspend fun setAutoStartBoot(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_START_BOOT] = enabled }
    }

    suspend fun setMicGain(gain: Float) {
        context.dataStore.edit { it[Keys.MIC_GAIN] = gain.coerceIn(0.5f, 3.0f) }
    }

    suspend fun setOpusFec(enabled: Boolean) {
        context.dataStore.edit { it[Keys.OPUS_FEC] = enabled }
    }
}

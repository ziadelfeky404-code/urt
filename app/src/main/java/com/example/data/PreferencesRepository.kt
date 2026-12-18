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
        val KDE_AUTO_CLIPBOARD = booleanPreferencesKey("kde_auto_clipboard")
        val KDE_CLIPBOARD_PAUSED = booleanPreferencesKey("kde_clipboard_paused")
        val KDE_NOTIFICATIONS = booleanPreferencesKey("kde_notifications")
        val KDE_SMS = booleanPreferencesKey("kde_sms")
        val KDE_FILESYSTEM = booleanPreferencesKey("kde_filesystem")
        val KDE_PING = booleanPreferencesKey("kde_ping")
        val KDE_MEDIA = booleanPreferencesKey("kde_media")
        val KDE_REMOTE_INPUT = booleanPreferencesKey("kde_remote_input")
        val KDE_COMMANDS = booleanPreferencesKey("kde_commands")
        val AUTO_START_BOOT = booleanPreferencesKey("auto_start_boot")
        val MIC_GAIN = floatPreferencesKey("mic_gain")
        val OPUS_FEC = booleanPreferencesKey("opus_fec")
        val SCRCPY_PROFILE = stringPreferencesKey("scrcpy_profile")
        val SCRCPY_FIT_MODE = stringPreferencesKey("scrcpy_fit_mode")
        val SCRCPY_HW_ACCEL = booleanPreferencesKey("scrcpy_hw_accel")
        val SCRCPY_AUDIO = booleanPreferencesKey("scrcpy_audio")
        val SCRCPY_PRIVACY_DIM = booleanPreferencesKey("scrcpy_privacy_dim")
        val SCRCPY_AUTO_RECONNECT = booleanPreferencesKey("scrcpy_auto_reconnect")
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
        val profile = com.example.model.QualityProfile.entries
            .firstOrNull { it.name == prefs[Keys.SCRCPY_PROFILE] } ?: com.example.model.QualityProfile.BALANCED
        val fitMode = com.example.model.DisplayFitMode.entries
            .firstOrNull { it.name == prefs[Keys.SCRCPY_FIT_MODE] } ?: com.example.model.DisplayFitMode.FIT
        ScrcpySettings(
            resolution = prefs[Keys.SCRCPY_RESOLUTION] ?: "1920x1080",
            bitrateMbps = prefs[Keys.SCRCPY_BITRATE] ?: 8,
            fps = prefs[Keys.SCRCPY_FPS] ?: 60,
            codec = prefs[Keys.SCRCPY_CODEC] ?: "H.264",
            stayAwake = prefs[Keys.SCRCPY_AWAKE] ?: true,
            showTouches = prefs[Keys.SCRCPY_TOUCHES] ?: true,
            qualityProfile = profile,
            displayFitMode = fitMode,
            hwAcceleration = prefs[Keys.SCRCPY_HW_ACCEL] ?: true,
            audioEnabled = prefs[Keys.SCRCPY_AUDIO] ?: true,
            privacyDim = prefs[Keys.SCRCPY_PRIVACY_DIM] ?: false,
            autoReconnect = prefs[Keys.SCRCPY_AUTO_RECONNECT] ?: true
        )
    }

    val kdePluginConfigFlow: Flow<KdeConnectPluginConfig> = context.dataStore.data.map { prefs ->
        KdeConnectPluginConfig(
            batteryEnabled = prefs[Keys.KDE_BATTERY] ?: true,
            clipboardEnabled = prefs[Keys.KDE_CLIPBOARD] ?: true,
            autoClipboardSync = prefs[Keys.KDE_AUTO_CLIPBOARD] ?: true,
            clipboardPaused = prefs[Keys.KDE_CLIPBOARD_PAUSED] ?: false,
            notificationsEnabled = prefs[Keys.KDE_NOTIFICATIONS] ?: true,
            smsEnabled = prefs[Keys.KDE_SMS] ?: false,
            fileSystemEnabled = prefs[Keys.KDE_FILESYSTEM] ?: true,
            pingEnabled = prefs[Keys.KDE_PING] ?: true,
            mediaControlEnabled = prefs[Keys.KDE_MEDIA] ?: true,
            remoteInputEnabled = prefs[Keys.KDE_REMOTE_INPUT] ?: true,
            commandsEnabled = prefs[Keys.KDE_COMMANDS] ?: true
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
            it[Keys.SCRCPY_PROFILE] = settings.qualityProfile.name
            it[Keys.SCRCPY_FIT_MODE] = settings.displayFitMode.name
            it[Keys.SCRCPY_HW_ACCEL] = settings.hwAcceleration
            it[Keys.SCRCPY_AUDIO] = settings.audioEnabled
            it[Keys.SCRCPY_PRIVACY_DIM] = settings.privacyDim
            it[Keys.SCRCPY_AUTO_RECONNECT] = settings.autoReconnect
        }
    }

    suspend fun setKdePluginConfig(config: KdeConnectPluginConfig) {
        context.dataStore.edit {
            it[Keys.KDE_BATTERY] = config.batteryEnabled
            it[Keys.KDE_CLIPBOARD] = config.clipboardEnabled
            it[Keys.KDE_AUTO_CLIPBOARD] = config.autoClipboardSync
            it[Keys.KDE_CLIPBOARD_PAUSED] = config.clipboardPaused
            it[Keys.KDE_NOTIFICATIONS] = config.notificationsEnabled
            it[Keys.KDE_SMS] = config.smsEnabled
            it[Keys.KDE_FILESYSTEM] = config.fileSystemEnabled
            it[Keys.KDE_PING] = config.pingEnabled
            it[Keys.KDE_MEDIA] = config.mediaControlEnabled
            it[Keys.KDE_REMOTE_INPUT] = config.remoteInputEnabled
            it[Keys.KDE_COMMANDS] = config.commandsEnabled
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

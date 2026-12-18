package com.example.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class LogLevel(val tag: String) {
    INFO("INFO"),
    WARN("WARN"),
    ERROR("ERROR"),
    NET("NET")
}

data class LogEntry(
    val timestampMs: Long,
    val level: LogLevel,
    val source: String,
    val message: String
) {
    fun formatted(): String {
        val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
        return "[${fmt.format(Date(timestampMs))}] [${level.tag}] $source: $message"
    }
}

object UrtLogger {
    private const val MAX_ENTRIES = 250
    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

    @Synchronized
    fun log(level: LogLevel, source: String, message: String) {
        val entry = LogEntry(System.currentTimeMillis(), level, source, message)
        val updated = (_logs.value + entry).takeLast(MAX_ENTRIES)
        _logs.value = updated
    }

    fun info(source: String, message: String) = log(LogLevel.INFO, source, message)
    fun warn(source: String, message: String) = log(LogLevel.WARN, source, message)
    fun error(source: String, message: String) = log(LogLevel.ERROR, source, message)
    fun net(source: String, message: String) = log(LogLevel.NET, source, message)

    @Synchronized
    fun clear() {
        _logs.value = emptyList()
    }

    fun exportText(): String = _logs.value.joinToString("\n") { it.formatted() }
}

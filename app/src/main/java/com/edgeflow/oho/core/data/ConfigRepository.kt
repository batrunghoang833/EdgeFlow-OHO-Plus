package com.edgeflow.oho.core.data

import android.content.Context
import android.content.SharedPreferences
import com.edgeflow.oho.core.model.EdgeFlowConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

class ConfigRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _config = MutableStateFlow(loadInitial())
    val config: StateFlow<EdgeFlowConfig> = _config.asStateFlow()

    private val logLock = Any()
    private val ringLogs = ArrayDeque<String>(MAX_LOG_LINES)
    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs.asStateFlow()

    private val _recentPackages = MutableStateFlow<List<String>>(emptyList())
    val recentPackages: StateFlow<List<String>> = _recentPackages.asStateFlow()

    private fun loadInitial(): EdgeFlowConfig {
        val raw = prefs.getString(KEY_CONFIG_JSON, null) ?: return EdgeFlowConfig()
        return ConfigSerializer.fromJsonOrNull(raw) ?: EdgeFlowConfig()
    }

    fun update(transform: (EdgeFlowConfig) -> EdgeFlowConfig) {
        var latest: EdgeFlowConfig? = null
        _config.update { current ->
            val next = transform(current)
            latest = next
            next
        }
        latest?.let { persist(it) }
    }

    fun replace(newConfig: EdgeFlowConfig) {
        _config.value = newConfig
        persist(newConfig)
    }

    fun resetToDefaults() {
        val defaults = EdgeFlowConfig()
        _config.value = defaults
        persist(defaults)
    }

    fun exportJson(): String = ConfigSerializer.toJson(_config.value)

    fun importJson(json: String): Boolean {
        val parsed = ConfigSerializer.fromJsonOrNull(json) ?: return false
        replace(parsed)
        return true
    }

    fun recordRecentPackage(pkg: String) {
        if (pkg.isBlank()) return
        _recentPackages.update { current ->
            val next = ArrayList<String>(minOf(current.size + 1, MAX_RECENT_APPS))
            next.add(pkg)
            for (item in current) {
                if (item != pkg && next.size < MAX_RECENT_APPS) {
                    next.add(item)
                }
            }
            next
        }
    }

    fun log(tag: String, message: String) {
        if (!_config.value.showDebugLogs) return
        val ts = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())
        val line = "[$ts] $tag: $message"
        synchronized(logLock) {
            if (ringLogs.size >= MAX_LOG_LINES) ringLogs.removeFirst()
            ringLogs.addLast(line)
            _logs.value = ringLogs.toList()
        }
    }

    fun clearLogs() {
        synchronized(logLock) {
            ringLogs.clear()
            _logs.value = emptyList()
        }
    }

    private fun persist(cfg: EdgeFlowConfig) {
        prefs.edit().putString(KEY_CONFIG_JSON, ConfigSerializer.toJson(cfg)).apply()
    }

    companion object {
        const val PREFS_NAME = "edgeflow_prefs"
        private const val KEY_CONFIG_JSON = "config_json_v1"
        private const val MAX_LOG_LINES = 120
        private const val MAX_RECENT_APPS = 16
    }
}
